# DuckDuckGo VPN

With a DuckDuckGo subscription that includes VPN, the user can connect from Settings. Once connected,
eligible apps send traffic through the VPN. Turning the VPN off returns their traffic to the regular network.

## Sub-features

- `vpn-connect` Settings says On and Android shows a VPN network owned by DuckDuckGo.
- `vpn-route` Verify Probe reaches the same HTTPS endpoint through a different public egress address while connected.
- `vpn-disconnect` Settings says Off, the DuckDuckGo VPN network disappears, and Verify Probe returns to its original egress.
- `vpn-switch-country` Changing countries while connected updates Connected Location, and Verify Probe exits in the new country.
- `vpn-exclude-app` Verify Probe bypasses the running VPN when excluded and goes through it again when re-enabled.
- `vpn-apptp-coexistence` Enabling and disabling App Tracking Protection each restarts the shared tunnel. The subscription VPN stays enabled, and the ongoing notification reflects which protections are active.
- `vpn-browser-menu` The entitled browser menu's VPN item opens the VPN management screen.
- `vpn-notification` The ongoing VPN-only notification opens the VPN management screen.
- `vpn-quick-settings` The DuckDuckGo VPN tile connects and disconnects VPN, and Settings reflects each state.

## How to get to it (user POV)

- Browser menu > Settings > DuckDuckGo Subscription > VPN opens `NetworkProtectionManagementActivity`.
- The browser menu also has a VPN shortcut when its feature is available.
- Tap the ongoing DuckDuckGo VPN notification while only the subscription VPN is on to open VPN management.
- Add the DuckDuckGo VPN tile from Android's Quick Settings edit screen. Tapping the tile connects or disconnects VPN.
- The subscription setup page can open VPN management from its VPN action on an entitled account.
- A scheduled VPN reminder can open VPN management for a subscriber who has VPN off.
- When the subscription VPN is enabled, Android's always-on lockdown alert can open VPN management.
- On the VPN screen, tap Selected Location or Connected Location to open the VPN Location picker.
- On the VPN screen, tap Excluded Apps to open Manage Apps and change protection for an individual app.
- Enable App Tracking Protection from its Settings row. When both protections are enabled, the ongoing notification opens the App Tracking Protection tracker screen.

## Driving it with verify.sh

Use a dedicated emulator already signed in to a test subscription that includes VPN. Confirm the VPN row appears
in Settings. Build and install with `$V build` and `$V install`, then run `$V doctor`. The install preserves app
data. Avoid `$V reset` after signing in. Provision the subscription before recording. The scenario starts with VPN,
App Tracking Protection and other VPNs off, and uses the same emulator and network throughout. Web Content
Debugging is optional for this scenario.

1. In Settings, confirm VPN reads Off. Run `$V probe one.one.one.one ip 8000` and keep the returned address in
   memory for comparison. This is the VPN-off baseline from a separate Android app.
2. Tap `$V tap text:VPN`. Dismiss the incompatible-apps prompt with `id:autoExcludePromptCancelAction` if shown.
   Tap `id:trailingSwitch` and accept Android's **Connection request** with `id:button1` if shown.
3. Wait for `steps.vpn_up(android)` to find a VPN network owned by the internal app. Return to Settings to read
   **On** from the VPN row. Rerun the probe and check that its HTTPS request succeeds and the egress differs
   from the VPN-off sample.
4. Reopen VPN from Settings and turn the switch off. If **Is the VPN causing problems with an app?** appears,
   choose **Turn off VPN**. Return to Settings and check that the row reads **Off** and the app-owned VPN network
   has disappeared. Run the probe again and check that its egress matches the baseline.

- **Browser menu shortcut.** Open the menu from the New Tab Page, scroll the menu if needed, and tap
  `$V tap desc:VPN`. `$V assert where NetworkProtectionManagementActivity` confirms the destination.
- **VPN-only notification.** Connect the subscription VPN with App Tracking Protection off, then go back to
  Settings. Use `adb -s <serial> shell cmd statusbar expand-notifications`, locate **DuckDuckGo VPN** or its
  **VPN is connected** body with `android layout --device <serial> --flat`, and tap its centre with
  `adb -s <serial> shell input tap <x> <y>`. `$V assert where NetworkProtectionManagementActivity` confirms the tap.
- **Quick Settings tile.** With VPN consent already granted, use `adb -s <serial> shell cmd statusbar expand-settings`.
  Swipe horizontally to the **DuckDuckGo VPN** tile if needed. Find it with `android layout --device <serial> --flat`
  and tap its centre with `adb -s <serial> shell input tap <x> <y>`. Collapse the shade. Settings should show VPN
  **On** and `steps.vpn_up(android)` should be true. Tap it again and verify **Off** and no app-owned VPN network.
  The proof can add a temporary tile as emulator setup and removes it afterward if it added it.
- **Subscription setup, scheduled reminder and lockdown alert.** Tap the VPN action on the subscription setup
  page, the VPN reminder, or the lockdown alert respectively. `$V assert where NetworkProtectionManagementActivity`
  is the expected end state for each path. These conditional screens need their own setup, described below.

To verify changing server countries, start with VPN off and **Nearest Available** selected so the proof can
restore that state. In the VPN screen, tap `id:item_container` to open **VPN Location**. Tap **Austria** and
confirm its radio button is checked, then go back and connect. On the VPN screen, **Connected Location** ends
in **Austria**. `$V probe one.one.one.one ip 8000` should report country `AT` from the separate app.

With VPN still on, reopen the picker, select **Belgium**, and go back. Leaving the picker applies the change.
Wait for **Connected Location** to end in **Belgium** and check that the app-owned VPN network is up. Probe
again and check for country `BE` and a different egress address. Reopen the picker to confirm Belgium stayed
selected. Disconnect and restore **Nearest Available**.

To verify app exclusion, use `$V probe one.one.one.one ip 8000` with VPN off to install Verify Probe on
demand and measure its direct egress. Open **VPN > Excluded Apps > Manage Apps** and confirm the switch
next to **Verify Probe** is on. Connect the VPN and probe again to confirm the egress changes.

Disconnect and restart DuckDuckGo with `$V restart`, then find Verify Probe's own switch using
`$V rows primaryText trailingSwitch`. Turn it off
and choose **Not Now** in the report prompt (`id:netp_disable_dialog_action_skip`). Leave Manage Apps and
connect again. With the DuckDuckGo VPN network up, the probe should match the direct egress. Disconnect
and restart DuckDuckGo, turn the same switch back on, and reconnect to confirm the probe uses VPN egress
again. Disconnect at the end. The proof changes only the harness app's protection and leaves it installed.

To verify coexistence, start with both protections off and measure Verify Probe's normal egress. Connect the
subscription VPN. Its ongoing notification says the VPN is connected. Enable App Tracking Protection from
Settings without disconnecting VPN, completing onboarding if needed. Check the tracker switch is on. The
ongoing notification now describes both VPN routing and tracker blocking. Tap it in the Android notification
shade to open the App Tracking Protection tracker screen. Turn the switch off and choose **Disable for All Apps**.
The ongoing notification should return to the VPN-only wording.

For each App Tracking Protection toggle, look for its feature registration or unregistration, a tunnel restart
log and a new `m_vpn_ev_start_attempt_success_c`, in that order after `android.mark()`. This covers both the
in-place and regular restart paths. After each restart, verify Settings still shows VPN On and Verify Probe
uses an egress different from its VPN-off baseline. Finish with both protections off and the ongoing VPN
notification removed. Completing App Tracking Protection onboarding can leave the feature onboarded.

## Gotchas

- A missing VPN row or an unreachable baseline probe is a setup error. An app-owned Android VPN network
  alone can also be App Tracking Protection. Start with both features off and check the independent probe.
- The connected globe animation can interrupt Android layout reads. The harness retries without waiting for
  idle. Use Settings as the second view and locate the switch visually if the layout is still unavailable.
- A run can install Verify Probe and grant shared Android VPN consent. Keep the signed-in account and return
  the VPN to Off if the scenario stops after attempting to connect.
- Keep public IPs, subscription details, WireGuard configuration and raw logcat out of evidence. Report only
  whether the probe addresses changed and returned to baseline. The probe depends on the live HTTPS endpoint
  and the VPN connection depends on the live controller.
- The country check uses the HTTPS endpoint's IP geolocation. Take location screenshots in the picker. The
  connected management screen can show an IP address, so inspect the recording before sharing it.
- Re-enabling the probe restores its protection through the UI and stores an explicit enabled preference for
  that app. The Restore Protection for All Apps command also changes other apps and is outside this scenario.
- On the API 30 emulator, Manage Apps intermittently omitted Verify Probe after probing with VPN on.
  Restarting DuckDuckGo with VPN off refreshed the list without clearing app data. Measure routing with
  VPN on after each change.
- The earlier [App Tracking Protection run inside NetP](app-tracking-protection.md#driving-it-with-verifysh)
  exercised connection and tracker blocking on a signed-in API 34 emulator.
- On 2026-11-30, the Settings path passed all seven connect, route and disconnect checks on a signed-in
  Pixel 4 API 30 emulator using build `a2d818ac0e9641c5` from `ce4660dff1`. The run handled Android VPN
  consent, the incompatible-apps prompt and the disconnect confirmation.
- On the same date and build, the country-switch proof passed all eight checks on the Pixel 4. Switching from
  Austria to Belgium updated Connected Location and changed the separate app's egress from `AT` to `BE`.
  Belgium remained selected when the picker reopened. The proof restored VPN off and **Nearest Available**.
- On the same date and build, the app-exclusion proof passed all eight checks on the Pixel 4. Verify Probe
  matched its direct egress with the VPN connected and its protection off, then used VPN egress after being
  re-enabled and reconnecting. The proof left Verify Probe protected and the VPN off.
- On the same date and build, the coexistence proof passed all 15 checks on the Pixel 4. Both App Tracking
  Protection toggles restarted the shared tunnel and Verify Probe still used VPN egress afterward. The ongoing
  notification changed from VPN-only to combined and back, and the combined notification opened the tracker
  screen. The proof finished with both protections off and no ongoing VPN notification.
- On the same date and build, the browser-menu, VPN-only notification and Quick Settings paths passed all six
  checks on the Pixel 4. The browser menu and notification each opened VPN management. The tile toggled the
  VPN both ways, confirmed by Android's VPN network and the Settings row. The temporary tile was removed.
- The subscription setup entry was not driven because the test account was already set up. The scheduled reminder
  was not driven because no reminder was posted. The lockdown alert was not driven because the emulator was
  outside Android's always-on lockdown configuration. City selection was not attempted in the country-switch
  scenario, which used the country rows directly.
