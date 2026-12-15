# Quack

[Quack](https://github.com/duckduckgo/android-quack) runs debug actions in the app from the command line. An action is a Kotlin class that implements `com.duckduckgo.quack.QuackAction`. A recipe is a TypeScript script that runs shell commands and actions in sequence.

## Where the server runs

The server runs only in internal builds: always in debug, and in release only when the `enable-quack-server` property is `true`. Pass it to Gradle, or add `enable-quack-server=true` to `local.properties` to include the server in every internal release build you make.

```bash
./gradlew installInternalRelease -Penable-quack-server=true
```

The `:quack-server-internal` module starts the server. In a release build without the property, the module leaves out the code that starts the server and removes the Quack receiver and service from the manifest. The actions and the Quack library are still compiled in.

## Add an action

1. Put the action in the owning feature's `-internal` module, under a `quack` package. Actions for code that still lives in `:app` are in `app/src/internal/java/com/duckduckgo/app/quack/`.
2. If the module doesn't depend on Quack yet, add `implementation "com.duckduckgo:android-quack:_"`.
3. Register the action:

```kotlin
@ContributesIntoSet(AppScope::class, binding = binding<QuackAction>())
class SkipOnboardingQuackAction @Inject constructor(
    private val onboardingSkipper: OnboardingSkipper,
) : QuackAction {
    override val id = "onboarding.skip"
    override val description = "Mark onboarding as completed"
    override val params = emptyList<Param<*>>()

    override suspend fun run(args: Args, output: Output): Outcome {
        onboardingSkipper.markOnboardingAsCompleted()
        return Outcome.Ok("Onboarding is skipped")
    }
}
```

Keep the action class and everything it injects public. Metro leaves `internal` contributions from other modules out of the app graph without an error, so the action silently disappears from `quack list`.

Name actions `<area>.<verb>`, for example `ff.enable` or `privacy_config.download`. An action may add behavior that the app doesn't have elsewhere.

`Args` reads a value only through the same `Param` instance that `params` returns. If you build params lazily, return the same instance on every read.

## Recipes

Recipes live in `.quack/recipes/`, one file per category, for example `app.ts`. `.quack/config.toml` loads every `.ts` file in that directory, so a new category file needs no config change. Start each file with `/// <reference path="../quack.d.ts" />`.

After you upgrade the Quack CLI, run `quack init` at the repository root to refresh `.quack/quack.d.ts`.
