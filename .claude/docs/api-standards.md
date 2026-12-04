# API standards for `-api` modules

How to shape public declarations in a `-api` module. For module structure and which modules a `-api` module
may depend on, read [architecture.md](architecture.md). For the API Proposal that every `-api` change needs,
read [contributions.md](contributions.md).

## Feature flags

A feature flag is an input to a decision that the owning module makes. Keep the flag, and the
`@ContributesRemoteFeature` interface that declares it, in `-impl`. From `-api`, expose the decision, or
expose nothing.

A flag that leaks into `-api` causes three problems:

- Retiring the flag becomes a breaking change.
- Consumers repeat the rule for combining flags, and can get it wrong.
- The API surface grows with experiments, not with capabilities.

Don't put `Toggle` in a public declaration outside `feature-toggles-api`, unless the consumer needs to act on
the toggle itself and not only read its value. For example, sending experiment metrics with `MetricsPixel` needs
the `Toggle`, because the metric is tied to the toggle's experiment cohort.

### Spot a flag relay

A flag relay is a `-api` member that passes a flag's value to consumers under another name. Check every
member that returns `Boolean`, `Flow<Boolean>` or `StateFlow<Boolean>`. Properties count too, not only
functions.

- Read the `-impl` override. If it reduces to a single `Toggle.isEnabled()` read, directly or through a
  backing field, the flag is the member's only input. Nothing is left once the flag goes, so it's a relay.
- Imagine the flag is gone and the behavior is permanent. If the member still has a reason to return
  `false`, it's a capability. A user setting, another flag, a permanent kill switch, or a required state
  are such reasons. If the member has no such reason, it's a relay.
- Two temporary flags combined with AND are still a relay.

### Pick a shape from the consumer's real question

Start from what the consumer needs to know, not from the flag. Find the row that matches the consumer's
question and use its shape.

| Consumer's real question | Shape | Example |
|---|---|---|
| Does the flag only change my own UI or logic? | It's the consumer's flag | `fooFeature.showBarShortcut().isEnabled()` in foo-impl, not in `bar-api` |
| Should your entry point appear in my surface? | Plugin contribution, absence means off | `interface FooEntryPointPlugin { fun item(): MenuItem }` |
| Should this thing happen? | Behavior call that no-ops when disabled | `suspend fun showFooPrompt(activity: Activity)` |
| Did it happen? My own logic depends on the answer. | Return a result | `suspend fun clearFooData(): Result<Boolean>` |
| Is it right here, given my context? | Parameterized predicate | `fun shouldApplyFoo(uri: Uri): Boolean` |
| Should I show, do or report your thing? I have a seam for it. | Owner contributes into the consumer's plugin point while the flag is on, absence means off | `BrowserFeatureStateReporterPlugin` in statistics-api. `DuckAiFeatureStateReporterPlugin` appends Duck.ai pixel params, and `:app` never reads the flags |
| Which of several states are you in? | Mode enum or sealed type | `fun inputMode(): InputMode`. Retiring a flag stops producing one value, and the signature stays |
| Is your feature usable at all? | One capability query | `fun isFooAvailable(): Boolean`, when more than one input stands behind it, or when the flag is a kill switch |

The capability query is last. It still lets consumers combine answers themselves. When nothing above
fits, accept the relay but name it for the capability, not the flag.

For how to declare a plugin point and contribute to one, read [plugin-system.md](plugin-system.md).
