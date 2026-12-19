#!/bin/sh
# Recebe um JAR local do org.json do Android. Não baixa dependências.
set -eu
: "${1:?Informe o caminho do JAR android-json}"
jar=$(cd "$(dirname "$1")" && pwd)/$(basename "$1")
cd "$(dirname "$0")/../.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
javac -Xlint:-options --release 8 -cp "$jar" -d "$out" \
  shared/src/main/java/br/com/gdantas/watch/CloudClient.java tests/cloud/CloudClientTest.java
java -cp "$out:$jar" br.com.gdantas.watch.CloudClientTest
