#!/bin/sh
# Prints the WebView class that looks up its host app's installer. See docs/IDENTITY.md.
set -eu

apk=${1:?usage: Tools/webview-host-class.sh <WebView or TrichromeLibrary APK>}
sdk=${ANDROID_HOME:?set ANDROID_HOME}
dexdump=$(ls "$sdk"/build-tools/*/dexdump | sort -V | tail -n 1)
[ -x "$dexdump" ] || { echo "no dexdump under $sdk/build-tools" >&2; exit 1; }
dir=$(mktemp -d)
trap 'rm -rf "$dir"' EXIT

unzip -q "$apk" 'classes*.dex' -d "$dir"
for dex in "$dir"/classes*.dex; do
	"$dexdump" -d "$dex" > "$dir/dump"
	LC_ALL=C awk '
		/Class descriptor/ { class = $4 }
		/invoke-.*PackageManager;\.getInstallerPackageName:/ { found[class] = 1 }
		END { for (c in found) print c }' "$dir/dump"
done
