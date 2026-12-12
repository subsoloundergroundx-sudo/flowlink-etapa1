# FlowLink: estado do projeto

Repositório: https://github.com/subsoloundergroundx-sudo/flowlink-etapa1 (branch main)
Pasta local: C:\Users\Administrator\FlowLink
Chaves de assinatura (fora do repo): C:\Users\Administrator\FlowLink-secrets

## Arquitetura
- Dois apps no mesmo repo: tv-receiver (TV Philips 4K, IP 192.168.1.4) e mobile-controller (celular Redmi, IP 192.168.1.2).
- Celular é o controle e dono da fila. TV é só receiver.
- Servidor WebSocket de pareamento em server/index.js (Node + ws). Hoje roda no PC em ws://192.168.1.6:8080 (só LAN).
- Render (URL pública) ainda NÃO foi publicado. Quando publicar, trocar SERVER_URL nos dois build.gradle.kts.
- Player da TV: tv-receiver/src/main/assets/player.html (YouTube IFrame API, SoundCloud Widget API, Bandcamp embed).
- Celular resolve o embed do Bandcamp lendo og:video da página.
- Atualização direta: UpdateManager em cada app consulta GitHub Releases (/releases/latest).

## Protocolo (celular -> servidor -> TV)
Mensagem {type:"player", action:...}. Ações: set_queue (items, shuffle), add (item), next, prev, play, pause, shuffle (value), clear, volume (value).
Sleep e fade: {type:"sleep"} ou {type:"fade"} ou {type:"fade_in"}.

## Build e release
- CI em .github/workflows/release.yml: push na main gera artefato; tag v* publica Release.
- Gradle 8.10 é baixado e gera o wrapper no CI.
- Os APKs da Release saem SEM assinatura porque os Secrets ainda não foram cadastrados no GitHub.
- Para instalar: baixa o APK da Release e assina localmente com uber-apk-signer.jar + release.jks (senha em github-secrets.txt).

## Estado atual (v0.1.4)
- Instalado nos dois aparelhos.
- Pareamento funciona (testado).
- Compartilhar link com a fila vazia deve fazer a TV tocar sozinha (corrigido em 0.1.4, ainda NÃO confirmado pelo usuário).
- NÃO testado: YouTube tocar dentro do WebView (pode bloquear), Bandcamp achar o embed, avanço automático.

## Pendências
1. Confirmar se a TV toca ao compartilhar (v0.1.4).
2. Publicar servidor no Render e trocar SERVER_URL.
3. Cadastrar os 4 Secrets no GitHub (ANDROID_KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD).
4. Sleep timer e fade-to-black: testar na TV.
5. Playlist de músicas locais do celular (exige servidor de mídia): não iniciado.
6. Crossfade: só possível em áudio próprio, não nas plataformas externas.
7. Design do celular: aguarda aprovação do usuário.

## Regras de trabalho com o usuário
- Usuário quer ação direta, sem análise longa. Commit e push direto na main.
- Evitar comandos PowerShell longos: o sistema trava quando passa de ~4 minutos.
