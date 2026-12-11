---
paths:
  - ".maestro/**"
---
# Running Maestro UI Tests

## Prerequisites

UI tests need a `release` build type. Use the `play` flavour by default, or `internal` when the test
needs the extra testing functionality (including remote config patches — see below).

## Setup

Tests live in `.maestro/`, grouped into a directory per feature area. List that directory to see the
current areas rather than assuming a fixed set.

## Shared flows
Inside `.maestro/` is a directory called `shared` which is used for subflows which are called from multiple tests. By defining them in here, we can reduce the need for duplication in multiple tests when we have to do the same steps in multiple places.

Where possible, look for places where we're duplicating steps and define them inside `shared`. See "Prefer to Skip Onboarding" below for an example of running a shared flow.

Note, the path is relative to the test being run so if there is additional nesting in the directory then we might need additional `../` in the path to locate the `shared` directory.


### Tags
- Tests can be run selectively based on their tags (aka test types), which is optionally specified in each test's yaml `tags:` block. Note, this can be on a line by itself, and the list of tags will follow it, each on their own line.
- A test can have 0, 1 or more tags defined for it. Each should be defined on its own line, preceded by a `- `
- The tag list is always a YAML list immediately following a `tags:` key.

## Running the Tests
Maestro tests can be run locally or on Maestro Cloud.

### Locally
Maestro tests can be run individually by supplying the filename or folder (to run them all) directly, or by including the entire `.maestro` directory and filtering by tag
- to run an individual test, an example command is `maestro test .maestro/autofill/1_autofill_shown_in_overflow.yaml`
- to run all tests in a directory, an example command is `maestro test .maestro/autofill`  

#### Running tests with specific tags
- to run only tests with specific tags, an example command is `maestro test .maestro --include-tags releaseTest,adClickTest` where this would run `releaseTest` and `adClickTest` but no other types
- the flag is `--include-tags`; `--tag` and `--tags` are not valid Maestro flags

## Troubleshooting
- If you encounter Metro build errors at compile time, try the more expensive build step of including `--no-build-cache clean` after `./gradlew` and before the other build commands.

## Maestro Development Guidelines

### File Structure

- All Maestro test files use `.yaml` extension 
- Tests are organized by feature/functionality in dedicated directories 
- Shared/reusable flows go in the `shared/` directory 
- Test steps that are reusable for a test suite (but not all tests) can be defined in `steps/` subdirectories. This can also be used for supporting JavaScript files for a test. 

### Test Naming Convention
- Use descriptive names that clearly indicate the test purpose. This is done using the `name: ` attribute in the test's `yaml` file, and must be unique from all other tests.
- Include the feature name as a suffix for the test names.
- Use underscores to separate words in filenames
- Avoid special characters in filenames (ASCII letters, numbers, `_`, and `.` are all acceptable)

### Prefer to Skip Onboarding
- Most tests launch the app in a clean state, which would result in the onboarding flow launching first. Most tests (unless they are specifically for testing the onboarding flow itself) will benefit from taking a shortcut through onboarding using `- runFlow: ../shared/skip_all_onboarding.yaml`
- On `internal` builds, passing `isMaestro: "true"` and `skipOnboarding: "true"` in `launchApp` `arguments` marks onboarding complete before launch through the test seeder (`TestSeederKey.SKIP_ONBOARDING`), so no skip button is involved. The seeder is internal only, so `play` builds still need the shared flow.

### Retries
- Use `retry` block to mark that a test can be retried (if any of the retries pass the whole test is considered a pass)
- Retries are defined as follows, where the test commands are then included in the `commands:` block
- Prefer a `maxRetries: 3` when tests will be run in CI / Maestro Cloud. They can be set to `maxRetries: 0` when developing them locally for a faster feedback loop.

```
- retry:
    maxRetries: 3
    commands:
```

### Prefer shorter, specific tests
- Tests should ideally test something that can be run quickly.
- Longer test executions can lead to timeouts if the test is trying to do too much.
- The more a test is doing, the harder it can be debug if it fails.

### Jetpack Compose selectors

Set `Modifier.semantics { testTagsAsResourceId = true }` on the parent of the Compose subtree that
Maestro exercises. Put a stable, screen-scoped `Modifier.testTag(...)` on the interactive node.
Compose exports the tag verbatim as the node's Android resource ID.

| Compose tag | Maestro selector |
|---|---|
| `compose_maestro_simple` | `id: "compose_maestro_simple"` |
| `com.duckduckgo.mobile.android:id/compose_maestro_qualified` | `id: 'com\.duckduckgo\.mobile\.android:id/compose_maestro_qualified'` |

Use the simple form for new flows. To preserve an existing package-qualified selector during a View
migration, put the full ID in the Compose tag. Compose leaves a bare tag unqualified. Maestro's ID
selectors are regular expressions, so escape the package dots when you need an exact package match.
If the test spans build variants, use the app ID for the running variant in both the tag and the
qualified selector.

Use text when the visible copy is what the scenario verifies. Use a tag for a control whose copy
changes, is translated, or matches another control. Keep the existing accessible label, role, state,
and actions. Use `contentDescription` for names a screen reader should announce and `testTag` for
automation. If a parent merges descendants, inspect the Android accessibility hierarchy and put the
tag on the node that owns the action.

**Review checklist for Compose changes that affect Maestro**

- [ ] Run the affected flow and check that its tagged targets expose their accessible names, roles,
  and actions in the Android hierarchy.

Use the review item for now and defer lint. Lint could check for the modifier in source. The
runtime hierarchy shows whether the tag reaches the node Maestro can tap.

The internal design-system preview contains the reference fixture. The
[`androidDesignSystemTest` scenario](../../.maestro/ads_preview_flows/1-_design-system-components.yaml)
calls the [selector flow](../../.maestro/shared/compose_maestro_resource_ids.yaml). The local proof
used Maestro 2.12.1 and the internal release build on Android API 30. Run these commands on a
dedicated Android API 30 test device.

```sh
./gradlew :app:assembleInternalRelease -Pforce-default-variant -Pskip-onboarding
adb -s "$ANDROID_SERIAL" install -r -d app/build/outputs/apk/internal/release/*-internal-release.apk
maestro test --device "$ANDROID_SERIAL" --include-tags androidDesignSystemTest .maestro
```

For a focused run, open the existing internal preview directly before starting the selector flow:

```sh
adb -s "$ANDROID_SERIAL" shell am start -S -n com.duckduckgo.mobile.android/com.duckduckgo.common.ui.internal.ui.AppComponentsActivity
maestro test --device "$ANDROID_SERIAL" .maestro/shared/compose_maestro_resource_ids.yaml
```

## Remote Config Patches

Maestro tests might require specific remote config feature flag states to test different code branches. Use the config patch mechanism to override flags at build time. See [`privacy-config/privacy-config-internal/README.md`](../../privacy-config/privacy-config-internal/README.md) for full details on how patches work, how to write them, and how to verify they were applied.

Key points for Maestro tests:
- Patches only work in `internal` builds — always use `installInternalRelease` when running tests that need patches
- Store patch files alongside the tests that need them, under a `remote_config_patches/` subdirectory:
  ```
  .maestro/
    my-feature/
      remote_config_patches/
        disable_something.json
      my_test.yaml
  ```
- Apply patches at build time using `-Pconfig_patches`:
  ```bash
  ./gradlew installInternalRelease \
    -Pconfig_patches=.maestro/my-feature/remote_config_patches/disable_something.json

  maestro test .maestro/my-feature/my_test.yaml
  ```
- In CI, pass the flag via `gradle_flags` on `checkout-and-assemble` with `flavours: 'internal'` — see the README for the full workflow snippet

## Source Patches

A flag read during app launch (any `AppScope` class can read a toggle at construction) cannot be
set by remote config patches or the test seeder — both apply at runtime. Flip its compile-time
default with a Git patch instead. This is the heaviest option: use it only when a config patch is
genuinely too late, and only for flow/arm combinations the unpatched builds leave uncovered.

- Store patches under a `source_patches/` subdirectory next to the tests that need them.
- Generate with `git diff -U1 -- <file>` and drop the `index` line, so the hunk is pinned to the
  declaration it targets and fails instead of falling back to `--3way`.
- Start the file with a plain-text header (ignored by `git apply`): what it flips, which workflow
  job applies it, and what to do when it stops applying.
- In CI, apply through the `source_patches` input on `checkout-and-assemble` (newline-separated for
  more than one). Never pass it alongside `-PuseUploadSigning` in `gradle_flags` — the job
  hard-fails that combination.
- Locally, `git apply <patch>` before building and `git apply -R <patch>` after.
- When the default a patch targets changes, the `E2E Source Patches` job in `ci.yml` fails the PR;
  whoever changed the default rewrites the patch or deletes it together with the job that uses it.
