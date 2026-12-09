package com.kraptor

import android.util.Log
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import java.net.URI

open class LuluBase : com.kraptor.ortak.extractor.LULUBASE() {
    override val name = "LuluStream"
    override val mainUrl = "https://lulustream.com"

    override suspend fun getUrl(
        url: String,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) = super.getUrl(url.replace("/d/", "/e/"), referer, subtitleCallback, callback)
}

class LuluStream : LuluBase() {
    override val name = "LuluStream"
    override val mainUrl = "https://lulustream.com"
}

class LuluVid : LuluBase() {
    override val name = "LuluVid"
    override val mainUrl = "https://luluvid.com"
}

class LuluVdo : LuluBase() {
    override val name = "LuluVdo"
    override val mainUrl = "https://luluvdo.com"
}

class LuluPvp : LuluBase() {
    override val name = "LuluPvp"
    override val mainUrl = "https://lulupvp.com"
}

class Lulu0 : LuluBase() {
    override val name = "LuluStream"
    override val mainUrl = "https://lulu0.ovh"
}

class StreamHiHi : LuluBase() {
    override val name = "StreamHiHi"
    override val mainUrl = "https://streamhihi.com"
}

class LuluPlayGo : LuluBase() {
    override val name = "LuluStream"
    override val mainUrl = "https://lplaygo.com"
}
