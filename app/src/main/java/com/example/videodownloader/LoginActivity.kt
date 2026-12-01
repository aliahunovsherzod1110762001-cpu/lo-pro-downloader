package com.example.videodownloader

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

/**
 * Shows Instagram's own login page. The password is typed by the user on instagram.com and never
 * seen by the app; when Instagram confirms the login, its session cookie is saved for yt-dlp.
 */
class LoginActivity : ComponentActivity() {

    private var finished = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        CookieManager.getInstance().setAcceptCookie(true)
        setContent {
            AppTheme {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(BrandGradient)
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { finish() }) {
                            Icon(painterResource(R.drawable.ic_back), contentDescription = "Назад", tint = Color.White)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Вход в Instagram", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("Пароль вводится на сайте Instagram, приложение его не видит", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { tryFinish(manual = true) }) {
                            Text("Готово", color = Color.White)
                        }
                    }
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            WebView(context).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                // look like normal mobile Chrome: some sites refuse logins from "embedded browsers"
                                settings.userAgentString = settings.userAgentString.replace("; wv", "")
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                webViewClient = object : WebViewClient() {
                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        tryFinish(manual = false)
                                    }
                                }
                                loadUrl(Cookies.INSTAGRAM_URL + "accounts/login/")
                            }
                        }
                    )
                }
                // the login can also finish without a page load (single-page app): check every second
                LaunchedEffect(Unit) {
                    while (!finished) {
                        delay(1000)
                        tryFinish(manual = false)
                    }
                }
            }
        }
    }

    private fun tryFinish(manual: Boolean) {
        if (finished) return
        if (Cookies.webViewHasInstagramSession() && Cookies.saveInstagramFromWebView(this)) {
            finished = true
            Toast.makeText(this, "Вход в Instagram выполнен", Toast.LENGTH_SHORT).show()
            setResult(RESULT_OK)
            finish()
        } else if (manual) {
            Toast.makeText(this, "Сначала войдите в свой аккаунт Instagram", Toast.LENGTH_SHORT).show()
        }
    }
}
