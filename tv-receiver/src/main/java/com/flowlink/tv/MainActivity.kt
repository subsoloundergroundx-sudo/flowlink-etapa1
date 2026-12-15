package com.flowlink.tv

import android.animation.ObjectAnimator
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.graphics.Typeface
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var playerHost: FrameLayout
    private lateinit var native: NativePlayer
    private lateinit var status: TextView
    private lateinit var blackout: View
    private val handler = Handler(Looper.getMainLooper())
    private var sleepRunnable: Runnable? = null
    private lateinit var pairing: PairingClient

    override fun onResume() {
        super.onResume()
        UpdateManager.resumePending(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        // Player nativo: capa, título e fila (sem interface de terceiros).
        playerHost = FrameLayout(this).apply { visibility = View.GONE }
        root.addView(playerHost, FrameLayout.LayoutParams(-1, -1))
        native = NativePlayer(playerHost)

        // Tela de pareamento: "FlowLink" grande e o código embaixo.
        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 20f
            gravity = Gravity.CENTER
            text = screenText("conectando...")
        }
        root.addView(status, FrameLayout.LayoutParams(-1, -1))

        // Overlay de fade-to-black: controla a opacidade sem desligar a TV.
        blackout = View(this).apply {
            setBackgroundColor(Color.BLACK)
            alpha = 0f
        }
        root.addView(blackout, FrameLayout.LayoutParams(-1, -1))

        // Painel de resultados da busca (aparece por cima do player por um minuto).
        results = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 20f
            setBackgroundColor(0xCC000000.toInt())
            setPadding(40, 28, 40, 28)
            visibility = View.GONE
        }
        root.addView(results, FrameLayout.LayoutParams(-1, -2).apply { gravity = android.view.Gravity.BOTTOM })

        // Mantém o FlowLink como player em primeiro plano, para a TV não abrir o player dela por cima.
        androidx.core.content.ContextCompat.startForegroundService(this, android.content.Intent(this, PlaybackService::class.java))

        setContentView(root)

        pairing = PairingClient(
            onCode = { code -> runOnUiThread { status.text = screenText("\nCódigo: $code") } },
            onPaired = { runOnUiThread { showPlayer() } },
            onCommand = { cmd -> runOnUiThread { handleCommand(cmd) } },
            onStatus = { s -> runOnUiThread { if (playerHost.visibility != View.VISIBLE) status.text = screenText(s) } },
        )
        pairing.start()
        handler.post(progressTick)
        UpdateManager.checkAndPrompt(this, BuildConfig.VERSION_NAME)
    }

    private lateinit var results: TextView
    private val hideResults = Runnable { results.visibility = View.GONE }

    // A cada segundo manda o progresso ao celular, para a barra ficar igual à da TV.
    private val progressTick = object : Runnable {
        override fun run() {
            if (this@MainActivity::native.isInitialized) {
                runCatching { pairing.sendToPhone(native.snapshot()) }
            }
            handler.postDelayed(this, 1000L)
        }
    }

    private fun showResults(text: String) {
        results.text = text
        results.visibility = View.VISIBLE
        handler.removeCallbacks(hideResults)
        handler.postDelayed(hideResults, 60_000L)
    }

    /** Pesquisa pedida pelo celular: mostra os resultados na TV e devolve a lista ao celular. */
    private fun runSearch(cmd: JSONObject) {
        val query = cmd.optString("query").trim()
        val platform = cmd.optString("platform", "youtube")
        if (query.isBlank()) return
        showResults("Buscando \"$query\" em $platform...")
        Thread {
            try {
                val items = MediaResolver.search(query, platform)
                val text = if (items.isEmpty()) "Nenhum resultado para \"$query\""
                    else items.take(8).mapIndexed { i, it -> "${i + 1}. ${it.title}" + (if (it.uploader.isNotBlank()) " — ${it.uploader}" else "") }.joinToString("\n")
                val arr = JSONArray()
                items.forEach { arr.put(JSONObject().put("title", it.title).put("url", it.url).put("uploader", it.uploader)) }
                runOnUiThread { showResults(text) }
                pairing.sendToPhone(JSONObject().put("type", "search_results").put("platform", platform).put("query", query).put("items", arr))
            } catch (e: Exception) {
                android.util.Log.e("FlowLinkNet", "busca falhou: $query ($platform)", e)
                runOnUiThread { showResults("Erro na busca ($platform): ${e.message ?: e.javaClass.simpleName}") }
                pairing.sendToPhone(JSONObject().put("type", "search_results").put("platform", platform).put("query", query).put("error", e.message ?: "erro"))
            }
        }.start()
    }

    /** Tela de estado: "FlowLink" grande em cima e a mensagem abaixo, menor. */
    private fun screenText(sub: String): CharSequence {
        val title = "FlowLink"
        val full = "$title\n$sub"
        return SpannableString(full).apply {
            setSpan(RelativeSizeSpan(3.2f), 0, title.length, 0)
            setSpan(StyleSpan(Typeface.BOLD), 0, title.length, 0)
        }
    }

    private fun showPlayer() {
        status.visibility = View.GONE
        playerHost.visibility = View.VISIBLE
    }

    /** Comandos vindos do celular: "player" (fila e controles), "sleep", "fade", "fade_in". */
    private fun handleCommand(cmd: JSONObject) {
        when (cmd.optString("type")) {
            "player" -> {
                cancelSleep()
                showPlayer()
                routePlayer(cmd)
            }
            "search" -> runSearch(cmd)
            "sleep" -> scheduleSleep(cmd.optLong("minutes", 30L))
            "fade" -> fadeToBlack(cmd.optLong("durationMs", 4000L))
            "fade_in" -> fadeIn(cmd.optLong("durationMs", 2000L))
        }
    }

    private fun routePlayer(cmd: JSONObject) {
        when (cmd.optString("action")) {
            "set_queue" -> {
                val arr: JSONArray = cmd.optJSONArray("items") ?: JSONArray()
                val urls = (0 until arr.length()).map { arr.getJSONObject(it).optString("url") }.filter { it.isNotBlank() }
                native.setQueue(urls, cmd.optBoolean("shuffle", false))
            }
            "seek" -> native.seekTo(cmd.optLong("pos", 0L))
            "play_now" -> cmd.optJSONObject("item")?.optString("url")?.takeIf { it.isNotBlank() }?.let { native.playNow(it) }
            "add" -> cmd.optJSONObject("item")?.optString("url")?.takeIf { it.isNotBlank() }?.let { native.add(it) }
            "next" -> native.next()
            "prev" -> native.prev()
            "toggle", "play", "pause" -> native.toggle()
            "clear" -> native.clear()
        }
    }

    /** Sleep timer: escurece a tela e para a reprodução ao final do tempo. */
    private fun scheduleSleep(minutes: Long) {
        cancelSleep()
        sleepRunnable = Runnable {
            fadeToBlack(8000L)
            handler.postDelayed({ native.clear() }, 8000L)
        }
        handler.postDelayed(sleepRunnable!!, minutes * 60_000L)
    }

    private fun cancelSleep() {
        sleepRunnable?.let { handler.removeCallbacks(it) }
        sleepRunnable = null
    }

    /** Fade-to-black: overlay preto ganha opacidade suavemente, sem desligar a TV. */
    private fun fadeToBlack(durationMs: Long) {
        ObjectAnimator.ofFloat(blackout, View.ALPHA, blackout.alpha, 1f).apply {
            duration = durationMs
            start()
        }
    }

    private fun fadeIn(durationMs: Long) {
        ObjectAnimator.ofFloat(blackout, View.ALPHA, blackout.alpha, 0f).apply {
            duration = durationMs
            start()
        }
    }

    /** Controle remoto da TV: play/pause, próxima e anterior controlam a fila nativa. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> native.toggle()
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_DPAD_RIGHT -> native.next()
            KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_DPAD_LEFT -> native.prev()
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    override fun onDestroy() {
        cancelSleep()
        pairing.stop()
        native.release()
        super.onDestroy()
    }
}
