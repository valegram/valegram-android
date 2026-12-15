#!/bin/sh
set -eu

[ -f Tools/apk-strip-signature.py ] || {
	echo "Tools/apk-strip-signature.py is missing: every builder strips the APK with it" >&2
	exit 1
}
ls repro/*/stripped.sha256 >/dev/null 2>&1 || {
	echo "no record under repro/ to compare against" >&2
	exit 1
}

sha256sum Tools/apk-strip-signature.py
cat ci/base-image.txt
