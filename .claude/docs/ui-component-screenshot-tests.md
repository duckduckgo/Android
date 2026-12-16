# UI component screenshot tests
We use Google's [Compose Preview Screenshot Testing with AGP test suites](https://developer.android.com/studio/preview/compose-screenshot-testing-with-testsuites).
A screenshot test is a `@Preview` composable annotated with `@PreviewTest`.
Run the update task to create or refresh the reference image, then run the test task to compare a fresh render against it.

Screenshot tests cover UI components only, so they live only in `:design-system`.

## Write a test
Put tests in `src/screenshotTest/kotlin/` of `:design-system`, in the same package as the component:

```kotlin
@PreviewTest
@Preview(showBackground = true)
@Composable
fun DaxButtonScreenshotTest() {
    DuckDuckGoTheme {
        DaxPrimaryButton(text = "Button", onClick = {})
    }
}
```

## Run
```bash
# Record or refresh the reference images
./gradlew :design-system:updateDebugScreenshotTestDefaultTestSuite

# Compare against the reference images
./gradlew :design-system:testDebugScreenshotTestDefaultTestSuite
```

Reference images are written to `src/screenshotTestDefaultDebug/reference/` and are committed with the test.
On a mismatch, the failure in the `testDebugScreenshotTestDefaultTestSuite` test report gives the paths of the
expected, rendered and diff images.

Text renders with DuckSans only when the proprietary font is available (see `android-design-system/fonts/readme.md`).
Make sure you always record reference images using DuckSans in order for screenshot tests to stay consistent with production releases.

## Upgrade
The engine and the validation API share one version: `version.com.android.tools.screenshot..screenshot-validation-api`
in `versions.properties`. Newer engine versions may need a newer AGP; upgrade that in its own PR first.
