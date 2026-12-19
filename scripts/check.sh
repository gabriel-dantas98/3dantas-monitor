#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."
python3 scripts/validate.py
: "${ANDROID_HOME:?Defina ANDROID_HOME com o caminho do Android SDK.}"

# Para usar o cache local, defina GRADLE_FLAGS=--offline e JSON_JAR.
read -r -a flags <<< "--no-daemon ${GRADLE_FLAGS:-}"
./gradlew "${flags[@]}" \
    :app:testDebugUnitTest :phone:testDebugUnitTest \
    :app:lintDebug :phone:lintDebug :app:lintRelease :phone:lintRelease :app:assembleDebugAndroidTest \
    :app:assembleRelease :phone:assembleRelease

cache="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1"
paho=("$cache"/org.eclipse.paho/org.eclipse.paho.client.mqttv3/1.2.5/*/org.eclipse.paho.client.mqttv3-1.2.5.jar)
if [[ -z "${JSON_JAR:-}" ]]; then
    if [[ " ${GRADLE_FLAGS:-} " == *" --offline "* ]]; then
        echo 'Defina JSON_JAR com o caminho do android-json para rodar offline.' >&2
        exit 1
    fi
    tmp=$(mktemp -d)
    trap 'rm -rf "$tmp"' EXIT
    JSON_JAR="$tmp/android-json.jar"
    curl --fail --silent --show-error --retry 3 -o "$JSON_JAR" \
        https://repo.maven.apache.org/maven2/com/vaadin/external/google/android-json/0.0.20131108.vaadin1/android-json-0.0.20131108.vaadin1.jar
fi
printf '%s  %s\n' \
    59914287adac506a28d5e8172eed262a22605f3df4d426b9d92f41dae2448185 "${paho[0]}" \
    dfb7bae2f404cfe0b72b4d23944698cb716b7665171812a0a4d0f5926c0fac79 "$JSON_JAR" |
    shasum -a 256 --quiet --strict -c -

sh tests/cloud/test.sh "$JSON_JAR"
sh tests/reports/run.sh "${paho[0]}" "$JSON_JAR"
sh tests/reports/alerts.sh "${paho[0]}" "$JSON_JAR"
