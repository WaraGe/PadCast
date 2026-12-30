#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:?Set ANDROID_HOME}}"
bt="$sdk/build-tools/35.0.0"
jar="$sdk/platforms/android-35/android.jar"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work"/{classes,dex,assets} build
cp docs/ZXING-LICENSE.txt "$work/assets/"
zxing=${ZXING_JAR:-build/core-3.5.3.jar}
verify_zxing() {
  echo "8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82  $1" | sha256sum -c -
}
if [[ ! -f "$zxing" ]]; then
  curl --fail --location --silent --show-error --retry 3 --retry-max-time 60 \
    --connect-timeout 10 --max-time 45 \
    https://repo.maven.apache.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar -o "$work/core.jar"
  verify_zxing "$work/core.jar"
  mv "$work/core.jar" "$zxing"
else
  verify_zxing "$zxing"
fi
"$bt/aapt2" compile --dir res -o "$work/res.zip"
"$bt/aapt2" link --manifest AndroidManifest.xml -I "$jar" --java "$work" -A "$work/assets" -o "$work/base.apk" "$work/res.zip"
if [[ -n ${ECJ:-} ]]; then compiler=(java -jar "$ECJ" -1.8 -proc:none); else compiler=(javac --release 8); fi
"${compiler[@]}" -encoding UTF-8 -cp "$jar:$zxing" -d "$work/classes" src/dev/warage/padcast/*.java "$work/dev/warage/padcast/R.java"
"$bt/d8" --release --lib "$jar" --min-api 28 --output "$work/dex" "$zxing" $(find "$work/classes" -name '*.class')
(cd "$work/dex" && zip -q "$work/base.apk" classes.dex)
"$bt/zipalign" -f -p 4 "$work/base.apk" build/PadCast-unsigned.apk
