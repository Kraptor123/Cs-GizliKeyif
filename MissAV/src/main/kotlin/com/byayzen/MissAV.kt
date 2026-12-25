// ! Bu araç @ByAyzen tarafından | @Cs-GizliKeyif için yazılmıştır.

package com.byayzen

import com.lagradost.api.Log
import org.jsoup.nodes.Element
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import com.lagradost.cloudstream3.LoadResponse.Companion.addActors
import com.lagradost.cloudstream3.network.CloudflareKiller
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random

class MissAV : MainAPI() {
    override var mainUrl = "https://missav.live"
    override var name = "MissAV"
    override val hasMainPage = true
    override var lang = "jp"
    override val hasQuickSearch = false
    override val supportedTypes = setOf(TvType.NSFW)
    val subtitleCatUrl = "https://www.subtitlecat.com"
    private val cloudflareKiller by lazy { CloudflareKiller() }

    // Izle sonrasi onerileri: sitenin app.js'indeki herkese acik Recombee anahtari.
    private val recombeeDb = "missav-default"
    private val recombeeToken = "Ikkg568nlM51RHvldlPvc2GzZPE9R4XGzaH9Qj4zK9npbbbTly1gj9K4mgRn0QlV"
    private val recombeeVisitor = List(32) { Random.nextInt(16).toString(16) }.joinToString("")
    private val tagKinds = listOf("/genres/", "/series/", "/makers/", "/labels/", "/tags/")

    override val mainPage = mainPageOf(
        "$mainUrl/en/weekly-hot?sort=weekly_views" to "Weekly Hot",
        "$mainUrl/en/monthly-hot?sort=views" to "Monthly Hot",
        "$mainUrl/en/new?sort=published_at" to "Newly Added",
        "$mainUrl/en/english-subtitle" to "English Subtitles",
        "$mainUrl/en/uncensored-leak" to "Uncensored Leak",
        "$mainUrl/en/fc2" to "FC2",
        "$mainUrl/en/madou" to "Madou",
        "$mainUrl/en/klive" to "K-Live",
        "$mainUrl/en/clive" to "C-Live",
        "$mainUrl/en/tokyohot" to "Tokyo Hot",
        "$mainUrl/en/heyzo" to "HEYZO",
        "$mainUrl/en/1pondo" to "1pondo",
        "$mainUrl/en/caribbeancom" to "Caribbeancom",
        "$mainUrl/en/caribbeancompr" to "Caribbeancom Premium",
        "$mainUrl/en/10musume" to "10musume",
        "$mainUrl/en/pacopacomama" to "Pacopacomama",
        "$mainUrl/en/gachinco" to "Gachinco",
        "$mainUrl/en/xxxav" to "XXX-AV",
        "$mainUrl/en/marriedslash" to "Married Slash",
        "$mainUrl/en/naughty4610" to "Naughty 4610",
        "$mainUrl/en/naughty0930" to "Naughty 0930"
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val separator = if (request.data.contains("?")) "&" else "?"
        val url = "${request.data}${separator}page=$page"

        val document = app.get(url, interceptor = cloudflareKiller).document

        val home = document.select("div.grid.grid-cols-2 > div, div.thumbnail.group")
            .mapNotNull { it.toMainPageResult() }
            .distinctBy { it.url }

        return newHomePageResponse(
            list = listOf(
                HomePageList(
                    name = request.name,
                    list = home,
                    isHorizontalImages = true
                )
            ),
            hasNext = home.isNotEmpty()
        )
    }

    private fun Element.toMainPageResult(): SearchResponse? {
        val link = selectFirst("a[href*='/en/'], a[href*='/dm']") ?: return null
        val url = fixUrlNull(link.attr("abs:href")) ?: return null

        val baseTitle = selectFirst("div.my-2 a, div.title a, a.text-secondary")?.text()?.trim()
            ?: link.text().trim()

        if (baseTitle.isBlank()) return null

        val blacklist = listOf("Recent update", "Contact", "Support", "DMCA", "Home")
        if (blacklist.any { baseTitle.equals(it, ignoreCase = true) }) return null

        val isUncensored = (link.attr("alt") + link.attr("href") + this.outerHtml())
            .contains(Regex("uncensored[-_ ]?leak", RegexOption.IGNORE_CASE))

        val title = if (isUncensored && !baseTitle.startsWith("Uncensored - ", ignoreCase = true))
            "Uncensored - $baseTitle" else baseTitle

        val posterUrl = fixUrlNull(
            selectFirst("img")?.let {
                it.attr("abs:data-src").ifEmpty { it.attr("abs:src") }
            }
        )

        if (posterUrl == null) return null

        return newMovieSearchResponse(title, url, TvType.NSFW) {
            this.posterUrl = posterUrl
        }
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        val url = if (page == 1) {
            "${mainUrl}/en/search/${query}"
        } else {
            "${mainUrl}/en/search/${query}?page=$page"
        }

        val document = app.get(url, interceptor = cloudflareKiller).document

        val aramaCevap =
            document.select("div.grid.grid-cols-2 > div, div.thumbnail.group").mapNotNull { it.toMainPageResult() }.distinctBy { it.url }


        return newSearchResponseList(aramaCevap, hasNext = true)
    }

    override suspend fun quickSearch(query: String): List<SearchResponse>? = search(query)

    // Recombee imzasi yol ve zaman damgasini kapsar (HMAC-SHA1), Dart eklentisiyle ayni.
    private suspend fun getRecommendations(code: String): List<SearchResponse> {
        val path = "/$recombeeDb/recomms/items/${java.net.URLEncoder.encode(code, "UTF-8")}" +
            "/items/?frontend_timestamp=${System.currentTimeMillis() / 1000}"
        val mac = Mac.getInstance("HmacSHA1").apply {
            init(SecretKeySpec(recombeeToken.toByteArray(), "HmacSHA1"))
        }
        val sign = mac.doFinal(path.toByteArray()).joinToString("") { "%02x".format(it) }
        val body = app.post(
            "https://client-rapi-missav.recombee.com$path&frontend_sign=$sign",
            json = mapOf(
                "targetUserId" to recombeeVisitor,
                "count" to 16,
                "scenario" to "mobile-watch-next",
                "returnProperties" to true,
                "includedProperties" to listOf("title_en", "duration"),
                "cascadeCreate" to true
            ),
            headers = mapOf("Referer" to "$mainUrl/", "Origin" to mainUrl)
        ).text

        val items = (AppUtils.tryParseJson<Map<String, Any?>>(body)?.get("recomms") as? List<*>).orEmpty()
        return items.mapNotNull { item ->
            val entry = item as? Map<*, *> ?: return@mapNotNull null
            val id = entry["id"] as? String ?: return@mapNotNull null
            val values = entry["values"] as? Map<*, *> ?: return@mapNotNull null
            newMovieSearchResponse((values["title_en"] as? String) ?: id, "$mainUrl/en/$id", TvType.NSFW) {
                this.posterUrl = "https://d.surrit.com/$id/cover-t.jpg"
                this.posterHeaders = mapOf("Referer" to "$mainUrl/")
            }
        }
    }

    override suspend fun load(url: String): LoadResponse? {
        val document = app.get(url, interceptor = cloudflareKiller).document

        val title = document.selectFirst("h1.text-base")?.text()?.trim() ?: return null
        val poster = fixUrlNull(document.selectFirst("meta[property='og:image']")?.attr("content"))
        val year = document.selectFirst("time")?.text()?.split("-")?.firstOrNull()?.toIntOrNull()

        val description = document.selectFirst("meta[property=og:description]")?.attr("content")?.trim()?.takeIf { it.isNotEmpty() }

        // Tur, seri, yapimci, etiket ve marka satirlarindaki linkler etiket olur.
        val tags = document.select("div.text-secondary")
            .filter { row -> tagKinds.any { row.html().contains(it) } }
            .flatMap { it.select("a[href]") }
            .map { it.text().trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val actresses = document.select("div.text-secondary:contains(actress) a").map {
            Actor(it.text().trim()) }

        val code = url.substringBefore("?").trimEnd('/').substringAfterLast("/")
        val recommendations = runCatching { getRecommendations(code) }.getOrElse {
            Log.d("gizlikeyif_MissAV", "recommendations: ${it.message}")
            emptyList()
        }

        return newMovieLoadResponse(title, url, TvType.NSFW, url) {
            this.posterUrl = poster
            this.year = year
            this.plot = description
            this.tags = tags
            this.recommendations = recommendations
            addActors(actresses)
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val response = app.get(data, interceptor = cloudflareKiller)
        getAndUnpack(response.text).let { unpacked ->
            val eslesme = """((?:[a-z0-9-]+\.)*surrit\.com)/([a-f0-9\-]{36})/""".toRegex().find(unpacked)
            val playlistId = eslesme?.groupValues?.get(2)
                ?: """/([a-f0-9\-]{36})/""".toRegex().find(unpacked)?.groupValues?.get(1)
            val surritHost = eslesme?.groupValues?.get(1)?.takeIf { it != "surrit.com" } ?: "c.surrit.com"

            if (playlistId != null) {
                callback.invoke(
                    newExtractorLink(
                        source = "MissAV",
                        name = "MissAV",
                        url = "https://$surritHost/$playlistId/playlist.m3u8",
                        type = ExtractorLinkType.M3U8
                    ) {
                        this.referer = "$mainUrl/"
                        this.headers = mapOf("Referer" to "$mainUrl/")
                    }
                )
            }
        }

        try {
            val doc = response.document
            val title = doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim().toString()
            val javCode = "([a-zA-Z]+-\\d+)".toRegex().find(title)?.groups?.get(1)?.value
            if(!javCode.isNullOrEmpty())
            {
                val query = "$subtitleCatUrl/index.php?search=$javCode"
                val subDoc = app.get(query, timeout = 15).document
                val subList = subDoc.select("td a")
                for(item in subList)
                {
                    if(item.text().contains(javCode,ignoreCase = true))
                    {
                        val fullUrl = "$subtitleCatUrl/${item.attr("href")}"
                        val pDoc = app.get(fullUrl, timeout = 10).document
                        val sList = pDoc.select(".col-md-6.col-lg-4")
                        for(item in sList)
                        {
                            try {
                                val language = item.select(".sub-single span:nth-child(2)").text()
                                val text = item.select(".sub-single span:nth-child(3) a")
                                if(text != null && text.size > 0 && text[0].text() == "Download")
                                {
                                    val url = "$subtitleCatUrl${text[0].attr("href")}"
                                    subtitleCallback.invoke(
                                        SubtitleFile(
                                            language.replace("\uD83D\uDC4D \uD83D\uDC4E",""),  // Use label for the name
                                            url     // Use extracted URL
                                        )
                                    )
                                }
                            } catch (e: Exception) { }
                        }

                    }
                }

            }
        } catch (e: Exception) { }
        return true
    }
}