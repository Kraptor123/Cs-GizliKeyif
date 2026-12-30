// ! Bu araç @Kraptor123 tarafından | @Cs-GizliKeyif için yazılmıştır.
package com.byayzen
import com.kraptor.ortak.extractor.*

import com.kraptor.*
import com.lagradost.cloudstream3.extractors.EmturbovidExtractor
import com.lagradost.cloudstream3.extractors.FileMoonSx
import com.lagradost.cloudstream3.extractors.StreamTape
import com.lagradost.cloudstream3.extractors.VidStack
import com.lagradost.cloudstream3.extractors.Voe
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class JavseenPlugin: Plugin() {
    override fun load() {
        registerMainAPI(Javseen())

        Filemoon.DOMAINS.forEach { registerExtractorAPI(Filemoon(it)) }
        VidHidePro.DOMAINS.forEach { registerExtractorAPI(VidHidePro(it)) }
        Streamwish.DOMAINS.forEach { registerExtractorAPI(Streamwish(it)) }
        LULUBASE.DOMAINS.forEach { registerExtractorAPI(LULUBASE(it)) }
        Player4Me.DOMAINS.forEach { registerExtractorAPI(Player4Me(it)) }
        DoodStream.DOMAINS.forEach { registerExtractorAPI(DoodStream(it)) }
        StreamTAPE.DOMAINS.forEach { registerExtractorAPI(StreamTAPE(it)) }
        Maxstream.DOMAINS.forEach { registerExtractorAPI(Maxstream(it)) }
        VOE.DOMAINS.forEach { registerExtractorAPI(VOE(it)) }
        SavedVids.DOMAINS.forEach { registerExtractorAPI(SavedVids(it)) }

        registerExtractorAPI(CloudWish())
        registerExtractorAPI(MixDropis())
        registerExtractorAPI(Javclan())
        registerExtractorAPI(Javggvideo())
        registerExtractorAPI(EmturbovidExtractor())
        registerExtractorAPI(VidNest())
        registerExtractorAPI(VidStack())
        registerExtractorAPI(StbP2P())
        registerExtractorAPI(Playerupnone())
        registerExtractorAPI(Turtleviplay())
        registerExtractorAPI(Turboviplay())
        registerExtractorAPI(Vidguardto())
        registerExtractorAPI(MixDropAG())
        registerExtractorAPI(MixDropMy())
        registerExtractorAPI(Vinovo())
        registerExtractorAPI(Playmate())
    }
}