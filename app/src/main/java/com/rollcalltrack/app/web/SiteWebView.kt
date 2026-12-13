package com.rollcalltrack.app.web

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.rollcalltrack.app.R
import com.rollcalltrack.app.billing.CheckoutLauncher
import com.rollcalltrack.app.ui.theme.Civic
import java.io.ByteArrayInputStream

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SiteWebView(
    url: String,
    title: String,
    saved: Boolean,
    onBack: () -> Unit,
    onSave: () -> Unit,
) {
    val progress = remember { mutableIntStateOf(0) }
    val web = remember { arrayOfNulls<WebView>(1) }
    BackHandler {
        val view = web[0]
        if (view != null && view.canGoBack()) view.goBack() else onBack()
    }
    Column(Modifier.fillMaxSize().background(Civic.Stone)) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Civic.Navy)
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_back), "Back", tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Text(
                title,
                color = Color.White,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                Modifier
                    .size(44.dp)
                    .clickable(onClick = onSave),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_bookmark),
                    if (saved) "Remove from watchlist" else "Save",
                    tint = if (saved) Civic.Gold else Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (progress.intValue in 1..99) {
            LinearProgressIndicator(
                progress = { progress.intValue / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = Civic.Gold,
                trackColor = Civic.Navy,
            )
        }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    setBackgroundColor(android.graphics.Color.parseColor("#F7F6F2"))
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                            val target = request.url?.toString().orEmpty()
                            if (AdBlock.isAdUrl(target)) {
                                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                            }
                            return null
                        }

                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            val target = request.url?.toString().orEmpty()
                            if (AdBlock.isSiteUrl(target)) return false
                            if (target.startsWith("https://")) CheckoutLauncher.open(view.context, target)
                            return true
                        }

                        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                            view.evaluateJavascript(AdBlock.injectionJs, null)
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            view.evaluateJavascript(AdBlock.injectionJs, null)
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progress.intValue = newProgress
                        }
                    }
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    settings.setSupportMultipleWindows(false)
                    @Suppress("DEPRECATION")
                    settings.allowFileAccessFromFileURLs = false
                    @Suppress("DEPRECATION")
                    settings.allowUniversalAccessFromFileURLs = false
                    settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    settings.userAgentString = settings.userAgentString + " RollCallTrack/1.0"
                    if (AdBlock.isSiteUrl(url)) loadUrl(url)
                    web[0] = this
                }
            },
            onRelease = { it.destroy() },
        )
    }
}
