# Firebase push in a re-signed fork (13.4.6)

## Why upstream's push dies in the fork

Telegram's servers deliver push through their own Firebase project (`tmessages2`, sender
`760348033671`). A token is only useful to the sender that issued it, so a fork cannot swap in its
own Firebase project: tokens from another project are rejected when Telegram's backend pushes to
them. Push has to be registered against upstream's project, with upstream's `google-services.json`.

That registration starts with a Firebase Installations (FIS) call, which carries the API key from
`google-services.json` plus two headers describing the caller:

- `X-Android-Package` — the application id;
- `X-Android-Cert` — SHA-1 of the signing certificate.

Google rejects a pair it does not know (the project's registered apps or the API key's Android
restriction; the measurement does not say which). Valegram ships upstream's application ids but is
signed with a key that is not Telegram's, so the pair does not match and the call fails. Measured
against the live endpoint on 2026-12-14, with upstream's unchanged API key and app id for
`org.telegram.messenger.web`:

| `X-Android-Cert` | Result |
| --- | --- |
| `17eb76bf…71a9` (`TMessagesProj/config/release.keystore`, the "repo dummy" key of [AUDIT.md](AUDIT.md) §1.2) | `403 PERMISSION_DENIED`, `reason: ACCESS_DENIED` |
| `9723e583…1f8f` (official website APK) | `200`, FID and auth token issued |

Any non-Telegram key gives the same 403, and the fix below works with any of them. The signing key
is `RELEASE_STORE_FILE` in `gradle.properties`; it still defaults to the repo dummy key, whose
passwords are committed, so builds meant to be installed need a private keystore set in
`~/.gradle/gradle.properties`. In the app the failure surfaces as
`SharedConfig.pushStringStatus = "__FIREBASE_FAILED__"`, `registerDevice` is never sent, and the
client receives nothing while it is not connected.

## What the fork does

`TMessagesProj/src/main/java/org/telegram/messenger/fork/` takes the approach of Open Grind's FCM
service (MIT, <https://git.opengrind.org/open-grind/fcm-service>, which spoofs Grindr's package and
certificate for its own add-on): initialize Firebase with a context whose `PackageManager` reports
the official release certificate for this package, so the cert header matches what the project has
registered.

- `DelegatingPackageManager` — forwards every abstract `PackageManager` method (public API 36) to the
  platform one. Non-abstract overloads — the API 33 `*Flags` variants, `hasSigningCertificate`,
  `getInstallSourceInfo` — are not forwarded and throw `UnsupportedOperationException`; nothing in
  the app's Google libraries calls them.
- `SpoofedPackageManager` — returns the official certificate in `PackageInfo.signatures`, for
  `getPackageInfo(String, int)` on this package when the platform filled `signatures`. It edits a
  `Parcel` copy, because Android 11+ hands out the instance from its process-wide `PackageInfo`
  cache. `signingInfo`, the `VersionedPackage` overload and every other query return real data, so a
  call with both signature flags gets the official `signatures` and the real `signingInfo`.
- `SpoofedContext` — an `Application` facade that hands out that `PackageManager` and returns itself
  as the application context (Firebase keeps whatever context it is initialized with). `Context`
  calls reach the real application through `ContextWrapper`; activity lifecycle and component
  callbacks are forwarded explicitly, since the framework dispatches those only to the application it
  created.
- `PushFirebase` — holds the official certificate (DER, 539 bytes, byte-identical to the signer
  certificate inside `CERT.RSA` of the website APK), seeds Play services with the spoofed context and
  initializes the default `FirebaseApp` with it.

The seeding matters as much as the Firebase context. `FirebaseInstallationServiceClient` builds the
cert header through `AndroidUtilsLight.getPackageCertificateHashBytes`, which goes through
`com.google.android.gms.common.wrappers.Wrappers.packageManager(context)` — and `Wrappers` keeps a
single `PackageManagerWrapper` per process, built from whichever context reaches it first and asked
for `getPackageManager()` on every call (play-services-basement 18.9.0). Upstream's
`PushListenerController.hasServices()` calls `GoogleApiAvailability` with the real application
context before any token is requested, so without seeding from `attachBaseContext` the real
certificate is what the FIS request would carry. Our override only rewrites this package's
signatures, so Play services' own signature checks (which look at `com.google.android.gms`) are
unaffected.

`ApplicationLoader.attachBaseContext` calls it, which is the last point before content providers run:
`FirebaseInitProvider` would otherwise claim the default `FirebaseApp` with the real context, and
upstream's later `FirebaseApp.initializeApp` in `PushListenerController` would return that one. The
widget engine's isolated process is skipped — it has no providers and no push.

Not changed: `google-services.json`, the API key, app id, project id and sender id, which are read
from the generated resources exactly as upstream does.

## What now goes to Telegram

Telegram-facing traffic becomes the official client's, which means requests the fork never sent
before:

- `initConnection` `params.device_token` carries the FCM token instead of `__FIREBASE_FAILED__`;
- `account.registerDevice` per signed-in account, each with `other_uids` listing the others;
- one `help.saveAppLog` with `fcm_token_request` / `fcm_token_response` events;
- the delivery reports and reconnects that arriving pushes trigger upstream.

All of that is upstream code, unchanged. It matches the official client while at most 4 accounts are
signed in. Above that, the raised account limit shows: `other_uids` can hold up to 31 entries and one
token can be registered by up to 32 accounts, where the official 13.4.6 caps at 3 and 4. Telegram can
therefore link every account on an install with more than 4 of them. Accepted, not mitigated — the
alternative is giving up either push or the account limit.

## Verified

On a clean `google_apis` emulator (2026-12-14), `:TMessagesProj_AppStandalone:assembleAfatStandalone`
built from this tree — R8 on, repo dummy key, `org.telegram.messenger.web`, signer SHA-1
`17eb76bf…71a9` — obtained an FCM token on first launch, with no sign-in:
`shared_prefs/userconfing.xml` holds `pushString2 = <fid>:APA91b…` and `pushType = 2`
(`PUSH_TYPE_FIREBASE`). The re-signed official APK measured in §1.5 of [AUDIT.md](AUDIT.md) stored
`__FIREBASE_FAILED__` under the same conditions. With no account there is no `registerDevice` and no
delivered push, so neither was tested.

Same emulator, same day, clean install each: this build and the official website APK produce the
same Google-facing traffic. Both send two `POST
https://firebaseinstallations.googleapis.com/v1/projects/tmessages2/installations` → `200` with the
same eight headers in the same order (`X-Android-Cert: 9723E583…1F8F` from both),
the same body but its random `fid`, and the same registration bundle to Play services
(`sender=760348033671, app_ver=74219, osv=35, cliv=fcm-25.1.3, gmsv=…, scope=*`). On the Telegram
side both send the `__FIREBASE_GENERATING_SINCE_<unix>__` placeholder in `initConnection` and then
the real token through `setRegId` for every slot.

Measured on the same run, this build's own `getPackageInfo(GET_SIGNATURES)` through the real
`PackageManager` returned the official certificate 12 ms after the FIS response and the real one 2 s
later — the in-place edit that the `Parcel` copy above now prevents.

A standalone probe (the same four classes, dummy-signed as `org.telegram.messenger.web`) logged the
certificate hash Play services hands to Firebase after the seeding: `9723e583…1f8f`, the official
one, even when asked with the real application context.

## Scope and limits

- The certificate in `PushFirebase` is keyed by package, not by build type: every variant built as
  `org.telegram.messenger.web` gets it (`TMessagesProj_AppStandalone` `standalone` and `debug`,
  `TMessagesProj_App` `standalone`). `org.telegram.messenger` (`TMessagesProj_App` `release`, Huawei)
  and `org.telegram.messenger.beta` (`TMessagesProj_App` `debug`) have no entry and behave as before:
  Firebase auto-initializes normally and FIS answers 403. Add an entry only from a certificate
  extracted from the matching official APK.
- The spoof changes this package's `GET_SIGNATURES` results process-wide, for anything reading them
  through `Wrappers` — in this dependency set only `firebase-installations`. The OS, Play services
  and every signature check outside that path still see the real signer.
- The FCM token itself is minted by Play services, out of process, which identifies the caller
  through an unforgeable `PendingIntent` and reads the real certificate. Google therefore holds the
  official certificate for the FIS installation and the real one for the token registration.
  Telegram sees only the opaque token; Google's Instance ID info API, the one documented way to
  resolve a token to its `appSigner`, no longer lists that field and shuts down on 2027-09-29. Not
  fixable from inside the app.
- `SpoofedPackageManager` only covers `getPackageInfo(String, int)` with `GET_SIGNATURES`. A Firebase
  SDK that moves to `GET_SIGNING_CERTIFICATES` / `PackageInfo.signingInfo` would read the real
  certificate again and push would stop working. `SigningInfo` can be built with chosen certificates
  through the public API only on API 35+; below that the case needs reflection or a `Parcel`.
- Working FCM with Play Integrity failing as `PLAY_STORE_NOT_FOUND` (§1 of [AUDIT.md](AUDIT.md))
  matches a device with Google Play services or microG but no official Play Store. Inferred: not
  compared against a real microG device.
