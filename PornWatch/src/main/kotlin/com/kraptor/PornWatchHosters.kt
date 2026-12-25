// ! Bu araç @Kraptor123 tarafından | @Cs-GizliKeyif için yazılmıştır.
package com.kraptor

import android.util.Base64
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.utils.ExtractorApi
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.math.BigInteger
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.ceil

private fun hostOrigin(url: String): String = URI(url).let { "${it.scheme}://${it.host}" }

private fun hexDecode(hex: String): ByteArray? =
    runCatching { ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() } }
        .getOrNull()?.takeIf { hex.length % 2 == 0 }

private fun b64(s: String): ByteArray = Base64.decode(s, Base64.DEFAULT)

private fun BigInteger.fixed32(): ByteArray {
    val raw = toByteArray().takeLast(32).toByteArray()
    return ByteArray(32 - raw.size) + raw
}

private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray =
    Mac.getInstance("HmacSHA256").run {
        // an empty key gives the same MAC as one zero byte (HMAC pads keys with zeros)
        init(SecretKeySpec(if (key.isEmpty()) ByteArray(1) else key, "HmacSHA256"))
        doFinal(data)
    }

// HKDF-SHA256 with 32 output bytes (one block): extract with the salt, expand once.
private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray): ByteArray =
    hmacSha256(hmacSha256(salt, ikm), info + byteArrayOf(1))

// Seen: the player config (#pl-cfg) carries a signed HLS playlist as `src`.
class SeenSt(override var mainUrl: String) : ExtractorApi() {
    override var name = "Seen"
    override val requiresReferer = false

    companion object {
        val DOMAINS = listOf("https://seen.st")
    }

    override suspend fun getUrl(
        url: String,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
        val origin = hostOrigin(url)
        val cfg = app.get(url, referer = referer).document.getElementById("pl-cfg")
            ?.let { it.data().ifEmpty { it.text() } } ?: return
        val src = JSONObject(cfg).opt("src") as? String
        if (src.isNullOrEmpty()) return
        callback(newExtractorLink(name, name, src, ExtractorLinkType.M3U8) {
            this.referer = "$origin/"
            this.quality = 0
            this.headers = mutableMapOf("Origin" to origin)
        })
    }
}

// FlyFile: the assign API gives a streaming host and a token for the 480p playlist.
// shortcut: only the 480p rendition is known, upgrade when a capture shows the rendition list.
class FlyFile(override var mainUrl: String) : ExtractorApi() {
    override var name = "FlyFile"
    override val requiresReferer = false

    companion object {
        val DOMAINS = listOf("https://aflyf.cam", "https://flyf.lat", "https://flyfile.app")
    }

    override suspend fun getUrl(
        url: String,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
        val code = Regex("""/(?:e|embed)/([A-Za-z0-9]+)""").find(url)?.groupValues?.get(1) ?: return
        val origin = hostOrigin(url)
        val body = app.get(
            "https://api.flyfile.app/api/streaming/assign/$code",
            headers = mapOf(
                "Accept" to "application/json, text/plain, */*",
                "Origin" to origin,
                "Referer" to url,
                "x-flyfile-host" to URI(url).host,
                "x-flyfile-view" to "embed",
                "x-embed-referrer" to (referer ?: "$origin/"),
                "x-adblock-detected" to "0"
            )
        ).text
        val decoded = JSONObject(body)
        val host = decoded.opt("url") as? String
        val token = decoded.opt("token") as? String
        if (host.isNullOrEmpty() || token.isNullOrEmpty()) return
        val playlist = "$host/hls/$token/480p/index.m3u8?t=${UUID.randomUUID()}"
        callback(newExtractorLink(name, name, playlist, ExtractorLinkType.M3U8) {
            this.referer = url
            this.quality = 480
            this.headers = mutableMapOf("Origin" to origin)
        })
    }
}

// PeeStream: the segment key comes from a P-256 ECDH exchange (/kx), with the raw /k key as fallback.
// The HLS playlist is rebuilt and served from loopback with its key.
// shortcut: only the muxed audio track is rebuilt. A separate audio track or UHD variant gives up.
class PeeStream(override var mainUrl: String) : ExtractorApi() {
    override var name = "PeeStream"
    override val requiresReferer = false

    companion object {
        val DOMAINS = listOf("https://peeplayer.com", "https://peestream.com")
    }

    override suspend fun getUrl(
        url: String,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
        val origin = hostOrigin(url)
        val html = app.get(url, referer = referer).text
        val msgId = Regex("""var MSG_ID = (\d+)""").find(html)?.groupValues?.get(1) ?: return
        val dursRaw = Regex("""var VID_DURS = \[([0-9.,\s]+)\]""").find(html)?.groupValues?.get(1) ?: return
        val durations = dursRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (durations.isEmpty() || durations.any { it.toDoubleOrNull() == null }) return
        val uhd = Regex("""var UHD = ([^;]+);""").find(html)?.groupValues?.get(1)?.trim()
        if (uhd != null && uhd != "null") return
        val auds = Regex("""var AUDS = \[(.*?)\];""", RegexOption.DOT_MATCHES_ALL)
            .find(html)?.groupValues?.get(1)?.trim().orEmpty()
        if (auds.isNotEmpty()) {
            val trackIds = Regex("id\\s*:\\s*\"([^\"]*)\"").findAll(auds).map { it.groupValues[1] }.toList()
            if (trackIds.any { it.isNotEmpty() } || trackIds.size > 1) return
        }
        val targetDuration = Regex("""var VID_TD = (\d+)""").find(html)?.groupValues?.get(1)?.toIntOrNull()
            ?: durations.maxOf { ceil(it.toDouble()).toInt() }

        val kart = Regex("KART = \"([^\"]+)\"").find(html)?.groupValues?.get(1)
        val stok = Regex("var STOK = \"([^\"]+)\"").find(html)?.groupValues?.get(1)
        val key = (if (kart != null) exchangeKey(origin, url, msgId, kart) else null)
            ?: rawKey(origin, url, msgId, stok)
        if (key == null || key.size !in listOf(16, 24, 32)) return

        val keyUrl = PeeStreamServer.register(key, "application/octet-stream", "key")
        val playlist = peeStreamPlaylist(origin, msgId, durations, targetDuration, keyUrl)
        val playlistUrl = PeeStreamServer.register(
            playlist.toByteArray(Charsets.UTF_8), "application/vnd.apple.mpegurl", "m3u8"
        )
        callback(newExtractorLink(name, name, playlistUrl, ExtractorLinkType.M3U8) {
            this.referer = url
            this.quality = 0
            this.headers = mutableMapOf("Origin" to origin)
        })
    }

    // The player's /kx exchange: fresh P-256 pair, ECDH, HKDF with the card nonce as salt,
    // then AES-GCM unwrap of the segment key. Tries peestream.com first, then the embed origin.
    private suspend fun exchangeKey(origin: String, embedUrl: String, msgId: String, kart: String): ByteArray? {
        val parts = kart.split(".")
        if (parts.size != 5) return null
        val salt = hexDecode(parts[2]) ?: return null
        val gen = KeyPairGenerator.getInstance("EC")
        gen.initialize(ECGenParameterSpec("secp256r1"))
        val pair = gen.generateKeyPair()
        val ownPublic = pair.public as ECPublicKey
        val publicRaw = byteArrayOf(4) + ownPublic.w.affineX.fixed32() + ownPublic.w.affineY.fixed32()
        val info = "pp-kx-v1|$msgId".toByteArray(Charsets.UTF_8)

        for (host in listOf("https://peestream.com", origin)) {
            try {
                val reqBody = JSONObject()
                    .put("m", msgId.toLong())
                    .put("k", kart)
                    .put("p", Base64.encodeToString(publicRaw, Base64.NO_WRAP))
                    .toString()
                    .toRequestBody("text/plain".toMediaTypeOrNull())
                val text = app.post(
                    "$host/kx",
                    headers = mapOf("Origin" to origin, "Referer" to embedUrl),
                    requestBody = reqBody
                ).text
                val decoded = JSONObject(text)
                val serverRaw = b64(decoded.optString("s"))
                val iv = b64(decoded.optString("i"))
                val wrapped = b64(decoded.optString("c"))
                if (serverRaw.size != 65 || serverRaw[0] != 4.toByte()) continue
                if (wrapped.size <= 16) continue
                val serverPublic = KeyFactory.getInstance("EC").generatePublic(
                    ECPublicKeySpec(
                        ECPoint(
                            BigInteger(1, serverRaw.copyOfRange(1, 33)),
                            BigInteger(1, serverRaw.copyOfRange(33, 65))
                        ),
                        ownPublic.params
                    )
                )
                val agreement = KeyAgreement.getInstance("ECDH")
                agreement.init(pair.private)
                agreement.doPhase(serverPublic, true)
                val wrapKey = hkdfSha256(agreement.generateSecret(), salt, info)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(wrapKey, "AES"), GCMParameterSpec(128, iv))
                cipher.updateAAD(info)
                return cipher.doFinal(wrapped)
            } catch (_: Exception) {
                continue
            }
        }
        return null
    }

    // The player's fallback: raw key bytes at /k/<msgId> behind the page's stream token.
    private suspend fun rawKey(origin: String, embedUrl: String, msgId: String, stok: String?): ByteArray? {
        if (stok.isNullOrEmpty()) return null
        return try {
            val res = app.get(
                "$origin/k/$msgId?t=${URLEncoder.encode(stok, "UTF-8")}",
                headers = mapOf("X-XS-P" to "1", "X-Strim-Token" to stok, "Referer" to embedUrl)
            ).okhttpResponse
            if (res.isSuccessful) res.body.bytes() else null
        } catch (_: Exception) {
            null
        }
    }

    // Standard HLS media playlist: segments under one AES-128 key, IV = segment index.
    private fun peeStreamPlaylist(
        origin: String,
        msgId: String,
        durations: List<String>,
        targetDuration: Int,
        keyUrl: String
    ): String {
        val out = StringBuilder("#EXTM3U\n#EXT-X-VERSION:3\n")
            .append("#EXT-X-TARGETDURATION:$targetDuration\n#EXT-X-MEDIA-SEQUENCE:0\n")
            .append("#EXT-X-PLAYLIST-TYPE:VOD\n")
            .append("#EXT-X-KEY:METHOD=AES-128,URI=\"$keyUrl\"\n")
        durations.forEachIndexed { i, d ->
            out.append("#EXTINF:$d,\n$origin/b/$msgId/seg${"%05d".format(i)}.ts\n")
        }
        return out.append("#EXT-X-ENDLIST\n").toString()
    }
}

// Loopback only: serves the bytes registered here under random names, nothing else.
object PeeStreamServer {
    private class Resource(val bytes: ByteArray, val contentType: String)

    private val resources = ConcurrentHashMap<String, Resource>()
    private val random = SecureRandom()
    private var server: ServerSocket? = null

    @Synchronized
    private fun start(): ServerSocket {
        server?.takeIf { !it.isClosed }?.let { return it }
        val s = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        server = s
        Thread {
            while (!s.isClosed) {
                val client = try { s.accept() } catch (_: Exception) { break }
                Thread { handle(client) }.apply { isDaemon = true }.start()
            }
        }.apply { isDaemon = true }.start()
        return s
    }

    fun register(bytes: ByteArray, contentType: String, ext: String): String {
        val port = start().localPort
        if (resources.size > 64) resources.clear()
        val token = ByteArray(24).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val name = "$token.$ext"
        resources[name] = Resource(bytes, contentType)
        return "http://127.0.0.1:$port/$name"
    }

    private fun handle(socket: Socket) {
        socket.use { s ->
            try {
                val input = s.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                val requestLine = input.readLine() ?: return
                while (true) { if (input.readLine().isNullOrEmpty()) break }
                val parts = requestLine.split(" ")
                val method = parts.getOrNull(0) ?: return
                val name = parts.getOrNull(1)?.substringAfter("/")?.substringBefore("?").orEmpty()
                val res = resources[name]
                val out = s.getOutputStream()
                if (res == null) {
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                } else {
                    out.write(
                        ("HTTP/1.1 200 OK\r\nContent-Type: ${res.contentType}\r\nContent-Length: ${res.bytes.size}\r\n" +
                            "Access-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n").toByteArray()
                    )
                    if (method != "HEAD") out.write(res.bytes)
                }
                out.flush()
            } catch (_: Exception) {
            }
        }
    }
}
