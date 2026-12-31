package cn.flweb.oidcs.broker

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed class NativeLoginResult {
    data class Authenticated(val account: BrokerAccount) : NativeLoginResult()
    data class VerificationRequired(
        val verificationToken: String,
        val methods: List<String>,
        val maskedEmail: String,
        val riskScore: Int,
        val riskReasons: List<String>,
        val newDevice: Boolean,
        val totpEnabled: Boolean,
    ) : NativeLoginResult()
}

sealed class ExchangeAuthResult {
    data class Authenticated(val account: BrokerAccount) : ExchangeAuthResult()
    data class DeviceVerificationRequired(
        val verificationToken: String,
        val maskedEmail: String,
    ) : ExchangeAuthResult()
}

data class SecurityStatus(
    val newDeviceVerificationEnabled: Boolean,
    val maskedEmail: String,
    val totpEnabled: Boolean = false,
    val recoveryCodesRemaining: Int = 0,
)

class OidcsApiException(
    val statusCode: Int,
    val errorCode: String,
    message: String,
    val captchaRequired: Boolean = false,
    val captchaUrl: String = "",
) : IOException(message)

class OidcsApiClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchBrokerConfig(serverUrl: String): BrokerConfig = withContext(Dispatchers.IO) {
        val base = BrokerStore.normalizeServerUrl(serverUrl)
        val req = Request.Builder().url("$base/api/broker/config").get().build()
        val body = execute(req)
        json.decodeFromString<BrokerConfig>(body)
    }

    suspend fun loginWithPassword(
        serverUrl: String,
        brokerClientId: String,
        identifier: String,
        password: String,
        recaptchaToken: String,
        deviceFingerprint: String,
        deviceName: String,
    ): NativeLoginResult = withContext(Dispatchers.IO) {
        val base = BrokerStore.normalizeServerUrl(serverUrl)
        val payload = buildJsonObject {
            put("broker_client_id", brokerClientId)
            put("identifier", identifier.trim())
            put("password", password)
            if (recaptchaToken.isNotBlank()) put("recaptcha_token", recaptchaToken)
            put(
                "device",
                buildJsonObject {
                    put("fingerprint", deviceFingerprint)
                    put("name", deviceName)
                },
            )
        }
        val req = Request.Builder()
            .url("$base/api/broker/mobile/auth/password")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()
        val body = execute(req)
        val resp = json.decodeFromString<ExchangeResponse>(body)
        if (resp.next == "verification_required") {
            return@withContext NativeLoginResult.VerificationRequired(
                verificationToken = resp.verificationToken,
                methods = resp.methods.ifEmpty { listOf("email") },
                maskedEmail = resp.maskedEmail,
                riskScore = resp.riskScore,
                riskReasons = resp.riskReasons,
                newDevice = resp.newDevice,
                totpEnabled = resp.totpEnabled,
            )
        }
        NativeLoginResult.Authenticated(
            BrokerAccount(
                serverUrl = base,
                brokerClientId = brokerClientId,
                accessToken = resp.accessToken,
                refreshToken = resp.refreshToken,
                idToken = resp.idToken,
                scope = resp.scope.ifBlank { BrokerContract.DEFAULT_BROKER_SCOPE },
                user = resp.user,
                deviceId = resp.device?.id.orEmpty(),
                deviceName = resp.device?.deviceName.orEmpty().ifBlank { deviceName },
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun sendNativeLoginCode(serverUrl: String, verificationToken: String): String = withContext(Dispatchers.IO) {
        val base = BrokerStore.normalizeServerUrl(serverUrl)
        val payload = buildJsonObject { put("verification_token", verificationToken) }
        val req = Request.Builder()
            .url("$base/api/broker/mobile/auth/send-code")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()
        val body = execute(req)
        val parsed = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        parsed.stringField("masked_email")
    }

    suspend fun verifyNativeLogin(
        serverUrl: String,
        brokerClientId: String,
        verificationToken: String,
        method: String,
        code: String,
        fallbackDeviceName: String,
    ): BrokerAccount = withContext(Dispatchers.IO) {
        val base = BrokerStore.normalizeServerUrl(serverUrl)
        val payload = buildJsonObject {
            put("verification_token", verificationToken)
            put("method", method)
            put("code", code.trim())
        }
        val req = Request.Builder()
            .url("$base/api/broker/mobile/auth/verify")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()
        val body = execute(req)
        val resp = json.decodeFromString<ExchangeResponse>(body)
        BrokerAccount(
            serverUrl = base,
            brokerClientId = brokerClientId,
            accessToken = resp.accessToken,
            refreshToken = resp.refreshToken,
            idToken = resp.idToken,
            scope = resp.scope.ifBlank { BrokerContract.DEFAULT_BROKER_SCOPE },
            user = resp.user,
            deviceId = resp.device?.id.orEmpty(),
            deviceName = resp.device?.deviceName.orEmpty().ifBlank { fallbackDeviceName },
            updatedAtEpochMs = System.currentTimeMillis(),
        )
    }

    suspend fun exchangeAuthCode(
        serverUrl: String,
        brokerClientId: String,
        code: String,
        redirectUri: String,
        codeVerifier: String,
        deviceFingerprint: String,
        deviceName: String,
    ): ExchangeAuthResult = withContext(Dispatchers.IO) {
        val base = BrokerStore.normalizeServerUrl(serverUrl)
        val payload = buildJsonObject {
            put("broker_client_id", brokerClientId)
            put("code", code)
            put("redirect_uri", redirectUri)
            put("code_verifier", codeVerifier)
            put(
                "device",
                buildJsonObject {
                    put("fingerprint", deviceFingerprint)
                    put("name", deviceName)
                },
            )
        }
        val req = Request.Builder()
            .url("$base/api/broker/mobile/auth/exchange")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()
        val body = execute(req)
        val resp = json.decodeFromString<ExchangeResponse>(body)
        if (resp.next == "device_verification_required") {
            return@withContext ExchangeAuthResult.DeviceVerificationRequired(
                verificationToken = resp.verificationToken,
                maskedEmail = resp.maskedEmail,
            )
        }
        ExchangeAuthResult.Authenticated(
            BrokerAccount(
                serverUrl = base,
                brokerClientId = brokerClientId,
                accessToken = resp.accessToken,
                refreshToken = resp.refreshToken,
                idToken = resp.idToken,
                scope = resp.scope.ifBlank { BrokerContract.DEFAULT_BROKER_SCOPE },
                user = resp.user,
                deviceId = resp.device?.id.orEmpty(),
                deviceName = resp.device?.deviceName.orEmpty().ifBlank { deviceName },
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun verifyNewDevice(
        serverUrl: String,
        brokerClientId: String,
        verificationToken: String,
        emailCode: String,
        fallbackDeviceName: String,
    ): BrokerAccount = withContext(Dispatchers.IO) {
        val base = BrokerStore.normalizeServerUrl(serverUrl)
        val payload = buildJsonObject {
            put("verification_token", verificationToken)
            put("email_code", emailCode.trim())
        }
        val req = Request.Builder()
            .url("$base/api/broker/mobile/auth/verify-device")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()
        val body = execute(req)
        val resp = json.decodeFromString<ExchangeResponse>(body)
        BrokerAccount(
            serverUrl = base,
            brokerClientId = brokerClientId,
            accessToken = resp.accessToken,
            refreshToken = resp.refreshToken,
            idToken = resp.idToken,
            scope = resp.scope.ifBlank { BrokerContract.DEFAULT_BROKER_SCOPE },
            user = resp.user,
            deviceId = resp.device?.id.orEmpty(),
            deviceName = resp.device?.deviceName.orEmpty().ifBlank { fallbackDeviceName },
            updatedAtEpochMs = System.currentTimeMillis(),
        )
    }

    suspend fun resendDeviceCode(serverUrl: String, verificationToken: String) = withContext(Dispatchers.IO) {
        val base = BrokerStore.normalizeServerUrl(serverUrl)
        val payload = buildJsonObject { put("verification_token", verificationToken) }
        val req = Request.Builder()
            .url("$base/api/broker/mobile/auth/resend-device-code")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()
        execute(req)
    }

    suspend fun refreshSession(account: BrokerAccount): BrokerAccount = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("refresh_token", account.refreshToken)
            put("broker_client_id", account.brokerClientId)
        }
        val req = Request.Builder()
            .url("${account.serverUrl}/api/broker/mobile/auth/refresh")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()
        val body = execute(req)
        val resp = json.decodeFromString<RefreshResponse>(body)
        account.copy(
            accessToken = resp.accessToken.ifBlank { account.accessToken },
            refreshToken = resp.refreshToken.ifBlank { account.refreshToken },
            user = resp.user ?: account.user,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
    }

    suspend fun fetchMe(account: BrokerAccount, store: BrokerStore): Pair<BrokerUser, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/mobile/me")
                .header("Authorization", "Bearer ${active.accessToken}")
                .get()
                .build()
            val body = execute(req)
            val resp = json.decodeFromString<MeResponse>(body)
            resp.user
        }
    }

    suspend fun updateProfile(
        account: BrokerAccount,
        store: BrokerStore,
        username: String,
        signature: String,
        phone: String,
    ): Pair<BrokerUser, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val payload = buildJsonObject {
                put("username", username.trim())
                put("signature", signature.trim())
                put("phone", phone.trim())
            }
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/mobile/me")
                .header("Authorization", "Bearer ${active.accessToken}")
                .patch(payload.toString().toRequestBody(jsonMedia))
                .build()
            val body = execute(req)
            json.decodeFromString<MeResponse>(body).user
        }
    }

    suspend fun uploadAvatar(
        account: BrokerAccount,
        store: BrokerStore,
        imageBytes: ByteArray,
        mimeType: String = "image/webp",
        fileName: String = "avatar.webp",
    ): Pair<BrokerUser, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "avatar",
                    fileName,
                    imageBytes.toRequestBody(mimeType.toMediaType()),
                )
                .build()
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/mobile/avatar")
                .header("Authorization", "Bearer ${active.accessToken}")
                .post(multipart)
                .build()
            val body = execute(req)
            json.decodeFromString<MeResponse>(body).user
        }
    }

    suspend fun fetchBytes(url: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.bytes()
            }
        }.getOrNull()
    }

    suspend fun fetchSecurity(account: BrokerAccount, store: BrokerStore): Pair<SecurityStatus, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/mobile/security")
                .header("Authorization", "Bearer ${active.accessToken}")
                .get()
                .build()
            val body = execute(req)
            val resp = json.decodeFromString<SecurityResponse>(body)
            SecurityStatus(
                newDeviceVerificationEnabled = resp.setting.newDeviceVerificationEnabled,
                maskedEmail = resp.maskedEmail,
                totpEnabled = resp.totpEnabled,
                recoveryCodesRemaining = resp.recoveryCodesRemaining,
            )
        }
    }

    suspend fun changePassword(
        account: BrokerAccount,
        store: BrokerStore,
        oldPassword: String,
        newPassword: String,
    ): BrokerAccount {
        val (_, updated) = withAutoRefresh(account, store) { active ->
            val payload = buildJsonObject {
                put("old_password", oldPassword)
                put("new_password", newPassword)
            }
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/mobile/password")
                .header("Authorization", "Bearer ${active.accessToken}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            execute(req)
        }
        return updated
    }

    suspend fun sendFreezeCode(account: BrokerAccount, store: BrokerStore): Pair<String, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/mobile/freeze/send-code")
                .header("Authorization", "Bearer ${active.accessToken}")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            val body = execute(req)
            val parsed = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            parsed.stringField("masked_email")
        }
    }

    suspend fun selfFreezeAccount(
        account: BrokerAccount,
        store: BrokerStore,
        password: String,
        emailCode: String,
    ): BrokerAccount {
        val (_, updated) = withAutoRefresh(account, store) { active ->
            val payload = buildJsonObject {
                put("password", password)
                put("email_code", emailCode.trim())
            }
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/mobile/freeze")
                .header("Authorization", "Bearer ${active.accessToken}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            execute(req)
        }
        return updated
    }

    suspend fun sendDisableSecurityCode(account: BrokerAccount, store: BrokerStore): BrokerAccount {
        val (_, updated) = withAutoRefresh(account, store) { active ->
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/mobile/security/send-code")
                .header("Authorization", "Bearer ${active.accessToken}")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            execute(req)
        }
        return updated
    }

    suspend fun updateSecurity(
        account: BrokerAccount,
        store: BrokerStore,
        enabled: Boolean,
        emailCode: String = "",
    ): Pair<Boolean, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val payload = buildJsonObject {
                put("new_device_verification_enabled", enabled)
                if (emailCode.isNotBlank()) put("email_code", emailCode.trim())
            }
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/mobile/security")
                .header("Authorization", "Bearer ${active.accessToken}")
                .patch(payload.toString().toRequestBody(jsonMedia))
                .build()
            val body = execute(req)
            json.decodeFromString<SecurityResponse>(body).setting.newDeviceVerificationEnabled
        }
    }

    suspend fun fetchPublicAppInfo(serverUrl: String, clientId: String): PublicAppInfo = withContext(Dispatchers.IO) {
        val base = BrokerStore.normalizeServerUrl(serverUrl)
        val encoded = URLEncoder.encode(clientId, "UTF-8")
        val req = Request.Builder()
            .url("$base/api/public/apps/mobile/$encoded")
            .get()
            .build()
        val body = execute(req)
        json.decodeFromString<PublicAppInfo>(body)
    }

    suspend fun createMobileSession(
        account: BrokerAccount,
        store: BrokerStore,
        targetClientId: String,
        redirectUri: String,
        scope: String,
        state: String,
        nonce: String,
        codeChallenge: String,
        codeChallengeMethod: String,
    ): Pair<MobileSessionResponse, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val payload = buildJsonObject {
                put("broker_client_id", active.brokerClientId)
                put("target_client_id", targetClientId)
                put("redirect_uri", redirectUri)
                put("scope", scope)
                if (state.isNotBlank()) put("state", state)
                if (nonce.isNotBlank()) put("nonce", nonce)
                if (codeChallenge.isNotBlank()) {
                    put("code_challenge", codeChallenge)
                    put("code_challenge_method", codeChallengeMethod.ifBlank { "S256" })
                }
            }
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/mobile/session")
                .header("Authorization", "Bearer ${active.accessToken}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            val body = execute(req)
            json.decodeFromString<MobileSessionResponse>(body)
        }
    }

    suspend fun confirmQrLogin(
        account: BrokerAccount,
        store: BrokerStore,
        loginToken: String,
    ): BrokerAccount {
        val (_, updated) = withAutoRefresh(account, store) { active ->
            val payload = buildJsonObject { put("login_token", loginToken) }
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/qr/confirm")
                .header("Authorization", "Bearer ${active.accessToken}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            execute(req)
        }
        return updated
    }

    suspend fun listDevices(account: BrokerAccount, store: BrokerStore): Pair<List<BrokerDevice>, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/mobile/auth/devices")
                .header("Authorization", "Bearer ${active.accessToken}")
                .get()
                .build()
            val body = execute(req)
            json.decodeFromString<DevicesResponse>(body).devices
        }
    }

    suspend fun revokeDevice(account: BrokerAccount, store: BrokerStore, deviceId: String): BrokerAccount {
        val (_, updated) = withAutoRefresh(account, store) { active ->
            val encoded = URLEncoder.encode(deviceId, "UTF-8")
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/mobile/auth/devices/$encoded")
                .header("Authorization", "Bearer ${active.accessToken}")
                .delete()
                .build()
            execute(req)
        }
        return updated
    }

    suspend fun fetchCommunityBoards(
        serverUrl: String,
        accessToken: String = "",
    ): Pair<List<CommunityBoard>, Boolean> = withContext(Dispatchers.IO) {
        val base = BrokerStore.normalizeServerUrl(serverUrl)
        val builder = Request.Builder().url("$base/api/broker/community/boards").get()
        if (accessToken.isNotBlank()) builder.header("Authorization", "Bearer $accessToken")
        val body = execute(builder.build())
        val resp = json.decodeFromString<CommunityBoardsResponse>(body)
        resp.boards to resp.isAdmin
    }

    suspend fun fetchCommunityPosts(
        serverUrl: String,
        boardId: String = "",
        categoryId: String = "",
        query: String = "",
        authorUid: String = "",
        accessToken: String = "",
        page: Int = 1,
    ): List<CommunityPost> = withContext(Dispatchers.IO) {
        val base = BrokerStore.normalizeServerUrl(serverUrl)
        val params = buildList {
            if (boardId.isNotBlank()) add("board_id=${URLEncoder.encode(boardId, "UTF-8")}")
            if (categoryId.isNotBlank()) add("category_id=${URLEncoder.encode(categoryId, "UTF-8")}")
            if (query.isNotBlank()) add("q=${URLEncoder.encode(query.trim(), "UTF-8")}")
            if (authorUid.isNotBlank()) add("author_uid=${URLEncoder.encode(authorUid, "UTF-8")}")
            add("page=$page")
            add("limit=30")
        }.joinToString("&")
        val builder = Request.Builder().url("$base/api/broker/community/posts?$params").get()
        if (accessToken.isNotBlank()) builder.header("Authorization", "Bearer $accessToken")
        val body = execute(builder.build())
        json.decodeFromString<CommunityPostsResponse>(body).posts
    }

    suspend fun fetchCommunityPostDetail(
        serverUrl: String,
        postId: String,
        accessToken: String = "",
    ): CommunityPostDetail = withContext(Dispatchers.IO) {
        val base = BrokerStore.normalizeServerUrl(serverUrl)
        val builder = Request.Builder()
            .url("$base/api/broker/community/posts/${URLEncoder.encode(postId, "UTF-8")}")
            .get()
        if (accessToken.isNotBlank()) builder.header("Authorization", "Bearer $accessToken")
        val body = execute(builder.build())
        json.decodeFromString<CommunityPostDetail>(body)
    }

    suspend fun createCommunityPost(
        account: BrokerAccount,
        store: BrokerStore,
        boardId: String,
        categoryId: String,
        title: String,
        content: String,
        recaptchaToken: String = "",
    ): Pair<CreatePostResult, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val payload = buildJsonObject {
                put("board_id", boardId)
                put("category_id", categoryId)
                put("title", title.trim())
                put("content", content.trim())
                if (recaptchaToken.isNotBlank()) put("recaptcha_token", recaptchaToken)
            }
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/posts")
                .header("Authorization", "Bearer ${active.accessToken}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            val body = execute(req)
            val resp = json.decodeFromString<CreatePostResponse>(body)
            CreatePostResult(resp.post, resp.pendingReview)
        }
    }

    suspend fun updateCommunityPost(
        account: BrokerAccount,
        store: BrokerStore,
        postId: String,
        boardId: String,
        categoryId: String,
        title: String,
        content: String,
        recaptchaToken: String = "",
    ): Pair<CreatePostResult, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val payload = buildJsonObject {
                put("board_id", boardId)
                put("category_id", categoryId)
                put("title", title.trim())
                put("content", content.trim())
                if (recaptchaToken.isNotBlank()) put("recaptcha_token", recaptchaToken)
            }
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/posts/${URLEncoder.encode(postId, "UTF-8")}")
                .header("Authorization", "Bearer ${active.accessToken}")
                .patch(payload.toString().toRequestBody(jsonMedia))
                .build()
            val body = execute(req)
            val resp = json.decodeFromString<CreatePostResponse>(body)
            CreatePostResult(resp.post, resp.pendingReview)
        }
    }

    suspend fun togglePostLike(account: BrokerAccount, store: BrokerStore, postId: String): Pair<Pair<Boolean, Int>, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/posts/${URLEncoder.encode(postId, "UTF-8")}/like")
                .header("Authorization", "Bearer ${active.accessToken}")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            val resp = json.decodeFromString<LikeResponse>(execute(req))
            resp.liked to resp.likeCount
        }
    }

    suspend fun toggleReplyLike(account: BrokerAccount, store: BrokerStore, replyId: String): Pair<Pair<Boolean, Int>, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/replies/${URLEncoder.encode(replyId, "UTF-8")}/like")
                .header("Authorization", "Bearer ${active.accessToken}")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            val resp = json.decodeFromString<LikeResponse>(execute(req))
            resp.liked to resp.likeCount
        }
    }

    suspend fun togglePostFavorite(account: BrokerAccount, store: BrokerStore, postId: String): Pair<Pair<Boolean, Int>, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/posts/${URLEncoder.encode(postId, "UTF-8")}/favorite")
                .header("Authorization", "Bearer ${active.accessToken}")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            val resp = json.decodeFromString<FavoriteResponse>(execute(req))
            resp.favorited to resp.favoriteCount
        }
    }

    suspend fun fetchFavorites(account: BrokerAccount, store: BrokerStore): Pair<List<CommunityPost>, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/favorites")
                .header("Authorization", "Bearer ${active.accessToken}")
                .get()
                .build()
            json.decodeFromString<CommunityPostsResponse>(execute(req)).posts
        }
    }

    suspend fun fetchUserProfile(
        serverUrl: String,
        targetUid: String,
        accessToken: String = "",
    ): CommunityUserProfile = withContext(Dispatchers.IO) {
        val base = BrokerStore.normalizeServerUrl(serverUrl)
        val builder = Request.Builder()
            .url("$base/api/broker/community/users/${URLEncoder.encode(targetUid, "UTF-8")}/profile")
            .get()
        if (accessToken.isNotBlank()) builder.header("Authorization", "Bearer $accessToken")
        json.decodeFromString<CommunityUserProfile>(execute(builder.build()))
    }

    suspend fun toggleFollow(account: BrokerAccount, store: BrokerStore, targetUid: String): Pair<Pair<Boolean, Int>, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/users/${URLEncoder.encode(targetUid, "UTF-8")}/follow")
                .header("Authorization", "Bearer ${active.accessToken}")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            val resp = json.decodeFromString<FollowResponse>(execute(req))
            resp.following to resp.followerCount
        }
    }

    suspend fun fetchFollowers(account: BrokerAccount, store: BrokerStore, targetUid: String = "me"): Pair<List<CommunityFollowUser>, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/users/${URLEncoder.encode(targetUid, "UTF-8")}/followers")
                .header("Authorization", "Bearer ${active.accessToken}")
                .get()
                .build()
            json.decodeFromString<FollowListResponse>(execute(req)).users
        }
    }

    suspend fun fetchFollowing(account: BrokerAccount, store: BrokerStore, targetUid: String = "me"): Pair<List<CommunityFollowUser>, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/users/${URLEncoder.encode(targetUid, "UTF-8")}/following")
                .header("Authorization", "Bearer ${active.accessToken}")
                .get()
                .build()
            json.decodeFromString<FollowListResponse>(execute(req)).users
        }
    }

    suspend fun createReport(
        account: BrokerAccount,
        store: BrokerStore,
        targetType: String,
        targetId: String,
        reason: String,
        recaptchaToken: String = "",
    ): BrokerAccount {
        val (_, updated) = withAutoRefresh(account, store) { active ->
            val payload = buildJsonObject {
                put("target_type", targetType)
                put("target_id", targetId)
                put("reason", reason.trim())
                if (recaptchaToken.isNotBlank()) put("recaptcha_token", recaptchaToken)
            }
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/reports")
                .header("Authorization", "Bearer ${active.accessToken}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            execute(req)
        }
        return updated
    }

    suspend fun fetchAdminReviewQueue(account: BrokerAccount, store: BrokerStore): Pair<AdminReviewQueue, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/admin/review-queue")
                .header("Authorization", "Bearer ${active.accessToken}")
                .get()
                .build()
            json.decodeFromString<AdminReviewQueue>(execute(req))
        }
    }

    suspend fun adminReviewPost(
        account: BrokerAccount,
        store: BrokerStore,
        postId: String,
        action: String,
        reason: String = "",
    ): BrokerAccount {
        val (_, updated) = withAutoRefresh(account, store) { active ->
            val payload = buildJsonObject {
                put("action", action)
                if (reason.isNotBlank()) put("reason", reason)
            }
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/admin/posts/${URLEncoder.encode(postId, "UTF-8")}/review")
                .header("Authorization", "Bearer ${active.accessToken}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            execute(req)
        }
        return updated
    }

    suspend fun adminResolveReport(
        account: BrokerAccount,
        store: BrokerStore,
        reportId: String,
        action: String,
    ): BrokerAccount {
        val (_, updated) = withAutoRefresh(account, store) { active ->
            val payload = buildJsonObject { put("action", action) }
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/admin/reports/${URLEncoder.encode(reportId, "UTF-8")}/resolve")
                .header("Authorization", "Bearer ${active.accessToken}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            execute(req)
        }
        return updated
    }

    suspend fun deleteCommunityPost(
        account: BrokerAccount,
        store: BrokerStore,
        postId: String,
    ): BrokerAccount {
        val (_, updated) = withAutoRefresh(account, store) { active ->
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/posts/${URLEncoder.encode(postId, "UTF-8")}")
                .header("Authorization", "Bearer ${active.accessToken}")
                .delete()
                .build()
            execute(req)
        }
        return updated
    }

    suspend fun createCommunityReply(
        account: BrokerAccount,
        store: BrokerStore,
        postId: String,
        content: String,
        recaptchaToken: String = "",
    ): Pair<CommunityReply, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val payload = buildJsonObject {
                put("content", content.trim())
                if (recaptchaToken.isNotBlank()) put("recaptcha_token", recaptchaToken)
            }
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/posts/${URLEncoder.encode(postId, "UTF-8")}/replies")
                .header("Authorization", "Bearer ${active.accessToken}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            val body = execute(req)
            json.decodeFromString<CreateReplyResponse>(body).reply
        }
    }

    suspend fun uploadCommunityImage(
        account: BrokerAccount,
        store: BrokerStore,
        imageBytes: ByteArray,
        mimeType: String,
        fileName: String,
    ): Pair<String, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("image", fileName, imageBytes.toRequestBody(mimeType.toMediaType()))
                .build()
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/upload-image")
                .header("Authorization", "Bearer ${active.accessToken}")
                .post(multipart)
                .build()
            val body = execute(req)
            val parsed = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            parsed.stringField("url")
        }
    }

    suspend fun fetchCommunityMe(
        account: BrokerAccount,
        store: BrokerStore,
    ): Pair<CommunityMeStats, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/me")
                .header("Authorization", "Bearer ${active.accessToken}")
                .get()
                .build()
            val body = execute(req)
            json.decodeFromString<CommunityMeStats>(body)
        }
    }

    suspend fun performDailyCheckin(
        account: BrokerAccount,
        store: BrokerStore,
    ): Pair<CommunityMeStats, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/checkin")
                .header("Authorization", "Bearer ${active.accessToken}")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            val body = execute(req)
            json.decodeFromString<CommunityMeStats>(body)
        }
    }

    suspend fun fetchPointLogs(
        account: BrokerAccount,
        store: BrokerStore,
    ): Pair<List<UserPointLog>, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/points-logs?limit=60")
                .header("Authorization", "Bearer ${active.accessToken}")
                .get()
                .build()
            val body = execute(req)
            json.decodeFromString<PointLogsResponse>(body).logs
        }
    }

    suspend fun fetchCheckinHistory(
        account: BrokerAccount,
        store: BrokerStore,
    ): Pair<List<UserCheckinRecord>, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val req = Request.Builder()
                .url("${active.serverUrl}/api/broker/community/checkin-history?limit=30")
                .header("Authorization", "Bearer ${active.accessToken}")
                .get()
                .build()
            val body = execute(req)
            json.decodeFromString<CheckinHistoryResponse>(body).checkins
        }
    }

    suspend fun fetchAppsCatalog(serverUrl: String): List<CatalogAppItem> = withContext(Dispatchers.IO) {
        val base = BrokerStore.normalizeServerUrl(serverUrl)
        val req = Request.Builder().url("$base/api/broker/apps").get().build()
        val body = execute(req)
        json.decodeFromString<AppsCatalogResponse>(body).apps
    }

    suspend fun checkAppUpdate(
        serverUrl: String,
        currentVersionCode: Int,
        currentVersionName: String,
    ): AppUpdateInfo = withContext(Dispatchers.IO) {
        val base = BrokerStore.normalizeServerUrl(serverUrl)
        val encodedName = URLEncoder.encode(currentVersionName, "UTF-8")
        val req = Request.Builder()
            .url("$base/api/broker/app/version?current_code=$currentVersionCode&current_version=$encodedName")
            .get()
            .build()
        val body = execute(req)
        json.decodeFromString<AppUpdateInfo>(body)
    }

    suspend fun downloadAppUpdate(
        account: BrokerAccount,
        store: BrokerStore,
        downloadUrl: String,
        destFile: File,
        expectedSha256: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Pair<File, BrokerAccount> {
        return withAutoRefresh(account, store) { active ->
            val targetUrl = downloadUrl.ifBlank { "${active.serverUrl}/api/broker/app/download" }
            val req = Request.Builder()
                .url(targetUrl)
                .header("Authorization", "Bearer ${active.accessToken}")
                .get()
                .build()
            downloadClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val parsed = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                    val errCode = parsed.stringField("error").ifBlank { "HTTP_${resp.code}" }
                    val retryAfter = parsed.stringField("retry_after").toIntOrNull()
                        ?: resp.header("Retry-After")?.toIntOrNull()
                    val msg = when {
                        resp.code == 401 -> "下载安装包需要先登录手机客户端账号"
                        resp.code == 429 && retryAfter != null && retryAfter > 0 ->
                            "下载过于频繁，请约 ${formatCooldown(retryAfter)} 后再试"
                        resp.code == 429 -> "下载过于频繁，请稍后再试"
                        else -> parsed.stringField("message").ifBlank { errCode }
                    }
                    throw OidcsApiException(resp.code, errCode, msg)
                }
                val body = resp.body ?: throw IOException("安装包响应为空")
                val total = body.contentLength()
                destFile.parentFile?.mkdirs()
                val tmpFile = File(destFile.parentFile, "${destFile.name}.part")
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read < 0) break
                            output.write(buf, 0, read)
                            digest.update(buf, 0, read)
                            downloaded += read
                            onProgress(downloaded, total)
                        }
                        output.flush()
                    }
                }
                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                val expected = expectedSha256.trim().lowercase()
                if (expected.isNotBlank() && actualSha != expected) {
                    tmpFile.delete()
                    throw IOException("安装包校验失败（SHA-256 不匹配），请重试")
                }
                if (destFile.exists()) destFile.delete()
                if (!tmpFile.renameTo(destFile)) {
                    tmpFile.copyTo(destFile, overwrite = true)
                    tmpFile.delete()
                }
                destFile
            }
        }
    }

    private fun formatCooldown(seconds: Int): String = when {
        seconds >= 3600 -> "${(seconds + 3599) / 3600} 小时"
        seconds >= 60 -> "${(seconds + 59) / 60} 分钟"
        else -> "$seconds 秒"
    }

    suspend fun logout(account: BrokerAccount) = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("refresh_token", account.refreshToken)
                if (account.deviceId.isNotBlank()) put("device_id", account.deviceId)
            }
            val req = Request.Builder()
                .url("${account.serverUrl}/api/broker/mobile/auth/logout")
                .header("Authorization", "Bearer ${account.accessToken}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            execute(req)
        }
    }

    private suspend fun <T> withAutoRefresh(
        account: BrokerAccount,
        store: BrokerStore,
        block: (BrokerAccount) -> T,
    ): Pair<T, BrokerAccount> = withContext(Dispatchers.IO) {
        try {
            block(account) to account
        } catch (e: OidcsApiException) {
            if (e.statusCode != 401 || account.refreshToken.isBlank()) throw e
            val refreshed = refreshSession(account)
            store.upsertAccount(refreshed)
            block(refreshed) to refreshed
        }
    }

    private fun execute(request: Request): String {
        client.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val parsed = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                val errCode = parsed.stringField("error").ifBlank { "HTTP_${resp.code}" }
                val message = parsed.stringField("message").ifBlank { errCode }
                val captchaReq = errCode == "CAPTCHA_REQUIRED" || parsed.stringField("captcha_required") == "true"
                val captchaUrl = parsed.stringField("captcha_url")
                throw OidcsApiException(resp.code, errCode, message, captchaReq, captchaUrl)
            }
            return body
        }
    }

    private fun JsonObject?.stringField(key: String): String =
        this?.get(key)?.jsonPrimitive?.content.orEmpty()

    @Serializable
    private data class ExchangeResponse(
        val next: String = "",
        @SerialName("verification_token") val verificationToken: String = "",
        @SerialName("masked_email") val maskedEmail: String = "",
        val methods: List<String> = emptyList(),
        @SerialName("risk_score") val riskScore: Int = 0,
        @SerialName("risk_reasons") val riskReasons: List<String> = emptyList(),
        @SerialName("new_device") val newDevice: Boolean = false,
        @SerialName("totp_enabled") val totpEnabled: Boolean = false,
        @SerialName("access_token") val accessToken: String = "",
        @SerialName("refresh_token") val refreshToken: String = "",
        @SerialName("id_token") val idToken: String = "",
        val scope: String = "",
        val user: BrokerUser = BrokerUser(),
        val device: BrokerDevice? = null,
    )

    @Serializable
    private data class SecuritySettingPayload(
        @SerialName("new_device_verification_enabled") val newDeviceVerificationEnabled: Boolean = true,
    )

    @Serializable
    private data class CommunityBoardsResponse(
        val boards: List<CommunityBoard> = emptyList(),
        @SerialName("is_admin") val isAdmin: Boolean = false,
    )

    @Serializable
    private data class CommunityPostsResponse(
        val posts: List<CommunityPost> = emptyList(),
    )

    data class CreatePostResult(
        val post: CommunityPost,
        val pendingReview: Boolean,
    )

    @Serializable
    private data class CreatePostResponse(
        val post: CommunityPost = CommunityPost(),
        @SerialName("pending_review") val pendingReview: Boolean = false,
    )

    @Serializable
    private data class LikeResponse(
        val liked: Boolean = false,
        @SerialName("like_count") val likeCount: Int = 0,
    )

    @Serializable
    private data class FavoriteResponse(
        val favorited: Boolean = false,
        @SerialName("favorite_count") val favoriteCount: Int = 0,
    )

    @Serializable
    private data class FollowResponse(
        val following: Boolean = false,
        @SerialName("follower_count") val followerCount: Int = 0,
    )

    @Serializable
    private data class FollowListResponse(
        val users: List<CommunityFollowUser> = emptyList(),
    )

    @Serializable
    private data class CreateReplyResponse(
        val reply: CommunityReply = CommunityReply(),
    )

    @Serializable
    private data class PointLogsResponse(
        val logs: List<UserPointLog> = emptyList(),
    )

    @Serializable
    private data class CheckinHistoryResponse(
        val checkins: List<UserCheckinRecord> = emptyList(),
    )

    @Serializable
    private data class AppsCatalogResponse(
        val apps: List<CatalogAppItem> = emptyList(),
    )

    @Serializable
    private data class SecurityResponse(
        val setting: SecuritySettingPayload = SecuritySettingPayload(),
        @SerialName("masked_email") val maskedEmail: String = "",
        @SerialName("totp_enabled") val totpEnabled: Boolean = false,
        @SerialName("recovery_codes_remaining") val recoveryCodesRemaining: Int = 0,
    )

    @Serializable
    private data class RefreshResponse(
        @SerialName("access_token") val accessToken: String = "",
        @SerialName("refresh_token") val refreshToken: String = "",
        val user: BrokerUser? = null,
    )

    @Serializable
    private data class MeResponse(
        val user: BrokerUser = BrokerUser(),
    )

    @Serializable
    private data class DevicesResponse(
        val devices: List<BrokerDevice> = emptyList(),
    )
}
