package com.flowlink.controller

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Cliente WebSocket do celular. Entra numa sala pelo código exibido na TV
 * e envia comandos (links, play, pause, volume...) para ela.
 */
class PairingClient(
    private val onJoined: () -> Unit,
    private val onMessage: (JSONObject) -> Unit,
    private val onStatus: (String) -> Unit,
) {
    private val http = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .build()
    private var socket: WebSocket? = null

    fun join(code: String) {
        disconnect()
        onStatus("conectando")
        val request = Request.Builder().url(BuildConfig.SERVER_URL).build()
        socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(JSONObject().put("type", "join").put("code", code).toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val msg = JSONObject(text)
                when (msg.optString("type")) {
                    "joined" -> { onStatus("pareado"); onJoined() }
                    "relay" -> onMessage(msg.getJSONObject("payload"))
                    "peer_disconnected" -> onStatus("TV desconectada")
                    "error" -> onStatus("erro: ${msg.optString("error")}")
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onStatus("falha na conexão")
            }
        })
    }

    /** Envia um comando (ex.: {"type":"play_link","url":"..."}) para a TV. */
    fun send(command: JSONObject): Boolean {
        return socket?.send(command.toString()) ?: false
    }

    fun disconnect() {
        socket?.close(1000, "celular desconectou")
        socket = null
    }
}
