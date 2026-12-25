// ! Bu araç @ByAyzen tarafından | @Cs-GizliKeyif için yazılmıştır.

package com.byayzen

import com.lagradost.api.Log
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import com.lagradost.cloudstream3.LoadResponse.Companion.addActors
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jsoup.nodes.Document

class Pimpbunny : MainAPI() {
    override var mainUrl = "https://pimpbunny.com"
    override var name = "Pimpbunny"
    override val hasMainPage = true
    override var lang = "en"
    override val hasQuickSearch = true
    override val supportedTypes = setOf(TvType.NSFW)
    override val vpnStatus = VPNStatus.MightBeNeeded

    private val tag             = "gizlikeyif_${name}"
    private val cloudflareKiller = BunnyShieldKiller()

    // Bunny Shield, sadece UA+Referer ile gelen gorsel isteklerini 403'luyor; tarayici gibi basliklar gerekiyor.
    private val imageHeaders = mapOf(
        "User-Agent" to BunnyShieldKiller.USER_AGENT,
        "Referer" to "$mainUrl/",
        "Accept" to "image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8",
        "Accept-Language" to "en-US,en;q=0.9",
        "Sec-Fetch-Dest" to "image",
        "Sec-Fetch-Mode" to "no-cors",
        "Sec-Fetch-Site" to "same-origin"
    )

    // Site hizli istek siniri koyuyor: sayfa istekleri tek tek, arada 2.5 sn.
    private val rateGate = Mutex()
    private var lastRequest = 0L

    override val mainPage = mainPageOf(
        MainPageData(data = "${mainUrl}/videos",             name = "Newest Videos",   horizontalImages = true),
        MainPageData(data = "${mainUrl}/",                   name = "Featured Videos", horizontalImages = true),
        MainPageData(data = "${mainUrl}/onlyfans-creators/", name = "Newest Models",   horizontalImages = false)
    )

    private fun isBusyPage(html: String): Boolean = html.contains("site is very busy right now")

    private suspend fun <T> spaced(block: suspend () -> T): T = rateGate.withLock {
        val wait = lastRequest + 2_500L - System.currentTimeMillis()
        if (wait > 0) delay(wait)
        try {
            block()
        } finally {
            lastRequest = System.currentTimeMillis()
        }
    }

    private suspend fun fetchDocument(url: String): Document {
        val document = spaced {
            app.get(
                url = url,
                interceptor = cloudflareKiller,
                headers = mapOf("Referer" to "$mainUrl/")
            ).document
        }
        if (!isBusyPage(document.html())) return document
        Log.d(tag, "busy page, retrying: $url")
        delay(12_000L)
        return spaced {
            app.get(
                url = url,
                interceptor = cloudflareKiller,
                headers = mapOf("Referer" to "$mainUrl/")
            ).document
        }
    }

    private suspend fun fetchText(url: String): String {
        val text = spaced { app.get(url, interceptor = cloudflareKiller).text }
        if (!isBusyPage(text)) return text
        Log.d(tag, "busy page, retrying: $url")
        delay(12_000L)
        return spaced { app.get(url, interceptor = cloudflareKiller).text }
    }

    // Kart: div.col icindeki _wrapper_ div'i (sinif sonekleri her surumde degisiyor).
    private val cardSelector = "div.col > div[class*=\"_wrapper_\"]"

    // Video kartlari; creator kartlarinda /videos/ linki yok.
    private fun Document.videoCards(): List<Element> =
        select(cardSelector).filter { it.selectFirst("a[href*=\"/videos/\"]") != null }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val url = if (page <= 1) {
            request.data
        } else {
            "${request.data.removeSuffix("/")}/$page/"
        }

        val document = fetchDocument(url)

        val isModel = request.name == "Newest Models"
        val cards = if (isModel) document.select(cardSelector) else document.videoCards()
        val home = cards.mapNotNull {
            it.toSearchResult(isModel)
        }.distinctBy { it.url }

        return newHomePageResponse(
            list = HomePageList(
                name = request.name,
                list = home,
                isHorizontalImages = !isModel
            ),
            hasNext = home.isNotEmpty()
        )
    }

    // attr() eksik ozellikte "" doner (null degil), bu yuzden ?: zinciri calismaz; ilk dolu olani sec.
    private fun pickImage(img: Element?): String? = rawPickImage(img)
        // Android 11 AVIF cozemiyor; ?format=avif&quality=100 kalkinca duz .jpg gelir.
        ?.replace(Regex("[?&]format=avif(&quality=\\d+)?"), "")

    private fun rawPickImage(img: Element?): String? {
        if (img == null) return null
        for (a in listOf("data-original", "data-src", "data-webp", "data-lazy-src", "data-thumb", "src")) {
            val v = img.attr(a).trim()
            if (v.isNotEmpty() && !v.startsWith("data:")) return v
        }
        return listOf("data-srcset", "srcset").map { img.attr(it).trim() }.firstOrNull { it.isNotEmpty() }
            ?.substringBefore(",")?.trim()?.substringBefore(" ")?.takeIf { it.isNotEmpty() && !it.startsWith("data:") }
    }

    private fun Element.toSearchResult(isModel: Boolean = true): SearchResponse? {
        // Reklam kartlari # ya da dis siteye link verir; burada elenir.
        val rawHref = selectFirst("a[href]")?.attr("href")?.trim() ?: return null
        if (rawHref.isEmpty()) return null
        if (!rawHref.startsWith("/") && !rawHref.startsWith(mainUrl)) return null

        val href = fixUrlNull(rawHref) ?: return null

        // Baslik: video kartinda da creator kartinda da div'in title niteligi var.
        val title = selectFirst("div[title]")?.attr("title")?.trim()?.takeIf { it.isNotEmpty() }
            ?: selectFirst("img[alt]")?.attr("alt")?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        val posterUrl = fixUrlNull(pickImage(selectFirst("img")))

        return if (isModel || href.contains("/onlyfans-creators/") || href.contains("/onlyfans-models/")) {
            newTvSeriesSearchResponse(title, href, TvType.NSFW) {
                this.posterUrl = posterUrl
                this.posterHeaders = imageHeaders
            }
        } else {
            newMovieSearchResponse(title, href, TvType.NSFW) {
                this.posterUrl = posterUrl
                this.posterHeaders = imageHeaders
            }
        }
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        val q = java.net.URLEncoder.encode(query, "UTF-8").replace("+", "%20")
        // Sayfalama ?videos_page=N ile; /search/q/N/ artik calismiyor.
        val searchUrl = if (page <= 1) "$mainUrl/search/$q/" else "$mainUrl/search/$q/?videos_page=$page"
        val document = fetchDocument(searchUrl)
        val results = document.videoCards().mapNotNull {
            it.toSearchResult(isModel = false)
        }.distinctBy { it.url }

        return newSearchResponseList(results, hasNext = results.isNotEmpty())
    }

    override suspend fun quickSearch(query: String): List<SearchResponse>? = search(query, 1).items

    // Astro, her degeri [0, v] ve her diziyi [1, [...]] olarak sarar.
    private fun astroValue(value: Any?): Any? {
        if (value !is List<*> || value.size != 2) return value
        val inner = value[1]
        if (value[0] == 1 && inner is List<*>) return inner.map { astroValue(it) }
        return if (inner is Map<*, *>) inner.mapValues { astroValue(it.value) } else inner
    }

    // Oynatici adasinin props'u: kaynaklar ve oyuncular burada.
    private fun playerProps(document: Document): Map<String, Any?> {
        val raw = document.selectFirst("astro-island[component-url*=OpenPlayer]")?.attr("props").orEmpty()
        val root = AppUtils.tryParseJson<Map<String, Any?>>(raw) ?: return emptyMap()
        return root.mapValues { astroValue(it.value) }
    }

    override suspend fun load(url: String): LoadResponse? {
        Log.d(tag, "Load url: $url")
        val document = fetchDocument(url)
        if (isBusyPage(document.html())) return null

        val title = document.selectFirst("meta[property=og:title]")?.attr("content")?.trim()
            ?: document.selectFirst("h1:not(:contains(This site is for adults only))")?.text()?.trim()
            ?: return null

        val description = document.selectFirst("meta[property=og:description]")?.attr("content")?.trim()

        val mainPoster = fixUrlNull(document.selectFirst("meta[property=og:image]")?.attr("content"))

        val duration = document.selectFirst("meta[property=video:duration]")?.attr("content")?.toIntOrNull()

        val year = document.selectFirst("meta[property=video:release_date]")?.attr("content")?.let {
            Regex("\\d{4}").find(it)?.value?.toIntOrNull()
        }

        // Etiketler sayfanin meta etiketlerinde; menu linkleri alinmaz.
        val tags = document.select("meta[property=video:tag]").map { it.attr("content").trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        val player = playerProps(document)
        val actors = (player["models"] as? List<*>).orEmpty().mapNotNull { m ->
            val model = m as? Map<*, *> ?: return@mapNotNull null
            val name = (model["name"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val image = (model["thumbnailUrl"] as? String)?.replace("format=avif", "format=webp")
            Actor(name, fixUrlNull(image))
        }.distinct()

        val recommendations = document.videoCards()
            .mapNotNull { it.toSearchResult(isModel = false) }
            .distinctBy { it.url }

        val isSeries = url.contains("/onlyfans-creators/") || url.contains("/onlyfans-models/") || url.contains("/categories/")

        return if (isSeries) {
            val episodes = mutableListOf<Episode>()
            // Sayfa numaralari /N/ linkleri; per_page ve diger linkler bu desene uymaz.
            val lastPage = document.select("a[href]").mapNotNull {
                Regex("/(\\d+)/$").find(it.attr("href"))?.groupValues?.get(1)?.toIntOrNull()
            }.maxOrNull() ?: 1

            for (i in 1..minOf(lastPage, 3)) {
                val pageDoc = if (i == 1) document else fetchDocument("${url.removeSuffix("/")}/$i/")

                val cards = pageDoc.videoCards()
                if (cards.isEmpty()) break
                cards.forEach { card ->
                    val epHref = fixUrlNull(card.selectFirst("a[href]")?.attr("href"))
                    if (epHref != null) {
                        episodes.add(newEpisode(epHref) {
                            this.name = card.selectFirst("div[title]")?.attr("title")?.trim()
                            this.posterUrl = fixUrlNull(pickImage(card.selectFirst("img")))
                        })
                    }
                }
            }

            newTvSeriesLoadResponse(title, url, TvType.NSFW, episodes.distinctBy { it.data }) {
                this.posterUrl = mainPoster ?: actors.firstOrNull()?.image
                this.posterHeaders = imageHeaders
                this.plot = description
                this.tags = tags
                this.duration = duration
                this.year = year
                this.recommendations = recommendations
                addActors(actors)
            }
        } else {
            newMovieLoadResponse(title, url, TvType.NSFW, url) {
                this.posterUrl = mainPoster ?: actors.firstOrNull()?.image
                this.posterHeaders = imageHeaders
                this.plot = description
                this.duration = duration
                this.year = year
                this.tags = tags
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
        Log.d(tag, "loadLinks data = $data")
        val response = fetchText(data)
        // 720p ustu oynamiyor, listeye alinmaz.
        val upTo720: (ExtractorLink) -> Unit = { if (it.quality <= Qualities.P720.value) callback(it) }

        // Yeni oynatici kaynaklari flashvars yerine adanin props'unda tutuyor.
        val sources = playerProps(Jsoup.parse(response))["sources"] as? List<*>
        var found = false
        for (s in sources.orEmpty()) {
            val source = s as? Map<*, *> ?: continue
            val src = source["src"] as? String ?: continue
            if (src.isEmpty()) continue
            found = true
            upTo720(newExtractorLink(
                source = name,
                name = name,
                url = src,
                type = INFER_TYPE
            ) {
                this.quality = getQualityFromName("${source["name"]}")
                this.referer = data
                this.headers = cloudflareKiller.mediaHeaders(data)
            })
        }
        if (found) return true

        return KtPlayerExtractor.getLinks(
            sourceName         = name,
            mainUrl            = mainUrl,
            pageUrl            = data,
            pageHtml           = response,
            cookieHeaders      = cloudflareKiller.mediaHeaders(data),
            callback           = upTo720
        )
    }
}
