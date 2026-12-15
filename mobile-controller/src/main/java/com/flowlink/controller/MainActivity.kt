package com.flowlink.controller

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var pairing: PairingClient
    private lateinit var status: TextView
    private lateinit var queueView: TextView
    private lateinit var resultsBox: LinearLayout

    // Progresso sincronizado com a TV: a barra segue a TV e o usuário pode arrastar para pular.
    private var lastDur = 0L
    private var seeking = false
    private var lastTitle = ""
    private var lastPlaying = false
    private val ctrlAction = "com.flowlink.controller.CTRL"
    private val ctrlChannel = "flowlink_ctrl"
    private val ctrlNotifId = 7

    private val seekBar: android.widget.SeekBar by lazy {
        android.widget.SeekBar(this).apply {
            max = 1000
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: android.widget.SeekBar, p: Int, fromUser: Boolean) {
                    if (fromUser) timeLabel.text = "${fmtTime(p * lastDur / 1000)} / ${fmtTime(lastDur)}"
                }
                override fun onStartTrackingTouch(sb: android.widget.SeekBar) { seeking = true }
                override fun onStopTrackingTouch(sb: android.widget.SeekBar) {
                    seeking = false
                    if (paired && lastDur > 0) {
                        pairing.send(JSONObject().put("type", "player").put("action", "seek").put("pos", sb.progress * lastDur / 1000))
                    }
                }
            })
        }
    }
    private val timeLabel: TextView by lazy {
        TextView(this).apply { setTextColor(Color.parseColor("#B0B0B0")); textSize = 14f }
    }

    private fun fmtTime(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

    /** Recebe o progresso da TV: atualiza a barra e a notificação. */
    private fun updateProgress(msg: JSONObject) {
        val pos = msg.optLong("pos"); val dur = msg.optLong("dur")
        lastDur = dur
        if (!seeking && dur > 0) seekBar.progress = (pos * 1000 / dur).toInt()
        timeLabel.text = "${fmtTime(pos)} / ${fmtTime(dur)}"
        val title = msg.optString("title"); val playing = msg.optBoolean("playing")
        if (title != lastTitle || playing != lastPlaying) {
            lastTitle = title; lastPlaying = playing
            showControlNotification(title, playing)
        }
    }

    /** Notificação da barra do Android com Anterior, Tocar/Pausar e Próxima. */
    private fun showControlNotification(title: String, playing: Boolean) {
        val nm = getSystemService(android.app.NotificationManager::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(android.app.NotificationChannel(ctrlChannel, "Controle", android.app.NotificationManager.IMPORTANCE_LOW))
        }
        fun act(icon: Int, label: String, cmd: String, req: Int): android.app.Notification.Action {
            val pi = android.app.PendingIntent.getBroadcast(
                this, req,
                Intent(ctrlAction).setPackage(packageName).putExtra("cmd", cmd),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return android.app.Notification.Action.Builder(icon, label, pi).build()
        }
        val builder = if (android.os.Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(this, ctrlChannel)
            else android.app.Notification.Builder(this)
        val n = builder
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(if (title.isBlank()) "FlowLink" else title)
            .setContentText(if (playing) "tocando na TV" else "pausado")
            .setOngoing(true)
            .addAction(act(android.R.drawable.ic_media_previous, "Anterior", "prev", 1))
            .addAction(act(if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (playing) "Pausar" else "Tocar", "toggle", 2))
            .addAction(act(android.R.drawable.ic_media_next, "Próxima", "next", 3))
            .build()
        nm.notify(ctrlNotifId, n)
    }

    private val ctrlReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: Intent) {
            val cmd = i.getStringExtra("cmd") ?: return
            if (paired) pairing.send(JSONObject().put("type", "player").put("action", cmd))
        }
    }

    /** Registra o receptor dos botões da notificação e pede permissão de notificação (Android 13+). */
    private fun setupControls() {
        val filter = android.content.IntentFilter(ctrlAction)
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            registerReceiver(ctrlReceiver, filter, android.content.Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(ctrlReceiver, filter)
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 42)
        }
    }
    private lateinit var shuffleBtn: Button
    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private val queue = mutableListOf<JSONObject>()
    private var shuffle = false
    private var paired = false

    override fun onResume() {
        super.onResume()
        UpdateManager.resumePending(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        status = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 16f; gravity = Gravity.CENTER
            text = "FlowLink\nDigite o código da TV"
        }
        queueView = TextView(this).apply {
            setTextColor(Color.parseColor("#BBBBBB")); textSize = 14f
            text = "Fila vazia"
        }
        val codeInput = EditText(this).apply {
            hint = "Código da TV"; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val linkInput = EditText(this).apply {
            hint = "Cole um link (YouTube, SoundCloud, Bandcamp)"
            setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
            inputType = InputType.TYPE_TEXT_VARIATION_URI
        }

        fun button(label: String, onClick: () -> Unit) = Button(this).apply {
            text = label
            setTextColor(Color.parseColor("#E6E6E6"))
            isAllCaps = false
            // Estilo escuro com relevo (inspirado na interface Xperia): topo mais claro, base escura, borda preta.
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#3A3E46"), Color.parseColor("#1C1E22"))).apply {
                cornerRadius = 14f
                setStroke(3, Color.parseColor("#000000"))
            }
            setOnClickListener { onClick() }
        }

        // Botão de uma plataforma: cor de destaque dela (topo claro, base escura), com relevo.
        fun platformButton(label: String, accent: String, dark: String, onClick: () -> Unit) = Button(this).apply {
            text = label
            setTextColor(Color.WHITE)
            isAllCaps = false
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor(accent), Color.parseColor(dark))).apply {
                cornerRadius = 14f
                setStroke(3, Color.parseColor("#000000"))
            }
            setOnClickListener { onClick() }
        }

        shuffleBtn = button("Aleatório: não") { toggleShuffle() }

        setupControls()
        val searchInput = EditText(this).apply {
            hint = "Pesquisar música ou vídeo"; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
        }
        resultsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(40, 40, 40, 40)
            addView(status)
            addView(seekBar)
            addView(timeLabel)
            addView(codeInput)
            addView(button("Parear") { pairing.join(codeInput.text.toString().trim()) })
            addView(linkInput)
            addView(button("Adicionar à fila") { addLink(linkInput.text.toString().trim()); linkInput.setText("") })
            addView(button("Tocar agora") { playNow(linkInput.text.toString().trim()); linkInput.setText("") })
            addView(searchInput)
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(platformButton("YouTube", "#FF0000", "#8B0000") { search("youtube", searchInput.text.toString().trim()) })
                addView(platformButton("SoundCloud", "#FF5500", "#7A2E00") { search("soundcloud", searchInput.text.toString().trim()) })
                addView(platformButton("Bandcamp", "#1DA0C3", "#0E5566") { search("bandcamp", searchInput.text.toString().trim()) })
            })
            addView(resultsBox)
            addView(ScrollView(this@MainActivity).apply { addView(queueView) })
            addView(button("Tocar fila") { sendQueue() })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(button("Anterior") { send("prev") })
                addView(button("Tocar") { send("play") })
                addView(button("Pausar") { send("pause") })
                addView(button("Próxima") { send("next") })
            })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(shuffleBtn)
                addView(button("Limpar") { clearQueue() })
            })
        }
        setContentView(ScrollView(this).apply { addView(root) })

        pairing = PairingClient(
            onJoined = { ui.post { paired = true; status.text = "FlowLink\nPareado com a TV"; sendQueue() } },
            onMessage = { raw ->
                // O servidor embrulha a mensagem da TV em outro "relay": desembrulha as duas camadas.
                val msg = if (raw.optString("type") == "relay") raw.optJSONObject("payload") ?: raw else raw
                if (msg.optString("type") == "search_results") ui.post { showSearchResults(msg) }
                if (msg.optString("type") == "progress") ui.post { updateProgress(msg) }
            },
            onStatus = { s -> ui.post { if (!paired) status.text = "FlowLink\n$s" } },
        )

        handleShare(intent)
        UpdateManager.checkAndPrompt(this, BuildConfig.VERSION_NAME)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /** Link recebido pelo "Compartilhar" de SoundCloud, YouTube ou Bandcamp. */
    private fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        val url = Regex("https?://\\S+").find(text)?.value ?: return
        addLink(url)
    }

    private fun addLink(url: String) {
        if (url.isBlank()) return
        val platform = Platform.fromUrl(url)
        if (platform == Platform.OTHER) { status.text = "FlowLink\nLink não suportado"; return }
        io.execute {
            val embed = if (platform == Platform.BANDCAMP) resolveBandcamp(url) else ""
            val item = JSONObject().put("platform", platform.key).put("url", url).put("embed", embed)
            ui.post {
                val wasEmpty = queue.isEmpty()
                queue.add(item)
                refreshQueue()
                // Fila vazia: manda tudo e a TV começa a tocar sem precisar apertar nada.
                if (paired && wasEmpty) sendQueue()
                else if (paired) send("add", item)
            }
        }
    }

    /** Bandcamp não tem API: o player embutido fica no og:video da página do álbum/faixa. */
    private fun resolveBandcamp(url: String): String {
        return try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000; conn.readTimeout = 10_000
            val html = conn.inputStream.bufferedReader().use { it.readText() }
            Regex("""og:video"\s+content="(https://bandcamp\.com/EmbeddedPlayer/[^"]+)"""")
                .find(html)?.groupValues?.get(1) ?: ""
        } catch (_: Exception) { "" }
    }

    /** Toca agora: a TV põe a faixa logo depois da atual e troca na hora (sem esperar a fila). */
    private fun playNow(url: String) {
        if (url.isBlank()) return
        val platform = Platform.fromUrl(url)
        if (platform == Platform.OTHER) { status.text = "FlowLink\nLink não suportado"; return }
        if (!paired) { status.text = "FlowLink\nPareie com a TV primeiro"; return }
        val item = JSONObject().put("platform", platform.key).put("url", url).put("embed", "")
        queue.add(item)
        refreshQueue()
        pairing.send(JSONObject().put("type", "player").put("action", "play_now").put("item", item))
    }

    /** Pede à TV uma pesquisa; a TV mostra os resultados e devolve a lista para cá. */
    private fun search(platform: String, query: String) {
        if (!paired) { status.text = "FlowLink\nPareie com a TV primeiro"; return }
        if (query.isBlank()) return
        resultsBox.removeAllViews()
        resultsBox.addView(TextView(this).apply { setTextColor(Color.WHITE); text = "Buscando \"$query\"..." })
        pairing.send(JSONObject().put("type", "search").put("query", query).put("platform", platform))
    }

    private fun showSearchResults(payload: JSONObject) {
        resultsBox.removeAllViews()
        val err = payload.optString("error")
        if (err.isNotBlank()) {
            resultsBox.addView(TextView(this).apply { setTextColor(Color.parseColor("#FF8888")); text = "Erro na busca: $err" })
            return
        }
        val arr = payload.optJSONArray("items") ?: JSONArray()
        if (arr.length() == 0) {
            resultsBox.addView(TextView(this).apply { setTextColor(Color.WHITE); text = "Nenhum resultado" })
            return
        }
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            val title = r.optString("title"); val uploader = r.optString("uploader"); val url = r.optString("url")
            resultsBox.addView(Button(this).apply {
                isAllCaps = false
                text = if (uploader.isNotBlank()) "$title — $uploader" else title
                setOnClickListener { playNow(url) }
            })
        }
    }

    private fun sendQueue() {
        if (!paired) { status.text = "FlowLink\nPareie com a TV primeiro"; return }
        val items = JSONArray().apply { queue.forEach { put(it) } }
        pairing.send(JSONObject().put("type", "player").put("action", "set_queue")
            .put("items", items).put("shuffle", shuffle))
    }

    private fun send(action: String, item: JSONObject? = null) {
        if (!paired) { status.text = "FlowLink\nPareie com a TV primeiro"; return }
        val cmd = JSONObject().put("type", "player").put("action", action)
        if (item != null) cmd.put("item", item)
        pairing.send(cmd)
    }

    private fun toggleShuffle() {
        shuffle = !shuffle
        shuffleBtn.text = if (shuffle) "Aleatório: sim" else "Aleatório: não"
        if (paired) pairing.send(JSONObject().put("type", "player").put("action", "shuffle").put("value", shuffle))
    }

    private fun clearQueue() {
        queue.clear()
        refreshQueue()
        send("clear")
    }

    private fun refreshQueue() {
        queueView.text = if (queue.isEmpty()) "Fila vazia" else
            queue.mapIndexed { i, it -> "${i + 1}. ${it.optString("platform")}: ${it.optString("url")}" }
                .joinToString("\n")
    }

    override fun onDestroy() {
        pairing.disconnect()
        super.onDestroy()
    }
}
