package com.songsgate.player

import com.songsgate.player.yt.Account
import com.songsgate.player.yt.WebCookie
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Runs the same YouTube sign-in cases as the Windows app (docs/test-vectors/youtube.json). */
class AccountTest {
    private val vectors: JSONObject by lazy {
        val f = listOf("../../docs/test-vectors/youtube.json", "../docs/test-vectors/youtube.json")
            .map { File(it) }.first { it.exists() }
        JSONObject(f.readText())
    }

    @Test
    fun savesSignInCookiesForYtDlp() {
        val arr = vectors.getJSONArray("cookies")
        val cookies = (0 until arr.length()).map { i ->
            val c = arr.getJSONObject(i)
            WebCookie(
                c.getString("name"), c.getString("value"), c.getString("domain"), c.getString("path"),
                c.getBoolean("secure"), c.getLong("expires"),
            )
        }
        val file = Account.cookieFile(cookies)
        assertEquals(vectors.getString("cookie_file"), file)
        assertTrue(Account.signedIn(file))

        val cases = vectors.getJSONArray("signed_in")
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            assertEquals(c.getString("file"), c.getBoolean("signed_in"), Account.signedIn(c.getString("file")))
        }
        val pages = vectors.getJSONArray("youtube_pages")
        for (i in 0 until pages.length()) {
            val p = pages.getJSONArray(i)
            assertEquals(p.getString(0), p.getBoolean(1), Account.isYouTubePage(p.getString(0)))
        }
    }

    @Test
    fun readsTheWebViewsCookieHeader() {
        val cookies = Account.fromCookieHeader("SAPISID=a/b; YSC=x=y;__Host-3PLSID=h; broken; =v", nowSeconds = 1000)
        assertEquals(listOf("SAPISID", "YSC", "__Host-3PLSID"), cookies.map { it.name })
        assertEquals("x=y", cookies[1].value)
        assertEquals("www.youtube.com", cookies[2].domain)
        assertEquals("youtube.com", cookies[0].domain)
        assertTrue(cookies.all { it.secure && it.expires > 1000 })
        assertTrue(Account.signedIn(Account.cookieFile(cookies)))
        assertFalse(Account.signedIn(Account.cookieFile(Account.fromCookieHeader(null, 0))))
    }
}
