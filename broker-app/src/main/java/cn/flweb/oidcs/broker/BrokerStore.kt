package cn.flweb.oidcs.broker

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

class BrokerStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun getServerUrl(): String = BrokerContract.DEFAULT_SERVER_URL

    fun setServerUrl(url: String) {
        // 服务器地址固定为 https://account.flweb.cn
    }

    fun getDeviceFingerprint(): String {
        val existing = prefs.getString(KEY_DEVICE_FP, null)
        if (!existing.isNullOrBlank()) return existing
        val created = "android-${UUID.randomUUID()}"
        prefs.edit().putString(KEY_DEVICE_FP, created).apply()
        return created
    }

    fun getAccounts(): List<BrokerAccount> {
        val raw = prefs.getString(KEY_ACCOUNTS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<BrokerAccount>>(raw) }.getOrDefault(emptyList())
    }

    fun getActiveAccount(): BrokerAccount? {
        val accounts = getAccounts()
        if (accounts.isEmpty()) return null
        val activeUid = prefs.getString(KEY_ACTIVE_UID, null)
        return accounts.firstOrNull { it.user.uid == activeUid } ?: accounts.first()
    }

    fun setActiveUid(uid: String) {
        prefs.edit().putString(KEY_ACTIVE_UID, uid).apply()
    }

    fun upsertAccount(account: BrokerAccount) {
        val next = getAccounts()
            .filterNot { it.user.uid == account.user.uid && it.serverUrl == account.serverUrl }
            .toMutableList()
        next.add(0, account)
        prefs.edit()
            .putString(KEY_ACCOUNTS, json.encodeToString(next))
            .putString(KEY_ACTIVE_UID, account.user.uid)
            .apply()
    }

    fun removeAccount(uid: String) {
        val remaining = getAccounts().filterNot { it.user.uid == uid }
        val nextActive = remaining.firstOrNull()?.user?.uid
        prefs.edit()
            .putString(KEY_ACCOUNTS, json.encodeToString(remaining))
            .apply {
                if (nextActive != null) putString(KEY_ACTIVE_UID, nextActive)
                else remove(KEY_ACTIVE_UID)
            }
            .apply()
    }

    fun getHistory(): List<AuthHistoryItem> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<AuthHistoryItem>>(raw) }.getOrDefault(emptyList())
    }

    fun addHistory(item: AuthHistoryItem) {
        val next = (listOf(item) + getHistory()).take(30)
        prefs.edit().putString(KEY_HISTORY, json.encodeToString(next)).apply()
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    companion object {
        private const val PREFS_NAME = "oidcs_broker_store"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_DEVICE_FP = "device_fingerprint"
        private const val KEY_ACCOUNTS = "accounts_json"
        private const val KEY_ACTIVE_UID = "active_uid"
        private const val KEY_HISTORY = "auth_history_json"

        fun normalizeServerUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isEmpty()) return BrokerContract.DEFAULT_SERVER_URL
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "https://$trimmed"
            }
        }
    }
}
