# Segment Skip

Segment Skip marks sponsored segments on YouTube's progress bar in amber and, depending on the mode the user picks in
Ad Blocking settings, offers a **Skip** button (Ask to Skip), skips automatically with an **Undo Skip** button (Always),
or does nothing (Never). It runs both on mobile YouTube and inside Duck Player. The browser downloads a hash-prefix
dataset (`sponsor-prefixes.bin`) and only asks the matches API about videos whose prefix is in it. The feature is the
remote feature `segmentSkip` (`SegmentSkipFeature.kt`) with two sub-flags.

## Sub-features

Flags (`segmentSkip` in Feature Flag Inventory):

- `segment-skip-flags`: a clean internal install has `segmentSkip`, `mvpEnabled` and `softLaunchEnabled` all on. The
  code defaults are `INTERNAL` for `mvpEnabled` and the parent and `FALSE` for `softLaunchEnabled`, but the remote
  config turns `softLaunchEnabled` on (seen in Feature Flag Inventory, Dec 2026). To make Segment Skip unavailable,
  switch both sub-flags off.
- `segment-skip-default-mode` (`mvpEnabled`): with nothing saved, the mode row reads **Ask to Skip** and no consent
  notice shows; the feature is on without the user doing anything.
- `segment-skip-soft-launch` (`softLaunchEnabled` on, `mvpEnabled` off): the row is discoverable and reads **Never**,
  with the consent notice under it, and no video is marked; once the user picks **Ask to Skip** or **Always**, videos are
  marked and skipped as with `mvpEnabled`, and the dataset downloads within seconds of opting in. Lookups, page config,
  the dataset and the state pixel are gated on `mvpEnabled || softLaunchEnabled` (`SegmentSkipFeature.isAvailable()`,
  [#10895](https://github.com/duckduckgo/Android/pull/10895)); on builds before it only `mvpEnabled` gates them, so
  opting in changes the row but nothing on YouTube.
- `segment-skip-flags-off` (both sub-flags off): the row is hidden and videos aren't marked.
- `segment-skip-kill-switch` (parent `segmentSkip` off): turning the parent off in Feature Flag Inventory leaves the row
  and the markers as they were; see Gotchas.

Behaviour:

- `segment-skip-dataset`: `files/sponsor-prefixes.bin` (about 7 MB) is downloaded within seconds of a clean start
  while `mvpEnabled` or `softLaunchEnabled` is on and the mode isn't Never. It is never deleted when the feature or the
  mode turns off.
- `segment-skip-state-pixel`: `adBlocking_state_daily` carries `segment_skip_status` (`ask`, `skip`, or `off` when the
  mode is Never; omitted while both sub-flags are off) next to `is_enabled` and `user_opted_in`. It reports the Segment Skip mode
  even with **Block Ads on YouTube** off (`is_enabled=false`, `segment_skip_status=skip` was seen); whether that's
  intended is open. `segment_skip_analytics_enabled` is `true` only while Segment Skip is available, the mode isn't
  Never, and the user consented to its telemetry (picked a mode while the consent notice showed); with both sub-flags
  off it is `false` even though the consent stays saved, and it reads `true` again once a sub-flag is back on.
- `segment-skip-settings`: the picker offers **Always**, **Ask to Skip**, **Never**, **Cancel** and **Save**; Save
  updates the row and fires `adBlocking_segmentSkip_settings_updated_count`, the choice persists when Ad Blocking is
  reopened, and Cancel keeps the saved mode. Saving Never withdraws consent, so the consent notice hides.
- `segment-skip-ask`: amber markers (`.ddg-segmentskip-overlay > div`) on the progress bar; **Skip** slides in when
  playback enters a segment with the controls hidden; tapping it jumps past the segment's end.
- `segment-skip-controls`: **Skip** hides while YouTube's controls are visible, returns when they fade, and its
  8-second countdown pauses while hidden.
- `segment-skip-always`: playback jumps past the segment without a tap.
- `segment-skip-undo`: after an automatic skip, **Undo Skip** shows for 5 s; tapping it returns to the segment start
  and the segment then plays through with no second skip.
- `segment-skip-never`: no markers, no buttons, playback crosses the segment.
- `segment-skip-duck-player`: with Duck Player set to Always, the video opens at `duck://player/<id>` and the embed
  shows the same markers and **Skip**, and tapping it jumps past the segment.

## How to get to it (user POV)

- **Settings:** Browser menu → **Settings** → **Ad Blocking** (Protections) → **Skip Sponsored Content**. The row is
  hidden unless `mvpEnabled` or `softLaunchEnabled` is on.
- **Mobile YouTube:** any `m.youtube.com/watch?v=<id>` page: typed, from a link, or a search result. Duck Player must be
  **Never**, or its offer or player takes over first.
- **Duck Player:** the same video with Duck Player set to **Always** (`duck://player/<id>`, a `youtube-nocookie.com`
  main frame with the player in a same-origin `iframe`). With **Ask Every Time** (the default after cleared data) the
  Duck Player overlay is shown first and the run has to answer it, so pick Never or Always before a run.
- **Duck Player setting:** `duck://settings.player` (the deeplink the Duck Player Maestro flows use) opens
  `DuckPlayerSettingsActivity`; Ad Blocking's **Looking for Duck Player?** link reaches the same screen.

## Driving it with verify.sh

Use the [baseline](README.md#baseline-preconditions) with Web Content Debugging on, and a video with known sponsor
segments: `https://m.youtube.com/watch?v=grBaH7LMnEY` had segments at about 767–846 s and 1605–1644 s of 2239 s on
2026-12-01. Derive the live range from the markers rather than trusting those numbers:
`end = duration * (1 - parseFloat(marker.style.right) / 100)`.

Read state with one `web eval` that works on both players:

```js
(() => {
  const d = document.querySelector("video") ? document : (document.querySelector("iframe")?.contentDocument || document);
  const v = d.querySelector("video");
  return { markers: [...d.querySelectorAll(".ddg-segmentskip-overlay > div")].map(m => m.style.cssText),
           skip: d.querySelector(".ddg-segmentskip-skip")?.className ?? null,   // "… on" shown, "… undo on" Undo Skip
           t: v?.currentTime, duration: v?.duration,
           controls: !!d.querySelector("#player-control-overlay.fadein") };
})()
```

- **Flags:** for one combination for a whole run, build it into the APK with a remote config patch (below). To read
  them or flip one mid-run, use the [Feature Flag Inventory](README.md#common-paths) path with `segmentSkip`:
  `$V rows primaryText trailingSwitch` lists `segmentSkip` 1, `mvpEnabled` 2, `softLaunchEnabled` 3, and `$V restart`
  applies a change. A local override there is not how production sets them, and a config refresh can rewrite it.
- **Soft launch from scratch:** build with a patch that turns `mvpEnabled` off and `softLaunchEnabled` on
  (`privacy-config/privacy-config-internal/README.md`, Local remote config patches). Save it in the gitignored
  `privacy-config/privacy-config-internal/local-config-patches/segment_skip_soft_launch_patch.json`:

  ```json
  [
    { "op": "replace", "path": "/features/segmentSkip/state", "value": "enabled" },
    { "op": "add", "path": "/features/segmentSkip/features/mvpEnabled", "value": { "state": "disabled" } },
    { "op": "add", "path": "/features/segmentSkip/features/softLaunchEnabled", "value": { "state": "enabled" } }
  ]
  ```

  Point the gitignored `privacy-config/privacy-config-internal/local.properties` at it
  (`config_patches=privacy-config/privacy-config-internal/local-config-patches/segment_skip_soft_launch_patch.json`),
  then `$V build` and `$V install` (`verify.sh build` passes no `-Pconfig_patches`, so `local.properties` is the way;
  `unzip -l` on the APK lists `assets/segment_skip_soft_launch_patch.json`). On cleared data logcat shows
  `DevPrivacyConfigPatchApiInterceptor: Successfully applied patch`, the inventory reads `segmentSkip` on, `mvpEnabled`
  off, `softLaunchEnabled` on, and the row reads **Never** with the consent notice. The dataset still downloads on the
  first start: its worker starts about 2 s before the patched config lands, while the internal default has `mvpEnabled`
  on. So after that first start, force-stop the app and
  `adb shell run-as com.duckduckgo.mobile.android.debug rm files/sponsor-prefixes.bin`; after a relaunch it stays
  absent until the user picks a mode, then downloads within a few seconds. Delete `local.properties` when done, or
  every later `$V build` from that checkout carries the patch.
- **Switching flags while keeping app data:** build one APK per patch (for example the soft-launch patch and one with
  both sub-flags `disabled`) and `adb install -r -d` one over the other. Two things stop the new patch from landing on
  its own. The app only saves a fetched config with a higher version (`PrivacyConfigPersister.kt`, logcat `Should
  persist privacy config: false`), so after each install send the internal `RESET` broadcast
  (`privacy-config/privacy-config-internal/README.md`) and wait for `CONFIG_OVERRIDE_RESET`; the patch still applies to
  that download. And the feature's toggles aren't re-read while its remote `hash` is unchanged (`compareAndSetHash` in
  the generated toggle store), so give each patch its own
  `{ "op": "add", "path": "/features/segmentSkip/hash", "value": "verify-<name>" }`. With both, the row hides with
  both sub-flags off and comes back with the saved mode when one is on again.
- **State pixel:** the debug build logs `V RxBasedPixel: Pixel sent: adBlocking_state_daily with params: {...}`. It is
  daily: to fire it again, force-stop the app, pull `databases/pixels.db` with its `-wal` and `-shm` through
  `run-as ... cat` (the emulator image has no `sqlite3`), run `DELETE FROM daily_pixels_fired WHERE
  name='adBlocking_state_daily'` and `PRAGMA wal_checkpoint(TRUNCATE)` on the Mac, push it back through
  `/data/local/tmp` with `run-as cp`, delete the device's `-wal` and `-shm`, and relaunch. To see
  `segment_skip_analytics_enabled=true`, use the soft-launch build: the default `mvpEnabled` mode is chosen without the
  notice, so no consent is saved.
- **Default mode and dataset:** on cleared data (`$V reset`, or ask first on the user's device), Ad Blocking's row reads
  **Ask to Skip** (`$V text secondaryText`) and `$V assert not-visible id:segmentSkipDisclaimer`. Poll
  `adb shell run-as com.duckduckgo.mobile.android.debug ls -l files/` until `sponsor-prefixes.bin` is listed.
- **Duck Player mode (setup):** `$V open duck://settings.player`, `$V tap "text:Open YouTube Videos in Duck Player"`,
  tap the radio row and `$V tap text:Save`; `$V text secondaryText` reads it back. In the radio dialogs
  **Always** and **Never** also match the row behind them, so tap the element whose interactions include `CHECKABLE`
  (read its centre from `$V layout`).
- **Settings:** in Ad Blocking, `$V tap "text:Skip Sponsored Content"`, `$V wait text:Save 5`, pick, Save. Check the row,
  back out and reopen Ad Blocking, then reopen the picker, pick another mode and `$V tap text:Cancel`.
- **Load a video:** `$V open <video>`; poll `location.host` until `m.youtube.com` (or `www.youtube-nocookie.com` for
  Duck Player). Wait out any pre-roll ad (`.ad-showing`), tap `desc:Play video` if paused, then tap the player once
  (`adb shell input tap 950 650` on a 1080x2400 screen: an empty spot right of the centre controls; the "Includes paid promotion" banner sits top left and opens a help page) so the progress bar shows and the markers are drawn.
- **Reach a segment (setup):** set `currentTime` a few seconds before the segment start through `web eval` (for Duck
  Player, on the `iframe`'s `contentDocument`). Scrubbing by hand works too but is slow to land precisely.
- **Ask to Skip:** poll the state until `skip` contains `on`, wait about 0.6 s for the slide-in, and tap "Skip" (a
  clickable node in the accessibility tree, at about 901,880 on mobile YouTube) with one `$V tap text:Skip` and nothing
  slow before it; then read `t` past the segment end. Take the screenshot after the tap, or on a pass you don't tap.
- **Controls:** with **Skip** shown and controls hidden, tap the player; read `controls: true` with `skip` lacking `on`;
  poll until `on` returns; note when it finally goes and compare with when it first showed (more than 8 s of playback).
- **Always and Undo:** save **Always**, load the video, seek before the segment, poll until `t` passes the end and
  `skip` contains `undo`, then tap **Undo Skip** within its 5 s. A `$V tap "text:Undo Skip"` reads the layout first and
  took 3.7 s here, so tap the point you measured for **Skip** on the same page (the button stays at the same bottom-right
  spot) or compute it from the host's `getBoundingClientRect()` × `devicePixelRatio` plus the offset measured once for
  **Skip**. Read `t` back at the segment start and keep reading for a few seconds to see no second skip. Seek again and
  leave it: `skip` drops `on` about 5 s later.
- **Never:** save **Never**, load the video (with the controls tap), read no markers, seek before the segment and read
  `t` crossing the start with `skip` null.
- **Duck Player:** set Duck Player to Always, `$V open <video>`, `$V text omnibarTextInput` reads `duck://player/<id>`,
  then the Ask to Skip steps on the `iframe`.

## Gotchas

- **Duck Player ordering.** With Duck Player on Ask Every Time, YouTube shows the Duck Player overlay first. Set it to
  Never to test on YouTube, or Always to test in Duck Player; Segment Skip runs in both.
- **Markers need a visible progress bar.** Mobile YouTube only has a progress bar while the controls show; the script
  (`renderOverlay` in content-scope-scripts) draws the overlay when segments arrive and the bar is visible, and
  otherwise waits for the next duration change. A freshly loaded video whose controls never showed can read zero
  markers while skipping still works, so tap the player before reading markers, especially when asserting none.
- **YouTube ads.** Even with **Block Ads on YouTube** on, a clean emulator was served pre-roll and mid-roll ads on
  2026-12-01, and a mid-roll can start right at a sponsored segment. Markers and buttons stay off while
  `.ad-showing` is set, so wait the ad out and seek again before calling a missing **Skip** a failure.
- **Tap after the slide-in, and fast.** **Skip** slides in over 0.45 s; a tap in that window lands beside the button
  and only shows YouTube's controls. `android layout` can take seconds while a video plays, so a `$V shot` (which reads
  the layout too) followed by `$V tap` can outlast the 8-second **Skip** or 5-second **Undo Skip** window.
- **Closed shadow root.** The buttons live in a closed shadow root, so `$V web tap '.ddg-segmentskip-skip'` can't reach
  the button and is too slow for the 8-second window. Tap them by text from the accessibility tree.
- **`$V open` opens a new tab** each time; older YouTube tabs stay `detached` in `web targets` and keep playing.
- **Dataset arrival and caches.** A page doesn't re-fetch segments when the dataset arrives; refresh a page opened
  before the download finished. Failed lookups aren't cached; a successful empty result can be.
- **The parent flag isn't a kill switch on the Android side.** `Toggle.isEnabled()` doesn't consult the parent
  (`FeatureToggles.kt:511-558`), Segment Skip only reads `mvpEnabled` and `softLaunchEnabled` (and the parent's
  settings JSON), and a remote `"state": "disabled"` on the parent only rewrites `self`, leaving sub-feature states as
  sent (`ContributesRemoteFeatureProcessor.kt:514-526`). So the Feature Flag Inventory parent switch changes nothing on
  device. A remote parent-off would still stop the page script if content-scope-scripts reads the `segmentSkip` state
  from the privacy config, but this map hasn't driven that: it needs a remote config override.
- **`user_opted_in=true` takes a toggle.** Only switching **Block Ads on YouTube** Off→On in Ad Blocking
  (`onBlockAdsToggled(true)`) records pixel consent (`WithPixelConsent`); onboarding and the menu enable record none.
  Switching it off gives `Disabled.Permanent` (`is_enabled=false`) and shows the consent notice. Getting back to the
  remote-default state needs cleared data.
- **`android` on PATH.** If `which android` is the legacy SDK `tools/android`, `android layout` returns nothing and
  every selector fails; put the android CLI (`~/.local/bin`, or `/opt/homebrew/bin` with Homebrew) first on `PATH`.
- **Driven on 2026-12-01** on the `ddg_verify_api34` emulator (API 34) from cleared data, with a throwaway proof: every
  behaviour sub-feature, the defaults, the dataset, Duck Player, both-flags-off and the parent switch passed or behaved as
  written above on a build of `e3692a367f` plus uncommitted changes. `segment-skip-soft-launch` opt-in left videos
  unmarked on the build before #10895. Motion details (edge light, `0.96` press scale, reduced motion), fullscreen placement in Duck Player and the no-match cases were not driven.
  Also on 2026-12-01, on the same emulator with build `b8c819cfc29cca03` (the #10895 code), another session drove the
  soft-launch opt-in (Never and the consent notice before opting in, no dataset, then the dataset, markers and a Skip
  from 767 s to 846.6 s after choosing Ask to Skip), both-sub-flags-off, and `segment-skip-state-pixel` for soft launch
  with Ask and Always, both sub-flags off, and Block Ads off and back on. Then, on a clean install of build
  `24614d40ab8779d2` (`ca83cf351c` with the soft-launch patch), the patch recipe above passed: flags set by the patch,
  **Never** with the consent notice, no dataset for 30 s after removing the first-start copy, then the dataset, markers
  and a **Skip** past the segment after opting in to Ask to Skip.
