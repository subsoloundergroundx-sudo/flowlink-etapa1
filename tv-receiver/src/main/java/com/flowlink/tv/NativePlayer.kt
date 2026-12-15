package com.flowlink.tv

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import java.net.URL
import java.util.concurrent.Executors

/**
 * Player nativo da TV: resolve os links com o NewPipe, toca o áudio com ExoPlayer
 * e mostra capa, título e fila em uma tela própria (sem interface do YouTube).
 */
class NativePlayer(private val host: FrameLayout) {
    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private val queue = mutableListOf<String>()     // URLs de origem, em ordem
    private val tracks = mutableListOf<Track>()     // faixas já resolvidas
    private var index = -1
    private var shuffle = false
    // Geração da troca de faixa: resultados de resolução antigos são descartados,
    // evitando que uma faixa anterior toque por cima da atual ou gere repetição.
    private var gen = 0
    // Faixas já resolvidas antecipadamente (próxima da fila).
    private val prefetched = java.util.concurrent.ConcurrentHashMap<String, Track>()
    // Geração da última faixa que chegou a aparecer (para o limite de carregamento).
    private var loadedGen = -1

    private val exo: ExoPlayer = ExoPlayer.Builder(host.context).build().apply {
        addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) next()
            }
            // Erro no áudio (link expirou, faixa indisponível): registra e pula, sem travar a fila.
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                android.util.Log.e("FlowLinkNet", "erro do player: ${error.errorCodeName}", error)
                sub.text = "erro ao tocar: ${error.errorCodeName}. pulando..."
                ui.postDelayed({ next() }, 2500)
            }
        })
    }

    private val cover = ImageView(host.context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        alpha = 0.9f
    }
    private val title = TextView(host.context).apply {
        setTextColor(Color.WHITE); textSize = 40f; gravity = Gravity.START
    }
    private val sub = TextView(host.context).apply {
        setTextColor(Color.parseColor("#B0B0B0")); textSize = 22f
    }
    private val nextLine = TextView(host.context).apply {
        setTextColor(Color.parseColor("#808080")); textSize = 18f
    }
    private val fade = View(host.context).apply { setBackgroundColor(Color.TRANSPARENT) }
    // Barra de progresso fininha, na cor da plataforma (azul Bandcamp, laranja SoundCloud, vermelho YouTube).
    private val progress = View(host.context).apply { pivotX = 0f }
    private var accent = Color.parseColor("#8E8E93")
    private val tick = object : Runnable {
        override fun run() {
            val d = exo.duration
            if (d > 0) progress.scaleX = exo.currentPosition.toFloat() / d
            ui.postDelayed(this, 500)
        }
    }

    init {
        host.removeAllViews()
        host.setBackgroundColor(Color.BLACK)
        host.addView(cover, FrameLayout.LayoutParams(-1, -1))
        host.addView(fade, FrameLayout.LayoutParams(-1, -1))
        val info = LinearLayout(host.context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(72, 0, 72, 60)
            addView(title); addView(sub); addView(nextLine)
        }
        host.addView(info, FrameLayout.LayoutParams(-1, -1, Gravity.BOTTOM))
        host.addView(progress, FrameLayout.LayoutParams(-1, 6, Gravity.BOTTOM))
        ui.post(tick)
        showIdle()
    }

    private fun showIdle() {
        title.text = "FlowLink"
        sub.text = "fila vazia"
        nextLine.text = ""
        cover.setImageDrawable(null)
    }

    /** Recebe a fila do celular (já com a plataforma de cada link). */
    fun setQueue(urls: List<String>, shuffleOn: Boolean) {
        queue.clear(); tracks.clear(); index = -1
        shuffle = shuffleOn
        queue.addAll(if (shuffleOn) urls.shuffled() else urls)
        playAt(0)
    }

    fun add(url: String) {
        queue.add(url)
        if (index < 0) playAt(0)
    }

    fun next() {
        if (queue.isEmpty()) return
        playAt((index + 1) % queue.size)
    }

    /** Toca esta faixa agora: entra logo depois da atual na fila e troca imediatamente. */
    fun playNow(url: String) {
        android.util.Log.i("FlowLinkNet", "tocar agora: $url")
        if (queue.isEmpty() || index < 0) {
            queue.add(url)
            playAt(queue.size - 1)
        } else {
            val at = index + 1
            queue.add(at, url)
            playAt(at)
        }
    }

    fun prev() {
        if (queue.isEmpty()) return
        playAt((index - 1 + queue.size) % queue.size)
    }

    fun toggle() {
        if (exo.isPlaying) exo.pause() else exo.play()
    }

    /** Pausa quando o app sai da tela (ex.: entrada HDMI), para o áudio não tocar de fundo. */
    fun pauseIfPlaying() {
        if (exo.isPlaying) exo.pause()
    }

    fun clear() {
        gen++
        exo.stop(); queue.clear(); tracks.clear(); index = -1
        showIdle()
    }

    /** Resolve a próxima faixa em segundo plano, para a troca ser instantânea (sem esperar a rede). */
    private fun prefetchNext(i: Int) {
        val n = i + 1
        if (n >= queue.size) return
        val url = queue[n]
        if (prefetched.containsKey(url)) return
        val platform = Platform.fromUrl(url).key
        io.execute {
            try { prefetched[url] = MediaResolver.resolveTrack(url, platform) } catch (_: Exception) { }
        }
    }

    private fun playAt(i: Int) {
        if (i < 0 || i >= queue.size) return
        index = i
        val url = queue[i]
        val platform = Platform.fromUrl(url).key
        val myGen = ++gen
        sub.text = "carregando..."
        // Faixa que não carrega em 15 s (Bandcamp/SoundCloud lentos ou travados): pula, para a fila não parar.
        ui.postDelayed({
            if (myGen == gen && loadedGen != myGen) {
                sub.text = "demorou demais para carregar. pulando..."
                next()
            }
        }, 15_000L)
        io.execute {
            try {
                val track = prefetched.remove(url) ?: MediaResolver.resolveTrack(url, platform)
                val bitmap = track.coverUrl?.let { loadBitmap(it) }
                ui.post { if (myGen == gen) showTrack(track, bitmap, i) }
            } catch (e: Exception) {
                android.util.Log.e("FlowLinkNet", "faixa avulsa falhou, tentando playlist: $url", e)
                // Não é uma faixa avulsa: pode ser álbum ou playlist (Bandcamp, SoundCloud, YouTube).
                val expanded = try { MediaResolver.listPlaylist(url) } catch (pe: Exception) {
                    android.util.Log.e("FlowLinkNet", "playlist também falhou: $url", pe)
                    emptyList()
                }
                ui.post {
                    if (myGen != gen) return@post
                    if (expanded.isNotEmpty()) {
                        queue.removeAt(i)
                        queue.addAll(i, expanded)
                        playAt(i)
                    } else {
                        sub.text = "erro ao ler o link: ${e.message ?: e.javaClass.simpleName}. pulando..."
                        ui.postDelayed({ if (myGen == gen) next() }, 3000)
                    }
                }
            }
        }
    }

    /** Pula para uma posição (ms) da faixa atual, pedido pelo celular. */
    fun seekTo(ms: Long) {
        if (exo.duration > 0) exo.seekTo(ms.coerceIn(0L, exo.duration))
    }

    /** Estado atual, enviado ao celular a cada segundo para a barra de progresso ficar sincronizada. */
    fun snapshot(): org.json.JSONObject = org.json.JSONObject()
        .put("type", "progress")
        .put("pos", exo.currentPosition)
        .put("dur", if (exo.duration > 0) exo.duration else 0L)
        .put("playing", exo.isPlaying)
        .put("title", title.text.toString())
        .put("index", index)
        .put("size", queue.size)

    private fun showTrack(track: Track, bitmap: Bitmap?, i: Int) {
        loadedGen = gen
        prefetchNext(i)
        accent = Platform.fromUrl(track.sourceUrl).accent
        progress.setBackgroundColor(accent)
        fade.background = GradientDrawable(
            GradientDrawable.Orientation.BOTTOM_TOP,
            intArrayOf(Color.BLACK, Color.parseColor("#CC000000"), Color.TRANSPARENT),
        )
        cover.setImageBitmap(bitmap)
        title.text = track.title
        sub.text = Platform.fromUrl(track.sourceUrl).label
        sub.setTextColor(accent)
        nextLine.text = if (i + 1 < queue.size) "a seguir: ${Platform.fromUrl(queue[i + 1]).label}" else ""
        try {
            exo.setMediaItem(MediaItem.fromUri(track.audioUrl))
            exo.prepare()
            exo.play()
        } catch (e: Exception) {
            // Nunca derrubar o app por causa de uma faixa: registra e pula.
            android.util.Log.e("FlowLinkNet", "nao consegui montar a faixa: ${track.audioUrl}", e)
            sub.text = "erro ao tocar. pulando..."
            ui.postDelayed({ next() }, 2500)
        }
    }

    private fun loadBitmap(url: String): Bitmap? = try {
        URL(url).openStream().use { BitmapFactory.decodeStream(it) }
    } catch (_: Exception) { null }

    fun release() {
        exo.release()
        io.shutdown()
    }
}
