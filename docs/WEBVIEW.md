# The package name WebView sends

Android WebView adds `X-Requested-With: <host application's package>` to every request: pages, images,
`fetch`, redirects, frames, workers. Mini apps and the in-app browser run in it, and the in-app
browser opens some Telegram sites with an `autologin_token`. Valegram installs as `org.valegram`, so
without a change that name would reach every site, next to the account. Official website builds send
`org.telegram.messenger.web`, and so does Valegram.

## How it works

Chromium computes the host identity once per process, in `org.chromium.base.ApkInfo` since milestone
136 and in `org.chromium.base.BuildInfo` before. The class asks the application context for its
package name, then asks the package manager for that name's `PackageInfo` and installer.

`ApplicationLoader` overrides `getPackageName()` and `getPackageManager()`. When one of those two
classes is on the calling stack, `fork/WebViewIdentity` answers with the official name and with a
package manager that resolves it to the installed package. Every other caller gets the real ones:
WebView uses the same context to bind its renderer services, name its preferences file and register
receivers.

- The classes belong to the WebView package, so Valegram's R8 does not touch them. WebView's own
  obfuscation keeps their names because native code calls their `@CalledByNative` methods.
- The lookup runs on a different thread in different versions (main, `Chrome_ProcessLauncherThread`,
  a `CrAsyncTask` worker), so a flag held around an early WebView start would race. It would also
  start WebView at launch, which the official app does not do.
- The package manager must answer for the official name. The platform throws for a package that is
  not installed, and an exception there crashes the process.

## Verified

2026-12-15, emulators, a minified probe app with these classes and a local server that logs headers.
26 requests per run: page, image, `fetch`, POST, redirect and its target, cross-origin `fetch` and
frame, dedicated worker, service worker script and its own `fetch`, and a second WebView created 6 s
later. All carried the official name with the change and the installed name without it.

| WebView | Build | Android | Class |
| --- | --- | --- | --- |
| 44.0.2403.119 | AOSP, emulator image | 6.0 | `BuildInfo` |
| 91.0.4472.114 | Google, emulator image | 11 | `BuildInfo` |
| 113.0.5672.136 | Google, emulator image | 14 | `BuildInfo` |
| 124.0.6367.219 | Google, emulator image | 15 | `BuildInfo` |
| 145.0.7632.218 | Google, AOSP prebuilt | 15 | `ApkInfo` |
| 153.0.8010.37 | Cromite release | 15 | `ApkInfo` |
| 162.0.8220.0 | Chromium snapshot 1773199 | 15 | `ApkInfo` |

The runs on 44 and 145 covered only a page, an image, an XHR and the favicon.

Valegram itself was checked on a Samsung phone with Android 17 and WebView 150.0.7871.46 from Google
Play, 2026-12-15: a page that echoes request headers, opened in the in-app browser, showed the
official name. Stable was 160.0.8195.35 that day. It was read in source only, and its `ApkInfo` does
the same lookup.

## Limits

- WebView updates through Google Play, without a Valegram release. If Chromium moves the lookup to a
  class with another name, as it did in 136, WebView goes back to sending `org.valegram` and nothing
  breaks visibly. Check each milestone while it is in beta with `Tools/webview-host-class.sh
  <apk>`, which must print only `org/chromium/base/ApkInfo`. Google's builds are in
  <https://android.googlesource.com/platform/external/chromium-webview>.
- If that class starts calling a `PackageManager` method that `DelegatingPackageManager` does not
  forward, WebView crashes the app when it starts.
- The WebView Media Integrity API is on by default and gives a site that asks for it a token naming
  the installed package. Play services issues the token and identifies the caller itself, so Valegram
  cannot change the name. Turning the API off is possible, but the official app leaves it on, and a
  site can tell the difference.
- There is no useful fallback that removes the header. With `androidx.webkit`'s
  `setRequestedWithHeaderOriginAllowList` set to an empty list, WebView 124 still sent it, and
  Chromium dropped the feature by 142.
- `Profile.addCustomHeader` (androidx.webkit 1.15, WebView 142 and later) can replace the value through
  a public API. It is not used: older versions need the override anyway, and a header set this way
  shows up in `shouldInterceptRequest`, whose headers `BotWebViewContainer` copies into its own
  requests. The official app sends no `X-Requested-With` on those.
- Google Play services sees the real package when WebView calls it, for Safe Browsing for example.
