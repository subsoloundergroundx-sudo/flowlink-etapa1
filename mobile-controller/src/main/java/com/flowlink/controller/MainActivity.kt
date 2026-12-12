package com.flowlink.controller

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var pairing: PairingClient
    private lateinit var status: TextView
    private var pendingLink: String? = null
    private var paired = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            gravity = Gravity.CENTER
            text = "FlowLink\nDigite o código da TV"
        }
        val codeInput = EditText(this).apply {
            hint = "Código de 4 dígitos"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val connect = Button(this).apply {
            text = "Parear"
            setOnClickListener { pairing.join(codeInput.text.toString().trim()) }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            setPadding(48, 48, 48, 48)
            addView(status)
            addView(codeInput)
            addView(connect)
        }
        setContentView(root)

        pairing = PairingClient(
            onJoined = {
                runOnUiThread {
                    paired = true
                    status.text = "FlowLink\nPareado com a TV"
                    pendingLink?.let { sendLink(it); pendingLink = null }
                }
            },
            onMessage = { },
            onStatus = { s -> runOnUiThread { if (!paired) status.text = "FlowLink\n$s" } },
        )

        handleShare(intent)
        UpdateManager.checkAndPrompt(this, BuildConfig.VERSION_NAME)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /** Link recebido pelo "Compartilhar" de SoundCloud, YouTube, Bandcamp etc. */
    private fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        val url = Regex("https?://\\S+").find(text)?.value ?: return
        if (paired) sendLink(url) else pendingLink = url
        status.text = "FlowLink\nLink recebido"
    }

    private fun sendLink(url: String) {
        val platform = Platform.fromUrl(url)
        status.setTextColor(platform.accent)
        val ok = pairing.send(JSONObject().put("type", "play_link").put("url", url))
        status.text = if (ok) "FlowLink\n${platform.label}: enviado para a TV" else "FlowLink\nSem conexão com a TV"
    }

    override fun onDestroy() {
        pairing.disconnect()
        super.onDestroy()
    }
}
