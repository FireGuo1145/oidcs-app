package cn.flweb.oidcs.broker

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiProgressBar
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.theme.ColorSchemeMode
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiMaterials
import ui.feice.mochi.theme.MochiMaterialsScope
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.ThemeController
import ui.feice.mochi.utils.mochiEnableEdgeToEdge
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 专用内嵌人机验证页：只加载服务端提供的 /api/broker/captcha 页面，
 * 验证通过后立即将 token 返回给原生登录页，后续账号验证全部在 App 原生完成。
 */
class CaptchaWebViewActivity : ComponentActivity() {
    companion object {
        const val EXTRA_CAPTCHA_URL = "captcha_url"
        const val RESULT_TOKEN = "recaptcha_token"
    }

    private val completed = AtomicBoolean(false)

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val captchaUrl = intent.getStringExtra(EXTRA_CAPTCHA_URL)
            ?.takeIf { it.isNotBlank() }
            ?: "${BrokerContract.DEFAULT_SERVER_URL}/api/broker/captcha"

        fun finishWithToken(token: String) {
            if (completed.compareAndSet(false, true)) {
                runOnUiThread {
                    setResult(RESULT_OK, Intent().putExtra(RESULT_TOKEN, token))
                    finish()
                }
            }
        }

        setContent {
            val controller = remember { ThemeController(ColorSchemeMode.MonetSystem) }
            var progress by remember { mutableFloatStateOf(0f) }

            MochiTheme(controller = controller) {
                MochiMaterialsScope(MochiMaterials()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MochiDefaults.groupedBackground())
                            .statusBarsPadding(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MochiBarIconButton(
                                onClick = {
                                    setResult(RESULT_CANCELED)
                                    finish()
                                },
                                modifier = Modifier.semantics { contentDescription = "关闭" },
                            ) {
                                MochiLucideIcon("x")
                            }
                            Text("人机验证", style = MochiTheme.textStyles.navTitle)
                        }

                        if (progress in 0.01f..0.99f) {
                            MochiProgressBar(progress = progress, modifier = Modifier.fillMaxWidth())
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        settings.javaScriptEnabled = true
                                        settings.domStorageEnabled = true
                                        addJavascriptInterface(
                                            object {
                                                @JavascriptInterface
                                                fun onToken(token: String) {
                                                    if (token.isNotBlank()) finishWithToken(token)
                                                }
                                            },
                                            "OidcsCaptcha",
                                        )
                                        webChromeClient = object : WebChromeClient() {
                                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                                progress = newProgress / 100f
                                            }
                                        }
                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(
                                                view: WebView?,
                                                request: WebResourceRequest?,
                                            ): Boolean {
                                                val uri = request?.url ?: return false
                                                if (uri.scheme == "oidcs-broker" && uri.host == "captcha") {
                                                    val token = uri.getQueryParameter("token").orEmpty()
                                                    finishWithToken(if (token == "bypass") "" else token)
                                                    return true
                                                }
                                                return false
                                            }
                                        }
                                        loadUrl(captchaUrl)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
