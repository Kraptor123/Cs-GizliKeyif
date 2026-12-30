package com.byayzen

import com.lagradost.api.Log
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*

data class SavedVidsSource(
    val success: Boolean? = null,
    val type: String? = null,
    val src: String? = null
)

open class SavedVids(
    override var mainUrl: String = "https://worker5.savedvids.com"
) : ExtractorApi() {
    override var name = "SavedVids"
    override val requiresReferer = true

    companion object {
        val DOMAINS = listOf(
            "https://worker2.savedvids.com", "https://worker3.savedvids.com", "https://worker5.savedvids.com",
            "https://stream2.javhdz.today", "https://stream5.javhdz.today", "https://stream10.javhdz.today",
            "https://stream11.javhdz.today", "https://stream12.javhdz.today"
        )

        private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:144.0) Gecko/20100101 Firefox/144.0"
        private const val TAG = "gizlikeyif_SavedVids"
        private val TOKEN_REGEX = Regex("""[?&]p=([^&#]+)""")
    }

    override suspend fun getUrl(
        url: String,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
        val token = TOKEN_REGEX.find(url)?.groupValues?.get(1) ?: return
        val host = url.split("/").take(3).joinToString("/")
        val headers = mapOf("User-Agent" to UA, "Referer" to url)

        val source = app.get("$host/embed.php?json=1&next=0&p=$token", headers = headers)
            .parsedSafe<SavedVidsSource>()
            ?.takeIf { it.success == true && it.type == "streamhg" }
            ?.src

        if (source.isNullOrEmpty()) {
            Log.d(TAG, "kaynak alinamadi = $url")
            return
        }

        val playlist = "$host$source"
        Log.d(TAG, "playlist = $playlist")

        callback.invoke(
            newExtractorLink(name, name, playlist, ExtractorLinkType.M3U8) {
                this.referer = url
                this.headers = headers
            }
        )
    }
}
