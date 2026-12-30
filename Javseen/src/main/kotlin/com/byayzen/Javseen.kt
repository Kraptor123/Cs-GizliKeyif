// ! Bu araç @ByAyzen tarafından | @Cs-GizliKeyif için yazılmıştır.

package com.byayzen

import android.util.Base64
import com.fasterxml.jackson.module.kotlin.readValue
import com.lagradost.api.Log
import org.jsoup.nodes.Element
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import com.lagradost.cloudstream3.LoadResponse.Companion.addActors
import com.lagradost.cloudstream3.LoadResponse.Companion.addTrailer
import org.json.JSONObject
import org.jsoup.Jsoup

class Javseen : MainAPI() {
    override var mainUrl = "https://javseen.tv"
    override var name = "Javseen"
    override val hasMainPage = true
    override var lang = "ja"
    override val hasQuickSearch = false
    override val supportedTypes = setOf(TvType.NSFW)

    override val mainPage = mainPageOf(
        "${mainUrl}/recent/" to "Recent Videos",
        "${mainUrl}/jav-censored/" to "Jav Censored",
        "${mainUrl}/solowork/" to "Solowork",
        "${mainUrl}/amateur/" to "Amateur",
        "${mainUrl}/asian/" to "Asian",
        "${mainUrl}/japan-sex/" to "Japan Sex",
        "${mainUrl}/big-tits/" to "Big Tits",
        "${mainUrl}/huge-butt/" to "Huge Butt",
        "${mainUrl}/slender/" to "Slender",
        "${mainUrl}/bbw/" to "BBW",
        "${mainUrl}/mature-woman/" to "Mature Woman",
        "${mainUrl}/married-woman/" to "Married Woman",
        "${mainUrl}/mother/" to "Mother",
        "${mainUrl}/school/" to "School",
        "${mainUrl}/teacher/" to "Teacher",
        "${mainUrl}/cosplay/" to "Cosplay",
        "${mainUrl}/creampie/" to "Creampie",
        "${mainUrl}/hardcore/" to "Hardcore",
        "${mainUrl}/handjob/" to "Handjob",
        "${mainUrl}/deep-throating/" to "Deep Throating",
        "${mainUrl}/facials/" to "Facials",
        "${mainUrl}/squirting/" to "Squirting",
        "${mainUrl}/pov/" to "POV",
        "${mainUrl}/lesbian/" to "Lesbian",
        "${mainUrl}/mosaic/" to "Mosaic"
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val baseUrl = request.data.removeSuffix("/")
        val isRecent = baseUrl.endsWith("/recent")
        val ajaxParam = if (isRecent) "browse_videos" else "category_videos"

        val url = if (page <= 1) "$baseUrl/?ajax=$ajaxParam" else "$baseUrl/$page/?ajax=$ajaxParam"
        Log.d("Ayzen", "URL: $url")

        val json = app.get(
            url,
            headers = mapOf(
                "Accept" to "*/*",
                "Referer" to if (page <= 1) "$baseUrl/" else "$baseUrl/$page/"
            )
        ).parsedSafe<Anamenujson>()

        val document = json?.html?.let { Jsoup.parse(it) } ?: return newHomePageResponse(request.name, emptyList())
        val home = document.select("li[id^=video-]").mapNotNull { it.toMainPageResult() }
        Log.d("Ayzen", "İçerik: ${home.size}")

        return newHomePageResponse(request.name, home)
    }

    private fun Element.toMainPageResult(): SearchResponse? {
        val link = this.selectFirst("a.thumbnail") ?: return null
        val title = link.selectFirst("span.video-title")?.text()?.trim() ?: link.attr("title")
        val href = fixUrlNull(link.attr("href")) ?: return null
        val posterUrl = fixUrlNull(link.selectFirst("img")?.attr("src"))

        return newMovieSearchResponse(title, href, TvType.NSFW) {
            this.posterUrl = posterUrl
        }
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        val encodedQuery = java.net.URLEncoder.encode(query, "UTF-8")

        val url = if (page <= 1) {
            "$mainUrl/search/video/?ajax=search_results&s=$encodedQuery&o=recent"
        } else {
            "$mainUrl/search/video/?ajax=search_results&s=$encodedQuery&o=recent&page=$page"
        }
        val response = app.get(url)
        val document = if (url.contains("ajax")) {
            try {
                val json = JSONObject(response.text)
                Jsoup.parse(json.optString("html"))
            } catch (e: Exception) {
                response.document
            }
        } else {
            response.document
        }
        val results = document.select("li[id^=video-]").mapNotNull { it.toMainPageResult() }
        return newSearchResponseList(results, hasNext = results.isNotEmpty())
    }



    override suspend fun quickSearch(query: String): List<SearchResponse>? = search(query)

    override suspend fun load(url: String): LoadResponse? {
        val document = app.get(url).document

        val title = document.selectFirst("h1")?.text()?.trim() ?: return null
        val poster = fixUrlNull(document.selectFirst("meta[property=og:image]")?.attr("content"))
        val description = document.selectFirst("meta[name=description]")?.attr("content")?.trim()

        val contentContainer = document.select("div.content-container")
        val yearText = contentContainer.text()
        val year =
            Regex("""Release Day: (\d{4})""").find(yearText)?.groupValues?.get(1)?.toIntOrNull()

        val detailBox = document.select("div.col-xs-12.col-sm-6.col-md-8")
        val tags = detailBox.select("a:has(i.fa-th-list)").map { it.text().trim() }.distinct()

        val actors = detailBox.select("a[href*='/pornstar/']").map {
            Actor(it.text().trim())
        }.ifEmpty {
            Regex("""type pornstar (.+) and""").find(description ?: "")?.groupValues?.get(1)?.let {
                listOf(Actor(it))
            }
        } ?: emptyList()

        val duration =
            document.selectFirst("meta[property=og:video:duration]")?.attr("content")?.toIntOrNull()
                ?.let { it / 60 }

        val episodes = document.select("button.button_choice_server").mapNotNull { btn ->
            val encodedList = btn.attr("data-embeds")
            if (encodedList.isNotEmpty()) {
                mapper.readValue<List<String>>(String(Base64.decode(encodedList, Base64.DEFAULT), Charsets.UTF_8))
            } else {
                val encodedEmbed = btn.attr("data-embed").ifEmpty { return@mapNotNull null }
                listOf(String(Base64.decode(encodedEmbed, Base64.DEFAULT), Charsets.UTF_8))
            }
        }

        val recommendations = document.select("ul.videos.related li").mapNotNull { element ->
            val aTag = element.selectFirst("a.thumbnail") ?: return@mapNotNull null
            val recTitle =
                aTag.attr("title").ifEmpty { element.selectFirst("span.video-title")?.text() }
                    ?: return@mapNotNull null
            val recHref = aTag.attr("href") ?: return@mapNotNull null
            val recPoster = element.selectFirst("img")?.attr("src")

            newMovieSearchResponse(recTitle, fixUrl(recHref), TvType.NSFW) {
                this.posterUrl = recPoster
            }
        }

        return newMovieLoadResponse(title, url, TvType.NSFW, episodes) {
            this.posterUrl = poster
            this.plot = description
            this.year = year
            this.tags = tags
            this.duration = duration
            addActors(actors)
            this.recommendations = recommendations
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        var found = false
        try {
            mapper.readValue<List<List<String>>>(data).forEach { embeds ->
                for (url in embeds) {
                    var linked = false
                    Log.d("LoadLinks", "JSON URL: $url")
                    Log.d("Ayzen", "Extractor (JSON): $url")
                    loadExtractor(url, subtitleCallback) {
                        linked = true
                        found = true
                        callback(it)
                    }
                    if (linked) break
                }
            }
        } catch (e: Exception) {
            Jsoup.parse(data).select(".button_choice_server").forEach { element ->
                element.attr("data-embed").takeIf { it.isNotEmpty() }?.let { encoded ->
                    val decoded =
                        String(android.util.Base64.decode(encoded, android.util.Base64.DEFAULT))
                    Log.d("LoadLinks", "HTML Decoded: $decoded")
                    Log.d("Ayzen", "Extractor'a gönderilen URL (HTML): $decoded")
                    loadExtractor(decoded, subtitleCallback) {
                        found = true
                        callback(it)
                    }
                }
            }
        }

        return found
    }
}

data class Anamenujson(
    val status: Int,
    val html: String?
)