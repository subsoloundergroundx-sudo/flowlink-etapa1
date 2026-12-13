package com.flowlink.tv

import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import java.util.concurrent.TimeUnit

/** Busca as páginas para a raspagem (mesma função do downloader do NewPipe, via OkHttp). */
class FlowDownloader : Downloader() {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    override fun execute(request: Request): Response {
        val builder = okhttp3.Request.Builder().url(request.url())
        request.headers().forEach { (name, values) ->
            values.forEach { builder.addHeader(name, it) }
        }
        val body = request.dataToSend()?.let { bytes -> bytes.toRequestBody(null, 0, bytes.size) }
        builder.method(request.httpMethod(), body)

        client.newCall(builder.build()).execute().use { res ->
            return Response(
                res.code,
                res.message,
                res.headers.toMultimap(),
                res.body?.string() ?: "",
                res.request.url.toString(),
            )
        }
    }
}
