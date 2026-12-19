#!/bin/sh
# Mesmos JARs de run.sh. Usa a API 35 apenas para resolver os tipos Android.
set -eu
sdk="${ANDROID_HOME:?Configure ANDROID_HOME}/platforms/android-35/android.jar"
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
here=$(dirname "$0")
src="$here/../../shared/src/main/java/br/com/gdantas/watch"
cp="$1:$2:$sdk"
javac --release 8 -Xlint:-options -cp "$cp" -d "$out" \
    "$src/Reports.java" "$src/Reading.java" "$src/Session.java" \
    "$here/../../app/src/main/java/br/com/gdantas/watch/PrintAlerts.java" "$here/PrintAlertsTest.java"
java -ea -cp "$out:$cp" br.com.gdantas.watch.PrintAlertsTest
