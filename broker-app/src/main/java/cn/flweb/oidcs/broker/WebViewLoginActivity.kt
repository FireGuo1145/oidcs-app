package cn.flweb.oidcs.broker

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonGroup
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiProgressBar
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.theme.ColorSchemeMode
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiMaterials
import ui.feice.mochi.theme.MochiMaterialsScope
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.ThemeController
import ui.feice.mochi.utils.mochiEnableEdgeToEdge

/**
 * 内嵌浏览器登录页：通过 OAuth2 + PKCE 在 WebView 中完成账号登录，
 * 拦截 oidcs-broker://oauth/callback 回调并将授权码交换为绑定当前设备的 Broker 会话。
 */
class WebViewLoginActivity : ComponentActivity() {
    companion object {
        const val EXTRA_SERVER_URL = "server_url"
        const val EXTRA_CLEAR_COOKIES = "clear_cookies"
        const val RESULT_UID = "uid"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val store = BrokerStore(this)
        val api = OidcsApiClient()
        val serverUrl = intent.getStringExtra(EXTRA_SERVER_URL)
            ?.takeIf { it.isNotBlank() }
            ?: store.getServerUrl()
        val clearCookies = intent.getBooleanExtra(EXTRA_CLEAR_COOKIES, true)

        setContent {
            val controller = remember { ThemeController(ColorSchemeMode.MonetSystem) }
            MochiTheme(controller = controller) {
                // 隔离 WebView，不启用窗口级液态玻璃采样，避免 Vulkan 渲染冲突
                MochiMaterialsScope(MochiMaterials()) {
                    WebViewLoginScreen(
                        serverUrl = serverUrl,
                        clearCookies = clearCookies,
                        store = store,
                        api = api,
                        onClose = {
                            setResult(RESULT_CANCELED)
                            finish()
                        },
                        onSuccess = { account ->
                            setResult(
                                RESULT_OK,
                                Intent().putExtra(RESULT_UID, account.user.uid),
                            )
                            finish()
                        },
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebViewLoginScreen(
    serverUrl: String,
    clearCookies: Boolean,
    store: BrokerStore,
    api: OidcsApiClient,
    onClose: () -> Unit,
    onSuccess: (BrokerAccount) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var brokerConfig by remember { mutableStateOf<BrokerConfig?>(null) }
    var authUrl by remember { mutableStateOf<String?>(null) }
    var pageTitle by remember { mutableStateOf("登录风梨通行证") }
    var loadProgress by remember { mutableFloatStateOf(0f) }
    var exchanging by remember { mutableStateOf(false) }
    var pendingVerifyToken by remember { mutableStateOf<String?>(null) }
    var pendingMaskedEmail by remember { mutableStateOf("") }
    var emailCode by remember { mutableStateOf("") }
    var verifyError by remember { mutableStateOf<String?>(null) }
    var verifyHint by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val codeVerifier = remember { PkceUtils.generateCodeVerifier() }
    val codeChallenge = remember { PkceUtils.computeS256Challenge(codeVerifier) }
    val expectedState = remember { PkceUtils.randomToken(16) }
    val nonce = remember { PkceUtils.randomToken(16) }

    fun loadBrokerConfig() {
        errorMessage = null
        scope.launch {
            runCatching { api.fetchBrokerConfig(serverUrl) }
                .onSuccess { cfg ->
                    brokerConfig = cfg
                    val baseAuthorize = cfg.authorizationEndpoint.ifBlank {
                        "${BrokerStore.normalizeServerUrl(serverUrl)}/v1/login/oauth/authorize"
                    }
                    val built = Uri.parse(baseAuthorize).buildUpon()
                        .appendQueryParameter("client_id", cfg.brokerClientId)
                        .appendQueryParameter("redirect_uri", cfg.redirectUri)
                        .appendQueryParameter("response_type", "code")
                        .appendQueryParameter("scope", cfg.scope)
                        .appendQueryParameter("state", expectedState)
                        .appendQueryParameter("nonce", nonce)
                        .appendQueryParameter("code_challenge", codeChallenge)
                        .appendQueryParameter("code_challenge_method", "S256")
                        .appendQueryParameter("force", "1")
                        .build()
                        .toString()
                    authUrl = built
                }
                .onFailure { err ->
                    errorMessage = "无法连接认证服务器：${err.message}"
                }
        }
    }

    LaunchedEffect(serverUrl) {
        if (clearCookies) {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
        loadBrokerConfig()
    }

    fun handleCallbackUri(uri: Uri) {
        if (exchanging) return
        val cfg = brokerConfig ?: return
        val err = uri.getQueryParameter("error")
        if (!err.isNullOrBlank()) {
            errorMessage = "登录失败：$err"
            return
        }
        val state = uri.getQueryParameter("state").orEmpty()
        if (state != expectedState) {
            errorMessage = "状态校验失败，请重新登录"
            return
        }
        val code = uri.getQueryParameter("code").orEmpty()
        if (code.isBlank()) {
            errorMessage = "未收到授权码，请重试"
            return
        }
        exchanging = true
        scope.launch {
            runCatching {
                api.exchangeAuthCode(
                    serverUrl = serverUrl,
                    brokerClientId = cfg.brokerClientId,
                    code = code,
                    redirectUri = cfg.redirectUri,
                    codeVerifier = codeVerifier,
                    deviceFingerprint = store.getDeviceFingerprint(),
                    deviceName = PkceUtils.deviceDisplayName(),
                )
            }.onSuccess { result ->
                when (result) {
                    is ExchangeAuthResult.Authenticated -> {
                        store.setServerUrl(serverUrl)
                        store.upsertAccount(result.account)
                        onSuccess(result.account)
                    }
                    is ExchangeAuthResult.DeviceVerificationRequired -> {
                        exchanging = false
                        pendingVerifyToken = result.verificationToken
                        pendingMaskedEmail = result.maskedEmail
                        verifyError = null
                        verifyHint = "验证码已发送至 ${result.maskedEmail}"
                        pageTitle = "新设备验证"
                    }
                }
            }.onFailure { e ->
                exchanging = false
                errorMessage = "交换 Broker 凭证失败：${e.message}"
            }
        }
    }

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
                onClick = onClose,
                modifier = Modifier.semantics { contentDescription = "关闭" },
            ) {
                MochiLucideIcon("x")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pageTitle,
                    style = MochiTheme.textStyles.navTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            MochiBarIconButton(
                onClick = {
                    if (authUrl != null) webViewRef?.reload() else loadBrokerConfig()
                },
                modifier = Modifier.semantics { contentDescription = "刷新" },
            ) {
                MochiLucideIcon("rotate-cw")
            }
        }

        if (loadProgress in 0.01f..0.99f) {
            MochiProgressBar(
                progress = loadProgress,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                pendingVerifyToken != null -> {
                    val token = pendingVerifyToken!!
                    val cfg = brokerConfig
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        MochiLucideIcon("shield-check", size = 44.dp, tint = MochiTheme.colorScheme.primary)
                        Text("新设备安全验证", style = MochiTheme.textStyles.titleLarge)
                        Text(
                            text = "当前账号已开启新设备登录验证，请输入发送至 $pendingMaskedEmail 的 6 位邮箱验证码。",
                            style = MochiTheme.textStyles.subhead,
                            color = MochiTheme.colorScheme.onSurfaceVariant,
                        )
                        MochiTextField(
                            value = emailCode,
                            onValueChange = { emailCode = it.filter { ch -> ch.isDigit() }.take(6) },
                            placeholder = "6 位邮箱验证码",
                            error = verifyError,
                            supportingText = verifyHint,
                            leading = { MochiLucideIcon("mail", size = 18.dp) },
                        )
                        MochiButtonGroup {
                            MochiButton(
                                onClick = {
                                    verifyError = null
                                    scope.launch {
                                        runCatching { api.resendDeviceCode(serverUrl, token) }
                                            .onSuccess { verifyHint = "已重新发送验证码至 $pendingMaskedEmail" }
                                            .onFailure { verifyError = "重发失败：${it.message}" }
                                    }
                                },
                                style = MochiButtonStyle.Tonal,
                                enabled = !exchanging,
                            ) {
                                Text("重新发送")
                            }
                            MochiButton(
                                onClick = {
                                    if (emailCode.length != 6) {
                                        verifyError = "请输入 6 位数字验证码"
                                        return@MochiButton
                                    }
                                    verifyError = null
                                    exchanging = true
                                    scope.launch {
                                        runCatching {
                                            api.verifyNewDevice(
                                                serverUrl = serverUrl,
                                                brokerClientId = cfg?.brokerClientId ?: BrokerContract.DEFAULT_BROKER_CLIENT_ID,
                                                verificationToken = token,
                                                emailCode = emailCode,
                                                fallbackDeviceName = PkceUtils.deviceDisplayName(),
                                            )
                                        }.onSuccess { account ->
                                            store.setServerUrl(serverUrl)
                                            store.upsertAccount(account)
                                            onSuccess(account)
                                        }.onFailure { e ->
                                            exchanging = false
                                            verifyError = "验证失败：${e.message}"
                                        }
                                    }
                                },
                                style = MochiButtonStyle.Filled,
                                enabled = !exchanging && emailCode.length == 6,
                            ) {
                                Text(if (exchanging) "验证中" else "验证并登录")
                            }
                        }
                    }
                }

                exchanging -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MochiActivityIndicator()
                        Text("正在绑定本机代理会话", style = MochiTheme.textStyles.body)
                    }
                }

                errorMessage != null -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        MochiLucideIcon("wifi-off", size = 36.dp, tint = MochiTheme.colorScheme.error)
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MochiTheme.textStyles.body,
                            color = MochiTheme.colorScheme.onSurfaceVariant,
                        )
                        MochiButton(onClick = { loadBrokerConfig() }) {
                            Text("重试连接")
                        }
                    }
                }

                authUrl != null -> {
                    val targetUrl = authUrl!!
                    val redirectPrefix = brokerConfig?.redirectUri ?: BrokerContract.DEFAULT_BROKER_REDIRECT_URI
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true
                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        loadProgress = newProgress / 100f
                                    }

                                    override fun onReceivedTitle(view: WebView?, title: String?) {
                                        if (!title.isNullOrBlank()) pageTitle = title
                                    }
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                    ): Boolean {
                                        val uri = request?.url ?: return false
                                        if (uri.toString().startsWith(redirectPrefix) ||
                                            (uri.scheme == "oidcs-broker" && uri.host == "oauth")
                                        ) {
                                            handleCallbackUri(uri)
                                            return true
                                        }
                                        return false
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        if (url != null && url.startsWith(redirectPrefix)) {
                                            handleCallbackUri(Uri.parse(url))
                                        }
                                    }
                                }
                                webViewRef = this
                                loadUrl(targetUrl)
                            }
                        },
                    )
                }

                else -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MochiActivityIndicator()
                        Text("正在获取服务器配置", style = MochiTheme.textStyles.subhead)
                    }
                }
            }
        }
    }
}
