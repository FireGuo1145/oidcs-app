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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiAvatar
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonGroup
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiTextField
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
import ui.feice.mochi.theme.MochiGlassDefaults
import ui.feice.mochi.theme.MochiScrollEdge
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.MochiTopBarStyle
import ui.feice.mochi.theme.ThemeController
import ui.feice.mochi.theme.mochiGlassMaterials
import ui.feice.mochi.utils.mochiEnableEdgeToEdge

/**
 * 原生账号密码登录页：
 * 1) 原生输入账号密码；
 * 2) 若服务端开启人机验证，弹出内嵌浏览器加载专用 /api/broker/captcha 页面；
 * 3) 人机验证通过后，若命中风控 / 新设备验证 / TOTP，全程在 App 原生完成二次验证；
 * 4) 注册账号跳转网页。
 */
class NativeLoginActivity : ComponentActivity() {
    companion object {
        const val EXTRA_SERVER_URL = "server_url"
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
                    NativeLoginScreen(
                        serverUrl = serverUrl,
                        store = store,
                        api = api,
                        onClose = {
                            setResult(RESULT_CANCELED)
                            finish()
                        },
                        onSuccess = { account ->
                            setResult(RESULT_OK, Intent().putExtra(RESULT_UID, account.user.uid))
                            finish()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun NativeLoginScreen(
    serverUrl: String,
    store: BrokerStore,
    api: OidcsApiClient,
    onClose: () -> Unit,
    onSuccess: (BrokerAccount) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val toast = rememberMochiToastState()

    var config by remember { mutableStateOf<BrokerConfig?>(null) }
    var identifier by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    var challenge by remember { mutableStateOf<NativeLoginResult.VerificationRequired?>(null) }
    var verifyMethod by remember { mutableStateOf("email") }
    var verifyCode by remember { mutableStateOf("") }
    var verifyHint by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(serverUrl) {
        runCatching { api.fetchBrokerConfig(serverUrl) }
            .onSuccess { config = it }
    }

    fun performPasswordLogin(recaptchaToken: String) {
        val cfg = config
        val brokerClientId = cfg?.brokerClientId ?: BrokerContract.DEFAULT_BROKER_CLIENT_ID
        busy = true
        scope.launch {
            runCatching {
                api.loginWithPassword(
                    serverUrl = serverUrl,
                    brokerClientId = brokerClientId,
                    identifier = identifier,
                    password = password,
                    recaptchaToken = recaptchaToken,
                    deviceFingerprint = store.getDeviceFingerprint(),
                    deviceName = PkceUtils.deviceDisplayName(),
                )
            }.onSuccess { res ->
                busy = false
                when (res) {
                    is NativeLoginResult.Authenticated -> {
                        store.upsertAccount(res.account)
                        onSuccess(res.account)
                    }
                    is NativeLoginResult.VerificationRequired -> {
                        challenge = res
                        verifyMethod = if (res.methods.contains("email")) "email" else res.methods.firstOrNull() ?: "totp"
                        verifyCode = ""
                        verifyHint = null
                    }
                }
            }.onFailure { err ->
                busy = false
                val msg = when ((err as? OidcsApiException)?.errorCode) {
                    "INVALID_CREDENTIALS" -> "账号或密码错误"
                    "RECAPTCHA_FAILED" -> "人机验证未通过，请重试"
                    "ACCOUNT_FROZEN" -> "该账号已自助冻结，请在网页登录页自助解冻"
                    "ACCOUNT_DISABLED" -> "该账号已被停用，请联系管理员"
                    "LOGIN_TOO_MANY_ATTEMPTS" -> "尝试次数过多，请稍后再试"
                    else -> err.message ?: "登录失败"
                }
                toast.show(msg)
            }
        }
    }

    val captchaLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val token = res.data?.getStringExtra(CaptchaWebViewActivity.RESULT_TOKEN).orEmpty()
            performPasswordLogin(token)
        } else {
            busy = false
            toast.show("已取消人机验证")
        }
    }

    fun startLogin() {
        if (identifier.isBlank() || password.isBlank()) {
            toast.show("请输入账号和密码")
            return
        }
        busy = true
        scope.launch {
            val cfg = config ?: runCatching { api.fetchBrokerConfig(serverUrl) }.getOrNull().also { config = it }
            if (cfg?.recaptchaEnabled == true) {
                val captchaUrl = cfg.captchaUrl.ifBlank { "${BrokerStore.normalizeServerUrl(serverUrl)}/api/broker/captcha" }
                captchaLauncher.launch(
                    Intent(context, CaptchaWebViewActivity::class.java).apply {
                        putExtra(CaptchaWebViewActivity.EXTRA_CAPTCHA_URL, captchaUrl)
                    },
                )
            } else {
                performPasswordLogin("")
            }
        }
    }

    val currentChallenge = challenge
    MochiLazyCompactTitleScaffold(
        title = if (currentChallenge != null) "安全验证" else "登录账号",
        navigationIcon = {
            MochiBarIconButton(
                onClick = {
                    if (currentChallenge != null) {
                        challenge = null
                        verifyCode = ""
                    } else {
                        onClose()
                    }
                },
                modifier = Modifier.semantics { contentDescription = "返回" },
            ) {
                MochiLucideIcon(if (currentChallenge != null) "arrow-left" else "x")
            }
        },
    ) {
        if (currentChallenge == null) {
            item(key = "hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MochiAvatar(initials = "ID", size = 60.dp)
                    Text("风梨通行证", style = MochiTheme.textStyles.titleLarge)
                    Text(
                        text = "使用账号密码登录，后续二次验证全程在 App 内完成",
                        style = MochiTheme.textStyles.subhead,
                        color = MochiTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "form") {
                MochiListSection(header = "账号凭证") {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MochiTextField(
                            value = identifier,
                            onValueChange = { identifier = it },
                            placeholder = "UID / 用户名 / 邮箱",
                            leading = { MochiLucideIcon("user", size = 18.dp) },
                        )
                        MochiTextField(
                            value = password,
                            onValueChange = { password = it },
                            placeholder = "登录密码",
                            secure = true,
                            leading = { MochiLucideIcon("lock", size = 18.dp) },
                        )
                    }
                }
            }

            item(key = "submit") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MochiButton(
                        onClick = { if (!busy) startLogin() },
                        enabled = !busy && identifier.isNotBlank() && password.isNotBlank(),
                    ) {
                        Text(if (busy) "登录中" else "登录")
                    }
                }
            }

            item(key = "register") {
                MochiListSection {
                    MochiListButton(
                        text = "没有账号？前往网页注册",
                        centered = true,
                        onClick = {
                            val regUrl = config?.registerUrl?.ifBlank { null }
                                ?: "${BrokerStore.normalizeServerUrl(serverUrl)}/register"
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(regUrl)))
                            }.onFailure {
                                toast.show("无法打开浏览器")
                            }
                        },
                    )
                }
            }
        } else {
            item(key = "verify-hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MochiLucideIcon("shield-check", size = 44.dp, tint = MochiTheme.colorScheme.primary)
                    Text("需要二次安全验证", style = MochiTheme.textStyles.titleLarge)
                    Text(
                        text = "请完成以下原生验证以信任本机并登录",
                        style = MochiTheme.textStyles.subhead,
                        color = MochiTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (currentChallenge.riskReasons.isNotEmpty()) {
                item(key = "reasons") {
                    MochiListSection(header = "触发原因") {
                        currentChallenge.riskReasons.forEach { reason ->
                            MochiListRow(
                                title = reason,
                                leading = { MochiLucideIcon("circle-alert") },
                            )
                        }
                    }
                }
            }

            if (currentChallenge.methods.size > 1) {
                item(key = "method-switch") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        MochiButtonGroup {
                            MochiButton(
                                onClick = {
                                    verifyMethod = "email"
                                    verifyCode = ""
                                },
                                style = if (verifyMethod == "email") MochiButtonStyle.Filled else MochiButtonStyle.Tonal,
                            ) {
                                Text("邮箱验证码")
                            }
                            MochiButton(
                                onClick = {
                                    verifyMethod = "totp"
                                    verifyCode = ""
                                },
                                style = if (verifyMethod == "totp") MochiButtonStyle.Filled else MochiButtonStyle.Tonal,
                            ) {
                                Text("TOTP 动态码")
                            }
                        }
                    }
                }
            }

            item(key = "verify-input") {
                MochiListSection(
                    header = if (verifyMethod == "email") "邮箱验证（${currentChallenge.maskedEmail}）" else "TOTP / 恢复码验证",
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MochiTextField(
                            value = verifyCode,
                            onValueChange = { input ->
                                verifyCode = if (verifyMethod == "email") {
                                    input.filter { ch -> ch.isDigit() }.take(6)
                                } else {
                                    input.take(16)
                                }
                            },
                            placeholder = if (verifyMethod == "email") "6 位邮箱验证码" else "6 位动态码或 XXXX-XXXX 恢复码",
                            supportingText = verifyHint,
                            leading = {
                                MochiLucideIcon(
                                    if (verifyMethod == "email") "mail" else "key-round",
                                    size = 18.dp,
                                )
                            },
                        )
                    }
                }
            }

            item(key = "verify-actions") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    MochiButtonGroup {
                        if (verifyMethod == "email") {
                            MochiButton(
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            api.sendNativeLoginCode(serverUrl, currentChallenge.verificationToken)
                                        }.onSuccess { email ->
                                            verifyHint = "验证码已发送至 ${email.ifBlank { currentChallenge.maskedEmail }}"
                                            toast.show("验证码已发送")
                                        }.onFailure { err ->
                                            val msg = if ((err as? OidcsApiException)?.errorCode == "RATE_LIMITED") {
                                                "发送过于频繁，请 1 分钟后再试"
                                            } else {
                                                "发送失败：${err.message}"
                                            }
                                            toast.show(msg)
                                        }
                                    }
                                },
                                style = MochiButtonStyle.Tonal,
                                enabled = !busy,
                            ) {
                                Text("发送验证码")
                            }
                        }
                        MochiButton(
                            onClick = {
                                if (verifyCode.isBlank()) {
                                    toast.show("请输入验证码")
                                    return@MochiButton
                                }
                                busy = true
                                scope.launch {
                                    runCatching {
                                        api.verifyNativeLogin(
                                            serverUrl = serverUrl,
                                            brokerClientId = config?.brokerClientId ?: BrokerContract.DEFAULT_BROKER_CLIENT_ID,
                                            verificationToken = currentChallenge.verificationToken,
                                            method = verifyMethod,
                                            code = verifyCode,
                                            fallbackDeviceName = PkceUtils.deviceDisplayName(),
                                        )
                                    }.onSuccess { account ->
                                        busy = false
                                        store.upsertAccount(account)
                                        onSuccess(account)
                                    }.onFailure { err ->
                                        busy = false
                                        val msg = when ((err as? OidcsApiException)?.errorCode) {
                                            "VERIFICATION_CODE_INVALID" -> "验证码无效或已过期"
                                            "VERIFICATION_EXPIRED" -> "验证已超时，请返回重新登录"
                                            else -> err.message ?: "验证失败"
                                        }
                                        toast.show(msg)
                                    }
                                }
                            },
                            style = MochiButtonStyle.Filled,
                            enabled = !busy && verifyCode.isNotBlank(),
                        ) {
                            Text(if (busy) "验证中" else "验证并登录")
                        }
                    }
                }
            }
        }
    }
    MochiToastHost(toast)
}
