#!/bin/bash
# Empacota e instala o Telvo na TV Samsung. Uso: ./build.sh [ip-da-tv]
set -e
cd "$(dirname "$0")"
TV=${1:-192.168.0.6}
DATA=$HOME/.local/share/telvo-tizen-data   # certificados (guardar! updates precisam dele)
[ -f app/js/preset.js ] || cp app/js/preset.example.js app/js/preset.js
rm -rf build && mkdir -p build && chmod 777 build
docker run --rm --platform linux/amd64 -v "$PWD/app:/src:ro" -v "$PWD/build:/out" -v "$DATA:/home/tizen/tizen-studio-data" telvo-tizen-cli bash -c "
set -e
if [ ! -f ~/tizen-studio-data/keystore/author/telvo.p12 ]; then
  tizen certificate -a telvo -p telvo1234 -c BR -n Telvo -f telvo
  tizen security-profiles add -n telvo -a ~/tizen-studio-data/keystore/author/telvo.p12 -p telvo1234
fi
cp -r /src /tmp/app && rm -f /tmp/app/js/preset.example.js
tizen cli-config "profiles.path=/home/tizen/tizen-studio-data/profile/profiles.xml" >/dev/null
tizen package -t wgt -s telvo -- /tmp/app
cp /tmp/app/*.wgt /out/Telvo.wgt
sdb connect $TV >/dev/null; sleep 1
tizen install -n Telvo.wgt -s $TV:26101 -- /out | tail -3
true
"
curl -s -m 5 -X POST http://$TV:8001/api/v2/applications/TelvoTV001.Telvo >/dev/null && echo "Telvo aberto na TV"
