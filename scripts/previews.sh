#!/usr/bin/env bash
# Execute após os testes Robolectric, sempre com dados fictícios.
set -euo pipefail
cd "$(dirname "$0")/.."
for screen in request; do
    cp "phone/build/phone-preview/$screen.png" "docs/assets/phone-$screen.png"
done
for screen in home methods paired; do
    cp "app/build/watch-preview/$screen.png" "docs/assets/watch-$screen.png"
done
cp phone/build/phone-preview/phone.png docs/assets/phone-login.png
cp phone/build/phone-preview/monitor.png docs/assets/phone-dashboard.png
cp app/build/watch-preview/monitor.png docs/assets/watch-printing.png
cp app/build/watch-preview/tile-round.png app/src/main/res/drawable-round/preview.png
cp app/build/watch-preview/tile.png app/src/main/res/drawable/preview.png
