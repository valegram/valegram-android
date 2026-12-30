# The package name others see

Valegram installs as `org.valegram`. Telegram, Google's Firebase and every web page still have to see the official website app, `org.telegram.messenger.web`. The code is in `TMessagesProj/src/main/java/org/telegram/messenger/fork/`.

## Push

Telegram pushes through its own Firebase project (`tmessages2`, sender `760348033671`), and a token works only for the project that issued it, so a fork can't bring its own project. Registration starts with a Firebase Installations call that carries the API key plus `X-Android-Package` and `X-Android-Cert`. Google answers 403 to a package and certificate pair it doesn't know. Measured on 2026-12-14: the repo's dummy key got `403 PERMISSION_DENIED`, the official certificate `9723e583…1f8f` got 200. Without a fix, push never registers and Telegram receives `__FIREBASE_FAILED__`.

Valegram shows the official identity to that one call, the way Open Grind's FCM service does (MIT, <https://git.opengrind.org/open-grind/fcm-service>):

- `DelegatingPackageManager` forwards every public API 36 `PackageManager` method, including the non-abstract ones that would otherwise throw.
- `SpoofedPackageManager` answers lookups of `org.telegram.messenger.web` with the installed package's data, renamed, with the official certificate in `signatures`. The installer is always `com.google.android.packageinstaller`. It edits a `Parcel` copy, because Android 11+ shares one `PackageInfo` instance across the process. `signingInfo` and every answer about `org.valegram` stay real.
- `SpoofedContext` hands out that package manager. Its `getPackageName()` returns the official name only while `FirebaseInstallationServiceClient` is on the call stack, because component discovery, Play services registration and message delivery need the installed name. `proguard-rules.pro` keeps that class from being inlined.
- `PushFirebase` holds the official certificate, seeds Play services' process-wide `Wrappers` package manager with the spoofed context, and initializes the default `FirebaseApp`. `ApplicationLoader.attachBaseContext` calls it before `FirebaseInitProvider` runs.

The API key, app id, project and sender are upstream's, unchanged.

Telegram then receives the official client's traffic: a real FCM token in `initConnection`, `account.registerDevice` for each account with `other_uids`, one `help.saveAppLog` of FCM events, and the reports that arriving pushes trigger. With more than 4 accounts signed in, `other_uids` and the shared token go past the official limits of 3 and 4, so Telegram can link every account on the install. This is accepted: the alternative is giving up push or the account limit.

Verified on emulators on 2026-12-14 and 2026-12-15 with 13.4.6: Valegram and the official website APK sent the same Firebase requests, with the same headers and a body that differed only in the random `fid`, and the same `initConnection` placeholder. On a Samsung phone a push woke the killed app and showed the notification.

Limits:

- Play services mints the token itself for the real package and certificate, so Google files the token under `org.valegram`. Telegram could ask Google's Instance ID API which app a token belongs to, until that API shuts down on 2027-09-29. The app can't change this.
- `signingInfo` stays real. A Firebase SDK that switches to `GET_SIGNING_CERTIFICATES` would break push.
- The OS, Play services and every other check see the real package and signer.
- Only builds installed as `org.valegram` or `org.telegram.messenger.web` do any of this.

## WebView

Android WebView sends `X-Requested-With: <host package>` with every request: pages, images, `fetch`, frames and workers. Mini apps and the in-app browser run in it, and the browser opens some Telegram sites with an `autologin_token`.

Chromium reads the host identity once per process, in `org.chromium.base.ApkInfo` since milestone 136 and in `org.chromium.base.BuildInfo` before, then looks that name up in the package manager. `ApplicationLoader` overrides `getPackageName()` and `getPackageManager()`, and `WebViewIdentity` returns the official name and the spoofed package manager only while one of those classes is on the call stack. Everything else, the rest of WebView included, sees the installed package.

Verified on 2026-12-15 with WebView 44, 91, 113, 124, 145, 153 and 162 on emulators, and with WebView 150 on a Samsung phone, where a page that echoes request headers showed the official name.

Limits:

- WebView updates through Google Play, without a Valegram release. If Chromium moves the lookup to a new class, as it did in 136, the header silently goes back to `org.valegram`. Check each milestone while it is in beta with `Tools/webview-host-class.sh <apk>`, which must print only `org/chromium/base/ApkInfo`.
- If that class starts calling a `PackageManager` method that `DelegatingPackageManager` doesn't forward, WebView crashes the app when it starts.
- The WebView Media Integrity API gives a site that asks for it a token naming the installed package. Play services issues that token. The official app leaves the API on, so turning it off would stand out.
- Play services sees the real package when WebView calls it, for Safe Browsing for example.

## SMS codes

Play services gives an SMS only to the app whose package and certificate match the hash in it, and Telegram's codes carry the official app's hash. Valegram never reads a code by itself, so every login by SMS sends `auto_code_entry=false`, and SIM binding by SMS can't be completed; see [AUDIT.md](AUDIT.md) §9.

## reCAPTCHA

The reCAPTCHA SDK gets a `RecaptchaApplication` that names `org.telegram.messenger.web` and a normal install. Its own Play Integrity token still names `org.valegram`; see [AUDIT.md](AUDIT.md) §2.1.
