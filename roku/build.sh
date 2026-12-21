#!/bin/bash
# Empacota e instala o Telvo na Roku (sideload pelo modo desenvolvedor).
#   ./build.sh <ip-da-roku>   build de casa (com preset.brs) e instala na TV
#   ./build.sh cliente        build sem conta embutida: só gera build/Telvo-Roku.zip
# Senha do modo desenvolvedor: ROKU_PASS=... ou o arquivo ~/.local/share/telvo-roku/senha
set -e
cd "$(dirname "$0")"
ALVO=${1:?uso: ./build.sh <ip-da-roku> | cliente}
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
cp -R manifest source components images "$TMP/"
if [ "$ALVO" = cliente ]; then
  cp preset.example.brs "$TMP/components/preset.brs"
else
  [ -f components/preset.brs ] || cp preset.example.brs components/preset.brs
fi
mkdir -p build && rm -f build/Telvo-Roku.zip
(cd "$TMP" && zip -qr -X - . -x '.*' '*/.*') > build/Telvo-Roku.zip
echo "Pacote: roku/build/Telvo-Roku.zip ($(du -h build/Telvo-Roku.zip | cut -f1))"
[ "$ALVO" = cliente ] && exit 0

SENHA=${ROKU_PASS:-$(cat "$HOME/.local/share/telvo-roku/senha" 2>/dev/null || true)}
[ -n "$SENHA" ] || { echo "Falta a senha do modo desenvolvedor (ROKU_PASS=...)"; exit 1; }
RESP=$(curl -s -m 120 --digest -u "rokudev:$SENHA" -F "mysubmit=Install" -F "archive=@build/Telvo-Roku.zip" "http://$ALVO/plugin_install")
echo "$RESP" | grep -oE "Install Success|Identical to previous version|Install Failure[^<]*|Unauthorized" | head -1
curl -s -m 5 -X POST "http://$ALVO:8060/launch/dev" >/dev/null && echo "Telvo aberto na Roku"
