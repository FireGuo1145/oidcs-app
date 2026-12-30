package cn.flweb.oidcs.broker

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.basic.MochiAvatar
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonGroup
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiToastHost
import ui.feice.mochi.basic.Text
import ui.feice.mochi.basic.rememberMochiToastState
import ui.feice.mochi.effect.overscroll.ProvideMochiOverscroll
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListButton
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiLazyCompactTitleScaffold
import ui.feice.mochi.theme.ColorSchemeMode
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiGlassDefaults
import ui.feice.mochi.theme.MochiScrollEdge
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.MochiTopBarStyle
import ui.feice.mochi.theme.ThemeController
import ui.feice.mochi.theme.mochiGlassMaterials
import ui.feice.mochi.utils.mochiEnableEdgeToEdge
import java.util.UUID

private data class IncomingAuthRequest(
    val mode: Mode,
    val clientId: String = "",
    val redirectUri: String = "",
    val scope: String = "openid profile email",
    val state: String = "",
    val nonce: String = "",
    val codeChallenge: String = "",
    val codeChallengeMethod: String = "S256",
    val serverUrl: String = "",
    val loginToken: String = "",
    val appNameHint: String = "",
) {
    enum class Mode { DELEGATED_OAUTH, QR_WEB_LOGIN }
}

/**
 * 第三方应用拉起代理授权的统一入口 Activity（类似 QQ 登录授权页）。
 * 同时支持：
 * 1) startActivityForResult (cn.flweb.oidcs.broker.ACTION_AUTHORIZE)
 * 2) Deep Link (oidcs-broker://authorize?client_id=...&redirect_uri=...&...)
 * 3) 网页端扫码确认 (oidcs-broker://login?login_token=...)
 */
class BrokerAuthorizeActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val store = BrokerStore(this)
        val api = OidcsApiClient()
        val request = parseIntent(intent, store.getServerUrl())
        val expectActivityResult = callingActivity != null

        setContent {
            val controller = remember { ThemeController(ColorSchemeMode.MonetSystem) }
            val glassMaterials = remember {
                mochiGlassMaterials(
                    glass = MochiGlassDefaults.Regular,
                    scrollEdge = MochiScrollEdge.of(MochiTopBarStyle.GradientBlur),
                )
            }
            MochiTheme(controller = controller, materials = glassMaterials) {
                ProvideMochiOverscroll {
                    BrokerAuthorizeScreen(
                        request = request,
                        store = store,
                        api = api,
                        onApproveOAuth = { session ->
                            finishWithOAuthSuccess(session, expectActivityResult)
                        },
                        onApproveQr = {
                            setResult(RESULT_OK)
                            finish()
                        },
                        onDeny = { reason ->
                            finishWithError(request, "access_denied", reason, expectActivityResult)
                        },
                    )
                }
            }
        }
    }

    private fun parseIntent(intent: Intent, defaultServer: String): IncomingAuthRequest {
        val data = intent.data
        if (data != null && data.scheme == "oidcs-broker" && data.host == "login") {
            return IncomingAuthRequest(
                mode = IncomingAuthRequest.Mode.QR_WEB_LOGIN,
                loginToken = data.getQueryParameter("login_token").orEmpty(),
                clientId = data.getQueryParameter("client_id").orEmpty(),
                appNameHint = data.getQueryParameter("app_name").orEmpty(),
                serverUrl = data.getQueryParameter("server_url")?.takeIf { it.isNotBlank() } ?: defaultServer,
            )
        }
        fun param(key: String): String =
            intent.getStringExtra(key)?.takeIf { it.isNotBlank() }
                ?: data?.getQueryParameter(key).orEmpty()

        return IncomingAuthRequest(
            mode = IncomingAuthRequest.Mode.DELEGATED_OAUTH,
            clientId = param(BrokerContract.EXTRA_CLIENT_ID),
            redirectUri = param(BrokerContract.EXTRA_REDIRECT_URI),
            scope = param(BrokerContract.EXTRA_SCOPE).ifBlank { "openid profile email" },
            state = param(BrokerContract.EXTRA_STATE),
            nonce = param(BrokerContract.EXTRA_NONCE),
            codeChallenge = param(BrokerContract.EXTRA_CODE_CHALLENGE),
            codeChallengeMethod = param(BrokerContract.EXTRA_CODE_CHALLENGE_METHOD).ifBlank { "S256" },
            serverUrl = param(BrokerContract.EXTRA_SERVER_URL).ifBlank { defaultServer },
        )
    }

    private fun finishWithOAuthSuccess(session: MobileSessionResponse, expectActivityResult: Boolean) {
        if (expectActivityResult) {
            val out = Intent().apply {
                putExtra(BrokerContract.RESULT_CODE, session.code)
                putExtra(BrokerContract.RESULT_STATE, session.state)
                putExtra(BrokerContract.RESULT_SCOPE, session.scope)
                putExtra(BrokerContract.RESULT_REDIRECT_URI, session.redirectUri)
                putExtra(BrokerContract.RESULT_CALLBACK_URL, session.callbackUrl)
                putExtra(BrokerContract.RESULT_AUTH_TIME, session.authTime)
                putExtra(BrokerContract.RESULT_UID, session.user.uid)
                putExtra(BrokerContract.RESULT_USERNAME, session.user.username)
            }
            setResult(RESULT_OK, out)
            finish()
        } else {
            if (session.callbackUrl.isNotBlank()) {
                runCatching {
                    startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(session.callbackUrl)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        },
                    )
                }
            }
            finish()
        }
    }

    private fun finishWithError(
        request: IncomingAuthRequest,
        error: String,
        description: String,
        expectActivityResult: Boolean,
    ) {
        if (expectActivityResult) {
            val out = Intent().apply {
                putExtra(BrokerContract.RESULT_ERROR, error)
                putExtra(BrokerContract.RESULT_ERROR_DESCRIPTION, description)
                if (request.state.isNotBlank()) putExtra(BrokerContract.RESULT_STATE, request.state)
            }
            setResult(RESULT_CANCELED, out)
        } else if (request.mode == IncomingAuthRequest.Mode.DELEGATED_OAUTH && request.redirectUri.isNotBlank()) {
            val cb = Uri.parse(request.redirectUri).buildUpon()
                .appendQueryParameter("error", error)
                .apply {
                    if (request.state.isNotBlank()) appendQueryParameter("state", request.state)
                }
                .build()
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, cb).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            }
        }
        finish()
    }
}

@Composable
private fun BrokerAuthorizeScreen(
    request: IncomingAuthRequest,
    store: BrokerStore,
    api: OidcsApiClient,
    onApproveOAuth: (MobileSessionResponse) -> Unit,
    onApproveQr: () -> Unit,
    onDeny: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val toast = rememberMochiToastState()
    var accounts by remember { mutableStateOf(store.getAccounts()) }
    var selectedUid by remember { mutableStateOf(store.getActiveAccount()?.user?.uid.orEmpty()) }
    var targetApp by remember { mutableStateOf<PublicAppInfo?>(null) }
    var loadingApp by remember { mutableStateOf(request.mode == IncomingAuthRequest.Mode.DELEGATED_OAUTH) }
    var submitting by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }

    val selectedAccount = accounts.firstOrNull { it.user.uid == selectedUid } ?: accounts.firstOrNull()

    val loginLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            accounts = store.getAccounts()
            selectedUid = store.getActiveAccount()?.user?.uid.orEmpty()
            toast.show("登录成功")
        }
    }

    val context = androidx.compose.ui.platform.LocalContext.current

    fun openWebViewLogin() {
        val intent = Intent(context, NativeLoginActivity::class.java).apply {
            putExtra(NativeLoginActivity.EXTRA_SERVER_URL, request.serverUrl)
        }
        loginLauncher.launch(intent)
    }

    LaunchedEffect(request) {
        if (request.mode == IncomingAuthRequest.Mode.DELEGATED_OAUTH) {
            if (request.clientId.isBlank() || request.redirectUri.isBlank()) {
                loadError = "缺少 client_id 或 redirect_uri 参数"
                loadingApp = false
                return@LaunchedEffect
            }
            loadingApp = true
            runCatching { api.fetchPublicAppInfo(request.serverUrl, request.clientId) }
                .onSuccess {
                    targetApp = it
                    loadingApp = false
                }
                .onFailure { err ->
                    loadError = "无法加载应用信息：${err.message}"
                    loadingApp = false
                }
        }
    }

    val displayAppName = when {
        targetApp != null -> targetApp!!.name
        request.appNameHint.isNotBlank() -> request.appNameHint
        else -> "第三方应用"
    }
    val requestedScopes = remember(request.scope) {
        request.scope.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.distinct()
    }

    MochiLazyCompactTitleScaffold(
        title = if (request.mode == IncomingAuthRequest.Mode.QR_WEB_LOGIN) "网页登录确认" else "授权登录",
        navigationIcon = {
            MochiBarIconButton(
                onClick = { onDeny("用户取消授权") },
                modifier = Modifier.semantics { contentDescription = "关闭" },
            ) {
                MochiLucideIcon("x")
            }
        },
    ) {
        item(key = "hero") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MochiAvatar(
                    initials = PkceUtils.initialsOf(displayAppName, "AP"),
                    size = 64.dp,
                )
                Text(
                    text = displayAppName,
                    style = MochiTheme.textStyles.titleLarge,
                )
                val subtitle = when {
                    request.mode == IncomingAuthRequest.Mode.QR_WEB_LOGIN -> "正在请求通过本机确认网页登录"
                    !targetApp?.publisher.isNullOrBlank() -> targetApp!!.publisher
                    else -> "正在请求授权登录"
                }
                Text(
                    text = subtitle,
                    style = MochiTheme.textStyles.subhead,
                    color = MochiTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (loadingApp) {
            item(key = "loading") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MochiActivityIndicator()
                    Text("正在校验应用信息", style = MochiTheme.textStyles.subhead)
                }
            }
        } else if (loadError != null) {
            item(key = "error") {
                MochiListSection(header = "请求无效") {
                    MochiListRow(
                        title = loadError.orEmpty(),
                        leading = { MochiLucideIcon("circle-alert", tint = MochiTheme.colorScheme.error) },
                    )
                    MochiListButton("返回原应用", onClick = { onDeny(loadError.orEmpty()) }, centered = true)
                }
            }
        } else {
            item(key = "accounts") {
                MochiListSection(
                    header = "授权账号",
                    footer = if (accounts.isEmpty()) "请先在内嵌浏览器登录账号，再完成代理授权。" else null,
                ) {
                    accounts.forEach { acc ->
                        MochiListRow(
                            title = acc.user.username.ifBlank { acc.user.uid },
                            subtitle = acc.user.email.ifBlank { "UID ${acc.user.uid}" },
                            leading = {
                                MochiAvatar(
                                    initials = PkceUtils.initialsOf(acc.user.username.ifBlank { acc.user.uid }),
                                    size = 34.dp,
                                )
                            },
                            checked = acc.user.uid == selectedAccount?.user?.uid,
                            onClick = {
                                selectedUid = acc.user.uid
                                store.setActiveUid(acc.user.uid)
                            },
                        )
                    }
                    MochiListButton(
                        text = if (accounts.isEmpty()) "登录账号" else "使用其他账号登录",
                        onClick = { openWebViewLogin() },
                    )
                }
            }

            if (request.mode == IncomingAuthRequest.Mode.DELEGATED_OAUTH) {
                item(key = "scopes") {
                    MochiListSection(header = "申请获取以下权限") {
                        requestedScopes.forEach { sc ->
                            val (label, desc) = scopeLabel(sc)
                            MochiListRow(
                                title = label,
                                subtitle = desc,
                                leading = { MochiLucideIcon("shield-check") },
                            )
                        }
                    }
                }
            }

            item(key = "actions") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    MochiButtonGroup {
                        MochiButton(
                            onClick = { onDeny("用户拒绝授权") },
                            style = MochiButtonStyle.Tonal,
                            enabled = !submitting,
                        ) {
                            Text("拒绝")
                        }
                        MochiButton(
                            onClick = {
                                val active = selectedAccount
                                if (active == null) {
                                    openWebViewLogin()
                                    return@MochiButton
                                }
                                submitting = true
                                scope.launch {
                                    if (request.mode == IncomingAuthRequest.Mode.QR_WEB_LOGIN) {
                                        runCatching {
                                            api.confirmQrLogin(active, store, request.loginToken)
                                        }.onSuccess {
                                            onApproveQr()
                                        }.onFailure { e ->
                                            submitting = false
                                            toast.show("确认失败：${e.message}")
                                        }
                                    } else {
                                        runCatching {
                                            api.createMobileSession(
                                                account = active,
                                                store = store,
                                                targetClientId = request.clientId,
                                                redirectUri = request.redirectUri,
                                                scope = request.scope,
                                                state = request.state,
                                                nonce = request.nonce,
                                                codeChallenge = request.codeChallenge,
                                                codeChallengeMethod = request.codeChallengeMethod,
                                            )
                                        }.onSuccess { (session, _) ->
                                            store.addHistory(
                                                AuthHistoryItem(
                                                    id = UUID.randomUUID().toString(),
                                                    targetClientId = request.clientId,
                                                    targetName = displayAppName,
                                                    uid = active.user.uid,
                                                    username = active.user.username.ifBlank { active.user.uid },
                                                    scope = session.scope.ifBlank { request.scope },
                                                    timestampMs = System.currentTimeMillis(),
                                                ),
                                            )
                                            onApproveOAuth(session)
                                        }.onFailure { e ->
                                            submitting = false
                                            toast.show("授权失败：${e.message}")
                                        }
                                    }
                                }
                            },
                            style = MochiButtonStyle.Filled,
                            enabled = !submitting && selectedAccount != null,
                        ) {
                            Text(if (submitting) "授权中" else "确认授权")
                        }
                    }
                    Spacer(Modifier.height(MochiDefaults.SectionSpacing))
                }
            }
        }
    }
    MochiToastHost(toast)
}

private fun scopeLabel(scope: String): Pair<String, String> = when (scope) {
    "openid" -> "基础身份标识" to "向应用证明您的登录身份"
    "profile" -> "个人公开资料" to "获取用户名、头像与个性签名"
    "email" -> "电子邮箱" to "获取已绑定的邮箱地址"
    "phone" -> "手机号码" to "获取已绑定的手机号"
    else -> scope to "应用自定义权限范围"
}
