---
name: verify-pixel-privacy
description: Checks new or changed pixels and wide events against the shared pixel privacy checklist, writes the self-assessment into the PR description and decides whether and where to apply the privacy triage label. Use whenever a change touches PixelDefinitions/pixels or code that fires pixels, before opening or marking ready a PR, and on each PR of a stack. Not for running the app or unit tests.
---

# Verify pixel privacy (Android)

Run the procedure in the shared
[pixel privacy checklist](https://github.com/duckduckgo/pixel-schema/blob/main/docs/privacy-checklist.md):
section B for the checks, then section C to decide whether and where to request triage. Its rules
(section A) are the reference for every check. This file holds only the Android specifics.

| | Android |
|---|---|
| **Registry** | `PixelDefinitions/pixels/` (definitions, `params_dictionary.json`, `suffixes_dictionary.json`) |
| **Validate (B4)** | `cd PixelDefinitions && npm ci && npm run validate-defs-without-formatting && npm run lint` |
| **Triage label (C)** | `privacy review required` |
| **High-frequency code paths (B3)** | `BrowserWebViewClient` (`onPageStarted`, `onPageFinished`, `shouldOverrideUrlLoading`, `shouldInterceptRequest`), `BrowserChromeClient` progress callbacks, tab creation and switching (`TabDataRepository`), omnibar and search submission, sync and other `WorkManager` workers |
| **Counting frequent events (A3)** | Event Hub aggregates web events from C-S-S only (`event-hub/readme.md`). For native events, keep a persisted counter, send it as one bucketed pixel with `Pixel.PixelType.Daily()` on foreground, and reset it after a successful send. |

Android-specific pitfalls, such as never sending `e.message` or an enum's `.name`, are in
`.claude/docs/pixels.md` under "Privacy Pitfalls". Check them alongside section A.

When the checks lead to a change in the definition or the firing code, rerun the validate command.
