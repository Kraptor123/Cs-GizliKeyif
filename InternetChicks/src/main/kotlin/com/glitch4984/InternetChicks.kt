// ! This Extension Made By @glitch-4984 for Cs-GizliKeyif

package com.glitch4984

import com.lagradost.api.Log
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.LoadResponse.Companion.addActors
import com.lagradost.cloudstream3.utils.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URLEncoder

class InternetChicks : MainAPI() {
    override var mainUrl        = "https://internetchicks.com"
    override var name           = "InternetChicks"
    override val hasMainPage    = true
    override var lang           = "en"
    override val hasQuickSearch = false
    override val supportedTypes = setOf(TvType.NSFW)
    override val vpnStatus      = VPNStatus.MightBeNeeded

    private val tag = "gizlikeyif_$name"
    private val playEmbedRegex = Regex("""playEmbed\(['"]([^'"]+)['"]\)""")

    override val mainPage = mainPageOf(
        "$mainUrl/"                  to "Latest",
        "$mainUrl/trending/"         to "Trending",
        "$mainUrl/category/onlyfans/" to "OnlyFans",
        "$mainUrl/category/patreon/"  to "Patreon",
        "$mainUrl/category/asmr/"     to "ASMR",
        "$mainUrl/category/snapchat/" to "Snapchat",
        "$mainUrl/category/tiktok/"   to "TikTok",
        "$mainUrl/category/webcam/"   to "Webcam",
        "$mainUrl/category/manyvids/" to "ManyVids",
        "$mainUrl/category/femdom/"   to "FemDom",
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val cleanData = request.data.trimEnd('/')
        if (cleanData == "$mainUrl/trending") {
            if (page > 1) {
                return newHomePageResponse(
                    list = HomePageList(request.name, emptyList(), isHorizontalImages = true),
                    hasNext = false
                )
            }
            val document = app.get(request.data).document
            val cards = document.select("#tp-today article.tp-card")
                .ifEmpty { document.select("article.tp-card") }
            val home = cards.mapNotNull { it.toTrendingResult() }.distinctBy { it.url }
            return newHomePageResponse(
                list = HomePageList(request.name, home, isHorizontalImages = true),
                hasNext = false
            )
        }

        val url = if (page == 1) request.data else "$cleanData/page/$page/"
        val document = app.get(url).document
        val home = document.select("article.simple-grid")
            .ifEmpty { document.select("main article.post") }
            .mapNotNull { it.toCardResult() }
        val hasNext = document.selectFirst("div.archive-pagination li.pagination-next a") != null

        return newHomePageResponse(
            list = HomePageList(request.name, home, isHorizontalImages = true),
            hasNext = hasNext
        )
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = if (page == 1) "$mainUrl/?s=$encoded" else "$mainUrl/page/$page/?s=$encoded"
        val document = app.get(url).document
        val results = document.select("article.simple-grid")
            .ifEmpty { document.select("main article.post") }
            .mapNotNull { it.toCardResult() }
        val hasNext = document.selectFirst("div.archive-pagination li.pagination-next a") != null

        return newSearchResponseList(results, hasNext = hasNext)
    }

    override suspend fun quickSearch(query: String): List<SearchResponse>? = search(query, 1).items

    override suspend fun load(url: String): LoadResponse? {
        Log.d(tag, "Load: $url")
        val document = app.get(url).document

        val title = document.selectFirst("h1.entry-title, h1")?.text()?.trim() ?: return null
        val poster = fixUrlNull(document.selectFirst("meta[property=og:image]")?.attr("content"))
        val description = document.selectFirst("meta[property=og:description]")?.attr("content")?.trim()
        val tags = document.select("footer.entry-footer span.entry-categories a, footer.entry-footer span.entry-tags a")
            .map { it.text().trim() }
            .filter { it.isNotBlank() }
            .distinct()
        val actors = document.select("footer.entry-footer span.entry-terms a")
            .mapNotNull { el -> el.text().trim().takeIf { it.isNotBlank() }?.let { Actor(it) } }
        val recommendations = document.select("div.relatedposts div.relatedposts-item")
            .mapNotNull { it.toRecommendationResult() }

        val hasMedia = extractEmbedUrls(document).isNotEmpty() || extractDirectVideoUrls(document).isNotEmpty()

        return if (hasMedia) {
            newMovieLoadResponse(title, url, TvType.NSFW, url) {
                this.posterUrl       = poster
                this.plot            = description
                this.tags            = tags
                this.recommendations = recommendations
                addActors(actors)
            }
        } else {
            newTvSeriesLoadResponse(title, url, TvType.NSFW, emptyList()) {
                this.posterUrl       = poster
                this.plot            = "This post is a photo gallery and does not contain a video."
                this.tags            = tags
                this.recommendations = recommendations
                addActors(actors)
            }
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        Log.d(tag, "loadLinks: $data")
        val document = app.get(data).document

        val directVideos = extractDirectVideoUrls(document)
        directVideos.forEach { videoUrl ->
            callback.invoke(
                newExtractorLink(
                    source = name,
                    name   = name,
                    url    = videoUrl,
                    type   = INFER_TYPE
                ) {
                    this.referer = "$mainUrl/"
                }
            )
        }

        val embedUrls = extractEmbedUrls(document)
        if (embedUrls.isEmpty()) {
            return directVideos.isNotEmpty()
        }

        val extractorSuccess = coroutineScope {
            embedUrls.map { embedUrl ->
                async {
                    try {
                        Log.d(tag, "Extracting: $embedUrl")
                        loadExtractor(embedUrl, "$mainUrl/", subtitleCallback, callback)
                    } catch (e: Exception) {
                        Log.e(tag, "Extractor failed for $embedUrl: ${e.message}")
                        false
                    }
                }
            }.awaitAll().any { it }
        }

        return directVideos.isNotEmpty() || extractorSuccess
    }

    private fun Element.toCardResult(): SearchResponse? {
        val titleEl = selectFirst("h2.entry-title a")
        val imgLink = selectFirst("a.entry-image-link")
        val href = fixUrlNull(titleEl?.attr("href")?.ifBlank { null } ?: imgLink?.attr("href")) ?: return null
        val title = titleEl?.text()?.trim()?.ifBlank { null }
            ?: imgLink?.selectFirst("img")?.attr("alt")?.trim()?.ifBlank { null }
            ?: return null
        val posterUrl = selectFirst("a.entry-image-link img, img.entry-image").extractImageUrl()

        return newMovieSearchResponse(title, href, TvType.NSFW) {
            this.posterUrl = posterUrl
        }
    }

    private fun Element.toTrendingResult(): SearchResponse? {
        val link = selectFirst("a") ?: return null
        val href = fixUrlNull(link.attr("href")) ?: return null
        val img = selectFirst("img")
        val title = selectFirst("h3.tp-title")?.text()?.trim()?.ifBlank { null }
            ?: img?.attr("alt")?.trim()?.ifBlank { null }
            ?: return null
        val posterUrl = img.extractImageUrl()

        return newMovieSearchResponse(title, href, TvType.NSFW) {
            this.posterUrl = posterUrl
        }
    }

    private fun Element.toRecommendationResult(): SearchResponse? {
        val titleEl = selectFirst(".relatedtitle a")
        val thumbLink = selectFirst(".relatedthumb a")
        val href = fixUrlNull(titleEl?.attr("href")?.ifBlank { null } ?: thumbLink?.attr("href")) ?: return null
        val img = selectFirst("img")
        val title = titleEl?.text()?.trim()?.ifBlank { null }
            ?: img?.attr("alt")?.trim()?.ifBlank { null }
            ?: return null
        val posterUrl = img.extractImageUrl()

        return newMovieSearchResponse(title, href, TvType.NSFW) {
            this.posterUrl = posterUrl
        }
    }

    private fun Element?.extractImageUrl(): String? {
        if (this == null) return null
        val raw = attr("data-src").takeIf { it.isNotBlank() && !it.startsWith("data:") }
            ?: attr("data-lazy-src").takeIf { it.isNotBlank() && !it.startsWith("data:") }
            ?: attr("src").takeIf { it.isNotBlank() && !it.startsWith("data:") }
        return fixUrlNull(raw)
    }

    private fun extractEmbedUrls(document: Document): List<String> {
        val content = document.selectFirst("div.entry-content") ?: return emptyList()
        val urls = linkedSetOf<String>()

        content.select("button.button_choice_server[onclick]").forEach { btn ->
            playEmbedRegex.find(btn.attr("onclick"))?.groupValues?.get(1)?.let { raw ->
                fixUrlNull(raw)?.let { urls.add(it) }
            }
        }

        if (urls.isEmpty()) {
            playEmbedRegex.findAll(content.html()).forEach { match ->
                fixUrlNull(match.groupValues[1])?.let { urls.add(it) }
            }
        }

        content.select("iframe[src]").forEach { iframe ->
            val src = iframe.attr("src").trim()
            if (src.isNotBlank() && src != "about:blank" && !src.contains("whitetrafsa.com")) {
                fixUrlNull(src)?.let { urls.add(it) }
            }
        }

        return urls.toList()
    }

    private fun extractDirectVideoUrls(document: Document): List<String> {
        val content = document.selectFirst("div.entry-content") ?: return emptyList()
        val urls = linkedSetOf<String>()

        content.select("video").forEach { video ->
            video.attr("src").takeIf { it.isNotBlank() }?.let { raw ->
                fixUrlNull(raw)?.let { urls.add(it) }
            }
            video.select("source[src]").forEach { source ->
                source.attr("src").takeIf { it.isNotBlank() }?.let { raw ->
                    fixUrlNull(raw)?.let { urls.add(it) }
                }
            }
        }

        return urls.toList()
    }
}
