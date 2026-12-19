package com.songsgate.player.ui

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.songsgate.player.yt.Account

/**
 * Google's sign-in page. Once it reaches YouTube, [onCookies] gets YouTube's cookies and returns
 * whether they were a signed-in session; the dialog then closes.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SignInDialog(onCookies: (String?) -> Boolean, onDismiss: () -> Unit) {
    val save by rememberUpdatedState(onCookies)
    val dismiss by rememberUpdatedState(onDismiss)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                Header("Sign in to YouTube", back = onDismiss)
                Text(
                    "Sign in with your Google account. This closes by itself once you're signed in.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
                AndroidView(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView, url: String) {
                                    if (!Account.isYouTubePage(url)) return
                                    val cookies = CookieManager.getInstance().getCookie("https://www.youtube.com")
                                    if (url.startsWith(Account.PARK_URL)) {
                                        if (save(cookies)) dismiss()
                                    } else if (Account.signedIn(Account.cookieFile(Account.fromCookieHeader(cookies, 0)))) {
                                        // Save from a page with no scripts, so the cookies don't change meanwhile.
                                        view.loadUrl(Account.PARK_URL)
                                    }
                                }
                            }
                            // Start signed out, so this always shows the sign-in page.
                            CookieManager.getInstance().removeAllCookies { loadUrl(Account.SIGN_IN_URL) }
                        }
                    },
                    // The session lives on in the saved file only, like a private window.
                    onRelease = { view ->
                        view.destroy()
                        CookieManager.getInstance().removeAllCookies(null)
                    },
                )
            }
        }
    }
}
