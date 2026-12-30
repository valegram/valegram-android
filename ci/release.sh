#!/bin/sh
set -eu

tag=${1:-}
out=${2:-}
[ -n "$tag" ] && [ -n "$out" ] || { echo "usage: ci/release.sh <tag> <new output dir>" >&2; exit 2; }

fail() {
	echo "$1" >&2
	exit 1
}

[ -f ci/release-key.txt ] || fail "run this from the repository root"
[ ! -e "$out" ] || fail "$out already exists"
forge=https://git.valegram.org/valegram/valegram-android
api=https://git.valegram.org/api/v1/repos/valegram/valegram-android
mirror=valegram/valegram-android
apk=afat-standalone-stripped.apk
key=$(cat ci/release-key.txt)
certificate=$(cat ci/release-certificate.txt)
apksigner=${ANDROID_HOME:-$HOME/Library/Android/sdk}/build-tools/34.0.0/apksigner # newer ones rewrite the local file headers
[ -x "$apksigner" ] || fail "build-tools 34.0.0 are missing"

commit=$(git rev-parse "refs/tags/$tag^{commit}")
sh ci/check-tag.sh "$tag" "$commit"
version=$(git show "$commit:gradle.properties" | sed -n 's/^APP_VERSION_NAME=//p')
case "$tag" in
"valegram-$version"-*) ;;
*) fail "$tag holds Telegram $version" ;;
esac
base=$(git rev-parse --short=9 "refs/tags/upstream-$version^{commit}")
previous=$(git tag --list 'valegram-*' --sort=-v:refname | grep -xF -A 1 "$tag" | sed -n 2p)

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

run=$(curl -fsS "$api/actions/runs?workflow_id=repro.yml&status=success&head_sha=$commit" | jq -r '.workflow_runs[0].id // empty')
[ -n "$run" ] || fail "repro.yml has no finished run of $commit"
curl -fsS "$api/actions/runs/$run/jobs" > "$work/jobs.json"
curl -fsS "$api/actions/runs/$run/artifacts" > "$work/artifacts.json"

job_url() {
	jq -er --arg name "build ($1)" '[.[] | select(.name == $name and .status == "success")][-1].html_url' "$work/jobs.json" ||
		fail "run $run has no finished build at $1"
}

fetch_artifact() {
	url=$(jq -er --arg name "$1" '[.[] | select(.name == $name)][0].archive_download_url' "$work/artifacts.json") ||
		fail "run $run offers no $1"
	curl -fsS --retry 5 --retry-all-errors -o "$work/$1.zip" "$url"
}

for provider in hetzner vultr; do
	fetch_artifact "sha256-$provider"
	unzip -p "$work/sha256-$provider.zip" "$apk.sha256" > "$work/$provider"
done
hetzner=$(job_url hetzner)
vultr=$(job_url vultr)

github=$(gh run list --repo "$mirror" --workflow reproducible.yml --branch "$tag" --commit "$commit" --json databaseId,conclusion --jq '[.[] | select(.conclusion != "cancelled")][0].databaseId // empty')
[ -n "$github" ] || fail "GitHub hasn't built $tag"
gh run download "$github" --repo "$mirror" --name sha256-github --dir "$work/github-hash" || fail "GitHub hasn't finished building $tag"
mv "$work/github-hash/$apk.sha256" "$work/github"

digest=$(cut -d ' ' -f 1 "$work/hetzner")
[ "$(printf '%s' "$digest" | tr -d 0-9a-f | wc -c)" -eq 0 ] && [ "${#digest}" -eq 64 ] || fail "Hetzner reported no SHA-256"
for builder in hetzner vultr github; do
	echo "$(cat "$work/$builder")  $builder"
	cmp -s "$work/hetzner" "$work/$builder" || fail "$builder built another APK than hetzner"
done

fetch_artifact valegram-stripped
mkdir "$work/agreed"
unzip -q "$work/valegram-stripped.zip" -d "$work/agreed"
[ "$(sha256sum < "$work/agreed/$apk" | cut -d ' ' -f 1)" = "$digest" ] || fail "the agreed APK is not $digest"

property() {
	sed -n "s/^$1=//p" "$HOME/.gradle/gradle.properties"
}
STORE_PASSWORD=$(property RELEASE_STORE_PASSWORD) KEY_PASSWORD=$(property RELEASE_KEY_PASSWORD) \
	"$apksigner" sign --ks "$(property RELEASE_STORE_FILE)" --ks-key-alias "$(property RELEASE_KEY_ALIAS)" \
	--ks-pass env:STORE_PASSWORD --key-pass env:KEY_PASSWORD \
	--v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled false --v4-signing-enabled false \
	--min-sdk-version 23 --out "$work/$tag.apk" "$work/agreed/$apk"
"$apksigner" verify --print-certs "$work/$tag.apk" | grep -qx "Signer #1 certificate SHA-256 digest: $certificate" ||
	fail "signed with another certificate than $certificate"
python3 -I Tools/apk-strip-signature.py "$work/$tag.apk" "$work/stripped.apk"
cmp -s "$work/stripped.apk" "$work/agreed/$apk" || fail "signing changed more than the signature"

{
	echo "$(sha256sum < "$work/$tag.apk" | cut -d ' ' -f 1)  $tag.apk"
	echo "built $commit from upstream base $base (Telegram Android $version)"
	echo "signed with $certificate (CN=Valegram)"
} > "$work/statement"
gpg --local-user "$key" --digest-algo SHA512 --clearsign --output "$work/statement.asc" "$work/statement"

mkdir -p "$out"
mv "$work/$tag.apk" "$work/agreed/mapping.txt.gz" "$work/agreed/native-debug-symbols.zip" "$out/"
cat > "$out/notes.md" <<NOTES
- Full changelog: $forge/compare/$previous...$tag

---

<details>
<summary>PGP signature</summary>

Signed with [hloth.dev/pgp](https://hloth.dev/pgp):

\`\`\`
$(cat "$work/statement.asc")
\`\`\`

</details>

> Build was independently [reproduced]($forge/src/branch/main/docs/REPRODUCIBILITY.md) by: [Hetzner]($hetzner), [Vultr]($vultr), [GitHub](https://github.com/$mirror/actions/runs/$github) ([provenance attestation](https://github.com/$mirror/attestations)).
NOTES
echo "Hetzner, Vultr and GitHub built the same $tag. Attach only $out/$tag.apk and add the changes to the top of $out/notes.md."
