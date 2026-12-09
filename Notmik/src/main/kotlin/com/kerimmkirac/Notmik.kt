// ! Bu araç @kerimmkirac tarafından | @Cs-GizliKeyif için yazılmıştır.

package com.kerimmkirac

import com.lagradost.api.Log
import org.jsoup.nodes.Element
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import com.lagradost.cloudstream3.LoadResponse.Companion.addActors
import com.lagradost.cloudstream3.LoadResponse.Companion.addTrailer

class Notmik : MainAPI() {
    override var mainUrl              = "https://www.notmik.com"
    override var name                 = "Notmik"
    override val hasMainPage          = true
    override var lang                 = "tr"
    override val hasQuickSearch       = false
    override val supportedTypes       = setOf(TvType.NSFW)

    override val mainPage = mainPageOf(
        "${mainUrl}"      to "Tüm Videolar",
        "${mainUrl}/porno/anne"   to "Üvey Anne",
        "${mainUrl}/porno/esmer" to "Esmer",
        "${mainUrl}/porno/ensest"  to "Ensest",
        "${mainUrl}/porno/konulu"  to "Konulu",
        "${mainUrl}/porno/milf"  to "Milf",
        "${mainUrl}/porno/latin"  to "Latin",
        "${mainUrl}/porno/asyali"  to "Asyalı",
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val document = app.get("${request.data}/page/$page").document
        val home = document.select("div.item-video").mapNotNull { it.toMainPageResult() }

        return newHomePageResponse(
            list = HomePageList(
                name = request.name,
                list = home,
                isHorizontalImages = true
            )
        )
    }

    private fun Element.toMainPageResult(): SearchResponse? {
        val anchor = selectFirst("a.clip-link") ?: return null
        val href = fixUrlNull(anchor.attr("href")) ?: return null
        val title = anchor.attr("title")?.trim() ?: return null
        val poster = fixUrlNull(this.selectFirst("img")?.attr("src"))

        return newMovieSearchResponse(title, "$href|$poster", TvType.NSFW){
            posterUrl = poster
        }
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val results = mutableListOf<SearchResponse>()

        for (page in 1..3) {
            val document = app.get("${mainUrl}/page/$page/?s=${query}").document
            val pageResults = document.select("div.item-video").mapNotNull { it.toSearchResult() }

            if (pageResults.isEmpty()) break

            results.addAll(pageResults)
        }

        return results
    }

    private fun Element.toSearchResult(): SearchResponse? {
        val anchor = selectFirst("a.clip-link") ?: return null
        val href = fixUrlNull(anchor.attr("href")) ?: return null
        val title = anchor.attr("title")?.trim() ?: return null
        val poster = fixUrlNull(this.selectFirst("img")?.attr("src"))
        return newMovieSearchResponse(title, "$href|$poster", TvType.NSFW){
            posterUrl = poster
        }
    }

    override suspend fun quickSearch(query: String): List<SearchResponse> = search(query)

    override suspend fun load(data: String): LoadResponse? {
        val (url, poster) = data.split("|").let {
            it[0] to it.getOrNull(1)
        }

        val doc = app.get(url).document

        val title = doc.selectFirst("div.inner.cf h1")?.text()?.trim() ?: return null
        val description = doc.selectFirst("div.entry-content.rich-content p")?.text()?.trim()
        val tags = doc.select("span.kategoriPorno a").map { it.text().trim() }

        return newMovieLoadResponse(title, data, TvType.NSFW, data) {
            this.plot = description
            this.tags = tags
            this.posterUrl = poster
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        Log.d("Notmik", "loadLinks başladı - data: $data")
        try {
            val (url, _) = data.split("|").let {
                it[0] to it.getOrNull(1)
            }
            Log.d("Notmik", "URL çıkarıldı - url: $url")
            val document = app.get(url).document
            Log.d("Notmik", "Sayfa yüklendi")
            val iframe = document.selectFirst("div.screen.fluid-width-video-wrapper.player iframe")
                ?.attr("src")
            Log.d("Notmik", "iframe bulundu - iframe: $iframe")
            if (iframe.isNullOrEmpty()) {

                Log.d("Notmik", "iframe boş!")
                return false
            }
            val idRegex = Regex("pornolar/([^.]+)\\.html")
            val matchResult = idRegex.find(iframe)
            val videoId = matchResult?.groups?.get(1)?.value
            Log.d("Notmik", "videoId çıkarıldı - videoId: $videoId")
            if (videoId.isNullOrEmpty()) {

                Log.d("Notmik", "videoId boş!")
                return false
            }
            val apiUrl      = "https://newapi.reqcdn.com/api/url.php?id=$videoId&siteid=3"
            Log.d("Notmik", "API çağrısı yapılıyor - apiUrl: $apiUrl")
            val apiResponse = app.get(apiUrl, referer = "$mainUrl/", headers = mapOf("Origin" to mainUrl)).text
            Log.d("Notmik", "API yanıtı - apiResponse: $apiResponse")
            val urlRegex    = Regex("\"url\":\"([^\"]+)\"")
            val videoUrl    = urlRegex.find(apiResponse)?.groups?.get(1)?.value?.replace("\\/", "/")?.let { fixUrlNull(it) }
            if (videoUrl == null) {
                Log.d("Notmik", "videoUrl boş!")
                return false
            }
            val linkType    = when {
                videoUrl.contains(".m3u8") -> ExtractorLinkType.M3U8
                videoUrl.contains(".mpd")  -> ExtractorLinkType.DASH
                else                       -> ExtractorLinkType.VIDEO
            }
            callback.invoke(
                newExtractorLink(
                    name = name,
                    source = name,
                    url = videoUrl,
                    type = linkType
                ) {
                    this.referer = "$mainUrl/"
                    this.headers = mapOf("Referer" to "$mainUrl/", "Origin" to mainUrl)
                    this.quality = Qualities.Unknown.value
                }
            )
            Log.d("Notmik", "ExtractorLink başarıyla oluşturuldu")
            return true
        } catch (e: Exception) {
            Log.d("Notmik", "hata oluştu: ${e.message}")
            return false
        }
    }
}