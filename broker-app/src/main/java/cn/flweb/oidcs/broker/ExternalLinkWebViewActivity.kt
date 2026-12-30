package cn.flweb.oidcs.broker

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.theme.ColorSchemeMode
import ui.feice.mochi.theme.MochiMaterials
import ui.feice.mochi.theme.MochiMaterialsScope
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.ThemeController
import ui.feice.mochi.utils.mochiEnableEdgeToEdge

/**
 * 隔离外链内置浏览器：
 * - 严格禁止接收或发送任何 Cookie（清空 CookieManager + 禁用第三方 Cookie）
 * - 禁用持久化 DOM Storage / 表单数据 / 缓存
 * - 仅允许 http/https 协议，杜绝携带风梨账户登录态
 */
class ExternalLinkWebViewActivity : ComponentActivity() {
    companion object {
        private const val EXTRA_URL = "external_url"

        fun launch(context: Context, url: String) {
            val uri = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return
            val scheme = uri.scheme?.lowercase().orEmpty()
            if (scheme != "http" && scheme != "https") return
            val intent = Intent(context, ExternalLinkWebViewActivity::class.java).apply {
                putExtra(EXTRA_URL, uri.toString())
            }
            context.startActivity(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val targetUrl = intent.getStringExtra(EXTRA_URL).orEmpty().trim()
        val parsed = runCatching { Uri.parse(targetUrl) }.getOrNull()
        val scheme = parsed?.scheme?.lowercase().orEmpty()
        if (scheme != "http" && scheme != "https") {
            finish()
            return
        }

        clearAllWebCookies()

        setContent {
            val controller = remember { ThemeController(ColorSchemeMode.MonetSystem) }
            MochiTheme(controller = controller) {
                MochiMaterialsScope(MochiMaterials()) {
                    ExternalBrowserContent(
                        initialUrl = targetUrl,
                        onClose = { finish() },
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        clearAllWebCookies()
        super.onDestroy()
    }

    private fun clearAllWebCookies() {
        runCatching {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(false)
            cm.removeAllCookies(null)
            cm.removeSessionCookies(null)
            cm.flush()
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ExternalBrowserContent(
    initialUrl: String,
    onClose: () -> Unit,
) {
    var currentHost by remember { mutableStateOf(runCatching { Uri.parse(initialUrl).host }.getOrNull() ?: initialUrl) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            MochiBarIconButton(onClick = onClose) {
                MochiLucideIcon("x")
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
            ) {
                Text(
                    text = currentHost,
                    style = MochiTheme.textStyles.navTitle,
                    maxLines = 1,
                )
                Text(
                    text = "无痕外链浏览 · 不携带任何登录 Cookie",
                    style = MochiTheme.textStyles.bodySmall,
                    color = MochiTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }

        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            factory = { ctx ->
                WebView(ctx).apply {
                    val cm = CookieManager.getInstance()
                    cm.setAcceptCookie(false)
                    cm.setAcceptThirdPartyCookies(this, false)
                    cm.removeAllCookies(null)
                    cm.flush()

                    clearCache(true)
                    clearHistory()
                    clearFormData()

                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = false
                    settings.databaseEnabled = false
                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW

                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean {
                            val uri = request?.url ?: return true
                            val sch = uri.scheme?.lowercase().orEmpty()
                            if (sch != "http" && sch != "https") {
                                return true
                            }
                            currentHost = uri.host ?: uri.toString()
                            return false
                        }
                    }
                    loadUrl(initialUrl)
                }
            },
        )
    }
}
