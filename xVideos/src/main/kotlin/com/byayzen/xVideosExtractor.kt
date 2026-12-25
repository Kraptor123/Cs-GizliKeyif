package com.byayzen

import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.utils.ExtractorApi
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newExtractorLink

open class xVideosExtractor : ExtractorApi() {
    override val name = "XVideos"
    override val mainUrl = "https://www.xvideos.com"
    override val requiresReferer = false

    override suspend fun getUrl(
        url: String,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
        val document = app.get(url).text


        val hlsRegex = Regex("""html5player\.setVideoHLS\(['"]([^'"]+)['"]""")
        val hlsUrl = hlsRegex.find(document)?.groupValues?.get(1)

        if (hlsUrl != null) {
            callback(
                newExtractorLink(
                    source = this.name,
                    name = this.name,
                    url = hlsUrl,
                    type = ExtractorLinkType.M3U8
                ) {
                    this.referer = "$mainUrl/"
                }
            )
            return
        }

        // HLS yoksa dogrudan MP4 linkleri
        var found = false
        listOf("High" to Qualities.P720.value, "Low" to Qualities.P360.value).forEach { (key, quality) ->
            val mp4Url = Regex("""html5player\.setVideoUrl$key\(['"]([^'"]+)['"]""").find(document)?.groupValues?.get(1) ?: return@forEach
            found = true
            callback(
                newExtractorLink(
                    source = this.name,
                    name = "${this.name} $key",
                    url = mp4Url,
                    type = ExtractorLinkType.VIDEO
                ) {
                    this.referer = "$mainUrl/"
                    this.quality = quality
                }
            )
        }
        if (found) return

        // AI videolarinda setVideo cagrisi yok; ld+json VideoObject icindeki mp4 kullanilir.
        val ldJson = Regex("""<script type="application/ld\+json">(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(document).map { it.groupValues[1] }.firstOrNull { it.contains("VideoObject") }
        val ldMp4 = ldJson?.let { Regex("\"contentUrl\"\\s*:\\s*\"([^\"]+)\"").find(it)?.groupValues?.get(1) }
        if (ldMp4 != null) {
            callback(
                newExtractorLink(
                    source = this.name,
                    name = this.name,
                    url = ldMp4,
                    type = ExtractorLinkType.VIDEO
                ) {
                    this.referer = "$mainUrl/"
                    this.quality = if (ldMp4.contains("_hd")) Qualities.P720.value else Qualities.P360.value
                }
            )
        }
    }
}