package com.flowlink.tv

import android.animation.ObjectAnimator
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var web: WebView
    private lateinit var status: TextView
    private lateinit var blackout: View
    private val handler = Handler(Looper.getMainLooper())
    private var sleepRunnable: Runnable? = null
    private lateinit var pairing: PairingClient

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webViewClient = object : WebViewClient() {
                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                    android.util.Log.e("FlowLinkNet", "${request?.url} -> ${error?.description}")
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(message: android.webkit.ConsoleMessage?): Boolean {
                    android.util.Log.e("FlowLinkJS", "${message?.message()} @ ${message?.sourceId()}:${message?.lineNumber()}")
                    return true
                }
            }
            visibility = View.GONE
        }
        root.addView(web, FrameLayout.LayoutParams(-1, -1))

        // Tela de pareamento: código grande e fino, estilo minimalista.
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

        setContentView(root)
        // Origem https: o YouTube recusa embed a partir de file:// (erro 153).
        val playerHtml = assets.open("player.html").bufferedReader().use { it.readText() }
        web.loadDataWithBaseURL("https://flowlink.local/", playerHtml, "text/html", "utf-8", null)

        pairing = PairingClient(
            onCode = { code -> runOnUiThread { status.text = screenText("\nCódigo: $code") } },
            onPaired = { runOnUiThread { showPlayer("Controle pareado") } },
            onCommand = { cmd -> runOnUiThread { handleCommand(cmd) } },
            onStatus = { s -> runOnUiThread { if (!web.isShown) status.text = screenText(s) } },
        )
        pairing.start()
        UpdateManager.checkAndPrompt(this, BuildConfig.VERSION_NAME)
    }

    /** Tela de estado: "FlowLink" grande em cima e a mensagem abaixo, menor. */
    private fun screenText(sub: String): CharSequence {
        val title = "FlowLink"
        val full = "$title\n$sub"
        return android.text.SpannableString(full).apply {
            setSpan(android.text.style.RelativeSizeSpan(3.2f), 0, title.length, 0)
            setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, title.length, 0)
        }
    }

    private fun showPlayer(message: String) {
        status.text = message
        status.visibility = View.GONE
        web.visibility = View.VISIBLE
    }

    /** Comandos vindos do celular: "player" (fila e controles), "sleep", "fade", "fade_in". */
    private fun handleCommand(cmd: JSONObject) {
        when (cmd.optString("type")) {
            "player" -> {
                cancelSleep()
                if (web.visibility != View.VISIBLE) showPlayer("")
                // A página do player recebe o JSON inteiro e decide pela "action".
                web.evaluateJavascript("window.fl.handle(${JSONObject.quote(cmd.toString())})", null)
            }
            "sleep" -> scheduleSleep(cmd.optLong("minutes", 30L))
            "fade" -> fadeToBlack(cmd.optLong("durationMs", 4000L))
            "fade_in" -> fadeIn(cmd.optLong("durationMs", 2000L))
        }
    }

    /** Sleep timer: escurece a tela e para a reprodução ao final do tempo. */
    private fun scheduleSleep(minutes: Long) {
        cancelSleep()
        sleepRunnable = Runnable {
            fadeToBlack(8000L)
            handler.postDelayed({ web.loadUrl("about:blank") }, 8000L)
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

    /** Controle remoto da TV: play/pause, próxima e anterior controlam a fila. */
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        val action = when (keyCode) {
            android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            android.view.KeyEvent.KEYCODE_DPAD_CENTER,
            android.view.KeyEvent.KEYCODE_ENTER -> "toggle"
            android.view.KeyEvent.KEYCODE_MEDIA_NEXT,
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> "next"
            android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> "prev"
            else -> null
        }
        if (action == null) return super.onKeyDown(keyCode, event)
        web.evaluateJavascript("window.fl.handle(${JSONObject.quote("{\"action\":\"$action\"}")})", null)
        return true
    }

    override fun onDestroy() {

        cancelSleep()
        pairing.stop()
        web.destroy()
        super.onDestroy()
    }
}
