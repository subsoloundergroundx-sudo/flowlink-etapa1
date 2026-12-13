package com.flowlink.tv

import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.StreamInfo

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

    /** Uma faixa avulsa (vídeo, música ou álbum/faixa do Bandcamp). */
    fun resolveTrack(url: String, platform: String): Track {
        ensureInit()
        val info = StreamInfo.getInfo(url)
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
        val info = PlaylistInfo.getInfo(url)
        return info.relatedItems.mapNotNull { it.url }
    }
}
