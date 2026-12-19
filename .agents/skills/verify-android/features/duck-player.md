# Duck Player

Duck Player opens YouTube videos inside DuckDuckGo without targeted ads or adding the views to your YouTube
recommendations. **Ask Every Time** offers a choice on YouTube and in DuckDuckGo search results, **Always** opens
eligible videos in Duck Player automatically, and **Never** keeps them on YouTube. The player can also open from
a `duck://player/<id>` address and offers **Watch on YouTube** to return to the same video.

## Sub-features

Flags and settings:

- `duck-player-availability` — `duckPlayer` and `enableDuckPlayer` must both be on. When either is off, watch links stay on YouTube and a direct player address falls back to YouTube.
- `duck-player-settings-placement` — The standalone entry is **Settings > Duck Player** with `standaloneSettings` on or when Ad Blocking settings are hidden. In Ad Blocking, the standalone layout shows **Looking for Duck Player?**, and the nested layout shows a **Duck Player** row.
- `duck-player-default-mode` — With no saved mode the fallback is **Ask Every Time**. A new install with `adBlockingExtension` enabled stores **Never** if no mode has been saved.
- `duck-player-settings` — **Save** persists **Always**, **Ask Every Time**, or **Never**. **Cancel** keeps the saved choice.
- `duck-player-new-tab` — With `openInNewTab` enabled, **Open Duck Player in a new tab** starts on. Switching it off opens the player in the source tab on supported navigation paths. The switch is disabled in **Never**.
- `duck-player-unavailable` — If Duck Player is remotely disabled and a help link is configured, the settings entry leads to **Duck Player Unavailable** with **Learn More** in place of editable preferences. Without a help link, the entry is hidden.

Navigation and playback:

- `duck-player-youtube-ask` — **Turn On Duck Player** opens the same video in Duck Player. **No Thanks** dismisses the offer and stays on YouTube.
- `duck-player-youtube-buffering` — With `bufferingFeedback` enabled, a one-time **No Thanks** can show the video's poster and a spinner while the regular YouTube player buffers. The hold clears when the first frame arrives.
- `duck-player-remember` — On mobile YouTube, **Remember my choice** makes **Turn On Duck Player** save **Always** and **No Thanks** save **Never**.
- `duck-player-search-ask` — A YouTube result in the Videos tab, the video carousel, or the organic results opens a chooser with **Watch in Duck Player** and **Watch on YouTube**.
- `duck-player-always` — An eligible watch link or video result opens the matching video in Duck Player without a chooser.
- `duck-player-never` — YouTube links and video results open on YouTube without a Duck Player prompt. A direct Duck Player address also falls back to YouTube.
- `duck-player-direct` — Entering `duck://player/<id>` in **Ask Every Time** or **Always** opens that video in Duck Player without an offer.
- `duck-player-playback` — After Play, the embedded video's playback time advances.
- `duck-player-page-controls` — The player's settings button opens the native settings screen, its info button opens the native explanation, and **Keep Duck Player turned on** saves **Always** when offered.
- `duck-player-watch-on-youtube` — **Watch on YouTube** opens the same video without immediately routing back to Duck Player in **Always** or offering it again in **Ask Every Time**.
- `duck-player-embed-error` — When YouTube rejects an embed, the player offers **Watch on YouTube**. With `customError` on, the player can show copy specific to the error.

## How to get to it (user POV)

- **Settings:** Browser menu → **Settings** → **Duck Player** under Other when standalone, or **Settings** →
  **Ad Blocking** → **Duck Player** or **Looking for Duck Player?**, depending on placement. The player's **Open
  Settings** button opens the same screen. The internal build's settings deeplink is `duck://settings.player`.
- **YouTube:** Enter a `youtube.com/watch?v=<id>` or `m.youtube.com/watch?v=<id>` address, follow a watch link
  from another page or app, or pick a video from a channel on mobile YouTube.
- **DuckDuckGo search:** Search for a YouTube video and select it from the **Videos** tab, the video carousel on
  the main results page, or a regular YouTube result on that page.
- **Direct:** Enter `duck://player/<id>` in the address bar. Inside the player, use **Watch on YouTube** to
  return to the original video.

## Driving it with verify.sh

Use the [baseline](README.md#baseline-preconditions). The [Duck Player Maestro flows](../../../../.maestro/duckplayer)
use the DuckDuckGo video **DuckDuckGo vs Google: 5 Reasons You Should Switch** (`3ml7yeKBUhc`). Use live YouTube
and DuckDuckGo search for routing and playback. Search placement and embed availability can change.

```bash
V=.agents/skills/verify-android/verify.sh
VIDEO='https://m.youtube.com/watch?v=3ml7yeKBUhc'
PLAYER='duck://player/3ml7yeKBUhc'
```

- **Flags and placement:** Find `duckPlayer` in [Feature Flag Inventory](README.md#common-paths) and read the
  switches with `$V rows primaryText trailingSwitch`. Check the parent and `enableDuckPlayer` before using the
  recipes. With Ad Blocking visible, compare `standaloneSettings` on and off, checking both Settings surfaces
  after each change. To reproduce a combination at build time, use the existing
  [standalone Settings patch](../../../../.maestro/duckplayer/patches/duck_player_standalone_settings_patch.json)
  and [Ad Blocking patch](../../../../.maestro/duckplayer/patches/ad_blocking_enabled_patch.json) with
  [local remote config patches](../../../../privacy-config/privacy-config-internal/README.md#local-remote-config-patches).
  To check availability, turn off each gate independently, then open a watch link and a direct player address.
  For the unavailable screen, use remote config with a `duckPlayerDisabledHelpPageLink` in the parent settings
  and check that **Learn More** opens that page.
- **Settings and defaults:** Use the Settings paths above and confirm
  `$V assert where DuckPlayerSettingsActivity` and that **Open YouTube Videos in Duck Player** is visible. For
  playback setup, `$V open duck://settings.player` is a
  shortcut. Read the current mode using `$V text secondaryText`. For the default, read the row on a fresh install
  after remote config arrives, before saving a mode. To set a mode, use
  `$V tap "text:Open YouTube Videos in Duck Player"`, select the radio row, then `$V tap text:Save`.
  Restart the app before the routing checks, as the Maestro mode helpers do. Reopen settings and read
  `secondaryText` again. Repeat with **Cancel** and check the previous choice.
- **YouTube in Ask Every Time:** Set the mode explicitly, then `$V open "$VIDEO"` or tap the video from
  [DuckDuckGo's YouTube channel search](../../../../.maestro/duckplayer/common/load_youtube_video.yaml).
  Use the channel path to exercise in-page navigation. Dismiss any YouTube consent prompt and wait for **Turn On Duck Player**. Tap it with
  `$V tap "text:Turn On Duck Player"` and check for the player address and embed below. Open a fresh watch page
  and tap `$V tap "text:No Thanks"` to check the YouTube path. Wait for the overlay heading to disappear,
  then confirm both action buttons are gone and YouTube still has the same video. Repeat both choices with
  **Remember my choice** selected and read the saved mode in settings after each one.
- **Buffering after No Thanks:** Use the mobile YouTube overlay with `bufferingFeedback` enabled in Duck Player's
  page config. Start recording before tapping **No Thanks** with **Remember my choice** unchecked. On a load slow
  enough to show the spinner, check that the poster covers the buffering player, then clears on playback.
  The debug build can also report `duckplayer_buffering_hold_removed` with `reason=frame`.
- **Search results:** Start from the [Maestro search query](../../../../.maestro/duckplayer/common/input_search.yaml).
  Test the **Videos** tab, the video carousel, and an organic YouTube result individually. The organic flow
  scrolls below the video module and uses the result snippet beginning **There are tons of**. If the results
  change, use the video ID of the actual organic result. In **Ask Every Time**, wait for the chooser copy
  **Duck Player lets you watch YouTube without targeted ads** and use
  `$V tap "text:Watch in Duck Player"` on one pass and `$V tap "text:Watch on YouTube"` on another.
  Check the destination against the video you selected. Repeat in **Always** and **Never** and check that
  the result goes straight to the corresponding destination.
- **Always, Never and direct:** Open the same watch link in each mode and read the destination. From a new tab,
  use `$V type id:inputField "$PLAYER"` and `$V key enter` in **Ask Every Time**, **Always**, and **Never**. Use
  `$V text omnibarTextInput` to read the address. If the toolbar displays **Duck Player**, focus the address
  field and read `inputField` or `omnibarTextInput` from the layout for the full `duck://player/<id>`.
  Leave address editing before testing playback.
- **New tab:** Use the **Ask Every Time** mobile YouTube offer or a clicked search result in **Always**.
  Start from one browser tab. With **Open Duck Player in a new tab** on, show the tab switcher after opening the
  player and verify the source and player are both present. Repeat with the switch off and check that the
  player occupies the original tab. Use a clicked link for this check because typing a player address can
  exercise a different route.
- **Playback:** Use `$V web targets` and `$V web eval 'location.href'` to confirm that the attached view is
  the player page on `www.youtube-nocookie.com`. Read the embed state with the expression below. Tap **Play
  video** if paused, using the text or description shown in `$V ui`. While the controls are visible, Maestro
  checks for **Pause video**. Read again a few seconds later and compare `time`. For YouTube, check
  `location.host` and `new URL(location.href).searchParams.get("v")`
  instead. For sponsored-segment controls inside the embed, follow [Segment Skip](segment-skip.md).
- **Player controls and return:** When the page shows **Open Settings** and **Open Info**, read their
  descriptions in the layout before tapping. After changing **Keep Duck Player turned on**, reopen settings and
  check for **Always**. In separate passes with **Ask Every Time** and **Always**, open the video and use
  `$V tap "desc:Watch on YouTube"` on the embed poster, or the matching text if the player page exposes its own
  link. If the global loader covers the page controls, the Maestro return flow taps the player surface first.
  Confirm YouTube receives the same video without a second redirect or prompt. For the embed error path, use a
  video known to fail embedding at the time of the run and record the message and YouTube destination.

```js
(() => {
  const frame = document.querySelector("iframe");
  const video = frame?.contentDocument?.querySelector("video");
  const url = new URL(location.href);
  return {
    host: url.host,
    videoId: url.searchParams.get("videoID"),
    embedPresent: !!frame,
    paused: video?.paused ?? null,
    time: video?.currentTime ?? null
  };
})()
```

## Gotchas

- **Availability and mode are separate.** A visible settings entry can lead to the unavailable screen when a
  remote help link is configured. **Never** is a user preference. The parent flag and `enableDuckPlayer` gate
  the runtime in [RealDuckPlayer.kt](../../../../ad-blocking/ad-blocking-impl/src/main/java/com/duckduckgo/adblocking/impl/duckplayer/RealDuckPlayer.kt).
  Restart after inventory changes and re-read the flags because a privacy config refresh can overwrite local
  overrides. Use a patch when testing page-script behaviour against a specific config.
- **Settings placement follows visibility.** The **Block Ads on YouTube** user switch can be off while the Ad
  Blocking settings screen is still visible. The placement provider observes the screen's availability and
  `standaloneSettings`. To test the new-install **Never** default, enable the Ad Blocking feature before
  reading the untouched mode.
- **The picker and screen can share text.** **Always** and **Never** can match the row behind the picker too.
  Read `$V layout` and tap the checkable radio row. Saving a mode also resets the saved overlay interaction.
- **The native input widget can cover the omnibar.** The Maestro entry flows tap `id:inputModeUnifiedBack`
  when the widget is open, then use the visible address field. Do the same if the normal omnibar is obscured.
- **A player address proves routing.** The browser serves the local player page under the YouTube embed origin,
  so the address bar and DevTools show different URLs. Confirm the video ID and advancing playback separately.
  If the iframe has no readable video yet, wait for the embed, then check for an error or play control.
- **YouTube is live.** The Maestro [YouTube setup](../../../../.maestro/duckplayer/common/handle_youtube_cookies.yaml)
  handles **Before you continue to YouTube** via **More options** and **Reject…**. If **Get the best
  experience** appears, tap **Close** and check for cookie consent again. Scroll back toward the top if
  the prompts or playback hide the omnibar. Age restrictions, embedding restrictions, and
  sign-in checks can prevent playback even when routing succeeded. Record the visible state before trying a
  different video. Use the same search result and video ID when comparing modes. The mobile drawer variant
  skips the buffering hold, and a fast load can show the first frame before the spinner appears.
- **Maestro coverage.** The [dedicated workflow](../../../../.github/workflows/e2e-duckplayer.yml) selects
  the `duckplayer` tag. The mobile YouTube **Ask Every Time** flows and direct playback flow use
  `duckplayerlocal`, and the four carousel flows have their tags commented out. The shared
  [Duck Player assertion](../../../../.maestro/duckplayer/common/assert_duckplayer_visible.yaml) makes the
  address check optional because Maestro cannot always match it in the UI. With `verify.sh`, require the
  matching `duck://player/<id>` address in the omnibar for routing, then confirm the embed separately.
- **Coverage.** Driven on an internal debug build of `3a2731ab23`: the settings deeplink and Ad Blocking entry,
  the three choices in the mode picker, Cancel returning to **Ask Every Time**, the direct address, advancing
  playback after tapping **Play video**, and **Watch on YouTube** returning to the same video in **Ask Every
  Time**. The other recipes are based on the code and existing Maestro flows and still need a device pass.
