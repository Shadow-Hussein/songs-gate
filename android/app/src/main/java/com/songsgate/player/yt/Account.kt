package com.songsgate.player.yt

/** A cookie from the sign-in page, to be saved for yt-dlp. [domain] has no leading dot; [expires] is Unix seconds, 0 for the session. */
data class WebCookie(
    val name: String,
    val value: String,
    val domain: String,
    val path: String = "/",
    val secure: Boolean = true,
    val expires: Long = 0,
)

/**
 * Signing in to YouTube: Google's sign-in page in a WebView, whose YouTube cookies are saved as a
 * cookies file for yt-dlp. The Windows app does the same in songsgate-core/src/youtube.rs; both run
 * docs/test-vectors/youtube.json.
 */
object Account {
    /** Google's sign-in page, which goes on to YouTube once the user has signed in. */
    const val SIGN_IN_URL = "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26next%3D%252F"

    /**
     * A YouTube page with no scripts. The sign-in page goes here before its cookies are saved:
     * YouTube's own pages swap in new cookies now and then, and once the saved copy is out of date,
     * Google ends the session.
     */
    const val PARK_URL = "https://www.youtube.com/robots.txt"

    /**
     * The signed-in user's playlists page: Watch later, Liked videos, their own playlists and the
     * ones they saved. Reading it, and opening the private ones, needs the account's cookies.
     */
    const val ACCOUNT_PLAYLISTS = "https://www.youtube.com/feed/playlists"

    /** YouTube Music's Liked music, which the playlists page leaves out. */
    const val LIKED_MUSIC_URL = "https://music.youtube.com/playlist?list=LM"

    /**
     * YouTube Music's "My Supermix": songs picked for the signed-in account from what it listens
     * to. The home page feed (`:ytrec`) was mostly other videos, and yt-dlp can't read YouTube
     * Music's home page. Without the account's cookies YouTube says this playlist doesn't exist.
     */
    const val RECOMMENDED_FEED = "https://music.youtube.com/playlist?list=RDTMAK5uy_kset8DisdE7LSD4TNjEVvrKRTmG7a56sY"

    /** The cookie yt-dlp checks to treat a cookies file as signed in, or one of its variants. */
    private val AUTH_COOKIES = setOf("SAPISID", "__Secure-3PAPISID", "__Secure-1PAPISID")

    /** How long cookies read from the WebView are kept, as it doesn't say when they expire. */
    private const val KEEP_SECONDS = 400L * 24 * 60 * 60

    /** The YouTube cookies as a Netscape cookies file, which yt-dlp reads with `--cookies`. */
    fun cookieFile(cookies: List<WebCookie>): String = buildString {
        append("# Netscape HTTP Cookie File\n")
        cookies.filter { isYouTubeHost(it.domain) }.forEach { c ->
            // "__Host-" cookies belong to one host only; the rest cover every subdomain.
            val host = c.name.startsWith("__Host-")
            val domain = if (host) c.domain else ".${c.domain}"
            val path = c.path.ifEmpty { "/" }
            fun flag(b: Boolean) = if (b) "TRUE" else "FALSE"
            append("$domain\t${flag(!host)}\t$path\t${flag(c.secure)}\t${c.expires.coerceAtLeast(0)}\t${c.name}\t${c.value}\n")
        }
    }

    /** Whether a cookies file holds a signed-in YouTube session. */
    fun signedIn(cookieFile: String): Boolean = cookieFile.lines().any { raw ->
        val line = raw.removePrefix("#HttpOnly_")
        val f = line.split('\t')
        f.size == 7 && !line.startsWith("#") && isYouTubeHost(f[0].trimStart('.')) &&
            f[5] in AUTH_COOKIES && f[6].isNotBlank()
    }

    private fun isYouTubeHost(host: String) = host == "youtube.com" || host.endsWith(".youtube.com")

    /** Whether the sign-in page has reached YouTube, where its cookies can be read. */
    fun isYouTubePage(url: String): Boolean {
        val rest = url.removePrefix("https://").takeIf { it != url } ?: return false
        return isYouTubeHost(rest.split('/', '?', '#').first())
    }

    /**
     * The cookies in a Cookie header, which is all Android's CookieManager gives for www.youtube.com.
     * They are kept [KEEP_SECONDS] from [nowSeconds]; yt-dlp refreshes the file as YouTube changes them.
     */
    fun fromCookieHeader(header: String?, nowSeconds: Long): List<WebCookie> =
        header.orEmpty().split(';').mapNotNull { part ->
            val name = part.substringBefore('=').trim()
            if (name.isEmpty() || '=' !in part) return@mapNotNull null
            val domain = if (name.startsWith("__Host-")) "www.youtube.com" else "youtube.com"
            WebCookie(name, part.substringAfter('=').trim(), domain, expires = nowSeconds + KEEP_SECONDS)
        }
}
