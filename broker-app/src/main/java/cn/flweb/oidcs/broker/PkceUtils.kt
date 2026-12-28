package cn.flweb.oidcs.broker

import android.os.Build
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom

object PkceUtils {
    private val random = SecureRandom()

    fun generateCodeVerifier(): String {
        val bytes = ByteArray(48)
        random.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    fun computeS256Challenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    fun randomToken(byteCount: Int = 16): String {
        val bytes = ByteArray(byteCount)
        random.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    fun deviceDisplayName(): String {
        val brand = Build.BRAND?.replaceFirstChar { it.uppercase() }.orEmpty()
        val model = Build.MODEL.orEmpty()
        return if (model.startsWith(brand, ignoreCase = true)) {
            model.ifBlank { "Android" }
        } else {
            "$brand $model".trim().ifBlank { "Android" }
        }
    }

    fun initialsOf(name: String, fallback: String = "ID"): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return fallback
        val parts = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return if (parts.size >= 2) {
            (parts[0].take(1) + parts[1].take(1)).uppercase()
        } else {
            trimmed.take(2).uppercase()
        }
    }
}
