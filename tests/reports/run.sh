#!/bin/sh
# Uso: sh tests/reports/run.sh /caminho/paho-1.2.5.jar /caminho/android-json.jar
# org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5
# com.vaadin.external.google:android-json:0.0.20131108.vaadin1
set -eu
test "$#" -eq 2 && test -r "$1" && test -r "$2" || {
    echo 'Indique os arquivos locais do Paho e do Android JSON.' >&2
    exit 2
}
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
here=$(dirname "$0")
javac --release 8 -Xlint:-options -cp "$1:$2" -d "$out" \
    "$here/../../shared/src/main/java/br/com/gdantas/watch/Reports.java" "$here/ReportsTest.java" "$here/ReadingTest.java" "$here/../../shared/src/main/java/br/com/gdantas/watch/Reading.java"
java -cp "$out:$1:$2" br.com.gdantas.watch.ReportsTest
java -ea -cp "$out:$1:$2" br.com.gdantas.watch.ReadingTest
