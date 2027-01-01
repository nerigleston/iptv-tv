# IPTV para Google TV

Player de listas M3U para a TV TCL (Google TV), feito com Compose for TV e Media3.

## Build

O SSD_EXT é exFAT e o macOS cria arquivos `._*` nele, o que quebra o build do Android.
Por isso a saída do build e os caches ficam na imagem APFS `/Volumes/AndroidDev` (veja `build.gradle.kts` e `gradle.properties`).
(veja `build.gradle.kts` e `gradle.properties`).

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew assembleDebug
# APK: /Volumes/AndroidDev/builds/iptv-tv/_app/outputs/apk/debug/app-debug.apk
```

## Instalar na TV

1. Na TV, abra Configurações → Sistema → Sobre e clique 7× em "Build do sistema operacional".
2. Em Configurações → Sistema → Opções do desenvolvedor, ative a "Depuração USB".
3. No Mac, com a TV na mesma rede:

```bash
adb connect <IP-da-TV>:5555        # aceite o aviso que aparece na TV
adb install -r /Volumes/AndroidDev/builds/iptv-tv/_app/outputs/apk/debug/app-debug.apk
```

## Mandar a lista sem digitar no controle

```bash
adb shell "am start -n dev.neri.iptv/.MainActivity --es playlist_url 'http://servidor/lista.m3u'"
```

As aspas simples em volta da URL são necessárias quando ela tem `&`.

## Tipos de lista

- **Xtream Codes** (`get.php?username=…&password=…`): o app usa a API `player_api.php` em vez do M3U.
  Ao vivo, filmes e séries vêm separados por categoria, e os episódios só são buscados ao abrir a série.
  O guia vem do `get_short_epg` de cada canal. Use `output=ts` na URL para canais em MPEG-TS.
- **M3U comum**: separado pela URL (`/movie/`, `/series/`, extensão `.mp4`/`.mkv`) e pelo padrão `S01E02` no nome.
  O guia vem do `url-tvg` da lista ou da URL de EPG (XMLTV) configurada.

## Controles

- **Lista de canais:** OK toca na prévia, OK de novo abre a tela cheia, segurar OK favorita.
- **Tela cheia ao vivo:** ↑/↓ ou CH+/CH− trocam de canal, OK mostra as informações e Voltar sai da tela cheia.
- **Filmes e séries:** OK pausa ou continua, ←/→ voltam ou avançam 10 s e CH+/CH− passam para o próximo episódio ou voltam ao anterior.
- **Busca:** OK no campo abre o teclado; ↑/↓ saem do campo.

## Testes

```bash
./docker-build.sh testDebugUnitTest
```

Simulam as teclas do controle em todas as telas (Robolectric, com canais e filmes de exemplo) e conferem se o foco
chega aos botões e se Voltar funciona. Rode antes de publicar uma versão. Não testam a reprodução dos vídeos.

- `FocoTest`: foco entre o menu do topo e o conteúdo de cada aba.
- `AppTest`: demais telas, fileiras e players.
- `UpdateTest`: aviso de versão nova, download e abertura da instalação.

## Publicar o APK (instalação pelo app Downloader na TV)

```bash
# aumente versionCode e versionName em app/build.gradle.kts
./docker-build.sh testDebugUnitTest
./docker-build.sh assembleRelease
./publicar.sh
```

O `publicar.sh` grava a versão e o SHA-256 nos metadados do APK no S3. É por eles que o app (a partir da 2.1) descobre
que há versão nova e mostra o botão **Atualizar** na tela de perfis e em Configurações. Um `aws s3 cp` sem esses
metadados publica o arquivo, mas as TVs não ficam sabendo.

Na TV, no Downloader: `telvo.nerifilho.com.br/iptv.apk`. O bucket só libera leitura desse arquivo.

O release é assinado com a chave de debug (`~/.android/debug.keystore`). Se ela mudar,
a TV recusa a atualização e é preciso desinstalar o app antes (perdendo listas e recentes).
