#!/bin/sh
set -eu

tag=${1:-}
commit=${2:-}
[ -n "$tag" ] && [ -n "$commit" ] || { echo "usage: ci/check-tag.sh <tag> <commit>" >&2; exit 2; }

fail() {
	echo "$1" >&2
	exit 1
}

forge=https://git.valegram.org
key=$(cat ci/release-key.txt)
key_id=$(printf '%s' "$key" | tail -c 16)
printf '%s' "$tag" | grep -Eqx 'valegram-[0-9]+(\.[0-9]+)+-[0-9]+' || fail "$tag is not a release tag"

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -m 700 "$work/gnupg"
export GNUPGHOME="$work/gnupg"
curl -fsS --proto '=https' "$forge/hloth.gpg" | gpg --batch --quiet --import

git init --quiet --bare "$work/forge"
git -C "$work/forge" fetch --quiet --depth 1 --filter=tree:0 "$forge/valegram/valegram-android.git" "refs/tags/$tag:refs/tags/$tag"
[ "$(git -C "$work/forge" rev-parse "refs/tags/$tag^{commit}")" = "$commit" ] || fail "$tag is another commit on $forge"
signature=$(git -C "$work/forge" verify-tag --raw "refs/tags/$tag" 2>&1) || true
printf '%s\n' "$signature" | grep -q "^\[GNUPG:\] GOODSIG [0-9A-F]*$key_id " || fail "$tag has no good signature by $key"
printf '%s\n' "$signature" | grep -q "^\[GNUPG:\] VALIDSIG $key " || fail "$tag is not signed with $key"
git -C "$work/forge" cat-file tag "refs/tags/$tag" | sed '/^$/q' | grep -qx "tag $tag" || fail "the signed tag behind $tag has another name"

echo "$tag is $commit, signed with $key"
