// ! Bu araç @Kraptor123 tarafından | @Cs-GizliKeyif için yazılmıştır.

package com.kraptor

import com.lagradost.api.Log
import org.jsoup.nodes.Element
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import com.lagradost.cloudstream3.LoadResponse.Companion.addActors
import com.lagradost.cloudstream3.LoadResponse.Companion.addTrailer

class PerverZija : MainAPI() {
    override var mainUrl              = "https://tube.perverzija.com"
    override var name                 = "PerverZija"
    override val hasMainPage          = true
    override var lang                 = "en"
    override val hasQuickSearch       = false
    override val supportedTypes       = setOf(TvType.NSFW)
    override val vpnStatus            = VPNStatus.MightBeNeeded

    override val mainPage = mainPageOf(
        "${mainUrl}/featured-scenes" to "Featured Scenes",
        "${mainUrl}/studio" to "Porn Scenes",
        "${mainUrl}/tag/4k-quality/" to "4K Quality",
        "${mainUrl}/full-movie/" to "Full Movie"
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val document = if (page == 1) {
            app.get("${request.data}/").document
        } else {
            app.get("${request.data}/page/$page/").document
        }
        val home     = document.select("div.col-md-3").mapNotNull { it.toMainPageResult() }

        return newHomePageResponse(list = HomePageList(
            name = request.name,
            list = home,
            isHorizontalImages = true
        ))
    }

    private fun Element.toMainPageResult(): SearchResponse? {
        val title     = this.selectFirst("img")?.attr("title") ?: return null
        val href      = fixUrlNull(this.selectFirst("a")?.attr("href")) ?: return null
        val posterUrl = fixUrlNull(this.selectFirst("img")?.attr("src"))

        return newMovieSearchResponse(title, href, TvType.NSFW) { this.posterUrl = posterUrl }
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        val text = app.get("${mainUrl}/pg-search.php?q=${URLEncoder.encode(query, "UTF-8")}&sort=rel&page=$page&per_page=24",
            headers = mapOf("Accept" to "application/json,*/*;q=0.8")).text
        val hits = JSONObject(text).optJSONArray("hits") ?: JSONArray()

        val aramaCevap = (0 until hits.length()).mapNotNull { index ->
            val hit   = hits.optJSONObject(index) ?: return@mapNotNull null
            val title = hit.optString("title").trim()
            val href  = hit.optString("url")
            if (title.isEmpty() || href.isEmpty()) return@mapNotNull null

            newMovieSearchResponse(title, fixUrl(href), TvType.NSFW) { this.posterUrl = fixUrlNull(hit.optString("thumb")) }
        }
        return newSearchResponseList(aramaCevap, hasNext = hits.length() >= 24)
    }

    private fun Element.toSearchResult(): SearchResponse? {
        val title     = this.selectFirst("div.title a")?.text() ?: return null
        val href      = fixUrlNull(this.selectFirst("div.title a")?.attr("href")) ?: return null
        val posterUrl = fixUrlNull(this.selectFirst("img")?.attr("src"))

        return newMovieSearchResponse(title, href, TvType.NSFW) { this.posterUrl = posterUrl }
    }

    override suspend fun quickSearch(query: String): List<SearchResponse>? = search(query)

    override suspend fun load(url: String): LoadResponse? {
        val document = app.get(url).document

        val title           = document.selectFirst("h1")?.text()?.trim() ?: return null
        val poster          = fixUrlNull(document.selectFirst("meta[property=og:image]")?.attr("content"))
        val description     = document.selectFirst("meta[property=og:description]")?.attr("content")?.trim()
        val year            = document.selectFirst("div.extra span.C a")?.text()?.trim()?.toIntOrNull()
        val tags            = document.select("div.f-tax-red div:has(> strong:contains(tags)) a").map { it.text() }
        val score          = document.selectFirst("span.dt_rating_vgs")?.text()?.trim()
        val duration        = document.selectFirst("span.runtime")?.text()?.split(" ")?.first()?.trim()?.toIntOrNull()
        val recommendations = document.select("div.srelacionados article").mapNotNull { it.toRecommendationResult() }
        val actors          = document.select("div.item-tax-list div:has(strong:contains(stars)) a").map { Actor(it.text()) }
        val trailer         = Regex("""embed\/(.*)\?rel""").find(document.html())?.groupValues?.get(1)?.let { "https://www.youtube.com/embed/$it" }

        return newMovieLoadResponse(title, url, TvType.NSFW, url) {
            this.posterUrl       = poster
            this.plot            = description
            this.year            = year
            this.tags            = tags
            this.score           = Score.from10(score)
            this.duration        = duration
            this.recommendations = recommendations
            addActors(actors)
            addTrailer(trailer)
        }
    }

    private fun Element.toRecommendationResult(): SearchResponse? {
        val title     = this.selectFirst("a img")?.attr("alt") ?: return null
        val href      = fixUrlNull(this.selectFirst("a")?.attr("href")) ?: return null
        val posterUrl = fixUrlNull(this.selectFirst("a img")?.attr("data-src"))

        return newMovieSearchResponse(title, href, TvType.NSFW) { this.posterUrl = posterUrl }
    }

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        Log.d("kraptor_$name", "data = ${data}")
        val document = app.get(data).document

        val iframe = document.selectFirst("iframe")?.attr("src").toString()

        Log.d("kraptor_$name", "iframe = ${iframe}")

        // XtremeStream alt alan adi degisiyor (perv., moviekh., pervl2.); mainUrl eslesmesine guvenme
        if (iframe.contains("xtremestream") && iframe.contains("index.php")) {
            PerverZijaExtractor().getUrl(iframe, "${mainUrl}/", subtitleCallback, callback)
        } else {
            loadExtractor(iframe, "${mainUrl}/", subtitleCallback, callback)
        }

        return true
    }
}