#!/bin/sh
set -eu

out=${1:-}
workers=${2:-4}
oci=${OCI:-podman}

if [ -z "$out" ]; then
	echo "usage: [OCI=podman|docker] ci/repro-build.sh <output dir> [max workers]" >&2
	exit 2
fi
case "$out" in
/*) ;;
*) echo "the output directory must be an absolute path" >&2; exit 2 ;;
esac
case "$out/" in
"$PWD"/*) echo "the output directory must be outside the source tree" >&2; exit 2 ;;
esac

[ -f ci/base-image.txt ] || { echo "run this from the repository root" >&2; exit 2; }
[ -d .git ] || { echo "no .git: run this on a fresh checkout" >&2; exit 2; }
[ -z "$(git status --porcelain)" ] || { echo "the working tree is dirty" >&2; exit 1; }
[ "$(uname -m)" = x86_64 ] || {
	echo "this NDK ships a linux-x86_64 host toolchain only, and the base image has no arm64 manifest" >&2
	exit 1
}

mkdir -p "$out"
git rev-parse HEAD > "$out/commit.txt"
git submodule status --recursive > "$out/submodules.txt"
if grep '^-' "$out/submodules.txt" | grep -qv test262; then
	echo "submodules are missing:" >&2
	grep '^-' "$out/submodules.txt" | grep -v test262 >&2
	exit 1
fi

rm -rf .git
mkdir .git

base=$(cat ci/base-image.txt)
case "$base" in
*@sha256:*) ;;
*) echo "ci/base-image.txt must pin the base image by digest" >&2; exit 1 ;;
esac

ctx=$(mktemp -d)
sed "1s|^FROM .*|FROM $base|" Dockerfile > "$ctx/Containerfile"
head -n 1 "$ctx/Containerfile" | grep -qxF "FROM $base" || {
	echo "could not pin the base image" >&2
	exit 1
}
cp "$ctx/Containerfile" "$out/Containerfile"

"$oci" build --platform linux/amd64 -f "$ctx/Containerfile" -t valegram-build "$ctx" ||
	"$oci" build --platform linux/amd64 -f "$ctx/Containerfile" -t valegram-build "$ctx"
rm -rf "$ctx"

gradle_home=$(mktemp -d)
"$oci" run --rm --platform linux/amd64 \
	-v "$PWD:/home/gradle" \
	-v "$gradle_home:/home/gradle/.gradle" \
	-w /home/gradle \
	valegram-build \
	gradle --max-workers="$workers" \
	:TMessagesProj_AppStandalone:assembleAfatStandalone --stacktrace
rm -rf "$gradle_home" 2>/dev/null ||
	echo "note: $gradle_home is owned by the container's root and was left behind" >&2

apk=TMessagesProj_AppStandalone/build/outputs/apk/afat/standalone/app.apk
[ -f "$apk" ] || { echo "no APK at $apk" >&2; exit 1; }

python3 -c 'import sys, zipfile; sys.stdout.write(zipfile.ZipFile(sys.argv[1]).read("META-INF/version-control-info.textproto").decode())' \
	"$apk" > "$out/version-control-info.textproto"
grep -qF NO_VALID_GIT_FOUND "$out/version-control-info.textproto" || {
	echo "the APK carries a git revision: .git was not empty at build time" >&2
	exit 1
}

gzip -9n < TMessagesProj_AppStandalone/build/outputs/mapping/afatStandalone/mapping.txt > "$out/mapping.txt.gz"
cp TMessagesProj_AppStandalone/build/outputs/native-debug-symbols/afatStandalone/native-debug-symbols.zip "$out/"
python3 Tools/apk-strip-signature.py "$apk" "$out/afat-standalone-stripped.apk"
(cd "$out" && sha256sum afat-standalone-stripped.apk > afat-standalone-stripped.apk.sha256)
cat "$out/afat-standalone-stripped.apk.sha256"
