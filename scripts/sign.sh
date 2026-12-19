#!/usr/bin/env bash
# Use a mesma senha para o arquivo PKCS12 e para a chave.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${KEYSTORE:?Informe o arquivo PKCS12}" "${STORE_PASS_FILE:?Informe o arquivo de senha}" "${KEY_ALIAS:?Informe o alias}"
tools="${ANDROID_HOME:?Informe o Android SDK}/build-tools/35.0.0"
mkdir -p dist
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
for module in phone app; do
  name=3dantas-Android.apk
  if [[ $module == app ]]; then name=3dantas-WearOS.apk; fi
  src="$module/build/outputs/apk/release/$module-release-unsigned.apk"
  "$tools/zipalign" -P 16 -f 4 "$src" "$work/aligned.apk"
  "$tools/apksigner" sign --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" \
    --ks-pass "file:$STORE_PASS_FILE" --v4-signing-enabled false --out "$work/$name" "$work/aligned.apk"
  "$tools/zipalign" -c -P 16 4 "$work/$name"
  "$tools/apksigner" verify --verbose --print-certs "$work/$name" > "$work/$module.cert"
  grep 'certificate SHA-256 digest:' "$work/$module.cert" > "$work/$module.sha"
  "$tools/aapt" dump badging "$work/$name" > "$work/$module.manifest"
  grep -F "package: name='br.com.gdantas.monitor'" "$work/$module.manifest" | cut -d"'" -f1-6 > "$work/$module.id"
  if grep -q 'application-debuggable' "$work/$module.manifest"; then exit 1; fi
done
cmp "$work/app.id" "$work/phone.id"
cmp "$work/app.sha" "$work/phone.sha"
cat "$work/app.id" "$work/app.sha"
cp "$work"/3dantas-*.apk oma/3dantas.owl dist/
cd dist
shasum -a 256 3dantas-Android.apk 3dantas-WearOS.apk 3dantas.owl > SHA256SUMS
shasum -a 256 -c SHA256SUMS
