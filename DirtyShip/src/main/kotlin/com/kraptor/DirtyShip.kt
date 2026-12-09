// ! Bu araç @Kraptor123 tarafından | @Cs-GizliKeyif için yazılmıştır.

package com.kraptor

import com.lagradost.api.Log
import android.widget.ImageView
import com.fasterxml.jackson.annotation.JsonProperty
import org.jsoup.nodes.Element
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import com.lagradost.cloudstream3.LoadResponse.Companion.addActors
import com.lagradost.cloudstream3.LoadResponse.Companion.addTrailer
import org.json.JSONObject

class DirtyShip(val plugin: DirtyShipPlugin) : MainAPI() {
    override var mainUrl              = "https://dirtyship.com"
    override var name                 = "DirtyShip"
    override val hasMainPage          = true
    override var lang                 = "en"
    override val hasQuickSearch       = false
    override val supportedTypes       = setOf(TvType.NSFW)

    override val mainPage = mainPageOf(
        "${mainUrl}/category/amateur-fg/" to "Amateur",
        "${mainUrl}/category/anal-efgi/" to "Anal",
        "${mainUrl}/category/anime/" to "Anime",
        "${mainUrl}/category/asian-fgi/" to "Asian",
        "${mainUrl}/category/asmr-jkl/" to "ASMR",
        "${mainUrl}/category/big-boobs-jklm/" to "Big Boobs",
        "${mainUrl}/category/big-dick-1/" to "Big Dick",
        "${mainUrl}/category/blowjob-jkl/" to "Blowjob",
        "${mainUrl}/category/celebrity-fg/" to "Celebrity",
        "${mainUrl}/category/cosplayer-xy/" to "Cosplayer",
        "${mainUrl}/category/couple-c/" to "Couple",
        "${mainUrl}/category/fansly-ij/" to "Fansly",
        "${mainUrl}/category/indian-1/" to "Indian",
        "${mainUrl}/category/instagram-defg/" to "Instagram",
        "${mainUrl}/category/involuntary/" to "Involuntary",
        "${mainUrl}/category/loyalfans-a1/" to "LoyalFans",
        "${mainUrl}/category/onlyfans-lm/" to "OnlyFans",
        "${mainUrl}/category/patreon-fgi/" to "Patreon",
        "${mainUrl}/category/squirting-efgi/" to "Squirting",
        "${mainUrl}/category/teen-fgi/" to "Teen",
        "${mainUrl}/category/tiktok-1b/" to "TikTok",
        "${mainUrl}/category/twitch-d/" to "Twitch",
        "${mainUrl}/category/twitter-bc1/" to "Twitter",
        "${mainUrl}/category/uncategorized/" to "Uncategorized",
        "${mainUrl}/category/youtube-de/" to "YouTube",
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val document = if (page == 1) {
            app.get(request.data).document
        } else {
            app.get("${request.data}page/$page/").document
        }
        val home = document.select("li.thumi").mapNotNull { it.toMainPageResult() }

        return newHomePageResponse(
            list = HomePageList(
                name = request.name,
                list = home,
                isHorizontalImages = true
            )
        )
    }

    private fun Element.toMainPageResult(): SearchResponse? {
        val title     = this.selectFirst("a")?.attr("title") ?: return null
        val href      = fixUrlNull(this.selectFirst("a")?.attr("href")) ?: return null
        val posterUrl = fixUrlNull(this.selectFirst("img")?.attr("src"))

        return newMovieSearchResponse(title, href, TvType.NSFW) { this.posterUrl = posterUrl }
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        val document = app.get("${mainUrl}/page/$page/?search_param=all&s=${query}").document

        val aramaCevap = document.select("li.thumi").mapNotNull { it.toSearchResult() }
        return newSearchResponseList(aramaCevap, hasNext = true)
    }

    private fun Element.toSearchResult(): SearchResponse? {
        val title     = this.selectFirst("a")?.attr("title") ?: return null
        val href      = fixUrlNull(this.selectFirst("a")?.attr("href")) ?: return null
        val posterUrl = fixUrlNull(this.selectFirst("img")?.attr("src"))

        return newMovieSearchResponse(title, href, TvType.NSFW) { this.posterUrl = posterUrl }
    }

    override suspend fun quickSearch(query: String): List<SearchResponse>? = search(query)

    override suspend fun load(url: String): LoadResponse? {
        val document = app.get(url).document
        val galeriResimleri = document.select("div.col-md-7 div#album img").mapNotNull { it.attr("src") }
        Log.d("kraptor_$name", "galeriResimleri = ${galeriResimleri}")
        val title = document.selectFirst("h1")?.text()?.trim() ?: return null
        val topluResimler = galeriResimleri.joinToString(",") + "|$title"
        val poster = fixUrlNull(document.selectFirst("meta[property=og:image]")?.attr("content"))
        val description = "Sadece 18 Yaş ve Üzeri İçin Uygundur!"
        val tags = document.select("p.data-row a").map { it.text() }
        val recommendations = document.select("li.thumi").mapNotNull { it.toRecommendationResult() }
        val actors = document.select("div.content-data.clearfix ul.post_performers").map { aktor ->
            val actorIsim = aktor.selectFirst("a")?.attr("title").toString()
            val actorPoster = aktor.selectFirst("img")?.attr("src")
            Actor(name = actorIsim, actorPoster)
        }

        if (galeriResimleri.isNotEmpty()) {
            plugin.loadChapter(title, galeriResimleri)
            return newMovieLoadResponse(title, topluResimler, TvType.NSFW, topluResimler) {
                this.posterUrl = poster
                this.plot = "Bu bir resim galerisi!"
                this.tags = tags
                this.recommendations = recommendations
                addActors(actors)
            }
        } else {

            return newMovieLoadResponse(title, url, TvType.NSFW, url) {
                this.posterUrl = poster
                this.plot = description
                this.tags = tags
                this.recommendations = recommendations
                addActors(actors)
            }
        }
    }

    private fun Element.toRecommendationResult(): SearchResponse? {
        val title     = this.selectFirst("a")?.attr("title") ?: return null
        val href      = fixUrlNull(this.selectFirst("a")?.attr("href")) ?: return null
        val posterUrl = fixUrlNull(this.selectFirst("img")?.attr("src"))

        return newMovieSearchResponse(title, href, TvType.NSFW) { this.posterUrl = posterUrl }
    }

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        Log.d("kraptor_$name", "data = ${data}")
        if (data.contains(",")){
            val galeriResimleri = data.substringBefore("|").split(",").toList()
            val title = data.substringAfter("|")
            plugin.loadChapter(title, galeriResimleri)
        }
        val document = app.get(data).document
        val videoSource = document
            .selectFirst("div.embed-responsive source")
            ?.attr("src")
            .orEmpty()

        val finalVideoUrl = videoSource.ifBlank {
            val div = document.selectFirst("div[id^=wpfp_]")
            val dataItem = div
                ?.attr("data-item")
                ?.replace("&quot;", "\"")
                ?: ""
            val cleanJsonStr = dataItem
                .replace("\\/", "/")
            val json = JSONObject(cleanJsonStr)
            json
                .getJSONArray("sources")
                .getJSONObject(0)
                .getString("src")
        }

        Log.d("kraptor_$name", "finalVideoUrl = ${finalVideoUrl}")

        callback.invoke(newExtractorLink(
            source = "DirtyShip",
            name   = "DirtyShip",
            url    = finalVideoUrl,
            type   = INFER_TYPE,
            {
                quality = Qualities.Unknown.value
                referer = "${mainUrl}/"
                // CDN hotlink korumasi: Referer yoksa 404 donuyor, header olarak da acikca gonder
                headers = mapOf("Referer" to "${mainUrl}/")
            }
        ))
        return true
    }
}