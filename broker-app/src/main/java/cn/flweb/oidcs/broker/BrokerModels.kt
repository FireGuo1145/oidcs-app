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
data class CommunityCategory(
    val id: String = "",
    @SerialName("board_id") val boardId: String = "",
    val name: String = "",
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("admin_only_post") val adminOnlyPost: Boolean = false,
)

@Serializable
data class CommunityBoard(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    @SerialName("icon_url") val iconUrl: String = "",
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("admin_only_post") val adminOnlyPost: Boolean = false,
    @SerialName("post_count") val postCount: Int = 0,
    val categories: List<CommunityCategory> = emptyList(),
)

@Serializable
data class CommunityPost(
    val id: String = "",
    @SerialName("board_id") val boardId: String = "",
    @SerialName("board_name") val boardName: String = "",
    @SerialName("category_id") val categoryId: String = "",
    @SerialName("category_name") val categoryName: String = "",
    @SerialName("author_uid") val authorUid: String = "",
    @SerialName("author_username") val authorUsername: String = "",
    @SerialName("author_avatar_url") val authorAvatarUrl: String = "",
    @SerialName("author_level") val authorLevel: Int = 1,
    @SerialName("author_is_admin") val authorIsAdmin: Boolean = false,
    val title: String = "",
    val content: String = "",
    val pinned: Boolean = false,
    val status: String = "published",
    @SerialName("reject_reason") val rejectReason: String = "",
    @SerialName("reply_count") val replyCount: Int = 0,
    @SerialName("like_count") val likeCount: Int = 0,
    @SerialName("favorite_count") val favoriteCount: Int = 0,
    val liked: Boolean = false,
    val favorited: Boolean = false,
    @SerialName("author_following") val authorFollowing: Boolean = false,
    @SerialName("share_url") val shareUrl: String = "",
    @SerialName("last_reply_at") val lastReplyAt: String = "",
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class CommunityReply(
    val id: String = "",
    @SerialName("post_id") val postId: String = "",
    @SerialName("author_uid") val authorUid: String = "",
    @SerialName("author_username") val authorUsername: String = "",
    @SerialName("author_avatar_url") val authorAvatarUrl: String = "",
    @SerialName("author_level") val authorLevel: Int = 1,
    @SerialName("author_is_admin") val authorIsAdmin: Boolean = false,
    val content: String = "",
    @SerialName("like_count") val likeCount: Int = 0,
    val liked: Boolean = false,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class CommunityPostDetail(
    val post: CommunityPost = CommunityPost(),
    val replies: List<CommunityReply> = emptyList(),
)

@Serializable
data class StreakRewardRule(
    val day: Int = 1,
    val points: Int = 0,
    val exp: Int = 0,
)

@Serializable
data class CommunityMeStats(
    val uid: String = "",
    @SerialName("is_admin") val isAdmin: Boolean = false,
    val points: Long = 0L,
    val exp: Long = 0L,
    val level: Int = 1,
    @SerialName("current_level_exp") val currentLevelExp: Long = 0L,
    @SerialName("next_level_exp") val nextLevelExp: Long = 30L,
    val progress: Double = 0.0,
    @SerialName("streak_days") val streakDays: Int = 0,
    @SerialName("max_streak_days") val maxStreakDays: Int = 0,
    @SerialName("total_checkins") val totalCheckins: Int = 0,
    @SerialName("last_checkin_date") val lastCheckinDate: String = "",
    @SerialName("checked_in_today") val checkedInToday: Boolean = false,
    @SerialName("today_date") val todayDate: String = "",
    @SerialName("today_rank") val todayRank: Int = 0,
    @SerialName("today_points_awarded") val todayPointsAwarded: Int = 0,
    @SerialName("today_exp_awarded") val todayExpAwarded: Int = 0,
    @SerialName("today_total_checkins") val todayTotalCheckins: Int = 0,
    @SerialName("next_reward_points") val nextRewardPoints: Int = 10,
    @SerialName("next_reward_exp") val nextRewardExp: Int = 15,
    @SerialName("streak_rewards") val streakRewards: List<StreakRewardRule> = emptyList(),
    @SerialName("follower_count") val followerCount: Int = 0,
    @SerialName("following_count") val followingCount: Int = 0,
    @SerialName("pending_review_count") val pendingReviewCount: Int = 0,
    @SerialName("already_checked_in") val alreadyCheckedIn: Boolean = false,
    @SerialName("leveled_up") val leveledUp: Boolean = false,
)

@Serializable
data class CommunityFollowUser(
    val uid: String = "",
    val username: String = "",
    @SerialName("avatar_url") val avatarUrl: String = "",
    val level: Int = 1,
    @SerialName("is_following") val isFollowing: Boolean = false,
)

@Serializable
data class CommunityUserProfile(
    val uid: String = "",
    val username: String = "",
    @SerialName("avatar_url") val avatarUrl: String = "",
    val signature: String = "",
    val level: Int = 1,
    @SerialName("is_admin") val isAdmin: Boolean = false,
    @SerialName("follower_count") val followerCount: Int = 0,
    @SerialName("following_count") val followingCount: Int = 0,
    @SerialName("post_count") val postCount: Int = 0,
    @SerialName("is_following") val isFollowing: Boolean = false,
    @SerialName("is_self") val isSelf: Boolean = false,
)

@Serializable
data class CommunityReport(
    val id: String = "",
    @SerialName("reporter_uid") val reporterUid: String = "",
    @SerialName("reporter_username") val reporterUsername: String = "",
    @SerialName("target_type") val targetType: String = "",
    @SerialName("target_id") val targetId: String = "",
    val reason: String = "",
    val status: String = "",
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class AdminReviewQueue(
    @SerialName("pending_posts") val pendingPosts: List<CommunityPost> = emptyList(),
    val reports: List<CommunityReport> = emptyList(),
)

@Serializable
data class DraftPost(
    val id: String = "",
    val boardId: String = "",
    val categoryId: String = "",
    val title: String = "",
    val content: String = "",
    val rejectReason: String = "",
    val updatedAtMs: Long = System.currentTimeMillis(),
)

@Serializable
data class BrowsingHistoryItem(
    val postId: String = "",
    val title: String = "",
    val boardName: String = "",
    val categoryName: String = "",
    val authorUsername: String = "",
    val timestampMs: Long = System.currentTimeMillis(),
)

@Serializable
data class UserCheckinRecord(
    val id: String = "",
    val uid: String = "",
    @SerialName("check_date") val checkDate: String = "",
    @SerialName("day_rank") val dayRank: Int = 0,
    @SerialName("streak_days") val streakDays: Int = 1,
    @SerialName("points_awarded") val pointsAwarded: Int = 0,
    @SerialName("exp_awarded") val expAwarded: Int = 0,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class UserPointLog(
    val id: String = "",
    val uid: String = "",
    @SerialName("delta_points") val deltaPoints: Int = 0,
    @SerialName("delta_exp") val deltaExp: Int = 0,
    @SerialName("balance_points") val balancePoints: Long = 0L,
    @SerialName("balance_exp") val balanceExp: Long = 0L,
    val reason: String = "",
    val note: String = "",
    @SerialName("created_at") val createdAt: String = "",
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
