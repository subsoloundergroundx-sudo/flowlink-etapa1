package com.flowlink.tv

import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

/** Resultado de uma busca: título, link para tocar (vídeo, faixa ou playlist) e quem publicou. */
data class SearchItem(val title: String, val url: String, val uploader: String)

/** Uma faixa pronta para tocar: título, capa e o áudio direto da plataforma (sem anúncios). */
data class Track(
    val title: String,
    val sourceUrl: String,
    val audioUrl: String,
    val coverUrl: String?,
    val platform: String,
)

/** Lê links de YouTube, SoundCloud e Bandcamp com a raspagem do NewPipe. */
object MediaResolver {
    private var ready = false

    private fun ensureInit() {
        if (!ready) {
            NewPipe.init(FlowDownloader())
            ready = true
        }
    }

    /** Segue redirecionamentos de links curtos de compartilhamento (ex.: on.soundcloud.com). */
    private fun finalUrl(url: String): String = try {
        val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.requestMethod = "GET"
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.connect()
        val resolved = conn.url.toString()
        conn.disconnect()
        resolved
    } catch (_: Exception) { url }

    /** Uma faixa avulsa (vídeo, música ou álbum/faixa do Bandcamp). */
    fun resolveTrack(url: String, platform: String): Track {
        ensureInit()
        val info = StreamInfo.getInfo(finalUrl(url))
        val audio = info.audioStreams.maxByOrNull { it.averageBitrate }
            ?: throw IllegalStateException("sem stream de áudio")
        return Track(
            title = info.name ?: url,
            sourceUrl = url,
            audioUrl = audio.content,
            coverUrl = info.thumbnails.lastOrNull()?.url,
            platform = platform,
        )
    }

    /** Lista as URLs das faixas de uma playlist (YouTube, SoundCloud). */
    fun listPlaylist(url: String): List<String> {
        ensureInit()
        val info = PlaylistInfo.getInfo(finalUrl(url))
        return info.relatedItems.mapNotNull { it.url }
    }

    /** Busca no YouTube, SoundCloud ou Bandcamp pela raspagem do NewPipe. */
    fun search(query: String, platform: String): List<SearchItem> {
        ensureInit()
        val service = when (platform) {
            "soundcloud" -> ServiceList.SoundCloud
            "bandcamp" -> ServiceList.Bandcamp
            else -> ServiceList.YouTube
        }
        val handler = service.searchQHFactory.fromQuery(query, emptyList(), "")
        val info = SearchInfo.getInfo(service, handler)
        return info.relatedItems.mapNotNull { item ->
            when (item) {
                is StreamInfoItem -> SearchItem(item.name ?: "", item.url ?: return@mapNotNull null, item.uploaderName ?: "")
                is PlaylistInfoItem -> SearchItem(item.name ?: "", item.url ?: return@mapNotNull null, item.uploaderName ?: "")
                else -> null
            }
        }.take(15)
    }
}
