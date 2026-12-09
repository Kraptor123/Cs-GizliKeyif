package com.byayzen

import android.util.Log
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import com.lagradost.cloudstream3.network.CloudflareKiller
import java.net.URLEncoder

class XChina : MainAPI() {
    override var mainUrl              = "https://en.xchina.co"
    override var name                 = "XChina"
    override val hasMainPage          = true
    override var lang                 = "zh"
    override val hasQuickSearch       = false
    override val supportedTypes       = setOf(TvType.NSFW)
    override val vpnStatus            = VPNStatus.MightBeNeeded

    private val cloudflareKiller by lazy { CloudflareKiller() }

    private val pageHeaders = mapOf(
        "User-Agent"      to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
        "Referer"         to mainUrl,
        "Accept"          to "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,image/apng,*/*;q=0.8",
        "Accept-Language" to "zh-CN,zh;q=0.9,en;q=0.8"
    )

    override val mainPage = mainPageOf(
        "$mainUrl/video-series/4"  to "Censored JAV",
        "$mainUrl/video-series/5"  to "Uncensored JAV",
        "$mainUrl/video-series/21" to "Madou Media",
        "$mainUrl/video-series/8"  to "Banana Video",
        "$mainUrl/video-series/20" to "Tangxin Vlog",
        "$mainUrl/video-series/62" to "Model Photoshoot",
        "$mainUrl/video-series/44" to "Hot Dance",
        "$mainUrl/video-series/15" to "Faphouse",
        "$mainUrl/video-series/42" to "Jingdong Pictures",
        "$mainUrl/video-series/55" to "PANS"
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val url      = if (page <= 1) request.data else "${request.data.trimEnd('/')}/$page"
        val document = app.get(url, headers = pageHeaders, interceptor = cloudflareKiller).document
        val home     = document.select("div.grid a[href^='/video/'].group.block").mapNotNull { it.toSearchResult() }

        return newHomePageResponse(
            list    = HomePageList(
                name               = request.name,
                list               = home,
                isHorizontalImages = true
            ),
            hasNext = home.isNotEmpty()
        )
    }

    private fun Element.toSearchResult(): SearchResponse? {
        val href   = fixUrl(attr("href").ifEmpty { return null })
        val title  = selectFirst("span.line-clamp-2")?.text()?.trim()?.ifEmpty { null }
            ?: selectFirst("img")?.attr("alt")?.trim()?.ifEmpty { null }
            ?: return null
        val poster = fixUrlNull(selectFirst("img")?.attr("src")?.ifEmpty { null }
            ?: selectFirst("img")?.attr("data-src")?.ifEmpty { null })

        return newMovieSearchResponse(title, href, TvType.NSFW) {
            this.posterUrl     = poster
            this.posterHeaders = mapOf("Referer" to "$mainUrl/")
        }
    }

    private suspend fun fetchDocument(url: String): Document {
        val document = app.get(url, headers = pageHeaders, interceptor = cloudflareKiller).document
        val title    = document.title()
        if (title.contains("Just a moment") || title.contains("Attention Required")) {
            Log.d("XChina", "cloudflare challenge retry: $url")
            return app.get(url, headers = pageHeaders, interceptor = CloudflareKiller()).document
        }
        return document
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val url          = if (page <= 1) "$mainUrl/search?q=$encodedQuery&type=video" else "$mainUrl/search?q=$encodedQuery&type=video&page=$page"
        val document     = fetchDocument(url)
        var results      = document.select("div.grid a[href^='/video/'].group.block").mapNotNull { it.toSearchResult() }
        if (results.isEmpty()) {
            val allUrl      = if (page <= 1) "$mainUrl/search?q=$encodedQuery" else "$mainUrl/search?q=$encodedQuery&page=$page"
            val allDocument = fetchDocument(allUrl)
            results         = allDocument.select("div.grid a[href^='/video/'].group.block").mapNotNull { it.toSearchResult() } +
                allDocument.select("div.grid a[href^='/photo/'].group.block").mapNotNull { it.toSearchResult() }
        }
        Log.d("XChina", "query=$query results=${results.size}")
        return newSearchResponseList(results, results.isNotEmpty())
    }

    override suspend fun load(url: String): LoadResponse? {
        val document        = fetchDocument(url)
        val title           = document.selectFirst("h1")?.ownText()?.trim()?.ifEmpty { null }
            ?: document.selectFirst("h1")?.text()?.trim()?.ifEmpty { null }
            ?: document.selectFirst("meta[property=og:title]")?.attr("content")?.trim()?.ifEmpty { null }
            ?: return null
        val poster          = fixUrlNull(document.selectFirst("meta[property=og:image]")?.attr("content")?.ifEmpty { null }
            ?: document.selectFirst("div#video-player")?.attr("data-poster")?.ifEmpty { null })
        val tags            = document.select("a[href*='category'], a[href*='series']").map { it.text().trim() }.filter { it.isNotEmpty() }
        val recommendations = document.select("ul.space-y-3 a[href^='/video/']").mapNotNull { it.toSearchResult() }

        return newMovieLoadResponse(title, url, TvType.NSFW, url) {
            this.posterUrl       = poster
            this.tags            = tags
            this.recommendations = recommendations
            this.posterHeaders   = mapOf("Referer" to "$mainUrl/")
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val document  = fetchDocument(data)
        val dataSrc   = document.selectFirst("div#video-player")?.attr("data-src")?.ifEmpty { null }
            ?: Regex("""/hls/[^"\s]+?\.m3u8""").find(document.html())?.value
        if (dataSrc == null) {
            Log.d("XChina", "stream bulunamadı")
            return false
        }
        val streamUrl = fixUrl(dataSrc)

        callback.invoke(
            newExtractorLink(
                source  = name,
                name    = name,
                url     = streamUrl,
                type    = ExtractorLinkType.M3U8
            ) {
                this.referer = "$mainUrl/"
                val cfHeaders = cloudflareKiller.getCookieHeaders(mainUrl).associate { (k, v) -> k to v }
                val ua = if (cfHeaders.keys.any { it.equals("User-Agent", true) }) emptyMap()
                         else mapOf("User-Agent" to pageHeaders.getValue("User-Agent"))
                this.headers = mapOf(
                    "Origin"     to mainUrl,
                    "Referer"    to "$mainUrl/"
                ) + ua + cfHeaders
            }
        )
        return true
    }
}
