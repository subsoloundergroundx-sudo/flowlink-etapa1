package com.flowlink.tv

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Cliente WebSocket da TV. Cria uma sala no servidor, mostra o código
 * de pareamento e repassa comandos vindos do celular.
 */
class PairingClient(
    private val onCode: (String) -> Unit,
    private val onPaired: () -> Unit,
    private val onCommand: (JSONObject) -> Unit,
    private val onStatus: (String) -> Unit,
) {
    private val http = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .build()
    private var socket: WebSocket? = null

    fun start() {
        onStatus("conectando")
        val request = Request.Builder().url(BuildConfig.SERVER_URL).build()
        socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                onStatus("conectado")
                webSocket.send(JSONObject().put("type", "create").toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val msg = JSONObject(text)
                when (msg.optString("type")) {
                    "created" -> onCode(msg.getString("code"))
                    "paired" -> onPaired()
                    "relay" -> onCommand(msg.getJSONObject("payload"))
                    "peer_disconnected" -> onStatus("controle desconectado")
                    "error" -> onStatus("erro: ${msg.optString("error")}")
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                // Render free dorme após inatividade: a primeira conexão pode demorar.
                onStatus("reconectando...")
                webSocket.cancel()
                start()
            }
        })
    }

    /** Envia uma mensagem da TV para o celular pelo servidor (ex.: resultados de busca). */
    fun sendToPhone(payload: JSONObject) {
        socket?.send(JSONObject().put("type", "relay").put("payload", payload).toString())
    }

    fun stop() {
        socket?.close(1000, "tv encerrou")
        socket = null
    }
}
