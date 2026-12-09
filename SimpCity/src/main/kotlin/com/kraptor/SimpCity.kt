package com.kraptor

import android.util.Log
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*

class SimpCity(private val plugin: SimpCityPlugin) : MainAPI() {
    override var mainUrl              = "https://simpcity.cr"
    override var name                 = "SimpCity"
    override val hasMainPage          = true
    override var lang                 = "en"
    override val hasQuickSearch       = true
    override val supportedTypes       = setOf(TvType.NSFW)
    override val vpnStatus            = VPNStatus.MightBeNeeded

    private val username get() = Settings.getUsername(SimpCityPlugin.appContext)
    private val password get() = Settings.getPassword(SimpCityPlugin.appContext)

    private val PAGES_TO_LOAD get() = Settings.getPages(SimpCityPlugin.appContext)

    override val mainPage = mainPageOf(
        "${mainUrl}/forums/onlyfans.8" to "OnlyFans",
        "${mainUrl}/forums/patreon.9" to "Patreon",
        "${mainUrl}/forums/instagram.12" to "Instagram",
        "${mainUrl}/forums/tiktok.10" to "Tiktok",
        "${mainUrl}/forums/youtube.13" to "Youtube",
    )

    private suspend fun ensureAuth(): String {
        val saved = getSimpCookie()
        if (saved.isNotEmpty() && saved.contains("_user=")) return saved
        return simpLogin(username, password, forceRefresh = true)
    }

    private suspend fun authedGetDoc(url: String): org.jsoup.nodes.Document {
        val cookies = ensureAuth()
        if (cookies.isEmpty()) throw ErrorLoadingException("Giriş yapılamadı!")

        try {
            val doc = app.get(url, headers = mapOf("Cookie" to cookies)).document
            if (!isLoginPage(doc)) return doc
        } catch (e: Exception) {
            Log.d("SimpCity", "authedGetDoc hata: ${e.message}")
        }

        val newCookies = simpLogin(username, password, forceRefresh = true)
        if (newCookies.isEmpty()) throw ErrorLoadingException("Giriş yapılamadı!")

        return app.get(url, headers = mapOf("Cookie" to newCookies)).document
    }

    private fun isLoginPage(doc: org.jsoup.nodes.Document): Boolean {
        return doc.selectFirst("[data-template=login]") != null
                || doc.selectFirst("[data-logged-in=false]") != null
                || doc.selectFirst("title")?.text()?.contains("DDoS-Guard") == true
    }

    private suspend fun getSearchId(query: String): String {
        val searchFormDoc = authedGetDoc("$mainUrl/search/")
        val xfToken = searchFormDoc.select("html").attr("data-csrf").ifEmpty {
            searchFormDoc.select("input[name=_xfToken]").attr("value")
        }

        if (xfToken.isEmpty()) {
            throw ErrorLoadingException("Arama için gerekli _xfToken bulunamadı!")
        }

        val postData = mapOf(
            "keywords" to query,
            "c[users]" to "",
            "_xfToken" to xfToken
        )

         val cookies = getSimpCookie()

        var response = try {
            app.post("$mainUrl/search/search", headers = mapOf("Cookie" to cookies), data = postData)
        } catch (e: Exception) {
            Log.d("SimpCity", "arama isteği hata: ${e.message}")
            null
        }

        if (response == null || isLoginPage(response.document)) {
            val newCookies = simpLogin(username, password, forceRefresh = true)
            if (newCookies.isEmpty()) throw ErrorLoadingException("Giriş yapılamadı!")
            response = app.post("$mainUrl/search/search", headers = mapOf("Cookie" to newCookies), data = postData)
        }

        val finalUrl = response.headers["Location"] ?: response.headers["location"] ?: response.url
        val match = ".*/search/(\\d+)".toRegex().find(finalUrl)

        return match?.groupValues?.get(1) ?: throw ErrorLoadingException("Arama ID'si alınamadı!")
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val url = if (page == 1) "${request.data}/" else "${request.data}/page-$page"
        val guestHome = try {
            app.get(url).document
                .select("div.structItemContainer-group div.structItem:not(.is-prefix1)")
                .mapNotNull { it.toMainPageResult() }
        } catch (e: Exception) {
            Log.d("SimpCity", "misafir ana sayfa hata: ${e.message}")
            emptyList()
        }
        if (guestHome.isNotEmpty()) {
            return newHomePageResponse(request.name, guestHome)
        }
        val doc  = authedGetDoc(url)
        val home = doc.select("div.structItemContainer-group div.structItem:not(.is-prefix1)")
            .mapNotNull { it.toMainPageResult() }
        return newHomePageResponse(request.name, home)
    }

    private fun org.jsoup.nodes.Element.toMainPageResult(): SearchResponse? {
        val title     = this.selectFirst("a.avatar")?.attr("title") ?: return null
        val href      = fixUrlNull(this.selectFirst("a.avatar")?.attr("href")) ?: return null
        val posterUrl = fixUrlNull(
            this.selectFirst("img")?.attr("style")
                ?.substringAfter("url(")?.substringBefore(")")
        )
        return newMovieSearchResponse(title, href, TvType.NSFW) { this.posterUrl = posterUrl }
    }

    override suspend fun search(query: String, page: Int): SearchResponseList? {
        val searchId = getSearchId(query)
        val encodedQuery = java.net.URLEncoder.encode(query, "UTF-8")
        val searchUrl = if (page == 1) {
            "${mainUrl}/search/$searchId/?q=$encodedQuery&o=date"
        } else {
            "${mainUrl}/search/$searchId/?page=$page&q=$encodedQuery&o=date"
        }
        val doc = authedGetDoc(searchUrl)
        return newSearchResponseList(
            doc.select("div.contentRow").mapNotNull { it.toSearchResult() },
            hasNext = doc.select(".pageNav-jump--next").isNotEmpty() 
        )
    }

    private fun org.jsoup.nodes.Element.toSearchResult(): SearchResponse? {
        val title     = this.selectFirst("a.avatar")?.attr("title") ?: return null
        val href      = fixUrlNull(this.selectFirst("a.avatar")?.attr("href")) ?: return null
        val posterUrl = fixUrlNull(
            this.selectFirst("img")?.attr("style")
                ?.substringAfter("url(")?.substringBefore(")")
        )
        return newMovieSearchResponse(title, href, TvType.NSFW) { this.posterUrl = posterUrl }
    }

    override suspend fun quickSearch(query: String): List<SearchResponse>? {
        return search(query, 1)?.items
    }

    private val imageExtRegex = Regex("""\.(jpe?g|png|gif|webp)(\?[^"\s<>]*)?$""", RegexOption.IGNORE_CASE)
    private val videoExtRegex = Regex("""\.(mp4|m4v|m3u8|webm|mov)(\?|#|$)""", RegexOption.IGNORE_CASE)
    private val supportedHostRegex = Regex("""bunkr\.|(^|\.)cdn\.cr|scdn\.st|turbo\.cr|fileditchfiles\.me""")
    private val gatedHostRegex = Regex("""(^|\.)fileditchvids\.""")

    private fun unwrapRedirect(href: String): String {
        if (!href.contains("/redirect/")) return href
        val clean = href.replace("&amp;", "&")
        val to = Regex("""[?&]to=([^&#]+)""").find(clean)?.groupValues?.get(1)
            ?.let { java.net.URLDecoder.decode(it, "UTF-8") } ?: return href
        val target = if (Regex("""[?&]m=b64(&|$)""").containsMatchIn(clean)) {
            runCatching { base64Decode(to.replace('-', '+').replace('_', '/')) }.getOrNull() ?: return href
        } else to
        return if (target.startsWith("http")) target else href
    }

    private fun isVideoUrl(url: String): Boolean {
        val host = Regex("""^https?://([^/?#]+)""").find(url)?.groupValues?.get(1) ?: return false
        if (gatedHostRegex.containsMatchIn(host)) return false
        val path = url.substringAfter(host).substringBefore("?").substringBefore("#")
        if (videoExtRegex.containsMatchIn(path)) return true
        if (!supportedHostRegex.containsMatchIn(host)) return false
        if (host.contains("bunkr.")) {
            return path.startsWith("/f/") || path.startsWith("/v/") || Regex("""^/[^/]+$""").matches(path)
        }
        return true
    }

    private fun extractImages(doc: org.jsoup.nodes.Document): List<String> {
        val rawUrls = mutableListOf<String>()

        doc.select("img.bbImage").forEach { el ->
            val dataUrl = el.attr("data-url").ifBlank { null }
            val srcUrl = el.attr("src").ifBlank { null }
            val url = dataUrl ?: srcUrl
            if (url != null && url.isNotBlank()) {
                rawUrls.add(ImageUrlFilter.upgradeToFullQuality(url))
            }
        }

        doc.select("a.link--external").forEach { el ->
            val href = el.attr("href")
            if (imageExtRegex.containsMatchIn(href)) {
                rawUrls.add(ImageUrlFilter.upgradeToFullQuality(href))
            }
        }

        return ImageUrlFilter.filterFullQuality(rawUrls.distinct())
    }

    private fun extractVideos(doc: org.jsoup.nodes.Document): List<String> {
        val directVideos = doc.select(".bbWrapper a[href], .bbWrapper iframe[src], .bbWrapper video[src], .bbWrapper source[src]")
            .map { el -> unwrapRedirect(el.attr("href").ifBlank { el.attr("src") }.trim()) }
            .map { if (it.startsWith("//")) "https:$it" else it.replace("&amp;", "&") }
            .filter { isVideoUrl(it) }

        val iframeVideos = doc.select("iframe.saint-iframe")
            .mapNotNull { it.attr("src").ifBlank { null } }

        return (iframeVideos + directVideos).distinctBy { it.substringBefore("?") }
    }

    override suspend fun load(url: String): LoadResponse? {
        val firstDoc = authedGetDoc(url)
        val totalPages = firstDoc.selectFirst(
            "div.block-outer-main li.pageNav-page:last-child"
        )?.text()?.toIntOrNull() ?: 1

        val title       = firstDoc.selectFirst("h1")?.text()?.trim() ?: return null
        val poster      = fixUrlNull(firstDoc.selectFirst("meta[property=og:image]")?.attr("content"))
        val description = firstDoc.selectFirst("meta[property=og:description]")?.attr("content")?.trim()
        val tags        = firstDoc.selectFirst("a.labelLink span").let { el ->
            firstDoc.select("a.labelLink span").map { it.text() }
        }

        val pagesToLoad = minOf(PAGES_TO_LOAD, totalPages)
        val startPage   = maxOf(1, totalPages - pagesToLoad + 1)

        val allImages = mutableListOf<String>()
        val allVideos = mutableListOf<String>()

        for (page in totalPages downTo startPage) {
            val doc = if (page == totalPages) firstDoc else authedGetDoc("${url}page-$page")
            allImages.addAll(extractImages(doc))
            allVideos.addAll(extractVideos(doc))
        }

          if (allImages.isNotEmpty()) {
            ResultGalleryButton.cacheGallery(url, title, allImages)
        }

        val allEpisodes = mutableListOf<Episode>()
        allVideos.forEachIndexed { index, videoUrl ->
            val seasonNum = (index / 25) + 1
            val episodeNum = (index % 25) + 1

            allEpisodes.add(newEpisode(videoUrl) {
                this.season = seasonNum
                this.episode = episodeNum
            })
        }

        val maxSeason = if (allVideos.isEmpty()) 1 else (allVideos.size - 1) / 25 + 1
        val seasonNamesList = (1..maxSeason).map { SeasonData(it, "Sezon $it") }

        return newTvSeriesLoadResponse(title, url, TvType.NSFW, allEpisodes) {
            this.posterUrl   = poster
            this.plot        = description
            this.tags        = tags
            this.seasonNames = seasonNamesList
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        if (videoExtRegex.containsMatchIn(data.substringBefore("?"))) {
            callback(newExtractorLink(name, "Direct", data, INFER_TYPE) { this.referer = "$mainUrl/" })
            return true
        }
        return loadExtractor(data, "$mainUrl/", subtitleCallback, callback)
    }
}
