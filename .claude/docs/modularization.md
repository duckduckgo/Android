# Moving code out of `:app`

Read before creating a module, extracting a feature from `:app`, or moving a table out of `AppDatabase`.
Rules for new code are in `.claude/docs/architecture.md`.

## Should you extract?

Only for a product or ownership reason. For example, another module must reuse the code, a team must own
it, or it needs its own database. A smaller `:app` alone is not a reason. Don't start an extraction the
user didn't ask for. Mention a candidate in one line.

Try the cheap fix first. Move the implementation and its binding into the feature's existing `-impl`. If
it imports no `:app`-only types, that is the whole fix and needs no proposal. Otherwise it is an extraction.

## Approval before code

Tell the user which steps apply.

1. A proposal from the
   [Feature Extraction Proposal template](https://app.asana.com/1/137249556945/project/1214295689610258/task/1218227958709180).
   The same template registers an extraction candidate.
2. A tech design. It covers the current coupling (interfaces, `:app` bindings, flags, consumers), the
   target module, alternatives and the testing plan. Moving a table out of `AppDatabase` is decided here.
3. An API proposal for every `-api` interface added, changed, deleted or moved. Skip it only when the
   change stays inside `:app`.

Where the links go in the PR: `.claude/docs/contributions.md`.

## Moving the code

- For a new feature, create `<feature>-api` and `<feature>-impl` in one top-level directory. Add the
  `-impl` to `app/build.gradle`.
- Move classes, resources, strings in every locale, pixels and tests.
- Move the feature's interfaces out of `:browser-api` into its `-api`, and update the consumers.
- Move shared helpers first, in their own PR, as `FileDeleter` moved to `:common-utils`.
- Change no behavior. Keep flag names, defaults and store keys, so no data migration is needed. Delete
  wrappers the move makes redundant.
- `./gradlew :<feature>-impl:projectHealth` lists unused and missing project dependencies, as warnings.

## Moving a table out of `AppDatabase`

This is optional, and the tech design decides.

- **Cache-only data**, such as the tracker blocklist. Don't copy it. The new database starts empty and
  refills from the bundled fallback and the next download.
- **User data.** Import it once from `:app`, following `WebTrackersBlockedLegacyImporter` (PR #10738).
  1. Copy in batches. Each transaction writes one batch and a progress row with the last copied id.
  2. Mark the progress row done, then drop the old table.
  3. On failure, retry on the next start. The progress row makes the retry resume.
  4. Remove the entity and DAO from `AppDatabase` and bump its version.
  5. Delete the importer after about six months.

Before merging, show that no row is lost or duplicated in each case: the import fails, the app crashes
mid-transaction or between commit and drop, the drop fails, or the user presses Fire while the drop is pending.

## Pixels and toggles

- Move feature pixels to a `<Feature>PixelNames` enum in `-impl`. Pixels that `:app` still fires stay in
  `AppPixelName`.
- Keep pixel name strings byte-identical, or dashboards and history break. Enum constants can be renamed.
- Move definitions to `PixelDefinitions/pixels/definitions/<feature>.json5`. New or changed pixels need
  privacy triage (`.claude/docs/pixels.md`).
- Place toggles as `.claude/docs/architecture.md` says. After rollout, remove the toggles that gate the
  migration, together with the legacy path.
- Check moved toggles in the internal feature flag inspector.

## Done when

- Code, resources, strings, pixels and tests are out of `:app`.
- The module builds and its tests pass with no compile-time or runtime dependency on `:app`.
- Consumers use `-api` only, and nothing of the feature is left in `:browser-api`.
- User data survived the migration, and rollout flags and legacy paths are gone.
- Existing tests pass. New tests cover only new logic.
