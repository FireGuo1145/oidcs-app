package cn.flweb.oidcs.demo

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import ui.feice.mochi.basic.MochiAvatar
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonGroup
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.MochiToastHost
import ui.feice.mochi.basic.Text
import ui.feice.mochi.basic.rememberMochiToastState
import ui.feice.mochi.effect.overscroll.ProvideMochiOverscroll
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiLazyCompactTitleScaffold
import ui.feice.mochi.theme.ColorSchemeMode
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.ThemeController
import ui.feice.mochi.utils.mochiEnableEdgeToEdge
import java.security.MessageDigest
import java.security.SecureRandom

private data class OidcResult(
    val sub: String,
    val username: String,
    val email: String,
    val scope: String,
    val authMethod: String,
    val idTokenClaims: String,
)

/**
 * 第三方示例应用：演示通过 Intent 或 Deep Link 调用 OIDCS Broker 完成代理登录，
 * 再将返回的授权码提交到标准 /v1/login/oauth/token 换取等价的 OIDC access_token + id_token + userinfo。
 */
class DemoMainActivity : ComponentActivity() {
    private val deepLinkCallback = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleIncomingUri(intent)

        setContent {
            val controller = remember { ThemeController(ColorSchemeMode.MonetSystem) }
            MochiTheme(controller = controller) {
                ProvideMochiOverscroll {
                    DemoClientScreen(
                        incomingCallback = deepLinkCallback.value,
                        onConsumeCallback = { deepLinkCallback.value = null },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingUri(intent)
    }

    private fun handleIncomingUri(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "oidcs-demo" && data.host == "oauth") {
            deepLinkCallback.value = data
        }
    }
}

@Composable
private fun DemoClientScreen(
    incomingCallback: Uri?,
    onConsumeCallback: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val toast = rememberMochiToastState()
    val http = remember { OkHttpClient() }
    val json = remember { Json { ignoreUnknownKeys = true } }

    val serverUrl = "https://account.flweb.cn"
    var clientId by remember { mutableStateOf("") }
    var redirectUri by remember { mutableStateOf("oidcs-demo://oauth/callback") }
    var oauthScope by remember { mutableStateOf("openid profile email") }

    var pendingVerifier by remember { mutableStateOf("") }
    var pendingState by remember { mutableStateOf("") }
    var pendingMethod by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<OidcResult?>(null) }

    fun exchangeCode(code: String, returnedState: String, method: String) {
        if (pendingState.isNotBlank() && returnedState != pendingState) {
            toast.show("State 校验不匹配")
            return
        }
        busy = true
        scope.launch {
            runCatching {
                val base = serverUrl.trim().trimEnd('/')
                val tokenResp = withContext(Dispatchers.IO) {
                    val form = FormBody.Builder()
                        .add("grant_type", "authorization_code")
                        .add("client_id", clientId.trim())
                        .add("code", code)
                        .add("redirect_uri", redirectUri.trim())
                        .add("code_verifier", pendingVerifier)
                        .build()
                    val req = Request.Builder()
                        .url("$base/v1/login/oauth/token")
                        .post(form)
                        .build()
                    http.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) error("token 接口失败 (${resp.code}): $body")
                        json.parseToJsonElement(body).jsonObject
                    }
                }
                val accessToken = tokenResp.str("access_token")
                val idToken = tokenResp.str("id_token")
                val grantedScope = tokenResp.str("scope").ifBlank { oauthScope }
                val userinfo = withContext(Dispatchers.IO) {
                    val req = Request.Builder()
                        .url("$base/v1/login/oauth/userinfo")
                        .header("Authorization", "Bearer $accessToken")
                        .get()
                        .build()
                    http.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) error("userinfo 失败 (${resp.code}): $body")
                        json.parseToJsonElement(body).jsonObject
                    }
                }
                OidcResult(
                    sub = userinfo.str("sub"),
                    username = userinfo.str("preferred_username").ifBlank { userinfo.str("sub") },
                    email = userinfo.str("email"),
                    scope = grantedScope,
                    authMethod = method,
                    idTokenClaims = decodeJwtPayload(idToken),
                )
            }.onSuccess {
                result = it
                busy = false
                toast.show("OIDC 代理登录成功")
            }.onFailure { err ->
                busy = false
                toast.show("换取令牌失败：${err.message}")
            }
        }
    }

    val intentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val data = res.data
        if (res.resultCode == Activity.RESULT_OK && data != null) {
            val code = data.getStringExtra("code").orEmpty()
            val state = data.getStringExtra("state").orEmpty()
            if (code.isNotBlank()) {
                exchangeCode(code, state, "Intent 代理授权")
            } else {
                toast.show("未收到授权码")
            }
        } else {
            val err = data?.getStringExtra("error") ?: "canceled"
            toast.show("授权取消：$err")
        }
    }

    LaunchedEffect(incomingCallback) {
        val uri = incomingCallback ?: return@LaunchedEffect
        onConsumeCallback()
        val err = uri.getQueryParameter("error")
        if (!err.isNullOrBlank()) {
            toast.show("授权被拒绝：$err")
            return@LaunchedEffect
        }
        val code = uri.getQueryParameter("code").orEmpty()
        val state = uri.getQueryParameter("state").orEmpty()
        if (code.isNotBlank()) {
            exchangeCode(code, state, pendingMethod.ifBlank { "Deep Link 代理授权" })
        }
    }

    fun preparePkce(): Triple<String, String, String> {
        val verifier = randomBase64Url(48)
        val challenge = sha256Base64Url(verifier)
        val state = randomBase64Url(16)
        pendingVerifier = verifier
        pendingState = state
        return Triple(challenge, state, randomBase64Url(16))
    }

    MochiLazyCompactTitleScaffold(title = "OIDCS 示例应用") {
        item(key = "hero") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val r = result
                MochiAvatar(
                    initials = if (r != null) r.username.take(2).uppercase() else "RP",
                    size = 64.dp,
                )
                Text(
                    text = r?.username ?: "第三方客户端演示",
                    style = MochiTheme.textStyles.titleLarge,
                )
                Text(
                    text = r?.email?.ifBlank { r.authMethod } ?: "调用本机 OIDCS 代理应用完成免密授权",
                    style = MochiTheme.textStyles.subhead,
                    color = MochiTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item(key = "config") {
            MochiListSection(
                header = "OAuth / OIDC 参数",
                footer = "需在 OIDCS 开放平台创建已审核的 Public 应用，并将 redirect_uri 加入白名单。",
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MochiTextField(
                        value = clientId,
                        onValueChange = { clientId = it },
                        placeholder = "第三方应用 client_id",
                        leading = { MochiLucideIcon("key-round", size = 18.dp) },
                    )
                    MochiTextField(
                        value = redirectUri,
                        onValueChange = { redirectUri = it },
                        placeholder = "回调地址 (oidcs-demo://oauth/callback)",
                        leading = { MochiLucideIcon("link", size = 18.dp) },
                    )
                    MochiTextField(
                        value = oauthScope,
                        onValueChange = { oauthScope = it },
                        placeholder = "权限范围 (openid profile email)",
                        leading = { MochiLucideIcon("shield-check", size = 18.dp) },
                    )
                }
            }
        }

        item(key = "launch") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                MochiButtonGroup {
                    MochiButton(
                        onClick = {
                            if (clientId.isBlank()) {
                                toast.show("请先填写 client_id")
                                return@MochiButton
                            }
                            val (challenge, state, nonce) = preparePkce()
                            pendingMethod = "Intent 代理授权"
                            val intent = Intent("cn.flweb.oidcs.broker.ACTION_AUTHORIZE").apply {
                                setPackage("cn.flweb.oidcs.broker")
                                putExtra("client_id", clientId.trim())
                                putExtra("redirect_uri", redirectUri.trim())
                                putExtra("scope", oauthScope.trim())
                                putExtra("state", state)
                                putExtra("nonce", nonce)
                                putExtra("code_challenge", challenge)
                                putExtra("code_challenge_method", "S256")
                                putExtra("server_url", serverUrl.trim())
                            }
                            runCatching { intentLauncher.launch(intent) }
                                .onFailure { toast.show("未安装 OIDCS 代理授权应用") }
                        },
                        enabled = !busy,
                        style = MochiButtonStyle.Filled,
                    ) {
                        Text(if (busy) "换取中" else "Intent 代理登录")
                    }
                    MochiButton(
                        onClick = {
                            if (clientId.isBlank()) {
                                toast.show("请先填写 client_id")
                                return@MochiButton
                            }
                            val (challenge, state, nonce) = preparePkce()
                            pendingMethod = "Deep Link 代理授权"
                            val uri = Uri.Builder()
                                .scheme("oidcs-broker")
                                .authority("authorize")
                                .appendQueryParameter("client_id", clientId.trim())
                                .appendQueryParameter("redirect_uri", redirectUri.trim())
                                .appendQueryParameter("scope", oauthScope.trim())
                                .appendQueryParameter("state", state)
                                .appendQueryParameter("nonce", nonce)
                                .appendQueryParameter("code_challenge", challenge)
                                .appendQueryParameter("code_challenge_method", "S256")
                                .appendQueryParameter("server_url", serverUrl.trim())
                                .build()
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                            }.onFailure {
                                toast.show("无法拉起 oidcs-broker://authorize")
                            }
                        },
                        enabled = !busy,
                        style = MochiButtonStyle.Tonal,
                    ) {
                        Text("Deep Link 登录")
                    }
                }
            }
        }

        result?.let { r ->
            item(key = "result") {
                MochiListSection(header = "等价 OIDC 登录结果") {
                    MochiListRow(title = "登录方式", value = r.authMethod)
                    MochiListRow(title = "用户名", value = r.username)
                    MochiListRow(title = "邮箱", value = r.email.ifBlank { "未授权" })
                    MochiListRow(title = "Scope", value = r.scope)
                    MochiListRow(title = "Pairwise sub", subtitle = r.sub)
                    MochiListRow(title = "ID Token Claims", subtitle = r.idTokenClaims)
                }
            }
        }
    }

    MochiToastHost(toast)
}

private fun JsonObject.str(key: String): String =
    this[key]?.jsonPrimitive?.content.orEmpty()

private fun randomBase64Url(size: Int): String {
    val bytes = ByteArray(size)
    SecureRandom().nextBytes(bytes)
    return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
}

private fun sha256Base64Url(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.US_ASCII))
    return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
}

private fun decodeJwtPayload(jwt: String): String {
    val parts = jwt.split('.')
    if (parts.size < 2) return ""
    return runCatching {
        String(Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP), Charsets.UTF_8)
    }.getOrDefault("")
}
