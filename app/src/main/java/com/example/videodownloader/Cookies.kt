package com.example.videodownloader

import android.content.Context
import android.webkit.CookieManager
import java.io.File

/**
 * Sign-in for sites that show videos only to logged-in users (Instagram).
 * The user logs in on the site's own page inside the app; the resulting session cookies are
 * written to a private cookies.txt that yt-dlp reads with --cookies. Nothing leaves the phone.
 */
object Cookies {
    private const val FILE = "cookies.txt"
    const val INSTAGRAM_URL = "https://www.instagram.com/"
    private val INSTAGRAM_DOMAINS = listOf("https://www.instagram.com", "https://instagram.com", "https://i.instagram.com")

    fun file(context: Context) = File(context.filesDir, FILE)

    /** Path for yt-dlp's --cookies, or null when the user hasn't signed in. */
    fun pathOrNull(context: Context): String? = file(context).takeIf { it.exists() && it.length() > 0 }?.absolutePath

    fun isInstagramSignedIn(context: Context): Boolean =
        file(context).takeIf { it.exists() }?.readText()?.contains("\tsessionid\t") == true

    /** True once Instagram has set its login cookie in the in-app browser. */
    fun webViewHasInstagramSession(): Boolean =
        CookieManager.getInstance().getCookie(INSTAGRAM_URL)?.contains("sessionid=") == true

    /** Copies the in-app browser's Instagram cookies into cookies.txt (Netscape format, as yt-dlp expects). */
    fun saveInstagramFromWebView(context: Context): Boolean {
        val manager = CookieManager.getInstance()
        manager.flush()
        val pairs = LinkedHashMap<String, String>()
        INSTAGRAM_DOMAINS.forEach { url ->
            manager.getCookie(url)?.split(';')?.forEach { part ->
                val eq = part.indexOf('=')
                if (eq > 0) pairs[part.substring(0, eq).trim()] = part.substring(eq + 1).trim()
            }
        }
        if (!pairs.containsKey("sessionid")) return false
        val expires = System.currentTimeMillis() / 1000 + 365L * 24 * 3600
        val text = buildString {
            append("# Netscape HTTP Cookie File\n")
            pairs.forEach { (name, value) ->
                append(".instagram.com\tTRUE\t/\tTRUE\t").append(expires).append('\t')
                    .append(name).append('\t').append(value).append('\n')
            }
        }
        file(context).writeText(text)
        return true
    }

    /** Signs out: forgets the saved cookies and the in-app browser's Instagram session. */
    fun signOutInstagram(context: Context) {
        file(context).delete()
        val manager = CookieManager.getInstance()
        INSTAGRAM_DOMAINS.forEach { url ->
            manager.getCookie(url)?.split(';')?.forEach { part ->
                val name = part.substringBefore('=').trim()
                if (name.isNotEmpty()) {
                    manager.setCookie(url, "$name=; Max-Age=0; Path=/; Domain=.instagram.com")
                }
            }
        }
        manager.flush()
    }
}
