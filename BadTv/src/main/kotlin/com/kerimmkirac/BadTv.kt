package com.kerimmkirac

import android.util.Log
import org.jsoup.nodes.Element
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import com.lagradost.cloudstream3.LoadResponse.Companion.addActors
import com.lagradost.cloudstream3.LoadResponse.Companion.addTrailer
import java.net.URI
import java.net.URLEncoder

class BadTv : MainAPI() {
    override var mainUrl              = "https://www.badtv.net"
    override var name                 = "BadTv"
    override val hasMainPage          = true
    override var lang                 = "tr"
    override val hasQuickSearch       = false
    override val supportedTypes       = setOf(TvType.NSFW)
    override val vpnStatus            = VPNStatus.MightBeNeeded

    override val mainPage = mainPageOf(
        "${mainUrl}/moa"           to "Tüm Videolar",
        "${mainUrl}/dats/anne"     to "Üvey Anne",
        "${mainUrl}/dats/kuzenler" to "Kuzen",
        "${mainUrl}/dats/esmer"    to "Esmer",
        "${mainUrl}/dats/milf"     to "Milf",
        "${mainUrl}/dats/yenge"    to "Yenge",
        "${mainUrl}/dats/amator-1" to "Amatör"
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val url      = if (page <= 1) request.data else "${request.data.trimEnd('/')}/page/$page"
        val document = app.get(url).document
        val home     = document.select("div.item-video").mapNotNull { it.toMainPageResult() }

        return newHomePageResponse(
            list = HomePageList(
                name               = request.name,
                list               = home,
                isHorizontalImages = true
            ),
            hasNext = home.isNotEmpty()
        )
    }

    private fun Element.toMainPageResult(): SearchResponse? {
        val anchor = selectFirst("a.clip-link") ?: return null
        val href   = fixUrlNull(anchor.attr("href")) ?: return null
        val title  = anchor.attr("title").trim().ifEmpty { return null }
        val poster = fixUrlNull(selectFirst("img")?.attr("src"))

        return newMovieSearchResponse(title, "$href|$poster", TvType.NSFW) {
            posterUrl = poster
        }
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val results      = mutableListOf<SearchResponse>()
        val encodedQuery = URLEncoder.encode(query, "UTF-8")

        for (page in 1..3) {
            val document    = app.get("$mainUrl/page/$page/?s=$encodedQuery").document
            val pageResults = document.select("div.item-video").mapNotNull { it.toSearchResult() }

            if (pageResults.isEmpty()) break

            results.addAll(pageResults)
        }

        return results
    }

    private fun Element.toSearchResult(): SearchResponse? {
        val anchor = selectFirst("a.clip-link") ?: return null
        val href   = fixUrlNull(anchor.attr("href")) ?: return null
        val title  = anchor.attr("title").trim().ifEmpty { return null }
        val poster = fixUrlNull(selectFirst("img")?.attr("src"))

        return newMovieSearchResponse(title, "$href|$poster", TvType.NSFW) {
            posterUrl = poster
        }
    }

    override suspend fun quickSearch(query: String): List<SearchResponse> = search(query)

    override suspend fun load(data: String): LoadResponse? {
    val (url, poster) = data.split("|").let {
        it[0] to it.getOrNull(1)
    }

    val doc = app.get(url).document

    val title = doc.selectFirst("h1.entry-title")?.text()?.trim() ?: return null
    val description = doc.selectFirst("div.entry-content")?.text()?.trim()
    val tags = doc.select("div#extras a").map { it.text().trim() }

    val realPoster = poster?.takeIf { it.isNotBlank() && it != "null" } ?: fixUrlNull(doc.selectFirst("img.wp-post-image")?.attr("src"))

    val recommendations = doc.select("div.related-posts div.item-video")
        .mapNotNull { it.toRecommendationResult() }

    return newMovieLoadResponse(title, data, TvType.NSFW, data) {
        this.posterUrl = realPoster
        this.plot = description
        this.tags = tags
        this.recommendations = recommendations
    }
}


    private fun Element.toRecommendationResult(): SearchResponse? {
        val aTag   = selectFirst("a.clip-link") ?: return null
        val href   = fixUrlNull(aTag.attr("href")) ?: return null
        val title  = aTag.attr("title").trim().ifEmpty { return null }
        val poster = fixUrlNull(selectFirst("img")?.attr("src"))

        return newMovieSearchResponse(title, "$href|$poster", TvType.NSFW) {
            posterUrl = poster
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val url = data.split("|")[0]
        val document = app.get(url).document

        val iframeSrc = document.selectFirst("div.screen iframe")?.attr("src")?.trim()?.ifEmpty { return false } ?: return false
        val iframeUri = URI(iframeSrc)
        val iframeHost = "${iframeUri.scheme}://${iframeUri.host}"

        val hash = Regex("/pb/([^/]+)\\.html").find(iframeSrc)?.groupValues?.get(1)
            ?: Regex("vid=([^&]+)").find(iframeSrc)?.groupValues?.get(1)
            ?: return false

        val postData = mapOf(
            "vid" to hash,
            "alternative" to "ankacdn",
            "ord" to "0"
        )

        val response = app.post(
            url = "$iframeHost/player/ajax_sources.php",
            data = postData,
            headers = mapOf(
                "X-Requested-With" to "XMLHttpRequest",
                "Referer" to iframeSrc,
                "Origin" to iframeHost,
                "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
            )
        )

        val jsonResponse = response.parsedSafe<VideoResponse>()

        if (jsonResponse?.status == "true" && jsonResponse.source?.isNotEmpty() == true) {
            jsonResponse.source.forEach { source ->
                callback.invoke(
                    newExtractorLink(
                        source = name,
                        name   = name,
                        url    = fixUrl(source.file),
                        type   = ExtractorLinkType.VIDEO
                    ) {
                        this.referer = "$iframeHost/"
                    }
                )
            }
            return true
        }
        Log.d("BadTv", "kaynak bulunamadı")
        return false
    }
    
    data class VideoResponse(
        val source: List<VideoSource>? = null,
        val status: String? = null,
        val iframe: String? = null,
        val download: String? = null,
        val order: Int? = null,
        val image: String? = null,
        val alternative: String? = null
    )
    
    data class VideoSource(
        val file: String,
        val label: String,
        val type: String
    )
}