// ! This Extension Made By @glitch-4984 for Cs-GizliKeyif

package com.glitch4984

import com.kraptor.ortak.extractor.*
import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin

@CloudstreamPlugin
class InternetChicksPlugin : BasePlugin() {
    override fun load() {
        registerMainAPI(InternetChicks())

        Filemoon.DOMAINS.forEach { registerExtractorAPI(Filemoon(it)) }
        StreamTAPE.DOMAINS.forEach { registerExtractorAPI(StreamTAPE(it)) }
        VOE.DOMAINS.forEach { registerExtractorAPI(VOE(it)) }
        VidHidePro.DOMAINS.forEach { registerExtractorAPI(VidHidePro(it)) }
        Streamwish.DOMAINS.forEach { registerExtractorAPI(Streamwish(it)) }
        DoodStream.DOMAINS.forEach { registerExtractorAPI(DoodStream(it)) }
    }
}
