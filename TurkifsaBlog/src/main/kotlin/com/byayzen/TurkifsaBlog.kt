package com.byayzen

import com.lagradost.api.Log
import org.jsoup.nodes.Element
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import java.net.URLEncoder

class TurkifsaBlog : MainAPI() {
    override var mainUrl        = "https://turkifsa.blog"
    override var name           = "TurkifsaBlog"
    override val hasMainPage    = true
    override var lang           = "tr"
    override val hasQuickSearch = false
    override val supportedTypes = setOf(TvType.NSFW)
    override val vpnStatus      = VPNStatus.MightBeNeeded

    override val mainPage = mainPageOf(
        "$mainUrl/"                       to "Yeni Eklenenler",
        "$mainUrl/categories/turk-ifsa"   to "Türk İfşa",
        "$mainUrl/categories/amator"      to "Amatör",
        "$mainUrl/categories/onlyfans"    to "OnlyFans",
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val url      = if (page == 1) request.data else if (request.data == "$mainUrl/") "$mainUrl/page/$page" else "${request.data.trimEnd('/')}/$page"
        Log.d(name, "getMainPage url = $url")
        val document = app.get(url).document
        val home     = document.select("a.card").mapNotNull { it.toMainPageResult() }
        Log.d(name, "getMainPage itemCount = ${home.size}")

        return newHomePageResponse(
            list    = HomePageList(request.name, home, home.isNotEmpty()),
            hasNext = home.isNotEmpty()
        )
    }

    private fun Element.toMainPageResult(): SearchResponse? {
        val title     = this.selectFirst(".ttl")?.text()?.trim()?.ifEmpty { null } ?: return null
        val href      = fixUrlNull(this.attr("href").ifEmpty { null }) ?: return null
        val posterUrl = fixUrlNull(this.selectFirst("img")?.attr("src")?.ifEmpty { null })

        return newMovieSearchResponse(title, href, TvType.NSFW) { this.posterUrl = posterUrl }
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        if (page > 1) return newSearchResponseList(emptyList<SearchResponse>(), hasNext = false)
        val url         = "$mainUrl/search?q=${URLEncoder.encode(query, "UTF-8")}"
        val document    = app.get(url).document
        val searchItems = document.select("a.card").mapNotNull { it.toMainPageResult() }

        return newSearchResponseList(searchItems, hasNext = false)
    }

    override suspend fun quickSearch(query: String): List<SearchResponse>? = search(query, 1).items

    override suspend fun load(url: String): LoadResponse? {
        val document    = app.get(url).document
        val title       = document.selectFirst("h1.ptitle span")?.text()?.trim()?.ifEmpty { null } ?: return null
        val posterUrl   = fixUrlNull(document.selectFirst("meta[property=og:image]")?.attr("content")?.ifEmpty { null })
        val description = document.selectFirst("meta[property=og:description]")?.attr("content")?.ifEmpty { null }

        val recommendations = document.select("a.side-item").mapNotNull { it.toMainPageResult() }

        return newMovieLoadResponse(title, url, TvType.NSFW, url) {
            this.posterUrl       = posterUrl
            this.plot            = description
            this.recommendations = recommendations
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val detailRes      = app.get(data)
        val document       = detailRes.document
        val streamPath     = document.selectFirst("video#player")?.attr("data-src")?.ifEmpty { null } ?: return false
        val streamUrl      = fixUrl(streamPath)
        val cookieHeader   = detailRes.cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
        val requestHeaders = buildMap {
            put("User-Agent", USER_AGENT)
            if (cookieHeader.isNotEmpty()) put("Cookie", cookieHeader)
        }

        val redirectUrl = try {
            app.get(streamUrl, referer = data, headers = requestHeaders, allowRedirects = false)
                .headers["location"]?.ifEmpty { null }
        } catch (e: Exception) {
            Log.d(name, "stream redirect alınamadı: ${e.message}")
            null
        }

        val finalUrl = redirectUrl?.let { fixUrl(it) } ?: streamUrl
        val linkType = when {
            finalUrl.contains(".m3u8") -> ExtractorLinkType.M3U8
            finalUrl.contains(".mpd")  -> ExtractorLinkType.DASH
            else                       -> ExtractorLinkType.VIDEO
        }

        callback.invoke(
            newExtractorLink(
                source = name,
                name   = name,
                url    = finalUrl,
                type   = linkType
            ) {
                this.referer = data
                this.headers = requestHeaders + mapOf("Referer" to data)
            }
        )
        return true
    }
}
