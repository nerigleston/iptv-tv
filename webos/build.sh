#!/bin/bash
# Empacota o Telvo para TVs LG (webOS) a partir do mesmo código do Tizen (tizen/app).
#   ./build.sh          build de loja (sem preset): webos/build/app.telvo.tv_*.ipk
#   ./build.sh casa     inclui tizen/app/js/preset.js (só para testar em TV própria)
# Instalar numa TV em Developer Mode: pnpm --package=@webos-tools/cli dlx ares-install -d <tv> build/*.ipk
set -e
cd "$(dirname "$0")"
rm -rf build stage && mkdir -p build stage
cp -r ../tizen/app/. stage/
rm -f stage/config.xml stage/js/preset.example.js
if [ "$1" != casa ] || [ ! -f ../tizen/app/js/preset.js ]; then echo 'window.TELVO_PRESET = [];' > stage/js/preset.js; fi
# webapis.js só existe na Samsung
sed -i '' '/\$WEBAPIS/d' stage/index.html
cp appinfo.json stage/
sips -z 80 80 ../tizen/app/icon.png --out stage/icon.png >/dev/null
sips -z 130 130 ../tizen/app/icon.png --out stage/largeIcon.png >/dev/null
pnpm --package=@webos-tools/cli dlx ares-package stage -o build
rm -rf stage
ls build/*.ipk
