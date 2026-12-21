# Telvo para Roku

App nativo (BrightScript + SceneGraph). Mesmo fluxo do Telvo Tizen: Início, TV ao vivo
(grupos, canais, favoritos, zapping), Filmes, Séries (temporadas/episódios) e
"Continuar assistindo". A conta é Xtream (servidor, usuário e senha) ou link M3U.

## Instalar na TV de casa

1. Na Roku, no controle: **Home 3x, Cima 2x, Direita, Esquerda, Direita, Esquerda, Direita**.
   Aceite, crie a senha do modo desenvolvedor e anote o IP que aparece.
2. Salve a senha em `~/.local/share/telvo-roku/senha` (ou use `ROKU_PASS=...`).
3. `./build.sh 192.168.0.X` — empacota com `components/preset.brs` (conta de casa,
   fora do git; modelo em `preset.example.brs`), instala e abre o app.

## Pacote para cliente

`./build.sh cliente` gera `build/Telvo-Roku.zip` sem conta embutida: no primeiro uso o
app pede servidor, usuário e senha. Passo a passo do cliente em `INSTALAR.md`.

## Controle

- Início: ◀ ▶ escolhe, OK abre, ✱ atualiza a lista ou troca de conta.
- TV ao vivo: ▲▼ troca de canal, OK abre a lista, ✱ favorita, ▶ mostra o canal.
- Filmes/Séries: ◀ volta para as categorias; o player usa a barra nativa da Roku.
