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
agreed_mapping=
agreed_symbols=

symbol_files() {
	python3 -c 'import sys, zipfile; print("\n".join(sorted(f"{i.CRC:08x} {i.file_size} {i.filename}" for i in zipfile.ZipFile(sys.argv[1]).infolist())))' "$1"
}

for p in $providers; do
	dir="$downloads/valegram-stripped-$p"
	for f in "$apk" mapping.txt.gz native-debug-symbols.zip; do
		[ -f "$dir/$f" ] || { echo "no $f from $p in $dir" >&2; exit 1; }
	done
	digest=$(sha256sum "$dir/$apk" | cut -d' ' -f1)
	mapping=$(sha256sum "$dir/mapping.txt.gz" | cut -d' ' -f1)
	symbols=$(symbol_files "$dir/native-debug-symbols.zip" | sha256sum | cut -d' ' -f1)
	echo "$digest  $dir/$apk"
	if [ -z "$agreed" ]; then
		agreed=$digest
		agreed_mapping=$mapping
		agreed_symbols=$symbols
		cp "$dir/$apk" "$dir/mapping.txt.gz" "$dir/native-debug-symbols.zip" "$out/"
	elif [ "$digest" != "$agreed" ]; then
		echo "the builders disagree: $p produced $digest, the others produced $agreed" >&2
		exit 1
	elif [ "$mapping" != "$agreed_mapping" ]; then
		echo "the builders disagree on mapping.txt.gz: $p produced $mapping" >&2
		exit 1
	elif [ "$symbols" != "$agreed_symbols" ]; then
		echo "the builders disagree on the files in native-debug-symbols.zip: $p differs" >&2
		exit 1
	fi
done

printf '%s  %s\n' "$agreed" "$apk" > "$out/$apk.sha256"
