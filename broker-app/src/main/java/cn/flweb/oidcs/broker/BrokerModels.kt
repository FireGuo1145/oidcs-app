package cn.flweb.oidcs.broker

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class BrokerConfig(
    val issuer: String = "",
    @SerialName("broker_client_id") val brokerClientId: String = BrokerContract.DEFAULT_BROKER_CLIENT_ID,
    @SerialName("redirect_uri") val redirectUri: String = BrokerContract.DEFAULT_BROKER_REDIRECT_URI,
    val scope: String = BrokerContract.DEFAULT_BROKER_SCOPE,
    @SerialName("recaptcha_enabled") val recaptchaEnabled: Boolean = false,
    @SerialName("captcha_url") val captchaUrl: String = "",
    @SerialName("register_url") val registerUrl: String = "",
    @SerialName("authorization_endpoint") val authorizationEndpoint: String = "",
    @SerialName("token_endpoint") val tokenEndpoint: String = "",
    @SerialName("userinfo_endpoint") val userinfoEndpoint: String = "",
    @SerialName("exchange_endpoint") val exchangeEndpoint: String = "",
    @SerialName("refresh_endpoint") val refreshEndpoint: String = "",
    @SerialName("logout_endpoint") val logoutEndpoint: String = "",
    @SerialName("me_endpoint") val meEndpoint: String = "",
    @SerialName("session_endpoint") val sessionEndpoint: String = "",
    @SerialName("devices_endpoint") val devicesEndpoint: String = "",
    @SerialName("qr_confirm_endpoint") val qrConfirmEndpoint: String = "",
)

@Serializable
data class BrokerUser(
    val uid: String = "",
    val username: String = "",
    val email: String = "",
    val phone: String = "",
    val signature: String = "",
    @SerialName("avatar_url") val avatarUrl: String = "",
    val status: String = "active",
)

@Serializable
data class BrokerDevice(
    val id: String = "",
    @SerialName("device_name") val deviceName: String = "",
    val ip: String = "",
    val trusted: Boolean = true,
    val revoked: Boolean = false,
    @SerialName("last_login_at") val lastLoginAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class BrokerAccount(
    val serverUrl: String,
    val brokerClientId: String,
    val accessToken: String,
    val refreshToken: String,
    val idToken: String = "",
    val scope: String = BrokerContract.DEFAULT_BROKER_SCOPE,
    val user: BrokerUser,
    val deviceId: String = "",
    val deviceName: String = "",
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
)

@Serializable
data class PublicAppInfo(
    @SerialName("client_id") val clientId: String = "",
    val name: String = "",
    val publisher: String = "",
    @SerialName("homepage_url") val homepageUrl: String = "",
    @SerialName("avatar_url") val avatarUrl: String = "",
    @SerialName("redirect_uris") val redirectUris: List<String> = emptyList(),
    val scopes: List<String> = emptyList(),
    @SerialName("high_risk_scopes") val highRiskScopes: List<String> = emptyList(),
    @SerialName("client_type") val clientType: String = "public",
    @SerialName("require_pkce") val requirePkce: Boolean = true,
    val status: String = "",
)

@Serializable
data class MobileSessionResponse(
    val code: String = "",
    val state: String = "",
    val scope: String = "",
    @SerialName("redirect_uri") val redirectUri: String = "",
    @SerialName("callback_url") val callbackUrl: String = "",
    @SerialName("auth_time") val authTime: Long = 0L,
    val user: SessionUserSummary = SessionUserSummary(),
    val target: SessionTargetSummary = SessionTargetSummary(),
)

@Serializable
data class SessionUserSummary(
    val uid: String = "",
    val username: String = "",
    @SerialName("avatar_url") val avatarUrl: String = "",
)

@Serializable
data class SessionTargetSummary(
    @SerialName("client_id") val clientId: String = "",
    val name: String = "",
    @SerialName("avatar_url") val avatarUrl: String = "",
    val publisher: String = "",
)

@Serializable
data class AuthHistoryItem(
    val id: String,
    val targetClientId: String,
    val targetName: String,
    val uid: String,
    val username: String,
    val scope: String,
    val timestampMs: Long,
)

@Serializable
data class AppUpdateInfo(
    val available: Boolean = false,
    @SerialName("has_update") val hasUpdate: Boolean = false,
    @SerialName("force_update") val forceUpdate: Boolean = false,
    @SerialName("version_code") val versionCode: Int = 0,
    @SerialName("version_name") val versionName: String = "",
    val changelog: String = "",
    @SerialName("min_supported_code") val minSupportedCode: Int = 0,
    @SerialName("size_bytes") val sizeBytes: Long = 0L,
    val sha256: String = "",
    @SerialName("published_at") val publishedAt: String = "",
    @SerialName("download_url") val downloadUrl: String = "",
    @SerialName("requires_mobile_session") val requiresMobileSession: Boolean = true,
)

@Serializable
data class AnnouncementItem(
    val id: String = "",
    val title: String = "",
    val content: String = "",
    val pinned: Boolean = false,
    @SerialName("sort_order") val sortOrder: Int = 0,
    val published: Boolean = true,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
)

@Serializable
data class CatalogAppItem(
    @SerialName("app_id") val appId: String = "",
    val name: String = "",
    @SerialName("package_name") val packageName: String = "",
    val description: String = "",
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("version_code") val versionCode: Int = 0,
    @SerialName("version_name") val versionName: String = "",
    val changelog: String = "",
    @SerialName("force_update") val forceUpdate: Boolean = false,
    @SerialName("min_supported_code") val minSupportedCode: Int = 0,
    @SerialName("size_bytes") val sizeBytes: Long = 0L,
    val sha256: String = "",
    @SerialName("published_at") val publishedAt: String = "",
    @SerialName("download_url") val downloadUrl: String = "",
    @SerialName("requires_mobile_session") val requiresMobileSession: Boolean = true,
)
