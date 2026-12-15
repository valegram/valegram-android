#!/bin/sh
set -eu

downloads=${1:-}
out=${2:-}
if [ -z "$downloads" ] || [ -z "$out" ]; then
	echo "usage: PROVIDERS='[\"hetzner\",\"vultr\"]' ci/verify-builds.sh <downloads dir> <output dir>" >&2
	exit 2
fi

providers=$(printf '%s' "${PROVIDERS:-}" | tr -d '[]"' | tr ',' ' ')
[ -n "$(printf '%s' "$providers" | tr -d ' ')" ] || { echo "PROVIDERS is empty" >&2; exit 2; }

for dir in "$downloads"/valegram-stripped-*; do
	[ -d "$dir" ] || continue
	name=${dir##*/valegram-stripped-}
	case " $providers " in
	*" $name "*) ;;
	*) echo "unexpected builder $name" >&2; exit 1 ;;
	esac
done

mkdir -p "$out"
apk=afat-standalone-stripped.apk
agreed=

for p in $providers; do
	copy="$downloads/valegram-stripped-$p/$apk"
	[ -f "$copy" ] || { echo "no build from $p at $copy" >&2; exit 1; }
	digest=$(sha256sum "$copy" | cut -d' ' -f1)
	echo "$digest  $copy"
	if [ -z "$agreed" ]; then
		agreed=$digest
		cp "$copy" "$out/$apk"
	elif [ "$digest" != "$agreed" ]; then
		echo "the builders disagree: $p produced $digest, the others produced $agreed" >&2
		exit 1
	fi
done

printf '%s  %s\n' "$agreed" "$apk" > "$out/$apk.sha256"
