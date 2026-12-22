# Ad Blocking

Ad Blocking runs on YouTube and on YouTube videos played inside Duck Player. **Block Ads on YouTube** controls both
playback surfaces. The browser menu can turn blocking off until relaunch or keep it off across restarts. On supported
sites configured through `videoSites`, the site's **Protections** setting also controls whether the ad-blocking
scripts can run.

## Sub-features

- `ad-blocking-availability` — `adBlockingExtension` controls the Settings entry and script injection. Contingency mode keeps Settings visible, shows an unavailable notice, and stops injection.
- `ad-blocking-default` — With the feature available and no saved choice, **Block Ads on YouTube** is on. The segmented onboarding choice can leave it on or save it off.
- `ad-blocking-settings` — **Block Ads on YouTube** changes the saved setting. Turning it off then on in Settings records consent for YouTube error telemetry.
- `ad-blocking-menu` — On YouTube, **Disable YouTube Ad Blocking** opens a picker with **Always On**, **Disable Until Relaunch**, and **Always Off**. From either off state, **Enable YouTube Ad Blocking** turns it on.
- `ad-blocking-until-relaunch` — The temporary choice shows **Disabled until relaunch** in Settings. A cold restart restores blocking.
- `ad-blocking-always-off` — **Always Off** persists across restarts. Either off choice opens an optional breakage-report prompt.
- `ad-blocking-youtube` — With blocking on, a fresh YouTube watch page receives the ad-blocking scriptlets and the video can play. With blocking off, the injector skips the page.
- `ad-blocking-duck-player` — The same on/off setting applies to the `youtube-nocookie.com` player behind `duck://player/<id>`.
- `ad-blocking-badge` — **Ad Blocking On** can briefly appear in the address bar on an eligible YouTube video when blocking is active.
- `ad-blocking-video-sites` — The injector respects the site's **Protections** setting for domains in the enabled `videoSites` list.

## How to get to it (user POV)

- Browser menu → **Settings** → **Ad Blocking** under Protections → **Block Ads on YouTube**.
- On a YouTube watch page, open the browser menu and tap **Disable YouTube Ad Blocking** or **Enable YouTube Ad Blocking**.
- On supported segmented onboarding, choose the Block Ads path and look for **Block video ads on YouTube**. Finish
  onboarding, then check the saved choice under Ad Blocking.
- Navigate to YouTube for standard playback, or open the same video in [Duck Player](duck-player.md). The settings
  switch is the common entry point for changing blocking on either surface.
- On a domain enrolled in `videoSites`, use the site's **Protections** control and reload the page.

## Driving it with verify.sh

Use the [baseline](README.md#baseline-preconditions). This public video is the same fixture used in the Duck Player
map and Maestro flows:

```bash
V=.agents/skills/verify-android/verify.sh
VIDEO='https://m.youtube.com/watch?v=3ml7yeKBUhc'
PLAYER='duck://player/3ml7yeKBUhc'
```

- **Settings and default:** Open Ad Blocking and confirm `$V assert where AdBlockingSettingsActivity`. Read the
  checked state with `$V checked trailingSwitch` when only the **Block Ads on YouTube** switch is on screen.
  The normal row is `blockAdsToggle` and the temporary row is `blockAdsToggleUntilRelaunch`. Tap the switch
  to save a choice, reopen Settings, and compare the checked state. To check a fresh default, read the switch
  before saving a preference. To check onboarding, follow the
  [segmented Block Ads flows](../../../../.maestro/onboarding/onboarding_segmented_block_ads_flipped.yaml), then
  confirm the same switch reflects the onboarding choice. Use a disposable emulator for clean onboarding.
- **YouTube setup:** For repeatable watch-page checks, set Duck Player to **Never**. If testing from **Ask Every
  Time**, tap **No Thanks** with **Remember my choice** unchecked, wait for the overlay to disappear, and confirm
  the video ID still matches on YouTube. The offer can hold playback. With Duck Player set to **Always**,
  a YouTube watch link normally redirects into Duck Player. Follow the [Duck Player gotchas](duck-player.md#gotchas)
  for cookie consent or the YouTube app promo.
- **Duck Player setup:** Set Duck Player to **Ask Every Time** and enter `$PLAYER`, or set it to **Always** and
  open `$VIDEO`. Require the exact `duck://player/<id>` address in the omnibar and the same `videoID` on
  the attached `www.youtube-nocookie.com` page. In **Never**, a direct Duck Player address falls back to
  YouTube. Keep the Duck Player mode fixed while comparing Ad Blocking on and off for a surface.
- **Menu states:** On YouTube, use the browser menu and tap **Disable YouTube Ad Blocking**. Choose
  **Disable Until Relaunch**, cancel the **Send Breakage Report** prompt, and check **Disabled until relaunch**
  in Settings and **Enable YouTube Ad Blocking** in the menu. Run `$V restart` and verify the switch is on
  again. Repeat using **Always Off** and verify it stays off after restart. Check that the menu's enable action
  turns it back on. Cancel the report or back out of its form after inspecting it.
- **Injection on each surface:** With blocking on, mark the logs immediately before a fresh navigation and use
  `android.expect_log` for `AdBlockingExtensionJsInjectorPlugin.*Injecting script`. Confirm the attached
  WebView's host and video ID so the navigation is tied to the intended player. Repeat with blocking off and
  require `Status checker rejected injection, skipping` and no `Injecting script` from that injector in the
  marked interval. Close other video tabs before each pass. The temporary off choice lets you test both surfaces
  without replacing a saved preference. If checking manually, capture the device time before navigation, then
  use `adb logcat -d -T <device-time> -s AdBlockingExtensionJsInjectorPlugin`.
- **Playback on each surface:** Tap **Play video** if paused. Use the expression below with `$V web eval`
  and compare two reads a few seconds apart. Confirm that the fixture ID matches and that content time advances
  outside an ad. To demonstrate suppression, also establish an ad with blocking off and repeat the same
  playback conditions with blocking on. If live YouTube serves no control ad, record the injector and playback
  results and mark ad suppression unverified.
- **Address-bar badge:** With blocking on, start recording before opening or reloading a YouTube watch page
  and look for the brief **Ad Blocking On** state. Keep the toolbar visible. Repeat with blocking off on a
  fresh load to check that the badge stays absent.
- **Flags and other sites:** Find `adBlockingExtension` in [Feature Flag Inventory](README.md#common-paths).
  Check that turning off the parent hides the Settings entry and contextual menu. With the parent on and
  `enableContingencyMode` on, check the unavailable state in Settings and on a fresh matching page, and check
  that injection is gated off. For `videoSites`, use a domain from the live configured list, keep Ad Blocking
  enabled, and compare the injector logs after fresh loads with that site's Protections on and off. Use a
  remote config patch when the test depends on a specific flag or domain list.

```js
(() => {
  const url = new URL(location.href);
  const embed = url.hostname.endsWith("youtube-nocookie.com");
  const doc = embed ? document.querySelector("iframe")?.contentDocument : document;
  const video = doc?.querySelector("video");
  return {
    host: url.hostname,
    videoId: url.searchParams.get(embed ? "videoID" : "v"),
    paused: video?.paused ?? null,
    time: video?.currentTime ?? null,
    adShowing: !!doc?.querySelector(".ad-showing")
  };
})()
```

## Gotchas

- **Use the right destination.** Duck Player's offer, the ordinary YouTube watch page, and the Duck Player
  embed are distinct states. Check the omnibar and attached WebView before measuring playback. For Duck
  Player, read the video inside the iframe. A YouTube-only badge or menu item can be absent while the
  embed still gets the scripts.
- **Read the YouTube switch.** The Settings header shows **Always On** even when the YouTube switch is off.
  Use the checked state and **Disabled until relaunch** text to distinguish YouTube's states.
- **Check the scriptlet payload.** `Empty payload, skipping` means the injector has no downloaded scriptlets
  it can run. Wait for the scriptlet download and reload the page. A badge can show the setting is active
  before a scriptlet is available. The branch messages are in
  [AdBlockingExtensionJsInjectorPlugin.kt](../../../../ad-blocking/ad-blocking-impl/src/main/java/com/duckduckgo/adblocking/impl/AdBlockingExtensionJsInjectorPlugin.kt).
- **Reload after changing the setting.** The injector runs on page start. An already-loaded tab can still have
  scripts from its previous state, and an in-page YouTube navigation may reuse the document.
- **Live ads vary.** Ads and consent prompts can differ across loads. The injector log proves the app called
  the script, and advancing video time proves playback. To claim ad suppression, capture a baseline ad and
  compare the same video and placement. If an ad appears with blocking on, record the state and timestamp.
- **Keep Segment Skip separate.** A jump over a sponsored segment or its **Skip** prompt comes from
  [Segment Skip](segment-skip.md). For an ad comparison on a video with sponsor markers, set **Skip Sponsored
  Content** to **Never** first.
- **Consent is specific to the Settings switch.** Onboarding and the menu can enable blocking without granting
  YouTube error telemetry consent. `adBlocking_state_daily` reports effective state and saved consent.
  See the [Segment Skip state-pixel notes](segment-skip.md#gotchas) for the shared daily pixel.
- **Coverage.** Driven on internal debug build `07cf56e4e2`: dismissed the Duck Player offer with **No
  Thanks** on YouTube, observed playback and injection on both surfaces, confirmed that **Disable Until
  Relaunch** suppressed injection on both, and read the restored switch after relaunch. The run did not
  establish a live control ad. The onboarding Maestro flows exercise the saved switch. Persistent off,
  flag combinations, the badge, and configured video sites still need a device pass.
