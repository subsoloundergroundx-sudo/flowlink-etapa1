package com.flowlink.controller

import android.graphics.Color

/** Plataforma detectada pelo link e a cor de destaque associada a ela. */
enum class Platform(val label: String, val accent: Int) {
    SOUNDCLOUD("SoundCloud", Color.parseColor("#FF5500")),
    BANDCAMP("Bandcamp", Color.parseColor("#1DA0C3")),
    YOUTUBE("YouTube", Color.parseColor("#FF0000")),
    OTHER("Link", Color.parseColor("#8E8E93"));

    val key: String get() = name.lowercase()

    companion object {
        fun fromUrl(url: String): Platform {
            val host = Regex("https?://([^/]+)").find(url)?.groupValues?.get(1)?.lowercase() ?: return OTHER
            return when {
                host.contains("soundcloud.com") -> SOUNDCLOUD
                host.contains("bandcamp.com") -> BANDCAMP
                host.contains("youtube.com") || host.contains("youtu.be") -> YOUTUBE
                else -> OTHER
            }
        }
    }
}
