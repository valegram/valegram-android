#!/bin/sh
set -eu

digest=$(printf '%s' "${1:-}" | tr '[:upper:]' '[:lower:]')
printf '%s' "$digest" | grep -Eq '^[0-9a-f]{64}$' || {
	echo "usage: ci/match-record.sh <sha256 hex>" >&2
	exit 2
}

for f in repro/*/stripped.sha256; do
	[ -f "$f" ] || continue
	if grep -qiF "$digest" "$f"; then
		dirname "$f"
		exit 0
	fi
done

echo "no record under repro/ lists $digest" >&2
for f in repro/*/stripped.sha256; do
	[ -f "$f" ] && echo "  on record: $(cat "$f")" >&2
done
exit 1
