# Telegram Android 13.5.0 (7494): fork audit

Scope: upstream `6121048fa` with 26 pinned submodules vs. the official website APK. 13.4.6 (`4a0740dc2`) was audited on 2026-12-12/13 by static review of all compiled code, byte-level rebuilds and a live Frida capture. 13.5.0 was audited on 2026-12-30 by static review of the changes since 13.4.6. Not read line by line: the large UI diffs, the numeric code of `tinyasr`, and the newly compiled `media3-effect`, `media3-transformer` and `media3-muxer`.

Basis tags: **verified** = measured on a device, in a capture or by rebuild, with 13.4.6; **AOSP** = Android platform semantics, not tested.

## 1. Identity sent to Telegram

### 1.1 `initConnection`

tgnet fills in the values; the Rust engine writes `invokeWithLayer(239, initConnection(…))` and copies the params raw.[^init] It goes out with the first call of every engine session, again after every new temp key (24 h PFS), and when the language, push token, proxy, time zone or performance class changes.[^resend]

| Field                                          | Value                                                                                                                                                                                                                                                                     |
| ---------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `api_id`                                       | `4`[^bv]                                                                                                                                                                                                                                                                  |
| `device_model` / `system_version`              | `MANUFACTURER+MODEL` (no separator) / `SDK <int>`; CDN DCs get `n/a`, an empty `lang_code` and `lang_pack`, and no proxy or `params`[^dev]                                                                                                                                |
| `app_version`                                  | `versionName (versionCode)` + build suffix (§1.4)[^appv]                                                                                                                                                                                                                  |
| `lang_code` / `system_lang_code` / `lang_pack` | app locale / system locale / `android`[^lang]                                                                                                                                                                                                                             |
| `flags`                                        | **`1024` emulator**, `2` params (always), `1` proxy[^flags]                                                                                                                                                                                                               |
| `proxy`                                        | MTProto proxy address and port, if set[^proxy]                                                                                                                                                                                                                            |
| `params.device_token`                          | FCM token / `huawei://<t>` / `__FIREBASE_GENERATING_SINCE_<unix>__` / `__HUAWEI_GENERATING_SINCE_<unix>__` / **`__FIREBASE_FAILED__`** (any non-Telegram cert, §1.5; Valegram obtains a real token, [IDENTITY.md](IDENTITY.md)) / **`__NO_GOOGLE_PLAY_SERVICES__`**[^tok] |
| **`params.data`**                              | **SHA-256 of the APK signing cert** (§1.2)[^data]                                                                                                                                                                                                                         |
| **`params.installer`**                         | install-source package (§1.3)[^inst]                                                                                                                                                                                                                                      |
| `params.package_id`                            | `getPackageName()`; Valegram, installed as `org.valegram`, sends the literal `org.telegram.messenger.web`[^pkg]                                                                                                                                                           |
| `params.tz_offset`                             | `(raw + DSTSavings)/1000`: adds DST even in winter[^tz]                                                                                                                                                                                                                   |
| `params.perf_cat`                              | performance class + 1[^perf]                                                                                                                                                                                                                                              |

### 1.2 `params.data`

`GET_SIGNATURES` → `signatures[0]` (oldest cert under rotation) → X.509 DER → SHA-256 → uppercase hex. The client never verifies it, so a patched client can send any value. Only Google-attested data binds the real cert, and only on server request (§2): a Play Integrity verdict (`certificateSha256Digest`, present when `appRecognitionVerdict` ≠ `UNEVALUATED`) and possibly a reCAPTCHA Enterprise assessment.

| Signer                                                                                                          | `data`                                                                            |
| --------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------- |
| **Official** (CN=Nikolay Kudashov, OU=VK, RSA-1024; also in `telegram.org/.well-known/assetlinks.json`)         | **`49C1522548EBACD46CE322B6FD47F6092BB745D0F88082145CAF35E14DCC38E1`** (verified) |
| **Repo dummy** `TMessagesProj/config/release.keystore` (CN=Android Developer, RSA-2048, `androidkey`/`android`) | **`A08D7DC323DDF71EF3201944397E0D3CCE7D40847263E11F328B68BBE19229AB`**            |
| Any other key                                                                                                   | SHA-256 of its cert DER                                                           |
| `getPackageInfo` throws                                                                                         | key omitted                                                                       |

### 1.3 `params.installer`

API 30+ reads `InstallSourceInfo.getInitiatingPackageName()`, falling back to `getInstallingPackageName()`; below 30, `getInstallerPackageName()`; `null` becomes `""`.[^inst] The initiating package is whoever creates the install session; the *originating* app that hands over the APK is never read.

| Install route                                    | `installer`                                                                       | Originating                          | Basis    |
| ------------------------------------------------ | --------------------------------------------------------------------------------- | ------------------------------------ | -------- |
| `adb install`                                    | **`com.android.shell`**                                                           | n/a                                  | verified |
| Fresh install: Files → Downloads → APK           | **`com.google.android.packageinstaller`**                                         | `com.android.providers.downloads.ui` | verified |
| **In-app update** (Telegram's own updater)[^upd] | **`com.google.android.packageinstaller`**                                         | `org.telegram.messenger.web`         | verified |
| Browser download → open                          | system package installer (same `VIEW` handoff as Files)                           | the browser                          | AOSP     |
| AOSP / OEM ROMs                                  | `com.android.packageinstaller` / OEM installer (e.g. `com.miui.packageinstaller`) | n/a                                  | AOSP     |
| Play Store                                       | `com.android.vending`                                                             | n/a                                  | AOSP     |
| Store using the session API (Aurora, Obtainium)  | that store's package                                                              | n/a                                  | AOSP     |
| API < 30                                         | adb `""`; UI installs: the package installer                                      | n/a                                  | AOSP     |

`help.getAppUpdate.source` also sends `getInstallerPackageName()`,[^src] the *installing* package rather than the initiating one. Verified on the official APK (Android 15): both are `com.google.android.packageinstaller` after an install from the Files app, but `adb install` gives `null` (sent as `""`) against `com.android.shell`. Valegram pins both fields to `com.google.android.packageinstaller`.

Update rows verified on the emulator, network off: spawned the official APK under Frida, called the real updater `ApplicationLoaderImpl.t(Activity, Document)` (R8's name for `openApkInstall`) on an APK at its cache path, confirmed the system "Update" dialog, then read `dumpsys package` and `native_init`'s `installer` argument after relaunch.

### 1.4 `app_version`

versionCode = `APP_VERSION_CODE×10 + flavor digit` (`afat` 9, `bundleAfat` 1).[^vc]

| Build                                                       | `app_version`                                          |
| ----------------------------------------------------------- | ------------------------------------------------------ |
| Website `afat`+`standalone`; also Huawei and `afat` release | `13.5.0 (74949)`; distinguish by `package_id` / `data` |
| Play `bundleAfat`                                           | `13.5.0 (74941)`                                       |
| `debug`, `HA_private`, `HA_hardcore`                        | `… pbeta`[^bt]                                         |
| `HA_public`                                                 | `… beta`[^bt]                                          |

The Rust engine is the only network stack in every build; the app aborts if it doesn't start.[^eng]

### 1.5 Push token with a non-Telegram cert (verified)

Official APK re-signed with the repo dummy key, installed on the emulator, network on, no sign-in.

| APK                 | Firebase Installations (`/v1/projects/tmessages2/installations`) | `device_token` sent to Telegram                                                           |
| ------------------- | ---------------------------------------------------------------- | ----------------------------------------------------------------------------------------- |
| Official (`49C1…`)  | OK                                                               | real FCM token `…:APA91b…`                                                                |
| Re-signed (`A08D…`) | **403 `PERMISSION_DENIED` / `ACCESS_DENIED`**                    | **`__FIREBASE_FAILED__`**, re-sent in `initConnection` to all 4 account slots within ~5 s |

Same emulator, network and session, minutes apart. Cause: Telegram's Firebase API key evidently accepts only Telegram's package plus signing cert. That makes `device_token` a **second passive signal**, though not fork-specific: any device where FCM fails also sends `__FIREBASE_FAILED__`, and devices without GMS send `__NO_GOOGLE_PLAY_SERVICES__`.

A fork's own Firebase project would yield a real-looking token that Telegram's sender can't push to; that surfaces later, when the server first tries to push.

**Worked around in Valegram (2026-12-14).** Firebase is initialized with a context that reports the official package name and certificate, keeping upstream's project and API key, so the installations call returns 200 and `device_token` carries a real FCM token. That removes the `__FIREBASE_FAILED__` signal, but not every trace of the signer: Play services mints the token out of process for the real package and certificate, so the token is bound at Google to `org.valegram` and the fork's key. Telegram could see that by resolving the token through Google's Instance ID API, which shuts down on 2027-09-29. Untested. Mechanism, measurements and limits: [IDENTITY.md](IDENTITY.md).

### 1.6 Server-side classification

- `authorization.official_app`.
- `userFull.unofficial_security_risk`: the client shows "%s uses an unofficial Telegram client — messages to this user may be less secure" on that user's profile. Criteria are server-side.[^cls]

## 2. Server-triggered attestation and captcha

Telegram's code has no proactive attestation, key attestation, APK self-hashing, or root, Xposed, Frida, debugger or hook detection. The user-initiated Firebase PNV login (`SUPPORTS_FPNV` plus the server's `fpnvAllowed`) gets a separate Google credential.

| Trigger                                                                                   | Client action                                                                                   | Sent on failure                                                                    |
| ----------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------- |
| Any RPC, except on CDN DCs, answered with 403 `INTEGRITY_CHECK_CLASSIC_<project>_<nonce>` | classic Play Integrity → `invokeWithGooglePlayIntegrity`; no cap, no timeout, no GMS check[^pi] | failure string as the token (§2.2)                                                 |
| Any RPC, except on CDN DCs, answered with 403 `RECAPTCHA_CHECK_<action>__<siteKey>`       | reCAPTCHA Enterprise 18.7.1 → `invokeWithReCaptcha`; max 5 rounds[^rc]                          | `RECAPTCHA_FAILED_{NO_ACTIVITY,TOKEN_NULL,TASK_EXCEPTION_*,GETCLIENT_EXCEPTION_*}` |
| `auth.sentCodeTypeFirebaseSms`, only with GMS available and `SAFETYNET_KEY` set           | Play Integrity → `auth.requestFirebaseSms`[^fsms]                                               | `auth.resendCode(reason=…)` (§2.2)                                                 |

- **Engine:** re-sends with `invokeWithReCaptcha`, but the token still comes from Java's `CaptchaController`.[^erc] Play Integrity is handled in tgnet.
- **SafetyNet:** dead; Google turned it down in January 2025.
- Android 13+ never gives the sideloaded `.web` APK the `MEETS_BASIC_INTEGRITY` label.

### 2.1 What reCAPTCHA reveals

- **To Telegram:** the client sends only the token; Telegram gets only Google's assessment (score, reasons, package name).
- **To Google** (read statically from the shipped SDK):
  - package name, versionCode, SDK `18.7.1`, `Build.MODEL`, `Build.MANUFACTURER`, GMS version, installer, Build tags, type and bootloader, GSF `android_id`, network types;[^rcsdk]
  - **its own Standard Play Integrity token** (`StandardIntegrityManager`), whose verdict carries the cert digest for Google.[^rcpi]
- **Not provably cert-free:** the SDK runs a program downloaded from Google in a VM with reflection opcodes (`getMethod`, `getField`, `getConstructor`, `Method.invoke`, class loading).[^rcvm] That program can call any public Android API at runtime, including signature reads.
- **In Valegram** the SDK gets a `RecaptchaApplication`, so its first request names `org.telegram.messenger.web` and a normal install. Two traces remain: the SDK's Play Integrity token names `org.valegram` and its certificate, so Google can see that the two differ, and an error report for a failed cache write can contain a file path with the installed name. Nobody has solved a real Telegram captcha with this build.
- **Bottom line:** reCAPTCHA can't be assumed blind to the cert. Unknown: whether Google's score differs for a re-signed APK, which like the website APK is not from Play.

### 2.2 When Play Integrity is unavailable: every branch

Failure text is `errorString(e)`: the simple class name plus the message, uppercased, spaces→`_`.[^errs]

**Any RPC** (`onIntegrityCheckClassic`): the held request is always re-sent wrapped in `invokeWithGooglePlayIntegrity(nonce, token)`; the server decides.[^pi]

| Condition                                                     | `token` sent                                                                                                                                                                     |
| ------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Success                                                       | real token (Google-signed verdict for Telegram's project)                                                                                                                        |
| Project id not numeric                                        | `PLAYINTEGRITY_FAILED_EXCEPTION_NOPROJECT`                                                                                                                                       |
| Success but null token                                        | `PLAYINTEGRITY_FAILED_EXCEPTION_NULL`                                                                                                                                            |
| **No Play Store** (missing, disabled, not Google-signed)      | **`PLAYINTEGRITY_FAILED_EXCEPTION_INTEGRITYSERVICEEXCEPTION_-2:_INTEGRITY_API_ERROR_(-2):_THE_PLAY_STORE_APP_IS_EITHER_NOT_INSTALLED_OR_NOT_THE_OFFICIAL_VERSION.…`** (verified) |
| **Play Store too old** (e.g. emulator `google_apis` stub)     | **`…_-14:_INTEGRITY_API_ERROR_(-14):_THE_PLAY_STORE_NEEDS_TO_BE_UPDATED.…#PLAY_STORE_VERSION_OUTDATED).`** (verified)                                                            |
| Other `IntegrityErrorCode`s (`-1`, `-3`, `-6`, `-8`, `-9`, …) | same format with that code                                                                                                                                                       |
| Play Store binds but never answers                            | nothing; that request waits forever (inferred)                                                                                                                                   |

Both verified strings came from Telegram's real handler, invoked on the emulator with a dummy request token, network off. They contain real newlines (shown as `.…`).

**Login** (`auth.sentCodeTypeFirebaseSms`):[^fsms][^rsend]

| Condition                                           | Client behavior                                                                                                        |
| --------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------- |
| No GMS at `auth.sendCode`                           | `allow_firebase=0`, so the server shouldn't offer Firebase SMS                                                         |
| `firebaseSms` received without GMS                  | **stalls silently**: the `GOOGLE_PLAY_SERVICES_NOT_AVAILABLE` resend returns early (bug)[^dead]                        |
| Integrity throws                                    | `resendCode(PLAYINTEGRITY_EXCEPTION_<errorString>)`, e.g. `-2`/`-14` as above                                          |
| Null token                                          | `resendCode(PLAYINTEGRITY_TOKEN_NULL)`                                                                                 |
| Token sent, server answers false (verdict rejected) | `resendCode(PLAYINTEGRITY_REQUESTFIREBASESMS_FALSE)`                                                                   |
| Server sent only a SafetyNet `nonce`                | SafetyNet attest (dead) → `resendCode(SAFETYNET_EXCEPTION_…)`; other `SAFETYNET_*` reasons only if a JWS comes back    |
| `resendCode` answers with another code type         | continue with that type (SMS, call, in-app, email, Fragment)                                                           |
| `resendCode` answers `firebaseSms` again, or errors | dialog `SafetyNetErrorOccurred`; OK sets `forceDisableSafetyNet`, so the next `auth.sendCode` sends `allow_firebase=0` |

## 3. Metrics and telemetry

Website and Play flavors have no Firebase Analytics and no crash SDK.

| Channel                                                                                       | To                                      | Trigger                                                                                                                                   |
| --------------------------------------------------------------------------------------------- | --------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------- |
| `messages.reportReadMetrics` (view time, seen ratio, rank), `reportFeedEvents`                | Telegram                                | channel posts outside secret chats and Saved Messages; always on when signed in[^feed]                                                    |
| `messages.reportMusicListen`                                                                  | Telegram                                | ≥3 s of a track played[^music]                                                                                                            |
| `help.saveAppLog`                                                                             | Telegram                                | push-token timing, Premium screens, dual camera (server-gated)[^applog]                                                                   |
| `account.reportSimBindDiagnostics` (SIM events, how a code was entered)                       | Telegram                                | app config `sim_bind_diagnostics`[^sim]                                                                                                   |
| SIM snapshot (below) in `auth.sendCode`, `account.reportSimStatus`, `account.confirmSimBind*` | Telegram                                | login with a phone prefix on the server's list or after `SIM_STATUS_REQUIRED`; binding a SIM; sessions bound to one[^simst]               |
| `auto_code_entry` in `auth.signIn`, `auth.signUp`                                             | Telegram                                | login by SMS: whether the app read the code by itself (§9)[^auto]                                                                         |
| Recognized text of voice messages (`messages.sendMedia`, `editMessage`)                       | Telegram and the chat                   | official app: by default; Valegram: off until you tick the box next to the text of a paused recording[^voice]                             |
| `phone.saveCallDebug` → `saveCallLog` (gzipped log)                                           | Telegram                                | server request (`need_debug`); log lines carry `file:line`, so a modified build's logs differ[^call]                                      |
| Call log to support user `4244000`                                                            | Telegram                                | rating < 4 stars; "include logs" on by default[^support]                                                                                  |
| Sponsored, story and message view counters                                                    | Telegram                                | on view                                                                                                                                   |
| MediaMetrics (API 31+)                                                                        | Google, with usage & diagnostics opt-in | media3 default `usePlatformDiagnostics=true`, for playback and, on Android 15+, round video export; errors carry the top stack frame[^mm] |
| ML Kit Firelog `FIREBASE_ML_SDK` (device and app info, detected languages)                    | Google                                  | language-id, segmentation, labeling[^mlkit]                                                                                               |
| FCM, Firebase, Play services                                                                  | Google (package + cert)                 | startup                                                                                                                                   |
| Crashlytics (Telegram user id or @username, device keys)                                      | Telegram's Firebase                     | **HockeyApp/beta only**[^crash]                                                                                                           |
| HMS SDKs, AGC collector URLs                                                                  | Huawei                                  | **Huawei flavor only**[^hms]                                                                                                              |

**SIM snapshot:** for each SIM its slot, subscription id, eSIM flag, carrier and home network, and whether its number can be read and matches the account; also Wi-Fi, cellular, VPN, roaming and airplane state and the current network. The phone number, package and certificate are not in it.

## 4. Live capture: official APK 13.4.6, production servers, no sign-in

13.5.0 has not been captured. According to its code, it uses layer 239 and runs every slot on the engine, and the login screen requests `help.getAppConfig` when it opens.[^cfg]

| Item    | Value                                                                                                                                      |
| ------- | ------------------------------------------------------------------------------------------------------------------------------------------ |
| Setup   | AVD `android-35;google_apis;arm64-v8a` (userdebug), Frida 17.31.1, APK installed unmodified                                                |
| Hooks   | tgnet's encryption and send functions and `native_setRustEngine` (not in 13.5.0), `native_init`, `getInitFlags`                            |
| Decoder | `TMessagesProj_AppTests/tlscheme/237.json` + MTProto schema; `langpack.getLanguages#800fd57d` and `getLangPack#9ab5c58e` from `TLRPC.java` |
| Window  | cold start to welcome screen, ~100 s of traffic, no phone number entered                                                                   |

Observed:
- All 4 account slots create 4 permanent and 4 temporary keys, then `auth.bindTempAuthKey`.
- `invokeWithLayer(237, initConnection(flags=1026, …, help.getConfig | langpack.getLanguages))`, plus `langpack.getLangPack`, pings and acks.
- `params` exactly as in §1.1: `data=49C15225…`, `installer=com.android.shell`, `tz_offset=7200` (the DST bug); `device_token` went from the placeholder to a real FCM token.
- Engine mode off on all 4 slots.
- No `saveAppLog`, Play Integrity or reCAPTCHA; login, where checks usually fire, wasn't reached.
- What the server saw from the emulator: flag 1024, `Googlesdk_gphone64_arm64`, `com.android.shell`, all on anonymous sessions.

Not captured: non-MTProto endpoints. The emulator's `-tcpdump` misses netsim Wi-Fi and is 1 h off; the in-process `connect`/DNS/URL run stalled when Docker exhausted host RAM.

## 5. Reproducibility of the website APK

13.5.0 and 13.4.6 were **proven byte-for-byte from their trees**, including committed prebuilt archives linked as-is (§6; two are not reproducible from source) and Maven binaries pinned by version only. 13.5.0 was built by [GitHub](https://github.com/valegram/valegram-android/actions/runs/52842774819) from `6121048fa` plus this fork's build scripts, 13.4.6 with the recipe below.

Only the upstream commit can match. Valegram's commits change the APK, including `libtmessages.49.so` (account limit in `jni/tgnet` and `jni/TgNetWrapper.cpp`).

### 5.1 Reference

| Item         | Value                                                                                  |
| ------------ | -------------------------------------------------------------------------------------- |
| URL          | `https://telegram.org/dl/android/apk` → `cdn4.telesco.pe` (deterministic token)        |
| APK          | 100,444,252 B, `6c14dc1eaea56bb7bd042ec89b97cec667a442caffb85225686c2e8be6e59be9`      |
| Package      | `org.telegram.messenger.web` 13.5.0 (74949), signed v1+v2 with the official key (§1.2) |
| Stripped zip | 99,842,229 B, `364bb0c9b239a89fcab25057b1f6b9a79bc31e80adb69b34fb1243b7bfb364d9`       |
| VCS stamp    | `generate_error_reason: NO_VALID_GIT_FOUND`                                            |
| Markers      | AGP 9.5.2 / Signflinger, R8 9.5.29 full mode, NDK r27c clang 18.0.3 (Linux)            |

### 5.2 Recipe

1. Clone at `6121048fa`, then `git submodule update --init --recursive --depth 1`. `test262` is skipped automatically; iOS `quickjs` is cloned but not compiled.
2. `git checkout -B repro && git pack-refs --all`, so AGP writes `NO_VALID_GIT_FOUND`. A deleted `.git` gives `NO_SUPPORTED_VCS_FOUND`; a normal clone embeds the SHA.
3. `docker build --platform linux/amd64 -t tg-repro .`. Base used: `gradle:9.9.2-jdk17@sha256:d66c9f700fc22daad6c5f1f03e34c5e46e7ae95f575e8ae26e08a6939963ae04` (JDK 17.0.21.1+2).
4. `docker run --platform linux/amd64 -v <clone>:/home/gradle tg-repro gradle --max-workers=1 -Dorg.gradle.jvmargs="-Xmx6g -XX:MaxMetaspaceSize=1g" :TMessagesProj_AppStandalone:assembleAfatStandalone`
5. Strip: cut at the first trailing `CERT.SF`/`CERT.RSA`/`MANIFEST.MF` entry (also drops the signing block), keep the other central-directory records, and write a fresh EOCD with no comment. Compare against `364bb0c9…`.
6. `apksigcopier compare official.apk rebuilt.apk` (official first), then `apksigcopier copy official.apk <stripped> out.apk`; `out.apk` must equal `6c14dc1e…`.

**Result:** identical stripped zip for both versions. For 13.4.6, step 6 also passed: only `CERT.RSA` differed, and the transplanted APK equals the official one. 5h27m on an M1 Pro under Rosetta, 57 min on GitHub.

### 5.3 Caveats

- **Host:** use `--platform linux/amd64` (the NDK is linux-x86_64 only)[^dfile] under Rosetta, not Docker VMM. The VM needs ≥12 GB RAM and 4 GB swap; worker and heap limits don't change the output.
- **Path:** must be `/home/gradle`. CMake sets no prefix map, so 455–456 `__FILE__` paths end up in `libtmessages`; the `-g` DWARF also feeds the build-id.[^cflags]
- **Generated requests:** most TL request classes are not in git. `buildSrc` generates them during the build from `src/main/tlgen/*.tlgen` and `TMessagesProj_AppTests/tlscheme`,[^tlgen] so audit requests there.
- **`Dockerfile`:** `cp -R` copies `.git`, `local.properties` and stale `build/`, so the VCS stamp follows your git state.[^cp]
- **`apkdiff.py`:** skips the v1 files and compares decompressed contents only.[^apkdiff]
- **Unpinned:**
  - the Docker tag;
  - Maven deps (no `verification-metadata.xml`);
  - the Huawei repo, needed even for the website build;[^hw]
  - `platforms;android-36`, `platform-tools` and the cmdline-tools zip (no checksum);[^dpin]
  - the image's `gradle` is used, not `./gradlew`.
- **Gradle cache:** `/root/.gradle` is a symlink to the `VOLUME` `/home/gradle/.gradle`; mount the cache there.
- **APK tooling:** extract on a case-sensitive filesystem (APFS lost 154 `res/` files). `apksigcopier compare` needs the official APK first; `copy` takes the stripped zip. Any apksigner works (35.0.0 and 37.0.0 tested).
- **Upstream `README.md`:** calls `google-services.json` a "dummy", but it is Telegram's production Firebase project `tmessages2` (760348033671). Only the keystore is a dummy.
- **Provenance:**
  - commits since 2026-11-29 (`20b94f2d2`) are authored "Claude <noreply@anthropic.com>";
  - no release commit was ever GPG-signed;
  - last tag `release-11.4.2-5469` (2024-11-20);
  - `IS_PRIVATE` permits Play/Huawei builds from private code, but the website builds of both versions matched public code exactly.[^priv]
- **Side-branch pins:** `mtproto-engine` `078496f` exists only on `android/dev`, and `webrtc` only on `ali-fareed/webrtc` `telegram-m159`. Deleting either branch breaks `git submodule update`.
- **Personal fork:** `libprisma` needs the Rust crate `regress` from `UnigramDev/regress` `7c02c03a8a8c`. Only a rebuild of `libtgrust.a` fetches it.[^regress]

### 5.4 Private build inputs

Only the keystore and its passwords. Everything else is committed and recoverable from the APK:

| Constant                                       | Value                                                                |
| ---------------------------------------------- | -------------------------------------------------------------------- |
| `APP_ID` / `APP_HASH`                          | `4` / `014b35b6184100b085b0d0572f9b5103`[^bv]                        |
| `SAFETYNET_KEY`                                | `AIzaSyDqt8P-7F7CPCseMkOiVRgb1LY8RN1bvH8`[^bv]                       |
| SMS Retriever hash (matches the official cert) | `.web` `w0lkcmTZkKh` / main `oLeq9AcOZkT` / beta `O2P2z+/jBpJ`[^sms] |
| Firebase `.web` app id                         | `1:760348033671:android:7396e651423888c3f66e22` (= APK `res/values`) |

## 6. Prebuilt native archives (`jni/prebuild/lib/<abi>/*.a`)

Linked as-is as IMPORTED targets.[^imp] Code-byte matching against the official `.so` files confirms these are the linked archives, including the ones that changed in 13.5.0. In those, the functions without a match look unused, so the linker presumably dropped them.

The archives that did not change since 13.4.6 were rebuilt on macOS arm64 with:
- NDK r27c (darwin; clang string identical to `build_env.txt`), CMake 3.22.1, Meson 1.12.0, gperf 3.3, NASM 3.02, Ninja 1.13.2
- Rust 1.99.1 (`58cf8f9c35b3`), from `rust-toolchain.toml` and `RUST_BUNDLE_COMMITS`; `build_env.txt` wrongly says 1.98.0
- Rust 1.96.1 for the gram-wallet bindings

| Library ×4 ABIs                                                                                            | Source                                      | Result                                                                                                                                             |
| ---------------------------------------------------------------------------------------------------------- | ------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------- |
| libcrypto, libssl                                                                                          | boringssl `3dc4b638` = `0.20261105.0`       | **identical**                                                                                                                                      |
| libtdutils, libtde2e                                                                                       | td `022d602`                                | **identical**                                                                                                                                      |
| libsqlite + `sqlite3.h`                                                                                    | `57520227` = Fossil `555e07ef` (3.54.1)     | library **not rebuilt**; header **identical**                                                                                                      |
| libopenh264, libopus, libvpx                                                                               | v2.7.0, v1.6.1, v1.17.0                     | **identical**                                                                                                                                      |
| libdav1d arm64, armv7, x86_64                                                                              | dav1d 1.5.5                                 | **identical** with the 13.4.6 build script                                                                                                         |
| libdav1d x86                                                                                               | dav1d 1.5.5 + 1 patch                       | **not rebuilt**: differs from 13.4.6 only by the patched stack offsets, paths and version string                                                   |
| libav{codec,format,util}, libsw{resample,scale} + headers                                                  | FFmpeg `97bfcd7` (release/9.1) + 47 patches | **not rebuilt**                                                                                                                                    |
| `RUST_BUNDLE_COMMITS`, `mtproto_engine.h`, `tinyasr.h`, `tinylid.h`, `twidget_rust.h`, 5/6 wallet bindings | n/a                                         | **identical**                                                                                                                                      |
| **libtgrust**                                                                                              | rust-bundle                                 | **not rebuilt**: same code as in the official APK, not proven to come from the public source (below)                                               |
| **libtwidget_rust**                                                                                        | twidget                                     | **differs**: path-dependent crate IDs (below)                                                                                                      |
| `wallet_engine.hpp`                                                                                        | n/a                                         | same content in random order (`HashMap` in topological-sort 0.2.2)                                                                                 |
| `twidget_rust/COMMITS`                                                                                     | n/a                                         | matches with twidget at `6c0228c` + a `jni/twidget/nova`→`nova-safe` symlink, except `client=5763116d29de` (Telegram-internal, recorded only here) |

**Rust archives.** Cargo hashes the absolute path of each out-of-workspace path dependency into the crate IDs (15 in libtgrust; 51 in libtwidget_rust, 52 on x86_64), changing symbols, type IDs and LTO decisions.
- **libtgrust:** carries all MTProto traffic. Its code matches the library in the official APK in all 4 ABIs, so it is the archive Telegram ships. That it was built from the public Rust source is not proven.
- **libtwidget_rust:** same code anyway. Same-path builds are identical; std and registry crates, exports and strings match; 8,387 of 8,388 functions are byte-identical.
- **Not provable by hash:** the developer's checkout path (presumably under `/Users/arsen`) isn't recorded anywhere.
- **Fork fix:** build through a fixed `--manifest-path`, or keep path dependencies inside the workspace.

**Gotchas:**
- **Checkout path (macOS):** don't run the scripts via `/private/tmp` or a symlinked path: `JNI_DIR` comes from `pwd` while CMake rewrites `/private/tmp`→`/tmp`, so the prefix map misses. The Rust scripts share the hazard.[^pwd]
- **Version strings:** FFmpeg embeds `n9.1-63-g97bfcd7fe3-tg47`, so it needs tag `n9.1` and a 10-hex abbreviation (`core.abbrev=10` or a full clone). libvpx, opus and openh264 don't care.
- **dav1d:** `build_dav1d.sh` builds a patched copy without `.git`, which fits only the x86 archive. The other three need the script from `4a0740dc2`, tag `1.5.5` and an 8-hex abbreviation (full clone, no `core.abbrev`).
- **FFmpeg configure line:** `FFMPEG_CONFIGURATION` embeds `-I/jni/prebuild/include/<abi> -L/jni/prebuild/lib/<abi>`, so keep the default output dirs.
- **tdlib:** `build_tdlib.sh` needs `libssl.a`/`libcrypto.a` present, with any contents.
- **FFmpeg patches:** 47 in `patches/ffmpeg`,[^ffp] mostly bounds and overflow checks. 45 are also in Telegram Desktop's public patches; `9001` and `9002` exist only here.
- **twidget:**
  - no `CARGO_HOME` remap, so 5 `/Users/arsen/.cargo/...` paths are embedded;[^cargo]
  - the nova commit is read from the nonexistent `jni/twidget/nova`, so a public build embeds `unknown` versus `a0d05eaabffd`, and it doesn't attest the compiled `nova-safe`;[^nova]
  - built from twidget `6c0228c`, not the pinned `fc24c4e` (no byte effect).
- **`build_env.txt`:** stale (13.4.1).

## 7. Other opaque or closed code

### 7.1 Blobs

| Blob                                                                 | Status                                                                                                                           | Check                                                                                                                       |
| -------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------- |
| `libs/libgsaverification-client.aar`                                 | **Google-internal**, unpublished, unchanged since 2019, ships                                                                    | decompiled: local IPC check of a *caller's* signature, no network                                                           |
| `assets/emoji.pack`                                                  | not regenerable (inputs absent from history)                                                                                     | decoded vs PNGs at `c84801762^`: alpha identical, 924 lossy records flagged                                                 |
| `assets/grammars.dat`                                                | not rebuilt                                                                                                                      | same patterns, grammars and languages as `rust/grammars.dat` in the pinned `libprisma`; 56 patterns carry extra style names |
| `assets/WidgetSandbox/**`                                            | **rebuilt byte-for-byte**                                                                                                        | widget-sandbox@`e4601ae`, esbuild 0.28.2; hash-checked at runtime                                                           |
| `PhoneFormats.dat`, `secureid_ocr_nn.dat`, `shapes.dat`, `models/**` | no generator in history                                                                                                          | structure; `planes.bin` matches iOS `DiamondGeometry.swift` (≤1.8e-6)                                                       |
| `assets/fonts/*`                                                     | subsets: `rmono_var` of upstream RobotoMono; `username` of Google Sans Flex; 8 more via `63f86ef18`; `gram.ttf`/`num.otf` custom | glyph-outline compare; `username`: tables and character map only                                                            |
| `gradle-wrapper.jar` (+6)                                            | official Gradle                                                                                                                  | sha256                                                                                                                      |
| `rnn_data.c`, `rnn_vad_weights.cc`, DOMPurify in `instant.js`        | match xiph, Chromium, npm 3.1.6; Readability not traced                                                                          | byte compare                                                                                                                |
| 16 TON wallet BOCs                                                   | `include_str!` into libtgrust; match crates.io `ton` 0.1.3; the added trampoline (`9149ae51…`) jumps to config param -123[^boc]  | cell hash                                                                                                                   |
| Generated JNI headers (`voip/webrtc_jni_generated`, `jni_zero`)      | compiled, not regenerated                                                                                                        | review                                                                                                                      |
| Opus DRED weights (downloaded)                                       | must match `WEIGHTS_SHA256`[^dred]; reproducible from opus v1.6.1                                                                | rebuilt                                                                                                                     |
| tinyasr/tinylid models (downloaded after sign-in)                    | **no hash or signature pin**[^asr]                                                                                               | code read                                                                                                                   |

### 7.2 Closed code in the APK

- **Maven bytecode:** Cast, Maps, Auth, Vision, Wearable, Location, Wallet; ML Kit language-id, segmentation, labeling; billing; Play Integrity (declared 1.3.0, resolves to 1.4.0); SafetyNet; firebase-messaging, -pnv, -appindexing; reCAPTCHA.[^mvn] The open-source `androidx.credentials` pulls in closed Play-services auth/fido.
- **Native from AARs:** `liblanguage_id_l2c_jni.so` (closed ML Kit; equals the AAR after strip; initializes at process start) and `libdatastore_shared_counter.so` (open-source AndroidX, Maven prebuilt; identical).
- **Runtime-loaded:** `DynamiteModule` (`createPackageContext("com.google.android.gms", 3)`) loads GMS code for Maps, Vision, ML Kit and Cast. Mini apps (WebView) and bot widgets (Nova) run remote code by design.
- **App code:** no `DexClassLoader`; `NativeLoader` only re-extracts its own `.so`.

## 8. Submodule source audit

No traps, self-reporting or attestation anywhere. Telemetry-like paths: media3 MediaMetrics and the server-requested tgcalls logs (§3).

| Submodule                                                                                         | Finding                                                                                                                                                                                                                                                                                                                                                                                                                                                                                           |
| ------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `mtproto-engine` `078496f`                                                                        | = upstream `21baadc` + 3 Android commits. Carrier only: adds no `initConnection` field of its own. Android uses TCP to host-supplied addresses only; no DoH or HTTP. For proxies with an `ee` secret, fake TLS imitates Chrome 159.                                                                                                                                                                                                                                                               |
| `tgcalls` `ae05179`, `webrtc` `f52456f`                                                           | Clean. WebRTC = M159 branch point `a9a462f` + 9 TGCALLS commits; missing cherry-pick `e4a7ca7`. Calls ignore the user's proxy: the app passes none to tgcalls.[^vproxy] Server-supplied TURN hosts are resolved via system DNS. AV1 is received, never sent.                                                                                                                                                                                                                                      |
| `wallet-engine`, `gram-wallet`                                                                    | No telemetry; toncenter goes via MTProto.[^ton]<br>Exceptions: the streaming WebSocket connects directly to a server-chosen URL, bypassing the proxy;[^ws] TON Connect sends `BUILD_VERSION_STRING` to dApps.[^tc]<br>**Custody:** wallets are created server-side and phrase shares are server-held;[^wnew] the default "disable backup" doesn't rotate the key. Code runs from config param **-123**, which can be upgraded. `wallet-engine.patch` = fork commit `5c65e47`, already in the pin. |
| `twidget`, `widget-sandbox`, `nova-safe`                                                          | Bot JS in an isolated process with seccomp and no network; on 32-bit x86 seccomp allows `socketcall`.[^sec] A widget sees the viewer (if `can_query`), locale and timezone, and can send ≤64 B per request to its bot. `wallet:true`: one tap attaches the wallet address and balance (creating a wallet if needed), no dialog.                                                                                                                                                                   |
| `td`, `tinyasr`, `tlottie`, `libprisma`, `ogg`, `opusfile`, `absl`, `libyuv`, `libsrtp`, `sframe` | Clean; third-party pins are exact upstream. `tinyasr` `e20edf8` contains tinylid. `libprisma` `4ecbce0` uses a fork of the Rust crate `regress` with 6 extra commits, which add no `unsafe`, I/O, network or build scripts.                                                                                                                                                                                                                                                                       |
| `media` (`telegram-v1.11.1-ffmpeg`), `jlatexmath`                                                 | Benign diffs vs androidx/media 1.11.1 and noties. `setUsePlatformDiagnostics(false)` stops MediaMetrics forwarding but still creates a session. `isRunningOnEmulator` only changes a local timeout.                                                                                                                                                                                                                                                                                               |
| AI-agent files                                                                                    | `CLAUDE.md` (widget-sandbox, tgcalls + 3), `.claude/`, `GEMINI.md` (webrtc, libyuv), webrtc `agents/`, sqlite `AGENTS.md`, boringssl `_agents/`, `nova-safe/safe/PLAN.md`: notes without injections; none ship in the APK. `PLAN.md:135-136` has agents commit as `tmacos` with no Co-Authored-By.                                                                                                                                                                                                |

## 9. Consequences for a self-signed fork

- **`params.data`** changes with any non-Telegram key. Only spoofing Telegram's hash hides it, and a server-requested Play Integrity verdict still exposes the real cert.
- **Breaks with your own key:** passkeys and telegram.org App Links (`assetlinks.json` pins `49C1…`), SMS Retriever autofill, Firebase phone verification, Google Sign-In for login email (not tested), push (§1.5, worked around: [IDENTITY.md](IDENTITY.md)), and the updater (an official APK won't install over a fork; Valegram's update buttons open its releases page). Upstream advises `SUPPORTS_PASSKEYS`/`SUPPORTS_FPNV=false`;[^sup] Valegram leaves the first on, because turning it off drops a request the official login screen always sends.
- **Codes by SMS:** Play services gives an SMS only to the app whose package and certificate match the hash in it, so Valegram never reads a code by itself.
  - **Login:** `auto_code_entry` is always `false`, which is accurate. Official users who type the code send the same, so it is a weak signal, and only over many logins.[^auto]
  - **SIM binding:** Telegram can freeze an account until its SIM is confirmed; upstream's texts name Indian numbers. The SMS route accepts only a code the app read by itself, so it can't be completed in Valegram. Typed codes stay disabled, as in the official app. The other route needs a server switch, the phone number permission and a SIM that reports its number.[^bind] Otherwise confirm the SIM in the official app; upstream's text says other devices then continue by themselves (not tested).
- **`installer`:** matches the official value if users install and update through the system package installer (§1.3).
- **New `applicationId`:** Valegram installs as `org.valegram`, so it runs next to the official app and can be registered with Android developer verification. Push keeps working under Telegram's Firebase project as long as Firebase is shown the official package and certificate ([IDENTITY.md](IDENTITY.md)). Everything that reports the installed name needs an answer:
  - **WebView** sends it as `X-Requested-With` with every request. Replaced, see [IDENTITY.md](IDENTITY.md).
  - **Custom Tabs** with a session make Chrome send `Referer: android-app://<package>/`. Replaced through `EXTRA_REFERRER`. On Android 11+ the app cannot see the browser, so there is normally no session and no referrer, in the official app too.
  - **Notification sounds:** a custom tone that has not finished uploading is sent to Telegram as a local path, which contains the installed name. Rewritten.
  - **Passkeys:** the credential provider signs the caller's package and certificate into the data sent to Telegram, and nothing can rewrite that. Valegram still sends the first request of each flow, then stops before asking the provider.
  - **Phone number verification through Firebase** has the same problem, so `SUPPORTS_FPNV` is `false`. Telegram sees what it sees from a phone whose SIM is not supported.
  - **ML Kit** (language detection, sticker cutouts) names the installed package in the usage events it sends to Google. Not replaced: Play services already knows the name.
  - **Screenshots:** some Android skins, MIUI for one, put the foreground app's package in the file name, and sending the screenshot as a file sends that name. Not replaced, not tested.
  - **Files opened in a browser:** scripts in an `.html` file from a chat can read `location.href`, whose `content://` authority and path contain the installed name. Not replaced.
  - **Apps opened from a link** can read `android-app://org.valegram` as the referrer. Not replaced.
  - **Contacts:** the account type and the contact-row MIME types use `org.valegram`, or both apps would edit the same rows.
- **Kept deleted messages** (Chat Settings, on by default): a client that had dropped a deleted message would never name it again, so `fork/DeletedShield` at the top of `ConnectionsManager.sendRequestInternal` searches every outgoing request, by field name and type, for ids of kept messages and for chats you lost. Id lists and event lists lose those entries, replies to kept messages are dropped, paging and read cursors move to the nearest message still on the server, and any request that still names one is refused and answered locally with `KEPT_LOCALLY`. A request type nobody reviewed is therefore refused, not let through; `DeletedShieldCoverageTest` walks all request classes and fails when an upstream merge adds an id field that is not covered. Exceptions, which the official client sends as well: joining a lost chat again, folders that already contain it, Saved Messages forwarded from it, and on losing a chat the full-chat request and a basic group's `deleteHistory`. `FileLoader` starts no downloads for kept messages. When an admin deletes a whole topic, its kept messages show only with View as Messages. Secret chat payloads are encrypted before the shield, so the read receipt, destruction timer, reply, resend, screenshot list and delete notice leave kept messages out where they are built.
- **Own `api_id`:** the README asks for one,[^readme] but it self-identifies the fork (§1.1).
- **License:** tinyasr, tinylid included, is GPL-3.0-or-later, so the APK is effectively GPLv3.
- **Removing opaque code:** drop or stub the Maven SDKs and `DynamiteModule` users; replace ML Kit language-id; drop the `.aar`; rebuild the Rust archives from a fixed path; set `setUsePlatformDiagnostics(false)`; pin a hash for downloaded speech models.

## References

Paths are relative to the repo root; line numbers are at `6121048fa`, and `APK` paths come from the decompiled 13.4.6 APK. `J` = `TMessagesProj/src/main/java/org/telegram`, `N` = `TMessagesProj/jni`, `TG` = `N/tgnet`, `ME` = `N/mtproto-engine/crates`, `PB` = `N/prebuild`, `CM` = `TG/ConnectionsManager.cpp`, `CE` = `TG/ConnectionsManagerEngine.cpp`, `CMJ` = `J/tgnet/ConnectionsManager.java`, `M3` = `TMessagesProj_Modules/media/libraries/exoplayer/src/main/java/androidx/media3/exoplayer`.

[^init]: `CM:1200` (`createInitParams`); `CE:244-286` (`engineFillEnvironment`); written in `ME/mtproto-core/src/rpc/wrap.rs:71-120`.
[^resend]: `CE:275-277` (what the engine compares), `:657-679`; new temp key `ME/mtproto-engine/src/session_pfs.rs:572`.
[^bv]: `J/messenger/BuildVars.java:29-30,33`.
[^dev]: `CMJ:185,193`; `CE:250-253`; `ME/mtproto-core/src/rpc/wrap.rs:43-54`, used at `ME/mtproto-core/src/rpc/mod.rs:705-706`.
[^appv]: `CMJ:187-191`.
[^lang]: `CMJ:183-184`; `CE:256-261`.
[^flags]: `CMJ:844-853`; `J/messenger/EmuDetector.java:179`; `CM:275-276`; `ME/mtproto-core/src/rpc/wrap.rs:97-103`.
[^proxy]: `CE:262-267`.
[^tok]: `CM:1209`; `CMJ:232-244,690-700`; `J/messenger/ApplicationLoader.java:437`; `J/messenger/PushListenerController.java:1844`.
[^data]: `CM:1212-1220`; computed in `J/messenger/AndroidUtilities.java:5362`, called at `CMJ:215`.
[^inst]: `CMJ:648-667`; `CM:1226`.
[^pkg]: `CM:1233`.
[^tz]: `CMJ:217`; `CM:1241`.
[^perf]: `CM:1250`.
[^upd]: `TMessagesProj_AppStandalone/src/main/java/org/telegram/messenger/ApplicationLoaderImpl.java:81-90`: `ACTION_VIEW` + `FileProvider` + `startActivityForResult`, identical in the APK.
[^src]: `J/ui/LaunchActivity.java:6290`; `J/ui/Components/BlockingUpdateView.java:309`; `J/messenger/FileRefController.java:652`.
[^vc]: `buildSrc/src/main/kotlin/org/telegram/plugin/TelegramBuildAppPlugin.kt:27,53`.
[^bt]: `TMessagesProj/build.gradle:185,198,210-211,224`.
[^eng]: `CE:123-134`.
[^cls]: `authorization` and `userFull` in `TMessagesProj_AppTests/tlscheme/239.json`; `J/ui/ProfileActivity.java:11461`.
[^pi]: `CM:619,631-640,1139-1163`; `CMJ:1381-1418`.
[^rc]: `ME/mtproto-core/src/rpc/mod.rs:1040-1053`; `CE:1550-1560`; `TG/Defines.h:142`; `J/messenger/CaptchaController.java:39-72`.
[^fsms]: `J/ui/LoginActivity.java:3181-3183` (flags), `:1869-1911` (Play Integrity); SafetyNet `:1913-1974`.
[^rcsdk]: APK `com/google/android/recaptcha/internal/zzgh.java:60-80` (package, versionCode, model, manufacturer, GMS version); `zzcz.java:26-31` (installer).
[^rcpi]: APK `com/google/android/recaptcha/internal/zzbd.java:93-102`, `zzbl.java:3-16`.
[^rcvm]: APK `com/google/android/recaptcha/internal/zzjy.java:48` (`getMethod`), `zzjx.java:38` (`getField`), `zzjw.java:33` (`getConstructor`), `zzkb.java`/`zzkc.java:34` (`invoke`), `zzjo`/`zzjp` (class loaders).
[^errs]: `J/ui/LoginActivity.java:1825-1837`.
[^rsend]: `J/ui/LoginActivity.java:1789-1823` (`resendCodeFromSafetyNet`; error dialog and `forceDisableSafetyNet`).
[^erc]: `CE:736-752`; `CM:1165`.
[^dead]: `J/ui/LoginActivity.java:1976-1979` → returns at `:1790`; `isRequestingFirebaseSms` set only at `:1873`.
[^feed]: `J/messenger/FeedReports.java:165,327-345,377`; `J/ui/ChatActivity.java:8902`.
[^music]: `J/messenger/MediaController.java:7000`.
[^applog]: `J/messenger/PushListenerController.java:71`; `J/ui/PremiumPreviewFragment.java:2305`; `J/ui/Stories/recorder/DualCameraView.java:141`.
[^sim]: `J/messenger/simbinding/SimBindDiagnostics.java:288`; `J/messenger/AppGlobalConfig.java:103`.
[^simst]: `J/messenger/simbinding/SimStatusReader.java:81,349`; `J/ui/LoginActivity.java:3260-3263,3342,5479-5483`; `J/messenger/simbinding/SimBindController.java:570-602,849,976-978`.
[^auto]: `J/ui/LoginActivity.java:5335,8827`; `J/messenger/SmsReceiver.java:99`.
[^voice]: `J/ui/VoiceLive/VoiceLive.java:44-46`; `J/ui/Components/TranscribeButton.java:1099,1109`.
[^call]: `J/messenger/voip/VoIPDebugToSend.java:55,74`; triggered from `J/messenger/voip/VoIPService.java:2049,4913`.
[^support]: `J/ui/Components/voip/VoIPHelper.java:74,585`.
[^mm]: `M3/ExoPlayer.java:536`, `M3/ExoPlayerImpl.java:425-427`; `J/utils/roundvideo/RoundVideoExport.java:95`.
[^mlkit]: APK `defpackage/uye.java:20-34`; not seen in the capture.
[^crash]: `TMessagesProj_AppHockeyApp/src/main/java/org/telegram/messenger/ApplicationLoaderImpl.java:62-75,129`.
[^hms]: `TMessagesProj_AppHuawei/build.gradle:27-29` (binary, not verified).
[^cfg]: `J/messenger/MessagesController.java:2566`; `J/ui/LoginActivity.java:590`.
[^dfile]: `Dockerfile:17`.
[^cflags]: `N/CMakeLists.txt:7-12`.
[^tlgen]: `TMessagesProj/build.gradle:5`; `buildSrc/src/main/kotlin/org/telegram/tlgen/TlMethodsPlugin.kt:43`.
[^cp]: `Dockerfile:42`.
[^apkdiff]: `apkdiff.py:17-37`.
[^hw]: `build.gradle:6,11`.
[^dpin]: `Dockerfile:21,31-32,44`.
[^priv]: `TMessagesProj/build.gradle:274-279`.
[^regress]: `N/third_party/libprisma/rust/Cargo.toml:15`; `N/rust-bundle/Cargo.lock:1300-1302`.
[^sms]: `J/messenger/BuildVars.java:97`; chosen by standalone / `DEBUG_VERSION`.
[^imp]: `N/CMakeLists.txt:66-108,144,171`; `N/voip/CMakeLists.txt:37`; `N/twidget/twidget.cmake:27`.
[^pwd]: `PB/common.sh:10,79`; `PB/build_rust_bundle.sh:115`; `PB/build_twidget_rust.sh:82`.
[^ffp]: `PB/build_ffmpeg.sh:46`.
[^cargo]: `PB/build_twidget_rust.sh:82-84` vs `PB/build_rust_bundle.sh:118`.
[^nova]: `PB/build_twidget_rust.sh:102`.
[^boc]: `N/wallet-engine/vendor/ton/resources/ton_wallet_code/*.code`; `N/wallet-engine/vendor/ton/src/ton_wallet/wallet_code.rs:8-12`.
[^dred]: `J/messenger/voip/OpusDred.java:44`.
[^asr]: `J/ui/Dictation/DictationModels.java:189-190` (`messages.getTranscriptionModels`).
[^mvn]: `TMessagesProj/build.gradle:63,75-80,83-84,87-88,90-91,94-95,99-101,126`.
[^vproxy]: `J/messenger/voip/VoIPService.java:3768`.
[^ton]: `J/ui/Wallet/GramWallet.java:2861`.
[^ws]: `J/ui/Wallet/GramWalletStreaming.java:129-163`.
[^tc]: `J/ui/Wallet/GramWalletTonConnect.java:535-537`.
[^wnew]: `J/ui/Wallet/GramWallet.java:2600` (`inputWalletNew`).
[^sec]: `N/twidget/twidget-seccomp.cpp:645`.
[^bind]: `J/ui/LoginActivity.java:555-557,5150-5152`; `J/messenger/simbinding/SimBindActivity.java:271-288`; `J/messenger/simbinding/SimBindController.java:939-945`.
[^sup]: `J/messenger/BuildVars.java:44-45`.
[^readme]: `README.md:11`.
