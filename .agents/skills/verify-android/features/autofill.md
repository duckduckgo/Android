# Autofill

Autofill is the `@duckduckgo/autofill` script the app injects into every page. It classifies form fields and,
when the user taps a login field on a site with a saved password, the app shows the native
"Use a saved password?" sheet. Tapping a login there fills the username and password into the page. Saved
logins live in Passwords (browser menu > Passwords). The app packages the script from
`node_modules/@duckduckgo/autofill/dist/` (`app/build.gradle`), a committed copy of the pinned release. A local
autofill build copied over it replaces it in the next build.

If the change touches the autofill script, start from the ddg-workflow meta repo. Its
`skills/verify-autofill-in-apps/SKILL.md` covers editing both sides and proving the script with autofill's own tests
before an app build. When this checkout is ddg-workflow's `android` submodule,
`git rev-parse --show-superproject-working-tree` prints the meta repo's path. Otherwise look for a ddg-workflow
checkout next to this one. Without one, report the autofill-side claims as unverified.

## Sub-features

- `autofill-bundle` the APK carries the autofill bundle under test: `build.json`'s `autofill` names its sha256 and source (the pinned release, or a local checkout copied in), and `$V doctor` prints it.
- `autofill-classified` autofill ran on the page: the login inputs carry `data-ddg-inputtype` (`credentials.username`, `credentials.password.current`).
- `autofill-save-login` Passwords > Add Password saves a login for `privacy-test-pages.site`, and Passwords lists it.
- `autofill-fill` tapping the username field on the login page opens "Use a saved password?" (`useLoginTitle`), and tapping the login fills both fields.
- `autofill-local-change` a change in a local autofill checkout reaches the page in the app.

## How to get to it (user POV)

- A login form: tapping a classified field with a saved login for the site opens the sheet. The test page is `https://privacy-test-pages.site/autofill/e2e/login.html` (`#username`, `#password`, a "Login" button).
- Passwords: browser menu, `autofillMenuItem` (`AutofillManagementActivity`), then "Add Password" (`addLoginManually`).
- Saving from the form: the user submits a login form with a username and password the app hasn't saved. The app then offers to save the login. Done looks like: after the user accepts, Passwords lists the login for that site, and the next visit to the form offers to fill it.
- Autofill Dev Settings (`AutofillInternalSettingsActivity`, exported): Settings > Internal Features > "Autofill Dev Settings". "Add a few sample logins" (`addSampleLoginsButton`) adds logins for `fill.dev` and its subdomains only, so it doesn't help on `privacy-test-pages.site`. "Autofill.js Configuration" (`changeAutofillJsConfigButton`) switches between Production (`autofill.js`) and Debug (`autofill-debug.js`).

## Driving it with verify.sh

Preconditions: baseline. `$V build` passes `-Pautofill-disable-auth-requirement`, so Passwords opens without the device's screen lock. The flag also turns off the device auth step: the app never asks for the PIN before a fill, and autofill works on a device with no screen lock. So a build from `$V build` can't prove a change to that step (the auth prompt, its grace period, or the "no screen lock" case). For such a change, build without the flag (`./gradlew :app:installInternalDebug`) on a device with a screen lock, and say in the report that `$V build` wasn't used. Use the synthetic login `existingUser` / `existingPassword`, as the Maestro flows do.

- **Build with a local autofill.** In the autofill checkout, run `npm run build`. In the ddg-workflow meta repo, run `npm run use-local-autofill` (the `autofill` submodule) or `npm run use-local-autofill -- --from <autofill checkout>`. The script copies that checkout's `dist/` over `node_modules/@duckduckgo/autofill/dist/`, records the checkout in `node_modules/@duckduckgo/autofill/.local-autofill.json` and prints the sha256 prefix of `autofill.js`. `$V build` fails if the APK's `autofill.js` differs from that file, and records it: `jq .autofill build/verify/builds/build.json` reads `{"sha256": …, "source": "local <path>@<commit>[+dirty]"}`. `$V install`, then `$V doctor` prints `INFO autofill bundle in the installed build: local …` and a `WARN` that the committed copy is changed. After every autofill edit, run `npm run build` there and `npm run use-local-autofill` again. The copy changes tracked files, so `$V doctor` and `$V install` call the build stale until you `$V build` again. `npm run revert-autofill` restores the committed copy (source `pinned <tag>`). For before and after, `$V build --base HEAD` builds the committed tree, so the pinned release, and `prove.py compare` runs a proof on both. If the native side changed too, use `$V build --base origin/develop` (the old native code with the pinned release).
- **Save a login.** Browser menu, `$V tap id:autofillMenuItem` (scroll the sheet up if it isn't listed), `$V assert where AutofillManagementActivity`. If "Import your passwords from Google" shows, `$V tap "text:Don't Ask Again"`. `$V tap id:addLoginManually`. The editable fields all have the id `internal_edit_text`, so select them by their hint: `$V type text:Username existingUser`, `$V type text:Password existingPassword`, `$V type "text:Website URL" privacy-test-pages.site`. `$V tap id:view_menu_save` ("Save Changes") opens the saved login, titled `privacy-test-pages.site`. On a reset app Passwords opened straight on "No passwords saved yet" with no import prompt.
- **Autofill ran on the page.** `$V open https://privacy-test-pages.site/autofill/e2e/login.html`, poll `$V web eval 'location.pathname'` until it reads `"/autofill/e2e/login.html"`. `$V web eval '[...document.querySelectorAll("#login-form input")].map(i => i.id + "=" + i.getAttribute("data-ddg-inputtype"))'` should read `["username=credentials.username","password=credentials.password.current"]` (autofill's `ATTR_INPUT_TYPE`, set in `src/Form/matching.js`). `null` values mean autofill didn't scan the form.
- **Fill.** With the login saved, open the login page again. Autofill also opens the sheet without a tap when the form is prominent on screen, as it is on this page. On other pages, tap the field. Here the sheet opens as soon as autofill scans the form: `$V wait id:useLoginTitle 15` ("Use a saved password?"), `$V shot autofill-sheet.png`. `$V tap id:useCredentialPrimaryButton` (the button's text is the username). `$V web eval '[document.querySelector("#username").value, document.querySelector("#password").value]'` reads `["existingUser","existingPassword"]` and both fields turn yellow. The page then reads "Submitted 1 time(s)" on the pinned release too. When the sheet doesn't open by itself, tapping the username field opens it. Once you close it (`$V tap id:closeButton`), tapping the field doesn't reopen it, but the key icon inside the field does. `$V web tap` can fail (Gotchas), so tap at the element's on-screen centre with `adb shell input tap`.
- **Local change.** To prove a local change reaches the page, make the change observable in the DOM. For a throwaway marker, add `document.documentElement.setAttribute('data-autofill-marker', '<value>')` to `src/autofill.js` in a scratch autofill worktree, `npm run build` there and copy it in with `--from`. `$V web eval 'document.documentElement.getAttribute("data-autofill-marker")'` reads the value on the local build and `null` on the pinned one. Read a real change the same way, by the DOM state or field values it changes. A proof that checks the marker, the classification and the fill gave FAIL before (only the marker check) and PASS after with `prove.py compare`.

## Gotchas

- The app reads `autofill.js` once per process (`AutofillJavascriptLoader`), so `$V restart` after reinstalling before you judge a page.
- The Production/Debug switch in Autofill Dev Settings is held in memory (`DefaultAutofillJavascriptEnvironmentConfiguration`) and is back to Production after a restart. `build.json` records `autofill.js`, the Production bundle.
- The committed copy has no `package.json`, so the pinned source reads `pinned <tag>`, the tag the app's `package.json` pins (`github:duckduckgo/duckduckgo-autofill#<tag>`).
- While a local copy is in place, `git status` shows the autofill files as modified, and an extra file such as `dist/autofill.ios.js` as untracked. Don't commit them: run `npm run revert-autofill` first. The script refuses to overwrite changes it didn't make, such as an autofill bump in progress.
- "Use a saved password?" is a native bottom sheet: read it with `$V ui` and `$V text`, not `web eval`. With no saved login for the domain, tapping the field opens no sheet. On a fresh app, the first tap on a login field can open "Import your passwords from Google" over the form (seen on API 34 and 36): tap "Don't Ask Again", then tap the field again before you type.
- `$V web tap` needs `uiautomator dump`, which a leftover Maestro driver or the android CLI's own on-device server blocks (SKILL.md, Gotchas). In one run it failed with "no WebView on screen" right after `$V open`. The fill path above doesn't need it.
- `build --base` doesn't record the autofill bundle; read it with `unzip -p <base apk> autofill.js | shasum -a 256`.
- Driven on `ddg_verify_api34` (API 34): every sub-feature above. On `Pixel_7_API_34` (API 34), a fill on a live site opened the sheet by itself in one run and after a tap on the field in another.
