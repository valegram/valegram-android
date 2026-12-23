#!/bin/sh
set -eu

tag=${1:-}
commit=${2:-}
stripped=${3:-}
[ -n "$tag" ] && [ -n "$commit" ] && [ -n "$stripped" ] || {
	echo "usage: ci/check-release.sh <tag> <commit> <SHA-256 of the stripped build>" >&2
	exit 2
}

fail() {
	echo "$1" >&2
	exit 1
}

forge=https://git.valegram.org
key=$(cat ci/release-key.txt)
key_id=$(printf '%s' "$key" | tail -c 16)
certificate=$(cat ci/release-certificate.txt)
apksigner=$(find "${ANDROID_HOME:?}/build-tools" -name apksigner | sort -V | tail -n 1)
[ -n "$apksigner" ] || fail "no apksigner in $ANDROID_HOME"

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -m 700 "$work/gnupg"
export GNUPGHOME="$work/gnupg"
curl -fsS --proto '=https' "$forge/hloth.gpg" | gpg --batch --quiet --import

curl -fsS --proto '=https' "$forge/api/v1/repos/valegram/valegram-android/releases/tags/$tag" | jq -r .body | tr -d '\r' |
	sed -n '/^-----BEGIN PGP SIGNED MESSAGE-----$/,/^-----END PGP SIGNATURE-----$/p' > "$work/notes.asc"
signature=$(gpg --batch --status-fd 1 --output "$work/statement" --decrypt "$work/notes.asc" 2>/dev/null) || true
printf '%s\n' "$signature" | grep -q "^\[GNUPG:\] GOODSIG [0-9A-F]*$key_id " || fail "the release notes have no good signature by $key"
printf '%s\n' "$signature" | grep -q "^\[GNUPG:\] VALIDSIG $key " || fail "the release notes are not signed with $key"
grep -q "^built $commit " "$work/statement" || fail "the signed release notes name another commit than $tag"
published=$(sed -n "s/^\([0-9a-f]\{64\}\)  $tag\.apk\$/\1/p" "$work/statement")
[ "$(printf '%s' "$published" | wc -c)" -eq 64 ] || fail "the signed release notes don't list one $tag.apk"

curl -fsSL --proto '=https' --retry 5 -o "$work/$tag.apk" "$forge/valegram/valegram-android/releases/download/$tag/$tag.apk"
[ "$(sha256sum < "$work/$tag.apk" | cut -d ' ' -f 1)" = "$published" ] || fail "the published $tag.apk is not the signed one"
certificates=$("$apksigner" verify --print-certs "$work/$tag.apk") || fail "$tag.apk has no valid signature"
[ "$(printf '%s\n' "$certificates" | sed -n 's/^.*certificate SHA-256 digest: //p' | sort -u)" = "$certificate" ] ||
	fail "$tag.apk is not signed with the certificate $certificate"
python3 -I Tools/apk-strip-signature.py "$work/$tag.apk" "$work/stripped.apk"
[ "$(sha256sum < "$work/stripped.apk" | cut -d ' ' -f 1)" = "$stripped" ] || fail "$tag.apk is not the build $stripped with only a signature added"

echo "$published  $tag.apk"
