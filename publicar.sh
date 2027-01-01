#!/usr/bin/env bash
# Publica saida-docker/app-release.apk em telvo.nerifilho.com.br/iptv.apk.
# A versão e o SHA-256 vão nos metadados: é por eles que o app sabe que há atualização (Updater.kt).
set -euo pipefail
cd "$(dirname "$0")"
APK=saida-docker/app-release.apk
URL=https://telvo.nerifilho.com.br/iptv.apk
CERT=9b558d0da0e667c33f75581c144cd91feaab955dcbc782ab39ad124d796ae52e

INFO=$(docker run --rm --platform linux/amd64 -v iptv-android-sdk:/sdk:ro -v "$PWD/saida-docker":/apk:ro eclipse-temurin:21-jdk \
  bash -c '/sdk/build-tools/37.0.0/aapt2 dump badging /apk/app-release.apk | grep ^package; /sdk/build-tools/37.0.0/apksigner verify --print-certs /apk/app-release.apk')
CODE=$(sed -n "s/.*versionCode='\([0-9]*\)'.*/\1/p" <<<"$INFO")
NAME=$(sed -n "s/.*versionName='\([^']*\)'.*/\1/p" <<<"$INFO")
SHA=$(shasum -a 256 "$APK" | cut -d' ' -f1)

grep -q "$CERT" <<<"$INFO" || { echo "Assinatura diferente da publicada: a TV recusaria a atualização."; exit 1; }
grep -q "versionCode = $CODE$" app/build.gradle.kts || { echo "O APK ($NAME) não é da versão do build.gradle.kts. Gere de novo."; exit 1; }
ATUAL=$(curl -sfI "$URL" | tr -d '\r' | sed -n 's/^x-amz-meta-version-code: //Ip')
if [ -n "$ATUAL" ] && [ "$CODE" -le "$ATUAL" ]; then echo "A versão publicada já é a $ATUAL: aumente o versionCode."; exit 1; fi

aws s3 cp "$APK" s3://neri-tv/iptv.apk --profile default --only-show-errors \
  --content-type application/vnd.android.package-archive --cache-control no-cache \
  --metadata "version-code=$CODE,version-name=$NAME,sha256=$SHA"
[ "$(curl -sf "$URL" | shasum -a 256 | cut -d' ' -f1)" = "$SHA" ] || { echo "O arquivo no ar não confere."; exit 1; }
echo "Publicada a versão $NAME ($CODE) em $URL"
