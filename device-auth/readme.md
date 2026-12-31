# Device authentication

This module asks the user to verify with the device's screen lock (a strong biometric or a PIN, pattern or password) before they enter a protected part of the app, such as saved passwords or Sync. Each protected part is an auth scope. Features get a `DeviceAuthenticator` for their scope from `DeviceSecurity` and call `authenticate`, which shows the system prompt when needed, or `requireAuthentication`, which always prompts. `DeviceSecurity` also says whether a screen lock is set and whether this build requires verification.

A scope contributes an `AuthScope.Configuration` through `AuthScopeConfigurationPlugin` to decide when an earlier verification is reused without a new prompt. Every age counts from the verification: how long a verification stays valid while it is held, that is while an authenticator that obtained it is still alive, how long once it is not, how long after the app goes to the background, how long after a process restart, and which other scopes' verifications the scope trusts and for how long. Locking the device discards every verification, and so does a prompt that ends without a verification. An authenticator's owner can suppress its prompts for a while, for example while the user imports passwords in another app; suppressed calls let the user in and record nothing reusable. A suppression ends on device lock or when any prompt ends without a verification, but not when the app goes to the background.

`device-auth-test` provides `FakeDeviceSecurity` and `FakeDeviceAuthenticator` with scripted responses for tests of features that use this module.

## Who can help you better understand this feature?
- Michał Sikora

## More information
- [Tech Design](https://app.asana.com/1/137249556945/task/1221571806745092)
- [API Proposal](https://app.asana.com/1/137249556945/task/1221571874051921)
