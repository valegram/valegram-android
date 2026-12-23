# Reproducibility

Every release APK is rebuilt by machines that share no hardware and no operator: rented boxes from
different hosting providers, driven by Forgejo Actions, and one GitHub-hosted runner in the GitHub
mirror. All of them must produce the same bytes. The maintainer's own build is one more witness.

The signing key never reaches any of them. Builders produce an unsigned artifact; the release APK is
signed by hand afterwards.

## What is compared

An APK's signature depends on the key, so two honest builds with different keys differ. The
comparison artifact is therefore the APK with its signature removed:
`Tools/apk-strip-signature.py` drops `META-INF/MANIFEST.MF`, `META-INF/*.SF`, `*.RSA`, `*.DSA`,
`*.EC` and the APK Signing Block, then rewrites the zip. What remains is every compiled and packaged
byte, and nothing that signing touched.

```
python3 Tools/apk-strip-signature.py valegram-13.4.6.apk stripped.apk
sha256sum stripped.apk
```

The agreed value for each release is committed:

```
repro/13.4.6-74219/stripped.sha256      the agreed hash, what CI compares against
repro/13.4.6-74219/release.sha256       the release APK, and the mapping and symbols of its build
repro/13.4.6-74219/builders/*.txt       one record per builder
```

A builder record is plain `sha256sum` output plus the host, the commit, the base image digest and the
Gradle command line, in the shape Bitcoin Core's `guix.sigs` uses. Records are added by the
maintainer from a finished run, and may carry a detached `.asc` signature.

## Who builds

| builder | driven by | how it is independent |
| --- | --- | --- |
| hetzner, vultr | `.forgejo/workflows/repro.yml`, `providers: hetzner+vultr` | two hosting companies, two kernels, two CPU models; the default run |
| GitHub Actions | `.github/workflows/reproducible.yml` | a third operator, a different runner image, and a public log anyone can read |
| maintainer | `ci/repro-build.sh` by hand | the machine the release is signed on |

The Forgejo workflow runs the chosen providers as a matrix. With more than one provider, a separate
`verify` job downloads every copy and runs `ci/verify-builds.sh`, which fails unless there is exactly
one copy per provider, the stripped APKs and `mapping.txt.gz` are byte-identical, and every
`native-debug-symbols.zip` holds the same files (the zip's entry order varies between builds).

The GitHub workflow starts from the release tag. It checks that the tag is signed with the maintainer's
key and is the same commit on git.valegram.org, then rebuilds that commit. Once the release is
published it checks the signed statement in the notes, strips the published APK, and attests the APK
with `actions/attest-build-provenance` only if the stripped bytes are its own build. Attesting is a job
of its own and the only one with the rights for it, so nothing that runs during a build can use them.

Every builder runs the same two scripts, so there is one recipe to read rather than four:

```
sh ci/preflight.sh                          # the strip tool exists
sh ci/repro-build.sh /somewhere/outside 4   # build, check the VCS stamp, strip, hash
```

## Reproducing it yourself

You need an x86_64 Linux machine with podman or docker, 40 GB of free disk and about an hour.

```
git init valegram && cd valegram
git remote add origin https://git.valegram.org/valegram/valegram-android.git
git fetch --depth 1 origin refs/tags/valegram-13.4.6-1
git checkout FETCH_HEAD
git submodule update --init --recursive --depth 1
sh ci/repro-build.sh /tmp/valegram-out 4
```

The commits named under `repro/13.4.6-74219/` are from the history before the fork's commits were
squashed on 2026-12-17, which the tag `archive/master-2026-12-17` keeps. The release tag marks the same
sources in the squashed history.

The script prints the SHA-256 of the stripped APK. Compare it with
`repro/13.4.6-74219/stripped.sha256`. To check the published APK rather than a record, strip that too
and compare the two stripped files; they are identical.

Four details decide whether the bytes match, and the script handles all four:

1. **`.git` must be an empty directory at build time.** AGP writes
   `META-INF/version-control-info.textproto` from the git state. Empty gives `NO_VALID_GIT_FOUND`,
   which is what the official client ships. A normal clone embeds your commit, and deleting `.git`
   outright gives `NO_SUPPORTED_VCS_FOUND`. The script asserts the stamp after the build.
2. **The base image is pinned by digest** in `ci/base-image.txt`. The committed `Dockerfile` says
   `FROM gradle:9.9.2-jdk17`, a tag that has moved; the script rewrites that line before building.
3. **The source must be mounted at `/home/gradle`.** CMake sets no path prefix map, so the build
   path reaches `__FILE__` strings and the DWARF build id inside the native libraries.
4. **Sign with build-tools 34.0.0.** apksigner from 35.0.0 and newer rewrites every local file
   header with alignment records, which changes the stripped bytes without changing the contents.
   This matters only when producing a comparable signed APK, not for the rebuild itself.

Gradle's worker count does not change the output: the 13.4.6 record holds one build on 16 cores with
`--max-workers=12` and one on 8 cores with `--max-workers=4`, byte for byte identical. The heap is
expected to behave the same way but has not been varied. If a builder runs out of memory, give it a
bigger box rather than a smaller heap, so the command line stays the same everywhere.

## Checking the APK you downloaded

```
gh attestation verify valegram-<version>-<n>.apk --repo valegram/valegram-android
apksigner verify --print-certs valegram-<version>-<n>.apk
```

The certificate's SHA-256 is in `ci/release-certificate.txt`. Up to 13.4.6-3 only the stripped APK is
attested, so strip the download first and pass the stripped file to `gh`.

## What agreement proves, and what it does not

Four machines agreeing proves that the same inputs produce the same APK, and that no single machine
quietly injected anything. It does not prove the inputs are trustworthy:

- All builders pull the same base image digest from Docker Hub and the same version-pinned Maven
  artifacts. Nobody builds the JDK, the Android SDK or the NDK from source, so a compromise upstream
  of the image would reproduce identically everywhere. Bitcoin Core's Guix bootstrap is what closes
  that gap; Valegram does not attempt it.
- Both Forgejo builders upload through one artifact store and are compared by a job on the same
  instance. A compromised Forgejo instance could lie about the comparison. The GitHub run is the
  cross-check: its log and provenance attestation live outside that instance.
- The GitHub attestation names the commit in the mirror. The workflow stops unless the signed tag on
  git.valegram.org is that same commit.
- The release is signed on the maintainer's machine, over the stripped APK the builders agreed on.
  Stripping the published APK gives back those bytes, so the signature is the only thing added there.

## Adding a release

1. Run the Forgejo `repro` workflow with `providers: hetzner+vultr` on the release commit. `verify`
   passes when the builders agree and prints the agreed hash.
2. Commit `repro/<version>-<code>/stripped.sha256` with that hash, and a builder record per provider
   taken from the run. For a second Valegram release of the same Telegram version, add the release
   number (`repro/13.4.6-74219-2`) and keep the first directory.
3. Push the tag on that commit. The GitHub workflow runs on tags matching `valegram-*`, rebuilds from
   outside and passes only if its hash matches the committed record.
4. Sign the agreed stripped APK with build-tools 34.0.0, `--v1 true --v2 true
   --v3-signing-enabled false --min-sdk-version 23`, and publish only the APK, with its SHA-256 in
   the release notes. `release.sha256` also lists `mapping.txt.gz` and `native-debug-symbols.zip`
   from the same builder artifacts, which the maintainer keeps for reading crash reports.
