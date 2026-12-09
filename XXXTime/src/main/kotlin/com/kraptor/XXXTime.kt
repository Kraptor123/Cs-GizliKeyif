// ! This Extension Made By @kraptor for GizliKeyif

package com.kraptor

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty
import com.lagradost.api.Log
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.nodes.Element
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import com.lagradost.cloudstream3.LoadResponse.Companion.addActors
import com.lagradost.cloudstream3.LoadResponse.Companion.addTrailer

class XXXTime : MainAPI() {
    override var mainUrl = "https://xxxtime.video"
    override var name = "XXXTime"
    override val hasMainPage = true
    override var lang = "en"
    override val hasQuickSearch = false
    override val supportedTypes = setOf(TvType.NSFW)
    override val vpnStatus = VPNStatus.MightBeNeeded

    private val tag = "gizlikeyif_${name}"

    override val mainPage = mainPageOf(
        "${mainUrl}/channels.php?ch=Teamskeet" to "Teamskeet",
        "${mainUrl}/channels.php?ch=Cum4k" to "Cum4k",
        "${mainUrl}/channels.php?ch=Brazzers" to "Brazzers",
        "${mainUrl}/channels.php?ch=Mature4k" to "Mature4k",
        "${mainUrl}/channels.php?ch=Mom4k" to "Mom4k",
        "${mainUrl}/categories.php?c=Anal" to "Anal",
        "${mainUrl}/categories.php?c=Big+Ass" to "Big Ass",
        "${mainUrl}/categories.php?c=Redhead" to "Redhead",
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val document = app.get("${request.data}&page=$page").document
        val home = document.select("li.pure-u-1-3").mapNotNull { it.toMainPageResult() }

        return newHomePageResponse(list = HomePageList(request.name, home, true))
    }

    private fun Element.toMainPageResult(): SearchResponse? {
        val title = this.selectFirst("h3")?.text() ?: return null
        val href = fixUrlNull(this.selectFirst("a.video-thumb")?.attr("href")) ?: return null
        val posterUrl = this.selectFirst("a.video-thumb img")?.attr("data-src")

        val poster = if (posterUrl.isNullOrBlank()) {
            this.selectFirst("a.video-thumb img")?.attr("src")
        } else {
            posterUrl
        }

        return newMovieSearchResponse(title, href, TvType.NSFW) { this.posterUrl = poster }
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        val document = app.get("${mainUrl}/search.php?s=$query&page=$page").document
        val searchAnswer = document.select("li.pure-u-1-3").mapNotNull { it.toMainPageResult() }

        return newSearchResponseList(searchAnswer, hasNext = true)
    }


    override suspend fun quickSearch(query: String): List<SearchResponse>? = search(query)


    override suspend fun load(url: String): LoadResponse? {
        Log.d(name, "Load aşaması: $url")
        val document = app.get(url).document

        val title = document.selectFirst("h1")?.text()?.trim() ?: return null
        val poster = fixUrlNull(document.selectFirst("meta[property=og:image]")?.attr("content"))
        val description =
            document.selectFirst("meta[property=og:description]")?.attr("content")?.trim()
        val year = document.selectFirst("div.extra span.C a")?.text()?.trim()?.toIntOrNull()
        val tags = document.select("div.pure-u-1-5 p a[href*=categories]").map { it.text() }
        val scoreText = document.selectFirst("span.dt_rating_vgs")?.text()?.trim()
        val duration =
            document.selectFirst("div.pure-u-1-5 p:contains(duration)")?.text()?.split(" ")?.first()
                ?.substringAfter("Duration:")?.trim()?.toIntOrNull()
        val recommendations = document.select("li.pure-u-1-3").mapNotNull { it.toMainPageResult() }
        val actors = document.select("div.pure-u-1-5 p a[href*=acctress]").map { Actor(it.text()) }
        val trailer = Regex("""embed\/(.*)\?rel""").find(document.html())?.groupValues?.get(1)
            ?.let { "https://www.youtube.com/embed/$it" }

        return newMovieLoadResponse(title, url, TvType.NSFW, url) {
            this.posterUrl = poster
            this.plot = description
            this.year = year
            this.tags = tags
            this.score = Score.from10(scoreText)
            this.duration = duration
            this.recommendations = recommendations
            addActors(actors)
            addTrailer(trailer)
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        Log.d(name, "data = $data")
        val detailRes     = app.get(data)
        val document      = detailRes.document
        var sessionCookie = detailRes.cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

        val cfgMatch = Regex("""__PLAYER_CFG__.*?api:\s*'([^']+)'.*?nonce:\s*'([^']+)'""", RegexOption.DOT_MATCHES_ALL)
            .find(document.html())
        if (cfgMatch == null) {
            Log.d(name, "PLAYER_CFG bulunamadı: $data")
            return false
        }
        val apiUrl   = fixUrl(cfgMatch.groupValues[1])
        var nonce    = cfgMatch.groupValues[2]

        val postId   = document.selectFirst("div#kauvideo")?.attr("data-post-id")?.ifEmpty { null }
        if (postId == null) {
            Log.d(name, "postId bulunamadı: $data")
            return false
        }

        val players  = document.select("button.change-video[data-player]")
            .mapNotNull { it.attr("data-player").ifEmpty { null } }
            .distinct()

        if (players.isEmpty()) {
            Log.d(name, "player bulunamadı: $data")
            return false
        }

        var found = false
        for (player in players) {
            val requestBody      = """{"postId":"$postId","player":"$player"}""".toRequestBody("application/json".toMediaTypeOrNull())
            val postHeaders      = buildMap {
                put("Content-Type", "application/json")
                put("X-Stream-Nonce", nonce)
                put("Referer", data)
                put("Origin", mainUrl)
                if (sessionCookie.isNotEmpty()) put("Cookie", sessionCookie)
            }
            val streamRes        = app.post(
                url = apiUrl,
                requestBody = requestBody,
                headers = postHeaders
            )
            val refreshedCookie  = streamRes.cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
            if (refreshedCookie.isNotEmpty()) sessionCookie = refreshedCookie
            val streamData       = streamRes.parsedSafe<StreamResponse>()
            if (streamData == null) {
                Log.d(name, "stream yanıtı alınamadı: $player")
                continue
            }

            val nextNonce = streamData.nextNonce?.ifEmpty { null }
            if (nextNonce != null) nonce = nextNonce

            val streamUrl = fixUrlNull(streamData.url?.ifEmpty { null })
            if (streamUrl == null) {
                Log.d(name, "stream url alınamadı: $player")
                continue
            }

            loadExtractor(streamUrl, "$mainUrl/", subtitleCallback) { link ->
                found = true
                callback.invoke(link)
            }
        }

        return found
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class StreamResponse(
        @JsonProperty("url")       val url: String? = null,
        @JsonProperty("nextNonce") val nextNonce: String? = null
    )
}