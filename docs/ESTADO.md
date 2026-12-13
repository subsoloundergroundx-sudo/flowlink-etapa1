# FlowLink: estado do projeto (atualizado em 13/12/2026)

Repositório: https://github.com/subsoloundergroundx-sudo/flowlink-etapa1 (branch main)
Pasta local: C:\Users\Administrator\FlowLink
Chaves de assinatura (fora do repo): C:\Users\Administrator\FlowLink-secrets (release.jks + github-secrets.txt)

## Arquitetura
- Dois apps no mesmo repo:
  - tv-receiver: TV Philips 4K (ADB 192.168.1.4:5555). Player nativo.
  - mobile-controller: celular Redmi (ADB 192.168.1.2:5555). Controle e fila.
- Pareamento: WebSocket no Render, wss://flowlink-etapa1.onrender.com (plano Free, dorme após inatividade, primeira conexão ~50s). Código em server/index.js.
- Celular envia comandos {type:"player", action:...} pelo servidor; TV recebe e executa.
- TV: MediaResolver (NewPipeExtractor v0.24.2) lê links de YouTube, SoundCloud e Bandcamp; FlowDownloader (OkHttp) faz as requisições; NativePlayer (Media3 ExoPlayer) toca o áudio com capa, título e barra de progresso na cor da plataforma.
- Celular: resolve o embed do Bandcamp (og:video) e envia a fila já com a plataforma.
- Atualização direta: UpdateManager consulta GitHub Releases em cada app.
- player.html (WebView) ficou obsoleto: a TV não o usa mais.

## Protocolo (celular -> TV)
{type:"player", action}: set_queue (items [{platform,url,embed}], shuffle), add (item), next, prev, toggle, play, pause, clear.
{type:"sleep"|"fade"|"fade_in"}.

## Build e release
- CI em .github/workflows/release.yml. Push na main gera artefato. Tag v* publica Release.
- Gradle 8.10 baixado no CI; gera o wrapper; compila com ./gradlew.
- APKs da Release saem SEM assinatura (Secrets do GitHub ainda não cadastrados).
- Instalação: baixa o APK da Release, assina com uber-apk-signer.jar + release.jks e instala por ADB.
- Na TV, `adb install` às vezes falha sem motivo. Use `adb push` para /data/local/tmp e depois `pm install -r`, que funciona. Se o device ficar offline: `adb disconnect` e `adb connect`.

## Versões
- TV: 0.3.2 instalada. Celular: 0.1.5 instalada (controle antigo, confirmar compatibilidade).
- Último commit: 7b47302 (tag v0.3.2).

## Já funciona (confirmado pelo usuário)
- Pareamento pelo Render.
- Fila e controles enviados do celular chegam à TV.
- Correção da v0.2.0: window.fl passou a ser exposto, então os comandos executam.
- Controle remoto da TV mapeado para play/pause, próxima e anterior (v0.2.1, player nativo).

## Em teste na v0.3.2 (aguardando resultado do usuário)
- YouTube, SoundCloud e Bandcamp pelo player nativo.
- Bandcamp falhou nas versões anteriores. A v0.3.2 expande álbum/playlist e resolve links curtos.

## Pendências (ordem sugerida)
1. Confirmar que o player nativo toca YouTube, SoundCloud e Bandcamp. Se falhar: `adb -s 192.168.1.4:5555 logcat -d -s FlowLinkNet:E FlowLinkJS:E` e a linha de baixo da TV ("erro ao ler o link...").
2. Repetição da mesma música ao trocar de faixa. Corrigido no player nativo (commit 9466a5f: resoluções antigas são descartadas). Aguardando teste do usuário.
3. Fila visual: capas em grade ou lista, reordenar faixas, adicionar na frente, aleatório. Pedido pelo usuário, ainda não feito.
4. Cadastrar os Secrets no GitHub (ANDROID_KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD) para a atualização pelo app funcionar.
5. Sleep timer e fade-to-black: testar na TV.
6. Playlist de músicas locais do celular (exige servidor de mídia): não iniciado.
7. Crossfade: possível agora no player nativo (ExoPlayer), ainda não feito.

## Observações
- NewPipeExtractor raspa o YouTube, o que viola os termos de uso e quebra quando o site muda. Atualizar a biblioteca quando quebrar.
- O usuário quer ação direta, sem pedir permissão a cada passo. Commit e push direto na main; tag para release.
- Evitar comandos PowerShell longos (travam acima de ~4 minutos). Usar Start-Sleep de até 180s.
- O usuário prefere respostas curtas e práticas, em português.
