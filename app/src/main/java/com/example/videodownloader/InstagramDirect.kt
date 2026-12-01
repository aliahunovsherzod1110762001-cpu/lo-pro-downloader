package com.example.videodownloader

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.random.Random

/**
 * A second way to get Instagram videos when yt-dlp can't (Instagram often refuses yt-dlp
 * unless you are logged in). It asks the same public pages and APIs that Instagram itself
 * uses for people who are not logged in — the embed player, the oEmbed + media-info API and
 * the logged-out web query — and returns the direct link to the video file.
 * Works for public posts and reels; private accounts still need the owner's permission (login).
 */
object InstagramDirect {

    data class Video(val url: String, val shortcode: String, val title: String)

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private const val APP_ID = "936619743392459"

    private val mobileHeaders = mapOf(
        "User-Agent" to "Instagram 275.0.0.27.98 Android (33/13; 280dpi; 720x1423; Xiaomi; Redmi 7; onclite; qcom; en_US; 458229237)",
        "x-ig-app-locale" to "en_US",
        "x-ig-device-locale" to "en_US",
        "x-ig-mapped-locale" to "en_US",
        "accept-language" to "en-US",
        "x-fb-http-engine" to "Liger",
        "x-fb-client-ip" to "True",
        "x-fb-server-cluster" to "True"
    )

    private val pageHeaders = mapOf(
        "User-Agent" to DESKTOP_UA,
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language" to "en-GB,en;q=0.9",
        "Sec-Fetch-Dest" to "document",
        "Sec-Fetch-Mode" to "navigate",
        "Sec-Fetch-Site" to "none",
        "Sec-Fetch-User" to "?1",
        "Upgrade-Insecure-Requests" to "1"
    )

    private val SHORTCODE = Regex("""instagram\.com/(?:[\w.]+/)?(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)""")

    fun isInstagram(link: String) = link.contains("instagram.com", ignoreCase = true) || link.contains("instagr.am", ignoreCase = true)

    /** Finds the direct video link, trying each public method in turn. Null if none worked. */
    fun find(link: String, knownCode: String? = null): Video? {
        val code = knownCode ?: shortcodeOf(link) ?: return null
        val title = "Instagram $code"
        val methods = listOf<() -> String?>(
            { viaMobileApi(code) },
            { viaEmbed(code) },
            { viaWebQuery(code) }
        )
        for (method in methods) {
            val url = try {
                method()
            } catch (_: Exception) {
                null
            }
            if (!url.isNullOrBlank()) return Video(url, code, title)
        }
        return null
    }

    /** Post id from the link; "share" links are followed to the real post first. */
    fun shortcodeOf(link: String): String? {
        SHORTCODE.find(link)?.let { return it.groupValues[1] }
        if (!link.contains("/share/")) return null
        return try {
            val conn = open(link, pageHeaders)
            conn.instanceFollowRedirects = true
            conn.inputStream.close()
            // anonymous visitors may be sent to the login page with the post in "next=": decode it too
            val finalUrl = java.net.URLDecoder.decode(conn.url.toString(), "UTF-8")
            conn.disconnect()
            SHORTCODE.find(finalUrl)?.groupValues?.get(1)
        } catch (_: Exception) {
            null
        }
    }

    // ---------- method 1: oEmbed -> media id -> media info (Instagram app API) ----------

    private fun viaMobileApi(code: String): String? {
        val postUrl = URLEncoder.encode("https://www.instagram.com/p/$code/", "UTF-8")
        val oembed = JSONObject(get("https://i.instagram.com/api/v1/oembed/?url=$postUrl", mobileHeaders) ?: return null)
        val mediaId = oembed.optString("media_id").takeIf { it.isNotBlank() } ?: return null
        val info = JSONObject(get("https://i.instagram.com/api/v1/media/$mediaId/info/", mobileHeaders) ?: return null)
        val item = info.optJSONArray("items")?.optJSONObject(0) ?: return null
        return bestVideo(item.optJSONArray("video_versions"))
            ?: item.optJSONArray("carousel_media")?.let { carousel ->
                (0 until carousel.length()).firstNotNullOfOrNull { bestVideo(carousel.optJSONObject(it)?.optJSONArray("video_versions")) }
            }
    }

    private fun bestVideo(versions: JSONArray?): String? {
        if (versions == null || versions.length() == 0) return null
        var best: JSONObject? = null
        for (i in 0 until versions.length()) {
            val v = versions.optJSONObject(i) ?: continue
            if (best == null || v.optInt("width") * v.optInt("height") > best.optInt("width") * best.optInt("height")) best = v
        }
        return best?.optString("url")?.takeIf { it.isNotBlank() }
    }

    // ---------- method 2: the embed player page ----------

    private fun viaEmbed(code: String): String? {
        val html = get("https://www.instagram.com/p/$code/embed/captioned/", pageHeaders) ?: return null
        Regex(""""init",\[\],\[(.*?)\]\],""").find(html)?.let { m ->
            try {
                val context = JSONObject(m.groupValues[1]).optString("contextJSON")
                if (context.isNotBlank()) {
                    val media = JSONObject(context).optJSONObject("gql_data")?.optJSONObject("shortcode_media")
                    videoFromGraph(media)?.let { return it }
                }
            } catch (_: Exception) {
            }
        }
        // the page sometimes carries the link directly (escaped)
        val raw = Regex("""video_url\\*"\s*:\s*\\*"(https?:.*?)\\*"""").find(html)?.groupValues?.get(1) ?: return null
        return raw.replace(Regex("""\\+u0026"""), "&").replace("\\", "")
    }

    // ---------- method 3: the logged-out web query ----------

    private fun viaWebQuery(code: String): String? {
        val page = get("https://www.instagram.com/p/$code/", pageHeaders) ?: return null
        val csrf = Regex(""""csrf_token":"(.*?)"""").find(page)?.groupValues?.get(1)
        val lsd = Regex(""""LSD",\[\],\{"token":"(.*?)"""").find(page)?.groupValues?.get(1)
            ?: Random.nextBytes(8).joinToString("") { "%02x".format(it) }
        val appId = Regex(""""appId":"(\d+)"""").find(page)?.groupValues?.get(1) ?: APP_ID
        val variables = JSONObject()
            .put("shortcode", code)
            .put("fetch_tagged_user_count", JSONObject.NULL)
            .put("hoisted_comment_id", JSONObject.NULL)
            .put("hoisted_reply_id", JSONObject.NULL)
        val form = linkedMapOf(
            "av" to "0", "__d" to "www", "__user" to "0", "__a" to "1", "__req" to "b",
            "__comet_req" to "7", "dpr" to "2", "lsd" to lsd,
            "jazoest" to Random.nextInt(1000, 9999).toString(),
            "fb_api_caller_class" to "RelayModern",
            "fb_api_req_friendly_name" to "PolarisPostActionLoadPostQueryQuery",
            "variables" to variables.toString(),
            "server_timestamps" to "true",
            "doc_id" to "8845758582119845"
        ).entries.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }
        val headers = pageHeaders + mapOf(
            "Content-Type" to "application/x-www-form-urlencoded",
            "X-IG-App-ID" to appId,
            "X-FB-LSD" to lsd,
            "X-FB-Friendly-Name" to "PolarisPostActionLoadPostQueryQuery",
            "X-ASBD-ID" to "129477",
            "Cookie" to listOfNotNull(csrf?.let { "csrftoken=$it" }, "ig_nrcb=1").joinToString("; ")
        ) + (csrf?.let { mapOf("X-CSRFToken" to it) } ?: emptyMap())
        val body = post("https://www.instagram.com/graphql/query", headers, form) ?: return null
        val data = JSONObject(body).optJSONObject("data") ?: return null
        return videoFromGraph(data.optJSONObject("xdt_shortcode_media") ?: data.optJSONObject("shortcode_media"))
    }

    private fun videoFromGraph(media: JSONObject?): String? {
        if (media == null) return null
        media.optString("video_url").takeIf { it.isNotBlank() && it != "null" }?.let { return it }
        val edges = media.optJSONObject("edge_sidecar_to_children")?.optJSONArray("edges") ?: return null
        for (i in 0 until edges.length()) {
            val node = edges.optJSONObject(i)?.optJSONObject("node") ?: continue
            node.optString("video_url").takeIf { it.isNotBlank() && it != "null" }?.let { return it }
        }
        return null
    }

    // ---------- HTTP ----------

    private fun open(url: String, headers: Map<String, String>): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }

    private fun get(url: String, headers: Map<String, String>): String? {
        val conn = open(url, headers)
        return try {
            if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            conn.disconnect()
        }
    }

    private fun post(url: String, headers: Map<String, String>, form: String): String? {
        val conn = open(url, headers)
        return try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.outputStream.use { it.write(form.toByteArray()) }
            if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            conn.disconnect()
        }
    }

}
