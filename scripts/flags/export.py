#!/usr/bin/env python3
"""Export the Internal Release source checkout's annotated toggle declarations."""

import argparse
from collections import defaultdict
from dataclasses import dataclass
import json
from pathlib import Path
import re
import subprocess

from tree_sitter import Language, Node, Parser
import tree_sitter_kotlin

from publish import encode

CONTRIBUTES = "com.duckduckgo.codegen.annotations.ContributesRemoteFeature"
TOGGLE = "com.duckduckgo.feature.toggles.api.Toggle"
DEFAULT_VALUE = f"{TOGGLE}.DefaultValue"
INTERNAL_ALWAYS_ENABLED = f"{TOGGLE}.InternalAlwaysEnabled"
SOURCE_SET = re.compile(r"(?:^|/)src/(main|internal|release|internalRelease)/(?:java|kotlin)/")
BUNDLED_CONFIG = "privacy-config/privacy-config-impl/src/main/res/raw/privacy_config.json"
DEFAULTS = {"TRUE", "FALSE", "INTERNAL"}


def child(node, kind):
    return next((item for item in node.named_children if item.type == kind), None)


def source_text(node):
    return node.text.decode("utf-8")


@dataclass
class SourceFile:
    path: str
    source_set: str
    package: str
    imports: dict[str, str]
    wildcard_imports: list[str]

    def import_candidates(self, name):
        first, _, tail = name.partition(".")
        if first in self.imports:
            imported = self.imports[first]
            return [f"{imported}.{tail}" if tail else imported]
        return [f"{self.package}.{name}", name, *(f"{package}.{name}" for package in self.wildcard_imports)]


@dataclass
class Declaration:
    file: SourceFile
    name: str
    node: Node

    def location(self):
        return f"{self.file.path}:{self.node.start_point.row + 1}"


def declarations(parser, root, path, source_set, constants):
    text = (root / path).read_bytes()
    if not any(keyword in text for keyword in (b"interface", b"class", b"object", b"const")):
        return
    tree = parser.parse(text)
    header = child(tree.root_node, "package_header")
    package = source_text(child(header, "qualified_identifier")) if header else ""
    imports = {}
    wildcard_imports = []
    for node in tree.root_node.named_children:
        if node.type != "import":
            continue
        target = source_text(child(node, "qualified_identifier"))
        alias = child(node, "identifier")
        if source_text(node).endswith(".*"):
            wildcard_imports.append(target)
        else:
            imports[source_text(alias) if alias else target.rsplit(".", 1)[-1]] = target

    file = SourceFile(path, source_set, package, imports, wildcard_imports)

    def visit(container, parent):
        for node in container.named_children:
            if node.type == "property_declaration":
                modifiers = child(node, "modifiers")
                if modifiers and any(source_text(item) == "const" for item in modifiers.named_children):
                    variable = child(node, "variable_declaration")
                    name = child(variable, "identifier")
                    value = child(node, "string_literal")
                    if value:
                        qualified_name = ".".join(filter(None, (parent, source_text(name))))
                        constants[qualified_name].append(source_text(value))
            if node.type not in {"class_declaration", "object_declaration"}:
                continue
            name = node.child_by_field_name("name")
            if name is None:
                continue
            qualified_name = ".".join(filter(None, (parent, source_text(name))))
            yield Declaration(file, qualified_name, node)
            body = child(node, "class_body")
            if body is not None:
                yield from visit(body, qualified_name)

    yield from visit(tree.root_node, package)


def annotations(file, node, annotation_name):
    modifiers = child(node, "modifiers")
    if modifiers is None:
        return
    for annotation in modifiers.named_children:
        if annotation.type != "annotation":
            continue
        constructor = child(annotation, "constructor_invocation")
        name = child(constructor or annotation, "user_type")
        if name is None or annotation_name not in file.import_candidates(source_text(name)):
            continue
        yield child(constructor, "value_arguments") if constructor else None


def arguments(node, positions):
    """Match both named and positional arguments to the annotation's parameter names."""
    if node is None:
        return {}
    result = {}
    for position, argument in enumerate(item for item in node.named_children if item.type == "value_argument"):
        values = [value for value in argument.named_children if not value.is_extra]
        if any(value.type == "=" for value in argument.children):
            name = source_text(values[0])
        else:
            name = positions[position]
        result[name] = source_text(values[-1])
    return result


def symbol_candidates(declaration, name):
    candidates = declaration.file.import_candidates(name)
    parent = declaration.name.rpartition(".")[0]
    while parent and parent != declaration.file.package:
        candidates.insert(0, f"{parent}.{name}")
        parent = parent.rpartition(".")[0]
    return candidates


def bound_declaration(declaration, binding, index):
    if binding in (None, "Unit::class", "kotlin.Unit::class"):
        return declaration
    name = re.sub(r"\s+", "", binding).removesuffix("::class")
    for candidate in symbol_candidates(declaration, name):
        matches = index.get(candidate, ())
        if len(matches) == 1:
            return matches[0]
        if matches:
            local = [item for item in matches if item.file.path == declaration.file.path]
            if len(local) == 1:
                return local[0]
            break
    raise ValueError(f"{declaration.location()}: cannot resolve boundType {binding}")


def feature_name(declaration, value, constants):
    if value.startswith('"'):
        return json.loads(value)
    for candidate in symbol_candidates(declaration, re.sub(r"\s+", "", value)):
        matches = constants.get(candidate, ())
        if len(matches) == 1:
            return json.loads(matches[0])
        if matches:
            break
    raise ValueError(f"{declaration.location()}: cannot resolve featureName {value}")


def toggle_methods(declaration):
    body = child(declaration.node, "class_body")
    methods = []
    for node in body.named_children if body else ():
        if node.type != "function_declaration":
            continue
        name = source_text(node.child_by_field_name("name")).strip("`")
        if name in {"equals", "hashCode", "toString"}:
            continue
        defaults = list(annotations(declaration.file, node, DEFAULT_VALUE))
        if len(defaults) != 1:
            raise ValueError(f"{declaration.location()}: {name} must have one @Toggle.DefaultValue")
        value = arguments(defaults[0], ("defaultValue",))["defaultValue"]
        value = declaration.file.imports.get(value, value).rsplit(".", 1)[-1].strip()
        if value not in DEFAULTS:
            raise ValueError(f"{declaration.location()}: unsupported default {value} for {name}")
        always_enabled = bool(list(annotations(declaration.file, node, INTERNAL_ALWAYS_ENABLED)))
        methods.append((name, value, always_enabled))
    if not any(name == "self" for name, _, _ in methods):
        raise ValueError(f"{declaration.location()}: missing self() toggle")
    return methods


def export(root):
    paths = subprocess.check_output(
        ["git", "-C", root, "ls-files", "-z", "--", "*.kt"],
    ).decode("utf-8").split("\0")
    parser = Parser(Language(tree_sitter_kotlin.language()))
    index = defaultdict(list)
    constants = defaultdict(list)
    for path in paths:
        match = SOURCE_SET.search(path)
        if match:
            for declaration in declarations(parser, root, path, match[1], constants):
                index[declaration.name].append(declaration)

    bundled = json.loads((root / BUNDLED_CONFIG).read_text(encoding="utf-8"))["features"]
    flags = {}
    for declarations_named in index.values():
        for declaration in declarations_named:
            for annotation in annotations(declaration.file, declaration.node, CONTRIBUTES):
                parameters = arguments(annotation, ("scope", "boundType", "featureName", "settingsStore", "toggleStore"))
                feature = feature_name(declaration, parameters["featureName"], constants)
                target = bound_declaration(declaration, parameters.get("boundType"), index)
                bundled_subfeatures = bundled.get(feature, {}).get("features", {})
                for name, default, always_enabled in toggle_methods(target):
                    subfeature = None if name == "self" else name
                    key = feature, subfeature
                    if key in flags:
                        raise ValueError(f"{declaration.location()}: duplicate flag {key}")
                    flags[key] = {
                        "feature": feature,
                        "subfeature": subfeature,
                        "default": default,
                        "internalAlwaysEnabled": always_enabled,
                        "file": target.file.path,
                        "sourceSet": target.file.source_set,
                        "bundled": feature in bundled if subfeature is None else subfeature in bundled_subfeatures,
                        "firstSeenVersion": None,
                        "lastChangedVersion": None,
                    }
    if not flags:
        raise ValueError("No @ContributesRemoteFeature toggles found")
    return sorted(flags.values(), key=lambda flag: (flag["feature"], flag["subfeature"] or ""))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path("."))
    parser.add_argument("--output", type=Path, required=True)
    version = parser.add_mutually_exclusive_group(required=True)
    version.add_argument("--version-file", type=Path)
    version.add_argument("--preview", action="store_true")
    args = parser.parse_args()
    sha = subprocess.check_output(["git", "-C", args.root, "rev-parse", "HEAD"], text=True).strip()
    version = f"preview-{sha[:12]}" if args.preview else args.version_file.read_text(encoding="utf-8").strip()
    args.output.write_bytes(encode({"schemaVersion": 1, "version": version, "sha": sha, "flags": export(args.root)}))


if __name__ == "__main__":
    main()
