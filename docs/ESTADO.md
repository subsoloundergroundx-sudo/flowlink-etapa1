# FlowLink: estado do projeto (atualizado em 13/12/2026)

Repositório: https://github.com/subsoloundergroundx-sudo/flowlink-etapa1 (branch main)
Pasta local: C:\Users\Administrator\FlowLink
Chaves de assinatura (fora do repo): C:\Users\Administrator\FlowLink-secrets (release.jks + github-secrets.txt)

## Dispositivos (instalação por ADB via Wi-Fi depuração)
- TV: nome "Sala de estar", PHILIPS 4K SMART TV PH, Android 14, IP 192.168.1.4:5555
- Celular: nome "Redmi Note 13", Redmi 23129RA5FL, Android 15, IP 192.168.1.2:5555
- Comandos: `adb connect 192.168.1.4:5555` e `adb connect 192.168.1.2:5555`; depois `adb -s <IP:5555> install -r <apk>`.

## Regras de trabalho (obrigatórias)
- Compilação só pelo GitHub Actions. Nada de build local com Gradle. Push na main gera APK de teste; tag `v*` publica a Release, que é o que o app usa para atualizar.
- Assinatura: os Secrets já estão cadastrados (ANDROID_KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD). A CI assina as APKs com o mesmo release.jks. Sem a mesma assinatura o Android recusa a atualização.
- Cada commit ou compilação: registrar neste arquivo o que foi feito, o que não foi feito, os problemas e o que falta.
- Depois de cada compilação, instalar nas duas máquinas por ADB Wi-Fi para o usuário testar, e aguardar o relato.
- Quando uma conversa nova começar: ler este arquivo antes de agir.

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

## Atualização automática (EM CORREÇÃO, não funciona ainda)
Sintoma relatado: TV e celular não recebem a atualização; o processo fica parado mesmo com "fonte desconhecida" ativada.
Causas identificadas no código (UpdateManager.kt, nas duas apps):
- Erros de download e de instalação eram engolidos em silêncio (catch vazio). Agora aparecem em toast.
- Ao pedir a permissão de fonte desconhecida, o app voltava sem retomar a instalação. Agora guarda o APK pendente e retoma no onResume (commit desta etapa, v0.3.4).
- As Releases antigas saíam sem assinatura, e o Android recusa atualizar com assinatura diferente. Resolvido com os Secrets (pendência 4).
Ainda a validar: instalação via ACTION_VIEW em Android TV (pode precisar de PackageInstaller).
Testar: depois de instalar a v0.3.4 por ADB, pressionar "Atualizar" quando houver release mais nova e relatar o que aparece na tela.
Status (13/12/2026, 17h30) — ATUALIZAÇÃO AUTOMÁTICA FUNCIONANDO:
- Celular: 0.3.5 -> 0.3.6 pelo próprio app (diálogo "Quer atualizar esse app?" do sistema apareceu e a instalação concluiu).
- TV: instalada 0.3.6 via ADB (push + pm install -r). Ao abrir, mostra "Já está na versão mais recente (0.3.6)": a checagem na API do GitHub funciona na TV.
- Os toasts de "Verificando atualização..." devem ser removidos depois do teste (diagnóstico).
- Pendente: testar o ciclo com uma release mais nova (v0.3.7) para ver o diálogo "Nova versão" aparecer na TV.
- Pasta "Merchandising" não encontrada no repo, em docs/, nem nas issues/branches. Aguardando o usuário indicar onde está.

## Busca e links (v0.4.0, 14/12/2026)
- Busca pelo celular (caixa de pesquisa + botões YouTube, SoundCloud, Bandcamp). Os resultados aparecem no celular e também na TV (painel embaixo da tela, 60 s). Tocar um resultado adiciona à fila.
- NewPipeExtractor atualizado de v0.24.2 para v0.27.1.
- Logs do player com tag `FlowLinkNet` (busca e falhas de faixa/playlist).
- Testado (ponta a ponta, ADB): pareamento, busca no SoundCloud ("lofi") com 8+ resultados na TV, resultado tocado com áudio ativo na TV (AudioTrack started, uid do com.flowlink.tv).
- NÃO testado ainda: colar um link de PLAYLIST do SoundCloud na caixa de link e ver se a fila toca a primeira faixa. Se falhar: `adb -s 192.168.1.4:5555 logcat -d -s FlowLinkNet:E`.
- Protocolo: a TV manda `search_results` pelo servidor (relay), e o celular desembrulha duas camadas de relay.

## Tocar agora (v0.4.1, 14/12/2026)
- Implementado: `play_now` na TV (NativePlayer.playNow: entra logo depois da faixa atual e troca na hora) e botão "Tocar agora" no celular (caixa de link e resultados da busca).
- Instalado na TV e no celular (0.4.1).
- Teste ADB, uma rodada: pareamento ok, resultado do YouTube selecionado, processo da TV vivo. Mas sem áudio ativo na TV depois, sem logs FlowLinkNet, e a busca do SoundCloud não retornou resultados no celular nessa rodada (na rodada anterior retornou).
- BUG CONFIRMADO (14/12/2026): ao trocar uma faixa com "Tocar agora" enquanto outra já toca, o app da TV some. O topo da tela vira `com.google.android.tv.inputplayer/.player.PassthroughPlayerActivity` (player do próprio Google TV), que fecha o FlowLink. Não é crash (sem FATAL) nem sessão de mídia (o app não usa MediaSession). A primeira faixa, quando nada tocava, funcionou com áudio ativo.
- Próximo passo para tentar: rodar o player como serviço em primeiro plano com notificação (MediaPlaybackService), para a TV tratar o app como player ativo, e não deixar o sistema abrir o player dele por cima. Confirmar antes com o usuário, porque é mudança estrutural.
- Problema de ADB: a lista de dispositivos ficou vazia quando o usuário mexeu na depuração Wi-Fi. `adb connect 192.168.1.4:5555` e `adb connect 192.168.1.2:5555` resolveram.
- Atenção: a TV às vezes perde o foco para o player do Google TV (com.google.android.tv.inputplayer) e fecha o app. Se acontecer de novo, investigar.

## Relato do usuário (14/12/2026, depois da v0.4.2)
- Funcionou: a faixa do Bandcamp tocou pela busca.
- NÃO funciona: a fila não avança para a próxima faixa (Bandcamp tocou e não passou). Um link de música do SoundCloud colocado na fila também não tocou.
- Ao sair do app e voltar para o HDMI, a música continua tocando em segundo plano (ok, esperado com o serviço em primeiro plano).
- Pedido: notificação na barra do Android (controle de reprodução pelo celular).
- Pedido: sincronização em tempo real do progresso entre celular e TV. Avançar/voltar no celular move a TV, e a TV informa o progresso para o celular. Pausar/tocar nos dois lados.
- PlaybackService (v0.4.2) já está no ar: o topo da tela da TV ficou no próprio FlowLink (MainActivity) durante a troca de faixa, sem o PassthroughPlayerActivity. Sinal positivo, mas sem áudio confirmado nessa rodada.

Plano:
1. Fila: investigar o avanço automático (STATE_ENDED) e a resolução de link SoundCloud na fila (ver logs FlowLinkNet após adicionar).
2. Notificação com controles: MediaSession ou notificação com ações (play/pause/próxima/anterior) no PlaybackService, e no celular uma notificação do FlowLink.
3. Sincronização: TV envia progresso (posição, duração, estado) pelo servidor a cada ~1 s; celular envia seek/play/pause; TV aplica.

## v0.5.0 (14/12/2026)
- Instalada na TV e no celular (0.5.0).
- Fila: erro no player ou link que não resolve agora pula para a próxima faixa (antes travava).
- Sincronização: a TV manda progresso (pos, dur, playing, title) a cada 1 s pelo servidor; o celular mostra a barra e o tempo, e arrastar a barra envia `seek` para a TV (ação `seek` com `pos` em ms).
- Notificação do Android (canal flowlink_ctrl) com Anterior, Tocar/Pausar e Próxima. Confirmada na lista de notificações do celular.
- Não confirmado: o relógio/barra do celular em uma leitura mostrou 0:00 / 0:00 e em outra não apareceu. Validar tocando uma faixa e olhando o tempo andar; validar arrastar a barra.
- Pendente: SoundCloud colocado na fila não tocou (ainda não investigado com o log novo); reconectar o celular e a TV se o IP mudar.

## v0.5.1 (14/12/2026)
- Instalada na TV e no celular (0.5.1).
- Pré-carregamento: a próxima faixa da fila é resolvida em segundo plano, para a troca ser instantânea.
- Visual do celular: botões escuros com relevo (topo claro, base escura, borda preta), inspirado na interface Xperia.
- SoundCloud na fila: AINDA NÃO DIAGNOSTICADO. O teste de hoje não rodou (o celular estava no Instagram). Próximo: com o FlowLink aberto e pareado, colar o link e ler `logcat -s FlowLinkNet`.
- Observação: a TV mostra o PassthroughPlayerActivity do Google TV por cima em alguns momentos; o app continua vivo (mesmo PID).

## Pendências (ordem sugerida)
1. Confirmar que o player nativo toca YouTube, SoundCloud e Bandcamp.
2. Repetição da mesma música ao trocar de faixa. Corrigido no player nativo (commit 9466a5f: resoluções antigas são descartadas). Aguardando teste do usuário.
3. Fila visual: capas em grade ou lista, reordenar faixas, adicionar na frente, aleatório. Pedido pelo usuário, ainda não feito.
4. [FEITO em 13/12/2026] Secrets cadastrados no GitHub. A CI assina as APKs.
5. Atualização automática na TV e no celular: em correção (ver seção acima).
6. Sleep timer e fade-to-black: testar na TV.
7. Playlist de músicas locais do celular (exige servidor de mídia): não iniciado.
8. Crossfade: possível agora no player nativo (ExoPlayer), ainda não feito.

## Observações
- NewPipeExtractor raspa o YouTube, o que viola os termos de uso e quebra quando o site muda. Atualizar a biblioteca quando quebrar.
- O usuário quer ação direta, sem pedir permissão a cada passo. Commit e push direto na main; tag para release.
- Evitar comandos PowerShell longos (travam acima de ~4 minutos). Usar Start-Sleep de até 180s.
- O usuário prefere respostas curtas e práticas, em português.
