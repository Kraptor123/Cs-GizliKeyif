// ! Bu araç @Kraptor123 tarafından | @Cs-GizliKeyif için yazılmıştır.
package com.kraptor

import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.extractors.MixDrop
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class LiveCamRipsPlugin: Plugin() {
    override fun load() {
        registerMainAPI(LiveCamRips())
        registerExtractorAPI(Xpornium())
        registerExtractorAPI(Abstream())
        registerExtractorAPI(UqloadVc())
        registerExtractorAPI(VidaraTo())
        registerExtractorAPI(StreamCash())
        registerExtractorAPI(MixDrop())
        registerExtractorAPI(VidStack())
        registerExtractorAPI(LiveCamR())
        registerExtractorAPI(Videosh())
        registerExtractorAPI(MyUpns())
        registerExtractorAPI(MyEmbedSeek())
        registerExtractorAPI(VipSeekPlayer())
    }
}