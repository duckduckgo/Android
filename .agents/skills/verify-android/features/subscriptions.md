# Subscriptions

A user subscribes to DuckDuckGo (Plus or Pro) from Settings, pays through Google Play, and Settings then lists
the features their plan entitles them to: VPN, Duck.ai's paid models, Identity Theft Restoration and, in the US,
Personal Information Removal (PIR). The plan (tier) also changes how other features behave, such as which Duck.ai
models the native input offers. This map reaches each subscription state through the staging app, so a change
in any feature can be verified per tier.

Everything here runs on the **subscriptions staging app** (`com.duckduckgo.dev.android`, gold icon), never the
debug app: production Play products can't be bought in a test, and the debug app can't reach a subscribed state.

## Sub-features

- `subs-unsubscribed` Settings' DuckDuckGo Subscription section shows `subscriptionGet` ("Subscribe to DuckDuckGo") and `subscriptionRestore` ("I Have a Subscription"); no VPN, Duck.ai, ITR or PIR rows.
- `subs-paywall` `subscriptionGet` opens `SubscriptionsWebViewActivity` on `duckduckgo.com/subscriptions?environment=staging`; See Plans shows the Plus plan with Play prices.
- `subs-purchase-plus` Subscribe to Plus, Google Play's sandbox sheet ("Plus Test", "Test card, always approves"), then "You're all set." and `SubscriptionOnboardingActivity`.
- `subs-subscribed` Settings shows `netpPSetting` (VPN), the Duck.ai row, `itrSettings` and `subscriptionSettingContainer`; buy and restore are gone.
- `subs-tier` Subscription Settings (`SubscriptionSettingsActivity`) reads `subscriptionActiveStatusTextView` "Subscribed" and `tierName` "PLUS" or "PRO".
- `subs-remove` Subscription Settings, "Remove From This Device", signs this app out: Settings is back to `subscriptionGet` / `subscriptionRestore`, also after a restart, and Duck.ai shows the Free Plan pill. The Play purchase is untouched.
- `subs-restore` "I Have a Subscription", "Restore Purchase" (Google Play) brings the purchase back: "Your purchases have been restored." and Settings shows `subscriptionSettingContainer` again, with no new purchase.
- `subs-duckai-tier` Duck.ai as a subscriber: no Free Plan pill, new chats start on 5.6 Terra, and the model picker splits by tier (recipe in [duck-ai.md](duck-ai.md), Tiers).
- `subs-purchase-pro` paywall, See Plans, "See All Plans", "Select Pro", then `/plans?...&tier=pro` with "Subscribe to Pro" and the same Play sandbox sheet; Subscription Settings then reads `tierName` "PRO".
- `subs-upgrade-pro` from a live Plus: Subscription Settings, "Upgrade to Pro", the Pro plan page's "Subscribe to Pro", Play's sandbox sheet (prorated charge, test card), "Your purchase was successful."; `tierName` then reads "PRO".
- `subs-vpn` the VPN row (`netpPSetting`) opens `NetworkProtectionManagementActivity`. The full VPN recipe (connect, route, disconnect, countries, excluded apps, App Tracking Protection) is [vpn.md](vpn.md); its `steps.py` helpers drive the staging app too, since `vpn_up` reads the installed package. On the staging app it connects through the staging VPN backend; vpn.md's connect, route and disconnect scenario passes there with a sandbox Plus.
- `subs-itr` `itrSettings` opens `SubscriptionsWebViewActivity` on `duckduckgo.com/identity-theft-restoration?environment=staging`.
- `subs-pir` `pirSettings` ("Personal Information Removal") opens `PirDashboardWebViewActivity` on `duckduckgo.com/dbp/profile/welcome?action=onboarding`; three setup steps (names, birth year, city and state), then Scan lands on `/dbp/dashboard` with "Initial scan in progress, Scanning n of 66". Needs a US plan, or the fake entitlement below. For opt-outs, use a real US plan and turn on PIR dev settings > Use staging environment first ([pir.md](pir.md), Staging).
- `subs-downgrade-plus` from a live Pro: Subscription Settings, "View All Plans", "Switch to Plus", Monthly, "Subscribe to Plus"; Play's sheet says the first charge is at the next renewal, and Subscription Settings shows "Your plan will downgrade to Plus on <date>" until then. After that renewal (5 minutes in the sandbox) and an app restart, `tierName` reads "PLUS".
- `subs-expired` after the sandbox subscription lapses, Settings shows `subscriptionSetting` with "Your DuckDuckGo subscription expired" and still lists `netpPSetting` and `itrSettings`. Restore then fails; **Remove** and buy again.

## How to get to it (user POV)

- Settings, DuckDuckGo Subscription section: `subscriptionGet` ("Subscribe to DuckDuckGo") to buy, `subscriptionRestore` ("I Have a Subscription") to restore, and once subscribed `subscriptionSettingContainer` for Subscription Settings.
- Subscription Settings: "Upgrade to Pro" (`upgradeToProContainer`), "View All Plans" (`viewPlans`), "Manage Payment or Cancel" (`changePlan`, opens Google Play's subscription page), "Add to Device" (`addToDevice`), remove from this device (`removeDevice`).
- Paid-feature rows in Settings once subscribed: VPN (`netpPSetting`), Duck.ai, Identity Theft Restoration (`itrSettings`), Personal Information Removal (`pirSettings`, US).
- Duck.ai upsells: a gated model in the native input's model picker routes to the paywall (`ModelPickerViewModel`).
- Internal builds: Settings > Internal Features > "Subscription Settings" (`SubscriptionsInternalSettingsActivity`, not exported) has "Subscriptions data" (account, subscription, entitlements, live), "Switch subscription" (a real Play plan switch between Plus and Pro), "Already have a subscription", and token tools.

## Screens

What each screen holds, how it shows up to the tools, and where its actions land. `$V subs` is built from this.

| Screen (`$V where`) | Ids and text to drive | Dialogs and where actions land |
|---|---|---|
| `SettingsActivity`, DuckDuckGo Subscription section, one swipe below the fold on a Pixel 7 | Unsubscribed: `subscriptionGet` "Subscribe to DuckDuckGo", `subscriptionRestore` "I Have a Subscription". Subscribed: `subscriptionSettingContainer`, plus `netpPSetting`, `itrSettings`, "Duck.ai" row. Expired: `subscriptionSettingContainer` with "Your DuckDuckGo subscription expired" | `subscriptionGet` → `SubscriptionsWebViewActivity`; `subscriptionRestore` → `RestoreSubscriptionActivity`; container → `SubscriptionSettingsActivity`. Returning from a sub-screen keeps the scroll position |
| `SubscriptionsWebViewActivity` (paywall) | Web only: `button` "See Plans", then `/plans?...&tier=plus` with buttons "See All Plans", "Yearly…", "Monthly…", "Subscribe to Plus". For Pro: "See All Plans" (`/plans`, "Select Plus" / "Select Pro"), "Select Pro" (`/plans?...&tier=pro`, "Subscribe to Pro"). No ids: tag them with `web eval` | Subscribe → Play's sheet (`com.android.vending` takes focus). If Play already owns a subscription on the account, no sheet: dialog "You already had a subscription and we've recovered that for you." |
| Google Play sheet, Play Points prompt | Not in `$V ui`/`$V text` and `$V where` prints `-`; read and tap through `$V windows`: "Test card, always approves", "Subscribe", then "Not now" | After paying, back in the app: dialog "You're all set." / "Your purchase was successful." → OK → `SubscriptionOnboardingActivity` (`desc:Navigate up` to Settings) |
| `SubscriptionSettingsActivity` | `tierName` PLUS/PRO, `subscriptionActiveStatusTextView`, `upgradeToProContainer`, `viewPlans`, `changePlan`, "Remove From This Device" (text; the `removeDevice` id isn't matched) about one swipe down | Remove → dialog "Remove from this device?" with "Cancel" / "Remove Subscription" → the screen closes to `SettingsActivity`, unsubscribed |
| `RestoreSubscriptionActivity` | "Restore Purchase" (Add via Google Play Account), "Get Started" (Add via Email) | Restore Purchase → about 5 s → dialog "Your purchases have been restored." → OK → `SubscriptionsWebViewActivity` (back to Settings). With nothing live on the account, a different message |

Every dialog here is its own window: `dumpsys window`'s `mCurrentFocus` changes when it opens (about 0.1 s to read), while a layout read takes about 4 s on a Pixel 7. Wait for the focus to change, then read the layout once.

## Driving it with verify.sh

**Shortcut for setting state** (setup, not the step under test): `$V subs state` prints `unsubscribed`, `expired`
or `subscribed PLUS|PRO`; `$V subs remove`, `$V subs restore` and `$V subs buy [plus|pro]` (monthly; it refuses to
pay unless Play shows the test card, and recovers instead of buying when Play already owns a subscription) each
end by reading the state back. `$V subs upgrade` moves a live Plus to Pro in place (Play charges the prorated
difference straight away), so one session covers Free, Plus and Pro without waiting for a lapse. Each finds rows from one layout read per screen. A proof that tests the subscription
screens themselves drives the steps below instead.

Preconditions: a device signed into a Google account that is a **Play license tester** for
`com.duckduckgo.dev.android` (the Play sheet says "Test card, always approves"; if it shows a real card, stop:
the purchase would be charged). The staging patch, from
[Testing subscriptions using staging environment](https://app.asana.com/1/137249556945/project/1200163258163052/task/1210448620621729),
fetched in this order:

1. **Asana connector (agent sessions).** Call the connector's `get_attachments` on task `1210448620621729` with
   `opt_fields` `name,created_at,download_url`, and `get_task_stories` on it with `opt_fields`
   `type,is_pinned,created_at`. Write each JSON it returns to a file in the scratchpad, and run
   `P=$($V staging-patch --listing <attachments file> --stories <stories file>)`.
2. **No connector (CI, plain shell).** `P=$($V staging-patch)` lists the task itself with `ASANA_ACCESS_TOKEN`
   (CI's secret of that name), else the macOS Keychain item `asana-access-token`
   (`security add-generic-password -s asana-access-token -a "$USER" -w` stores a personal access token).
3. **By hand.** Download the patch the task's pinned comment refers to and pass its path.

The team marks the patch to use by pinning its comment, so they can roll back or test another patch by pinning a
different one. The comment doesn't link to its file, so both scripted paths pick the `.patch` or `.diff` uploaded in
the 5 minutes before the newest pinned comment; with nothing pinned, or no patch in that window, they take the newest
one and print a warning. Any name is accepted (the `.apk` files on the task are skipped). They save it under
`build/verify/staging-patches/<attachment id>/`, and leave a `.source.json`, with how it was picked, that
`build --staging` copies into the build record (`staging_patch_source`). Then `$V build --staging "$P"`.

### When the patch doesn't fit

Run `P=$($V staging-patch refresh "$P")` before `$V build --staging "$P"`. It prints the pinned patch unchanged
when it fits, and otherwise makes `build/verify/staging-patches/subscriptions-staging-<today>.patch` with a
`.source.json` beside it. Three rules say it doesn't fit, each printed as `rule fired`:

- **doesn't apply**: `git apply --check` fails on this checkout.
- **edits a patched line**: the branch removes a line the patch removes too.
- **adds a URL on a rewritten host**: the branch adds an `https://` URL on a host the patch points at staging
  (today quack, subscriptions and controller.netp), in a module the patch edits (today app, subscriptions and
  network-protection). Bare host strings don't count.

Two cases are printed as `check by hand` and change nothing, so no new patch comes of them alone:

- such a URL in another module, for example a quack URL in `autofill-impl`: it stays on production;
- a URL added to a file where the patch adds `environment=staging` (`SubscriptionsConstants.kt`,
  `SubscriptionsUrlProvider.kt`) without it, for example `"${subscriptionsBaseUrl.subscriptionsBaseUrl}/new-flow"`:
  that page opens on production in the staging build unless someone adds `environment=staging` to the patch.

The branch is this checkout against its merge-base with `origin/develop` (`--base <ref>` to change it), untracked
files included. For a PR stacked on another PR's branch, pass `--base <that branch>`, so the rules look only at this
PR's changes. If that PR needs a new patch too, publish it first and make this one from the newly pinned patch; once
this branch is rebased onto develop, drop `--base`. A hunk that no longer applies is carried only when each of its
changes swaps an `https://` host. Then every URL left on a rewritten host, in the patched files and on the branch's
added lines in the patched modules, points at staging;
each one is printed as `rewrote`. Anything else, such as a hunk that comments a line out, stops with
`can't carry` and writes nothing: ask the subscriptions team. Never commit the made patch.

When it makes a patch it also writes `<patch>.pr-note.md`. Paste it into the PR: its Description part (or Scope, in a
PR that has one) says the PR needs a new patch and how to publish it after merge, and its Steps to test part tells
reviewers how to make the same patch and build with it. It lists any `check by hand` warnings too.

**Remind** once the PR is open, so publishing isn't forgotten: `$V staging-patch remind "$P" <PR number or url>`. It
adds the subtask "Publish the subscriptions staging patch after #<PR> merges" under the PR's Asana task (the one in
its body), assigned to whoever runs it and blocked by the PR's task, so Asana notifies them when that task is
completed. Its notes say how to publish: the patch made on the branch, or one made again with `--base`. It needs the Asana token, shows a draft and writes only after
you type `yes`; an agent pipes `yes` only after the user's explicit yes in chat. Run again, it finds the open subtask
and adds nothing. A task can be completed before or after the merge: publish still refuses until the PR is merged.
If the PR is closed without merging, complete the subtask by hand. A stacked PR (one based on another PR's branch) is fine: when the PR below
merges, GitHub moves it to develop, and publishing with it once it merges there completes its subtask. If it was
merged into the other branch instead, publish with the PR that took it to develop, which completes only that PR's
subtask, and complete the stacked PR's subtask by hand.

**Publish it** only after the PR that needed it is merged into develop:
`$V staging-patch publish "$P" <PR number or url>`. It needs the Asana token (`ASANA_ACCESS_TOKEN` or the Keychain
item `asana-access-token`) before it shows the draft, to read which patch is pinned now. It refuses until that PR is
merged into develop, and names the Asana task from the PR body in the comment. It also refuses a patch that can't have
seen all of that PR. Made after the merge, its base must be from before the merge (develop without `--base` already
has the PR). Made on a branch, every line the merged PR added or removed must be changed the same way between its base
and the commit it was made on, so an earlier commit of the PR, or a base partway through it, is refused; a stacked PR
made with `--base <parent branch>` passes. A patch made with uncommitted changes in the checkout is refused too. It
refuses a patch that `refresh` didn't make (when `refresh` said the pinned patch fits, there is nothing to publish),
one made from a patch that is no longer the pinned one (another PR published first, checked again after your `yes`),
and one that doesn't apply to a freshly fetched `origin/develop`. It shows the draft (file, size, sha256, PR, the
comment "Updated patch after <task>", pinned), and uploads and pins only after you type `yes`. After posting, it
completes the PR task's publish subtask if there is one. An agent pipes `yes` only after the user's explicit yes in
chat.

Publish the patch made on the PR's branch. To make it again after the merge (it's gone, or publish refused it), do it
on develop from the commit before the merge:
`P=$($V staging-patch) && P=$($V staging-patch refresh "$P" --base "$(gh pr view <PR> --repo duckduckgo/Android --json mergeCommit -q .mergeCommit.oid)^")`.
Without `--base`, develop already has the PR's changes, so refresh finds nothing to compare: a PR that only added an
endpoint gets "the pinned patch fits" and the pinned patch back, which publish then refuses. Publish's refusals print
this command with the merge commit filled in.

In CI, the patch is code anyone who can attach to that task controls: build it in a job with no secrets but the
read token, and never ship the APK. CI emulators have no license-tester account, so CI covers the staging build
and the unsubscribed paths only.

- **Build and install.** `$V build --staging <patch>` builds this checkout (uncommitted changes included) plus the patch in `build/verify/staging-worktree`, never touching the checkout. `$V install --staging`; `$V doctor` then says "subscriptions staging build of the current source". Every other command now drives `com.duckduckgo.dev.android` on that device. `$V build` + `$V install` switches the device back to the debug app.
- **Past onboarding.** The staging app is a separate install, so it starts on onboarding. On the user's device, `adb -s <serial> shell pm grant com.duckduckgo.dev.android android.permission.POST_NOTIFICATIONS`, `$V launch`, `$V wait id:skipOnboardingButton 30`, `$V tap id:skipOnboardingButton`, `$V wait id:inputField 20`. On an emulator this run booted, `$V reset` does this.
- **Unsubscribed.** Settings (README, Common paths), `$V scroll up` once; `$V ui` lists `subscriptionGet` "Subscribe to DuckDuckGo" and `subscriptionRestore`; `$V text` has "I Have a Subscription" and no `netpPSetting` / `itrSettings`.
- **Paywall.** `$V tap id:subscriptionGet`, `$V assert where SubscriptionsWebViewActivity`. `$V web targets` shows `https://duckduckgo.com/subscriptions?environment=staging&origin=funnel_appsettings_android` (the page has DevTools without the Web Content Debugging switch). `$V web tap 'button'` (See Plans, the only button) lands on `/subscriptions/plans?environment=staging&...&tier=plus`, whose `innerText` reads "PLUS PLAN", Yearly and Monthly with Play prices, and "Subscribe to Plus".
- **Purchase Plus.** The page's buttons have no ids, so tag them first: `$V web eval '[...document.querySelectorAll("button")].find(b=>b.innerText.includes("Monthly")).setAttribute("data-verify","monthly"); 1'`, `$V web tap '[data-verify=monthly]'`, then the same for `b.innerText.trim()=="Subscribe to Plus"` as `sub` and `$V web tap '[data-verify=sub]'`. Google Play's sheet is another app's window (`$V where` prints `-`): read it with `$V windows`, check it says "Test card, always approves" and "You will not be charged", and tap the centre `$V windows` prints for "Subscribe" with `adb -s <serial> shell input tap x y`. Play may then offer Play Points: tap "Not now" the same way. About 10 s later the app shows `textAlertDialogTitle` "You're all set." / "Your purchase was successful."; `$V tap "text:OK"` opens `SubscriptionOnboardingActivity` (`subscriptionOnboardingWelcomePrimaryButton` "Let's go!"); `$V tap "desc:Navigate up"` returns to Settings.
- **Subscribed.** On Settings, `$V ui` lists `netpPSetting`, `itrSettings` and `subscriptionSettingContainer`, and `$V text` lists the rows "VPN", "Duck.ai" and "Identity Theft Restoration" under DuckDuckGo Subscription; `subscriptionGet` is gone (`$V assert not-visible id:subscriptionGet`).
- **Tier.** `$V tap id:subscriptionSettingContainer`, `$V assert where SubscriptionSettingsActivity`, `$V text tierName` prints "PLUS" (or "PRO"), `$V text subscriptionActiveStatusTextView` "Subscribed". The "Manage Payment or Cancel" subtitle states the renewal date.
- **Remove (back to unsubscribed).** Subscription Settings, `$V scroll up` until the row shows, `$V tap "text:Remove From This Device"` (`id:removeDevice` is the container and isn't matched on screen), dialog "Remove from this device?", `$V tap "text:Remove Subscription"`. Back on Settings, `$V ui` lists `subscriptionGet` and `subscriptionRestore` and no `netpPSetting`; `$V restart` keeps it that way. Only "I Have a Subscription" or a purchase attempt recovers the Play purchase (`SubscriptionsManager.recoverSubscriptionFromStore`).
- **Restore (back to subscribed).** Settings, `$V tap id:subscriptionRestore`, `$V assert where RestoreSubscriptionActivity`, `$V tap "text:Restore Purchase"` ("Add via Google Play Account"); about 5 s later `textAlertDialogTitle` "You're all set." / "Your purchases have been restored.", `$V tap "text:OK"` (it lands on `SubscriptionsWebViewActivity`; `$V key back` to Settings). Works only while the sandbox subscription is still live.
- **Both paths for one change.** One staging build, one device. Buy once, then use **Remove** for the non-subscriber path and **Restore** for the subscriber path, in either order, as two proofs or one proof with both sections. Prefer this to the debug app for the Free side: the debug app talks to production, so a difference could come from the backend rather than the change. Duck.ai's tier recipe is in [duck-ai.md](duck-ai.md).
- **Before and after as a subscriber.** `$V build --base origin/develop --staging <patch>` builds the base's staging app in `build/verify/staging-base-worktree`, then `$V build --staging <patch>` and `prove.py compare --staging <proof>` run the proof on each (installs keep the app's data, so the subscription carries over; `install --base --staging` installs the base alone). The patch must apply to the base too.
- **PIR without a US account (verification only).** `$V build --staging "$P" --with <path to fake-entitlements.patch>` (the patch is not in the repo: it makes `SubscriptionsManager.getActiveEntitlements()` and `getEntitlementsForPlan()` add `Product.PIR` when the system property `debug.ddg.fake_entitlements` reads `pir`; ask the skill's maintainers for it or recreate it), `$V install --staging`, a live subscription, then `$V subs fake pir` (sets `debug.ddg.fake_entitlements` and restarts; `$V subs fake off` undoes it). The patch adds PIR to the active entitlements and to every plan's feature list, so the paywall's feature lists are faked too, and `doctor` and every report name the patch. Proves the client's gating, the PIR onboarding and on-device scanning (scans use only PIR's unauthenticated `main_config.json` and broker specs, `DbpService.getMainConfig` and `getBrokerJsonFiles`). Doesn't prove the authenticated calls an opt-out needs (email generation, captcha, `@PirAuthRequired`): none ran in a scan. They reach staging DBP only with PIR dev settings > Use staging environment on ([pir.md](pir.md)). Staging DBP refuses that token: on 2026-12-10, a rest-of-world Plus with the fake entitlement got 401 on every opt-out email call. Opt-outs need a real US plan. Use synthetic profile data only.
- **Pro.** `$V subs buy pro`, or by hand through the paywall's "See All Plans" and "Select Pro" (Screens). From an active Plus, `$V subs upgrade` ("Upgrade to Pro" in Subscription Settings). Internal "Subscription Settings" > "Switch subscription" also changes plan through Play (not driven). Pro to Plus: `subs-downgrade-plus` above, by hand (no `subs` command yet).

## Gotchas

- The sandbox subscription belongs to the Google account, not the install. Reinstalling or clearing the staging app loses the app's sign-in but not the purchase: "I Have a Subscription" > Google Play restores it, and "Subscribe" may say it's already owned.
- Test renewals are fast: monthly renews every 5 minutes ("€9.99/5 min" on the sheet) and Play's test schedule ends it after a few renewals. Observed on 2026-11-26/27: still live 34 minutes after buying, expired by 49 minutes. Prove subscribed behaviour right after buying, or re-buy; an Expired screen later isn't a bug in the change under test. Cancel in the Play Store app (Subscriptions) to end it early.
- `$V subs` timings on a Pixel 7, 2026-11-26: `state` 7 s, `remove` 23 s, `restore` 25 s, `buy` recovering a live purchase 31 s, `buy` making a new sandbox purchase after the last one expired 40 s (Plus) and 49 s (Pro, 2026-11-27) (each includes reading the state before and after). One proof running Duck.ai's tier checks on both paths, setting state with `android.subs`: 326 s (Free 146 s, Plus 175 s), 10 checks passed. Scripting the same steps one row check at a time took 54 s and 61 s.
- Timings on a Pixel 7, 2026-11-26, one Duck.ai proof (`duckai_by_tier`, 5 checks) run on both paths: patch pick 1 s (already downloaded), incremental `build --staging` 20 s, install 7 s, doctor 1 s, **Remove** 25 s, proof as Free 125 s, scripted sandbox purchase 54 s, proof as Plus 136 s. **Remove** and **Restore** each took about 1 minute when the script had to scroll to find rows. A first `build --staging` is a clean build in a new worktree and wasn't timed. Both paths of one test, with the build already done: about 6 minutes.
- A Google account holds one live test subscription. While Pro is live, `subs buy plus` recovers Pro instead and fails saying so (and the other way round); the app is left on the recovered tier. To change tier, wait for the live one to lapse (between 34 and 49 minutes after buying, as observed), then `subs remove` and `subs buy <tier>`. From a live Plus, `subs upgrade` goes to Pro without waiting, so one session covers Free, Plus and Pro.
- "Subscription Not Found" (Restore with nothing live: Cancel / View Plans) ignores back; the `subs` helpers close app dialogs with their Cancel or OK button.
- ITR on an EU Plus (Global Identity Theft Restoration entitlement), 2026-11-27: the page loads, then about 4 s later redirects to the duckduckgo.com homepage, twice in a row. The app registers ITR's token messaging for duckduckgo.com (`ItrMessagingInterface`, `allowedDomains`) and opens the same `ITR_URL` for US and Global, so the redirect is the page's decision; why (region, or the staging page) is not known. Ask the subscriptions team before treating it as a bug.
- After a subscription lapses with the VPN on, the next launch shows "VPN disconnected due to expired subscription" (Dismiss / Subscribe) over the browser; the `subs` commands dismiss it (2026-11-30).
- On a Plus account Settings lists a Duck.ai row between VPN and the VPN's On/Off label in text order, so `steps.netp_row` pairs the label by the `netpPSetting` row's position.
- Leaving the VPN on routes the whole device through staging: on the user's phone, turn it off after the run (`steps.disconnect_vpn`).
- Subscribed state survives `install --staging` and `install --base --staging` (same package, data kept), so a compare needs one purchase.
- Plus bought from an EU account (prices in €) is the rest-of-world plan: Settings had VPN, Duck.ai and ITR but no PIR row (2026-11-26). PIR needs a US account and the US plan.
- The Play sheet and the Play Points prompt are `com.android.vending` windows: `$V ui` and `$V text` don't see them, `$V where` prints `-`, and `$V windows` reads them. The sheet showed no account email on 2026-11-26, but check before publishing a shot of it.
- Both apps can be installed side by side; `$V devices` shows `internal+staging app installed`. Commands drive the app `verify.sh install` last put on that device; to force one, set `VERIFY_PKG=com.duckduckgo.dev.android` (or `com.duckduckgo.mobile.android.debug`).
- The token path of `staging-patch` was checked only against an invalid token (it reports the 401); a run with a valid `ASANA_ACCESS_TOKEN` hasn't been seen yet. The connector path was driven on 2026-11-26.
- The patch changes `applicationId`, endpoints (the staging subscription, auth and VPN backends) and Play SKUs (`*-sandbox-*`). When it no longer applies, `build --staging` stops and says so; make one that fits with `staging-patch refresh` (When the patch doesn't fit) rather than editing it by hand.
- Staging builds incrementally in its own worktree, so the first `build --staging` takes as long as a clean build.
- Driven on a license-tester account: `subs-unsubscribed`, `subs-paywall`, `subs-purchase-plus` (monthly), `subs-subscribed`, `subs-tier` (PLUS), `subs-duckai-tier`, `subs-remove` (incl. restart), `subs-restore` and `prove.py compare --staging` of a Plus proof; `subs-vpn` on a sandbox Plus (connect through staging, egress changed to the VPN's, then off with the tunnel gone); `subs-itr` (redirects to the homepage, see above); `subs-pir` with the fake entitlement on an EU Plus (row, setup, a scan with no auth errors); `subs-downgrade-plus` by hand; `subs-expired`; `subs-upgrade-pro` with `$V subs upgrade` (about 100 s) and `subs-purchase-pro` with `$V subs buy pro`, each followed by Duck.ai's tier proof.
