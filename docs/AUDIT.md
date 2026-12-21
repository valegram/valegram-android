# Telegram Android 13.4.6 (7421): fork audit

Scope: upstream `4a0740dc2` with 28 pinned submodules vs. the official website APK, audited 2026-12-12/13 by static review of all compiled code, byte-level rebuilds and a live Frida capture.

Basis tags: **verified** = measured on a device, in a capture or by rebuild; **AOSP** = Android platform semantics, not tested.

## 1. Identity sent to Telegram

### 1.1 `initConnection`

Built once and sent by both tgnet and the Rust engine, which copies the params raw.[^init] Re-sent per DC on every new temp key (24 h PFS) and on a version, lang, push token or proxy change or DC reload.[^resend] Engine mode re-sends when its init hash changes.[^ehash]

| Field                                          | Value                                                                                                                                                                                                          |
| ---------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `api_id`                                       | `4`[^bv]                                                                                                                                                                                                       |
| `device_model` / `system_version`              | `MANUFACTURER+MODEL` (no separator) / `SDK <int>`; `n/a` on CDN DCs[^dev]                                                                                                                                      |
| `app_version`                                  | `versionName (versionCode)` + build suffix (§1.4)[^appv]                                                                                                                                                       |
| `lang_code` / `system_lang_code` / `lang_pack` | app locale / system locale / `android`[^lang]                                                                                                                                                                  |
| `flags`                                        | **`1024` emulator**, `2` params (always), `1` proxy[^flags]                                                                                                                                                    |
| `proxy`                                        | MTProto proxy address and port, if set[^proxy]                                                                                                                                                                 |
| `params.device_token`                          | FCM token / `huawei://<t>` / `__FIREBASE_GENERATING_SINCE_<unix>__` / `__HUAWEI_GENERATING_SINCE_<unix>__` / **`__FIREBASE_FAILED__`** (any non-Telegram cert, §1.5; Valegram obtains a real token, [IDENTITY.md](IDENTITY.md)) / **`__NO_GOOGLE_PLAY_SERVICES__`**[^tok] |
| **`params.data`**                              | **SHA-256 of the APK signing cert** (§1.2)[^data]                                                                                                                                                              |
| **`params.installer`**                         | install-source package (§1.3)[^inst]                                                                                                                                                                           |
| `params.package_id`                            | `getPackageName()`; Valegram, installed as `org.valegram`, sends the literal `org.telegram.messenger.web`[^pkg]                                                                                                                                                                                       |
| `params.tz_offset`                             | `(raw + DSTSavings)/1000`: adds DST even in winter[^tz]                                                                                                                                                        |
| `params.perf_cat`                              | performance class + 1[^perf]                                                                                                                                                                                   |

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
| Website `afat`+`standalone`; also Huawei and `afat` release | `13.4.6 (74219)`; distinguish by `package_id` / `data` |
| Play `bundleAfat`                                           | `13.4.6 (74211)`                                       |
| `debug`, `HA_private`, `HA_hardcore`                        | `… pbeta`[^bt]                                         |
| `HA_public`                                                 | `… beta`[^bt]                                          |

Engine mode defaults to on in `DEBUG_VERSION` builds; the server can toggle it in any build with `android_mtproto_engine`.[^eng]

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

| Trigger                                                                         | Client action                                                                                   | Sent on failure                                                                    |
| ------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------- |
| Any RPC answered with 403 `INTEGRITY_CHECK_CLASSIC_<project>_<nonce>`           | classic Play Integrity → `invokeWithGooglePlayIntegrity`; no cap, no timeout, no GMS check[^pi] | failure string as the token (§2.2)                                                 |
| Any RPC answered with 403 `RECAPTCHA_CHECK_<action>__<siteKey>`                 | reCAPTCHA Enterprise 18.7.1 → `invokeWithReCaptcha`; max 5 rounds[^rc]                          | `RECAPTCHA_FAILED_{NO_ACTIVITY,TOKEN_NULL,TASK_EXCEPTION_*,GETCLIENT_EXCEPTION_*}` |
| `auth.sentCodeTypeFirebaseSms`, only with GMS available and `SAFETYNET_KEY` set | Play Integrity → `auth.requestFirebaseSms`[^fsms]                                               | `auth.resendCode(reason=…)` (§2.2)                                                 |

- **Engine mode:** re-sends with `invokeWithReCaptcha`, but the token still comes from Java's `CaptchaController`.[^erc] Play Integrity stays in tgnet.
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

| Channel                                                                        | To                                      | Trigger                                                                                              |
| ------------------------------------------------------------------------------ | --------------------------------------- | ---------------------------------------------------------------------------------------------------- |
| `messages.reportReadMetrics` (view time, seen ratio, rank), `reportFeedEvents` | Telegram                                | channel posts outside secret chats and Saved Messages; always on when signed in[^feed]               |
| `messages.reportMusicListen`                                                   | Telegram                                | ≥3 s of a track played[^music]                                                                       |
| `help.saveAppLog`                                                              | Telegram                                | push-token timing, Premium screens, dual camera (server-gated)[^applog]                              |
| `account.reportSimBindDiagnostics`                                             | Telegram                                | app config `sim_bind_diagnostics`[^sim]                                                              |
| `phone.saveCallDebug` → `saveCallLog` (gzipped log)                            | Telegram                                | server request (`need_debug`); log lines carry `file:line`, so a modified build's logs differ[^call] |
| Call log to support user `4244000`                                             | Telegram                                | rating < 4 stars; "include logs" on by default[^support]                                             |
| Sponsored, story and message view counters                                     | Telegram                                | on view                                                                                              |
| MediaMetrics (API 31+)                                                         | Google, with usage & diagnostics opt-in | media3 default `usePlatformDiagnostics=true`; errors carry the top stack frame[^mm]                  |
| ML Kit Firelog `FIREBASE_ML_SDK` (device and app info, detected languages)     | Google                                  | language-id, segmentation, labeling[^mlkit]                                                          |
| FCM, Firebase, Play services                                                   | Google (package + cert)                 | startup                                                                                              |
| Crashlytics (Telegram user id or @username, device keys)                       | Telegram's Firebase                     | **HockeyApp/beta only**[^crash]                                                                      |
| HMS SDKs, AGC collector URLs                                                   | Huawei                                  | **Huawei flavor only**[^hms]                                                                         |

## 4. Live capture: official APK, production servers, no sign-in

| Item                           | Value                                                                                                                                                         |
| ------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Setup                          | AVD `android-35;google_apis;arm64-v8a` (userdebug), Frida 17.31.1, APK installed unmodified                                                                   |
| Offsets                        | from our unstripped arm64 rebuild; stripped, it equals the official `libtmessages.49.so` (`cd194adb9e4035b41155fe96f6cf44076590b49ef7abaa9b2763bcecde64c58a`) |
| `Datacenter::aesIgeEncryption` | `0xcd47ec`: every MTProto encrypt/decrypt and the DH handshake[^aes]                                                                                          |
| `Connection::sendData`         | `0xccc068`: unencrypted handshake; `NativeByteBuffer.buffer` +0x0, `_limit` +0x10 (DWARF)[^send]                                                              |
| Java hooks                     | `native_init`, `getInitFlags`, `native_setRustEngine`                                                                                                         |
| Decoder                        | `TMessagesProj_AppTests/tlscheme/237.json` + MTProto schema; `langpack.getLanguages#800fd57d` and `getLangPack#9ab5c58e` from `TLRPC.java`                    |
| Window                         | cold start to welcome screen, ~100 s of traffic, no phone number entered                                                                                      |

Observed:
- All 4 account slots create 4 permanent and 4 temporary keys, then `auth.bindTempAuthKey`.
- `invokeWithLayer(237, initConnection(flags=1026, …, help.getConfig | langpack.getLanguages))`, plus `langpack.getLangPack`, pings and acks.
- `params` exactly as in §1.1: `data=49C15225…`, `installer=com.android.shell`, `tz_offset=7200` (the DST bug); `device_token` went from the placeholder to a real FCM token.
- Engine mode off on all 4 slots.
- No `saveAppLog`, Play Integrity or reCAPTCHA; login, where checks usually fire, wasn't reached.
- What the server saw from the emulator: flag 1024, `Googlesdk_gphone64_arm64`, `com.android.shell`, all on anonymous sessions.

Not captured: non-MTProto endpoints. The emulator's `-tcpdump` misses netsim Wi-Fi and is 1 h off; the in-process `connect`/DNS/URL run stalled when Docker exhausted host RAM.

## 5. Reproducibility of the website APK

**Proven byte-for-byte from this tree,** including committed prebuilt archives linked as-is (§6; two are not reproducible from source) and Maven binaries pinned by version only.

This holds for the upstream base `4a0740dc2`. Valegram's Java commits change the APK, and from `b8b86862e` (account limit in `jni/tgnet` and `jni/TgNetWrapper.cpp`) on, `libtmessages.49.so` differs from the official one too.

### 5.1 Reference

| Item         | Value                                                                                                                                            |
| ------------ | ------------------------------------------------------------------------------------------------------------------------------------------------ |
| URL          | `https://telegram.org/dl/android/apk` → `cdn4.telesco.pe` (deterministic token)                                                                  |
| APK          | 98,112,194 B, `aea96bd8cbd9149009215cace1f98665e52b7d46967ca2e1a29e57967a241520`; same from all 4 cdn4 IPs and 2 user agents (one vantage point) |
| Package      | `org.telegram.messenger.web` 13.4.6 (74219), signed v1+v2                                                                                        |
| Stripped zip | 97,512,954 B, `c1ad000069acbce028816a379b0a6c050d4c8b495b3432da94748bdad3662bb0`                                                                 |
| VCS stamp    | `generate_error_reason: NO_VALID_GIT_FOUND`                                                                                                      |
| Markers      | AGP 9.5.2 / Signflinger, R8 9.5.29 full mode, NDK r27c clang 18.0.3 (Linux)                                                                      |

### 5.2 Recipe

1. Clone at `4a0740dc2`, then `git submodule update --init --recursive --depth 1`. `test262` is skipped automatically; iOS `quickjs` is cloned but not compiled.
2. `git checkout -B repro && git pack-refs --all`, so AGP writes `NO_VALID_GIT_FOUND`. A deleted `.git` gives `NO_SUPPORTED_VCS_FOUND`; a normal clone embeds the SHA.
3. `docker build --platform linux/amd64 -t tg-repro .`. Base used: `gradle:9.9.2-jdk17@sha256:d66c9f700fc22daad6c5f1f03e34c5e46e7ae95f575e8ae26e08a6939963ae04` (JDK 17.0.21.1+2).
4. `docker run --platform linux/amd64 -v <clone>:/home/gradle tg-repro gradle --max-workers=1 -Dorg.gradle.jvmargs="-Xmx6g -XX:MaxMetaspaceSize=1g" :TMessagesProj_AppStandalone:assembleAfatStandalone`
5. Strip: cut at the first trailing `CERT.SF`/`CERT.RSA`/`MANIFEST.MF` entry (also drops the signing block), keep the other central-directory records, and write a fresh EOCD with no comment. Compare against `c1ad0000…`.
6. `apksigcopier compare official.apk rebuilt.apk` (official first), then `apksigcopier copy official.apk <stripped> out.apk`; `out.apk` must equal `aea96bd8…`.

**Result:** identical stripped zip; only `CERT.RSA` differs. `compare` OK, and the transplanted APK equals the official one. 5h27m on an M1 Pro under Rosetta.

### 5.3 Caveats

- **Host:** use `--platform linux/amd64` (the NDK is linux-x86_64 only)[^dfile] under Rosetta, not Docker VMM. The VM needs ≥12 GB RAM and 4 GB swap; worker and heap limits don't change the output.
- **Path:** must be `/home/gradle`. CMake sets no prefix map, so 462–463 `__FILE__` paths end up in `libtmessages`; the `-g` DWARF also feeds the build-id.[^cflags]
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
  - `IS_PRIVATE` permits Play/Huawei builds from private code, but the website build matched public code exactly.[^priv]
- **Side-branch pins:** `mtproto-engine` `0ba93d8` exists only on `android/init-flags`, and `webrtc` only on `ali-fareed/webrtc` `telegram-m159`. Deleting either branch breaks `git submodule update`.

### 5.4 Private build inputs

Only the keystore and its passwords. Everything else is committed and recoverable from the APK:

| Constant                                       | Value                                                                |
| ---------------------------------------------- | -------------------------------------------------------------------- |
| `APP_ID` / `APP_HASH`                          | `4` / `014b35b6184100b085b0d0572f9b5103`[^bv]                        |
| `SAFETYNET_KEY`                                | `AIzaSyDqt8P-7F7CPCseMkOiVRgb1LY8RN1bvH8`[^bv]                       |
| SMS Retriever hash (matches the official cert) | `.web` `w0lkcmTZkKh` / main `oLeq9AcOZkT` / beta `O2P2z+/jBpJ`[^sms] |
| Firebase `.web` app id                         | `1:760348033671:android:7396e651423888c3f66e22` (= APK `res/values`) |

## 6. Prebuilt native archives (`jni/prebuild/lib/<abi>/*.a`)

Linked as-is as IMPORTED targets;[^imp] code-byte matching against the `.so` confirms these are the linked archives.

Rebuilt on macOS arm64 with:
- NDK r27c (darwin; clang string identical to `build_env.txt`), CMake 3.22.1, Meson 1.12.0, gperf 3.3, NASM 3.02, Ninja 1.13.2
- Rust 1.99.1 (`58cf8f9c35b3`), from `rust-toolchain.toml` and `RUST_BUNDLE_COMMITS`; `build_env.txt` wrongly says 1.98.0
- Rust 1.96.1 for the gram-wallet bindings

| Library ×4 ABIs                                                                               | Source                                  | Result                                                                                                                                             |
| --------------------------------------------------------------------------------------------- | --------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------- |
| libcrypto, libssl                                                                             | boringssl `3dc4b638` = `0.20261105.0`   | **identical**                                                                                                                                      |
| libtdutils, libtde2e                                                                          | td `022d602`                            | **identical**                                                                                                                                      |
| libsqlite + `sqlite3.h`                                                                       | `57520227` = Fossil `555e07ef` (3.54.1) | **identical**                                                                                                                                      |
| libopenh264, libopus, libvpx                                                                  | v2.7.0, v1.6.1, v1.17.0                 | **identical**                                                                                                                                      |
| libdav1d, libav{codec,format,util}, libsw{resample,scale} + headers                           | dav1d 1.5.5, FFmpeg n9.1                | **identical**                                                                                                                                      |
| `RUST_BUNDLE_COMMITS`, `mtproto_engine.h`, `tinyasr.h`, `twidget_rust.h`, 5/6 wallet bindings | n/a                                     | **identical**                                                                                                                                      |
| **libtgrust, libtwidget_rust**                                                                | rust-bundle, twidget                    | **differ**: path-dependent crate IDs (below)                                                                                                       |
| `wallet_engine.hpp`                                                                           | n/a                                     | same content in random order (`HashMap` in topological-sort 0.2.2)                                                                                 |
| `twidget_rust/COMMITS`                                                                        | n/a                                     | matches with twidget at `6c0228c` + a `jni/twidget/nova`→`nova-safe` symlink, except `client=5763116d29de` (Telegram-internal, recorded only here) |

**Rust archives.** Cargo hashes the absolute path of each out-of-workspace path dependency into the crate IDs (15 in libtgrust; 51 in libtwidget_rust, 52 on x86_64), changing symbols, type IDs and LTO decisions.
- **Same code anyway:** same-path builds are identical; std and registry crates, exports and strings match; libtwidget_rust has 8,387 of 8,388 functions byte-identical.
- **Not provable:** the developer's checkout path (presumably under `/Users/arsen`) isn't recorded anywhere.
- **Fork fix:** build through a fixed `--manifest-path`, or keep path dependencies inside the workspace.

**Gotchas:**
- **Checkout path (macOS):** don't run the scripts via `/private/tmp` or a symlinked path: `JNI_DIR` comes from `pwd` while CMake rewrites `/private/tmp`→`/tmp`, so the prefix map misses. The Rust scripts share the hazard.[^pwd]
- **Version strings:** FFmpeg needs tag `n9.1` (shallow is fine). dav1d needs tag `1.5.5` plus an 8-hex abbreviation (full clone, no `core.abbrev`). libvpx, opus and openh264 don't care.
- **FFmpeg configure line:** `FFMPEG_CONFIGURATION` embeds `-I/jni/prebuild/include/<abi> -L/jni/prebuild/lib/<abi>`, so keep the default output dirs.
- **tdlib:** `build_tdlib.sh` needs `libssl.a`/`libcrypto.a` present, with any contents.
- **FFmpeg patches:** `FFMPEG_PATCH_DIR` is missing, so the archives are unpatched n9.1 (old patches are upstream).[^ffp]
- **twidget:**
  - no `CARGO_HOME` remap, so 5 `/Users/arsen/.cargo/...` paths are embedded;[^cargo]
  - the nova commit is read from the nonexistent `jni/twidget/nova`, so a public build embeds `unknown` versus `a0d05eaabffd`, and it doesn't attest the compiled `nova-safe`;[^nova]
  - built from twidget `6c0228c`, not the pinned `fc24c4e` (no byte effect).
- **`build_env.txt`:** stale (13.4.1).

## 7. Other opaque or closed code

### 7.1 Blobs

| Blob                                                                 | Status                                                                                                                          | Check                                                                       |
| -------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------- |
| `libs/libgsaverification-client.aar`                                 | **Google-internal**, unpublished, unchanged since 2019, ships                                                                   | decompiled: local IPC check of a *caller's* signature, no network           |
| `assets/emoji.pack`                                                  | not regenerable (inputs absent from history)                                                                                    | decoded vs PNGs at `c84801762^`: alpha identical, 924 lossy records flagged |
| `assets/grammars.dat`                                                | **rebuilt byte-for-byte**                                                                                                       | `jni/prisma/generate_prisma_grammars.sh`                                    |
| `assets/WidgetSandbox/**`                                            | **rebuilt byte-for-byte**                                                                                                       | widget-sandbox@`e4601ae`, esbuild 0.28.2; hash-checked at runtime           |
| `PhoneFormats.dat`, `secureid_ocr_nn.dat`, `shapes.dat`, `models/**` | no generator in history                                                                                                         | structure; `planes.bin` matches iOS `DiamondGeometry.swift` (≤1.8e-6)       |
| `assets/fonts/*`                                                     | subsets: `rmono_var` of upstream RobotoMono; 8 more via `63f86ef18`; `gram.ttf`/`num.otf` custom                                | glyph-outline compare                                                       |
| `gradle-wrapper.jar` (+6)                                            | official Gradle                                                                                                                 | sha256                                                                      |
| `rnn_data.c`, `rnn_vad_weights.cc`, DOMPurify in `instant.js`        | match xiph, Chromium, npm 3.1.6; Readability not traced                                                                         | byte compare                                                                |
| 16 TON wallet BOCs                                                   | `include_str!` into libtgrust; match crates.io `ton` 0.1.3; the added trampoline (`9149ae51…`) jumps to config param -123[^boc] | cell hash                                                                   |
| Generated JNI headers (`voip/webrtc_jni_generated`, `jni_zero`)      | compiled, not regenerated                                                                                                       | review                                                                      |
| Opus DRED weights (downloaded)                                       | must match `WEIGHTS_SHA256`[^dred]; reproducible from opus v1.6.1                                                               | rebuilt                                                                     |
| tinyasr/tinylid models (downloaded after sign-in)                    | **no hash or signature pin**[^asr]                                                                                              | code read                                                                   |

### 7.2 Closed code in the APK

- **Maven bytecode:** Cast, Maps, Auth, Vision, Wearable, Location, Wallet; ML Kit language-id, segmentation, labeling; billing; Play Integrity (declared 1.3.0, resolves to 1.4.0); SafetyNet; firebase-messaging, -pnv, -appindexing; reCAPTCHA.[^mvn] The open-source `androidx.credentials` pulls in closed Play-services auth/fido.
- **Native from AARs:** `liblanguage_id_l2c_jni.so` (closed ML Kit; equals the AAR after strip; initializes at process start) and `libdatastore_shared_counter.so` (open-source AndroidX, Maven prebuilt; identical).
- **Runtime-loaded:** `DynamiteModule` (`createPackageContext("com.google.android.gms", 3)`) loads GMS code for Maps, Vision, ML Kit and Cast. Mini apps (WebView) and bot widgets (Nova) run remote code by design.
- **App code:** no `DexClassLoader`; `NativeLoader` only re-extracts its own `.so`.

## 8. Submodule source audit

No traps, self-reporting or attestation anywhere. Telemetry-like paths: media3 MediaMetrics and the server-requested tgcalls logs (§3).

| Submodule                                                                                                                   | Finding                                                                                                                                                                                                                                                                                                                                                                                                                                                                                           |
| --------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `mtproto-engine` `0ba93d8`                                                                                                  | = upstream `39ca2bc` + 2 Android commits. Carrier only: adds no `initConnection` field. Android uses TCP to host-supplied addresses only; no DoH or HTTP. Engine mode is server-distinguishable (padding, ping cadence, Safari fake-TLS).                                                                                                                                                                                                                                                         |
| `tgcalls` `acbf59f`, `webrtc` `f52456f`                                                                                     | Clean. WebRTC = M159 branch point `a9a462f` + 9 TGCALLS commits; missing cherry-pick `e4a7ca7`. The default engine ignores the user's SOCKS5 proxy. Server-supplied TURN hosts are resolved via system DNS.                                                                                                                                                                                                                                                                                       |
| `wallet-engine`, `gram-wallet`                                                                                              | No telemetry; toncenter goes via MTProto.[^ton]<br>Exceptions: the streaming WebSocket connects directly to a server-chosen URL, bypassing the proxy;[^ws] TON Connect sends `BUILD_VERSION_STRING` to dApps.[^tc]<br>**Custody:** wallets are created server-side and phrase shares are server-held;[^wnew] the default "disable backup" doesn't rotate the key. Code runs from config param **-123**, which can be upgraded. `wallet-engine.patch` = fork commit `5c65e47`, already in the pin. |
| `twidget`, `widget-sandbox`, `nova-safe`                                                                                    | Bot JS in an isolated process with seccomp and no network; on 32-bit x86 seccomp allows `socketcall`.[^sec] A widget sees the viewer (if `can_query`), locale and timezone, and can send ≤64 B per request to its bot. `wallet:true`: one tap attaches the wallet address and balance (creating a wallet if needed), no dialog.                                                                                                                                                                   |
| `td`, `tinyasr`, `tinylid`, `tlottie`, `libprisma`, `boost-regex`, `ogg`, `opusfile`, `absl`, `libyuv`, `libsrtp`, `sframe` | Clean; third-party pins are exact upstream.                                                                                                                                                                                                                                                                                                                                                                                                                                                       |
| `media` (`telegram-v1.11.1-ffmpeg`), `jlatexmath`                                                                           | Benign diffs vs androidx/media 1.11.1 and noties. `setUsePlatformDiagnostics(false)` stops MediaMetrics forwarding but still creates a session. `isRunningOnEmulator` only changes a local timeout.                                                                                                                                                                                                                                                                                               |
| AI-agent files                                                                                                              | `CLAUDE.md` (widget-sandbox, tgcalls + 3), `.claude/`, `GEMINI.md` (webrtc, libyuv), webrtc `agents/`, sqlite `AGENTS.md`, boringssl `_agents/`, `nova-safe/safe/PLAN.md`: notes without injections; none ship in the APK. `PLAN.md:135-136` has agents commit as `tmacos` with no Co-Authored-By.                                                                                                                                                                                                |

## 9. Consequences for a self-signed fork

- **`params.data`** changes with any non-Telegram key. Only spoofing Telegram's hash hides it, and a server-requested Play Integrity verdict still exposes the real cert.
- **Breaks with your own key:** passkeys and telegram.org App Links (`assetlinks.json` pins `49C1…`), SMS Retriever autofill, Firebase phone verification, Google Sign-In for login email (not tested), push (§1.5, worked around: [IDENTITY.md](IDENTITY.md)), and the updater (an official APK won't install over a fork; Valegram's update buttons open its releases page). Upstream advises `SUPPORTS_PASSKEYS`/`SUPPORTS_FPNV=false`;[^sup] Valegram leaves the first on, because turning it off drops a request the official login screen always sends.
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
- **License:** tinyasr is GPL-3.0+ and tinylid is unlicensed at `5fea3f0`, so the APK is effectively GPLv3.
- **Removing opaque code:** drop or stub the Maven SDKs and `DynamiteModule` users; replace ML Kit language-id; drop the `.aar`; rebuild the Rust archives from a fixed path; set `setUsePlatformDiagnostics(false)`; pin a hash for downloaded speech models.

## References

Paths are relative to the repo root; line numbers are at `4a0740dc2`. `J` = `TMessagesProj/src/main/java/org/telegram`, `N` = `TMessagesProj/jni`, `TG` = `N/tgnet`, `PB` = `N/prebuild`, `CM` = `TG/ConnectionsManager.cpp`, `CMJ` = `J/tgnet/ConnectionsManager.java`, `M3` = `TMessagesProj_Modules/media/libraries/exoplayer/src/main/java/androidx/media3/exoplayer`.

[^init]: `CM:3290` (`createInitParams`), `CM:3362-3389` (wrap); engine `TG/ConnectionsManagerEngine.cpp:282`.
[^resend]: `TG/Datacenter.cpp:644,654,1434,1438`; `CM:3524,3900,3943,3969,3985,4002`.
[^ehash]: `TG/ConnectionsManagerEngine.cpp:289-291`.
[^bv]: `J/messenger/BuildVars.java:29-30,33`.
[^dev]: `CMJ:232,240`; `CM:3387-3389`.
[^appv]: `CMJ:234-238`.
[^lang]: `CMJ:230-231`; `CM:3371-3373`.
[^flags]: `CMJ:889-898`; `J/messenger/EmuDetector.java:179`; `CM:3378-3381`.
[^proxy]: `CM:3380-3385`; `TG/ConnectionsManagerEngine.cpp:276-281`.
[^tok]: `CM:3299`; `CMJ:279-291,735-745`; `J/messenger/ApplicationLoader.java:436`; `J/messenger/PushListenerController.java:1825`.
[^data]: `CM:3302-3309`; computed in `J/messenger/AndroidUtilities.java:5358`, called at `CMJ:262`.
[^inst]: `CMJ:686-704`; `CM:3316`.
[^pkg]: `CM:3323`.
[^tz]: `CMJ:264`; `CM:3331`.
[^perf]: `CM:3340`.
[^upd]: `TMessagesProj_AppStandalone/src/main/java/org/telegram/messenger/ApplicationLoaderImpl.java:81-90`: `ACTION_VIEW` + `FileProvider` + `startActivityForResult`, identical in the APK.
[^src]: `J/ui/LaunchActivity.java:6170`; `J/ui/Components/BlockingUpdateView.java:308`; `J/messenger/FileRefController.java:654`.
[^vc]: `buildSrc/src/main/kotlin/org/telegram/plugin/TelegramBuildAppPlugin.kt:27,53`.
[^bt]: `TMessagesProj/build.gradle:183,196,208-209,222`.
[^eng]: `J/messenger/AppGlobalConfig.java:106`.
[^cls]: `J/tgnet/TLRPC.java:4814,45668`; `J/ui/ProfileActivity.java:11743`.
[^pi]: `CM:1197,1214-1226,2316-2335`; `CMJ:1555-1592`.
[^rc]: `CM:1198,1227-1240,2369-2395`; `TG/Defines.h:174`; `J/messenger/CaptchaController.java:39-72`.
[^fsms]: `J/ui/LoginActivity.java:3125-3127` (flags), `:1812-1855` (Play Integrity); SafetyNet `:1857-1919`.
[^rcsdk]: APK `com/google/android/recaptcha/internal/zzgh.java:60-80` (package, versionCode, model, manufacturer, GMS version); `zzcz.java:26-31` (installer).
[^rcpi]: APK `com/google/android/recaptcha/internal/zzbd.java:93-102`, `zzbl.java:3-16`.
[^rcvm]: APK `com/google/android/recaptcha/internal/zzjy.java:48` (`getMethod`), `zzjx.java:38` (`getField`), `zzjw.java:33` (`getConstructor`), `zzkb.java`/`zzkc.java:34` (`invoke`), `zzjo`/`zzjp` (class loaders).
[^errs]: `J/ui/LoginActivity.java:1768-1780`.
[^rsend]: `J/ui/LoginActivity.java:1731-1765` (`resendCodeFromSafetyNet`; error dialog and `forceDisableSafetyNet`).
[^erc]: `TG/ConnectionsManagerEngine.cpp:760,1575-1583`.
[^dead]: `J/ui/LoginActivity.java:1921-1924` → returns at `:1732`; `isRequestingFirebaseSms` set only at `:1816`.
[^feed]: `J/messenger/FeedReports.java:166,315-333,365`; `J/ui/ChatActivity.java:8938`.
[^music]: `J/messenger/MediaController.java:7332`.
[^applog]: `J/messenger/PushListenerController.java:70`; `J/ui/PremiumPreviewFragment.java:2305`; `J/ui/Stories/recorder/DualCameraView.java:141`.
[^sim]: `J/messenger/simbinding/SimBindDiagnostics.java:288`; `J/messenger/AppGlobalConfig.java:109`.
[^call]: `J/messenger/voip/VoIPDebugToSend.java:56,75`; triggered from `J/messenger/voip/VoIPService.java:2051,4915`.
[^support]: `J/ui/Components/voip/VoIPHelper.java:75,586`.
[^mm]: `M3/ExoPlayer.java:536`, `M3/ExoPlayerImpl.java:425-427`.
[^mlkit]: APK `defpackage/uye.java:20-34`; not seen in the capture.
[^crash]: `TMessagesProj_AppHockeyApp/src/main/java/org/telegram/messenger/ApplicationLoaderImpl.java:62-75,129`.
[^hms]: `TMessagesProj_AppHuawei/build.gradle:27-29` (binary, not verified).
[^aes]: `TG/Datacenter.cpp:984` (definition), `:1245,1259`; `TG/Handshake.cpp:533,636,788`.
[^send]: `TG/Connection.cpp:436`.
[^dfile]: `Dockerfile:17`.
[^cflags]: `N/CMakeLists.txt:7-12`.
[^cp]: `Dockerfile:42`.
[^apkdiff]: `apkdiff.py:17-37`.
[^hw]: `build.gradle:6,11`.
[^dpin]: `Dockerfile:21,31-32,44`.
[^priv]: `TMessagesProj/build.gradle:272-277`.
[^sms]: `J/messenger/BuildVars.java:97`; chosen by standalone / `DEBUG_VERSION`.
[^imp]: `N/CMakeLists.txt:66-108,156,185`; `N/voip/CMakeLists.txt:34`; `N/twidget/twidget.cmake:27`.
[^pwd]: `PB/common.sh:10,79`; `PB/build_rust_bundle.sh:115`; `PB/build_twidget_rust.sh:82`.
[^ffp]: `PB/build_ffmpeg.sh:46`.
[^cargo]: `PB/build_twidget_rust.sh:82-84` vs `PB/build_rust_bundle.sh:118`.
[^nova]: `PB/build_twidget_rust.sh:102`.
[^boc]: `N/wallet-engine/vendor/ton/resources/ton_wallet_code/*.code`; `N/wallet-engine/vendor/ton/src/ton_wallet/wallet_code.rs:8-12`.
[^dred]: `J/messenger/voip/OpusDred.java:43`.
[^asr]: `J/ui/Dictation/DictationModels.java:188-189` (`messages.getTranscriptionModels`).
[^mvn]: `TMessagesProj/build.gradle:63,75-80,83-84,87-88,90-91,94-95,99-101,124`.
[^ton]: `J/ui/Wallet/GramWallet.java:2820`.
[^ws]: `J/ui/Wallet/GramWalletStreaming.java:128-162`.
[^tc]: `J/ui/Wallet/GramWalletTonConnect.java:534-536`.
[^wnew]: `J/ui/Wallet/GramWallet.java:2559` (`inputWalletNew`).
[^sec]: `N/twidget/twidget-seccomp.cpp:645`.
[^sup]: `J/messenger/BuildVars.java:44-45`.
[^readme]: `README.md:11`.
