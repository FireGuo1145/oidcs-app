package cn.flweb.oidcs.broker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ui.feice.mochi.basic.MochiAvatar
import java.io.ByteArrayOutputStream
import kotlin.math.min

private object AvatarBitmapCache {
    private val cache = LruCache<String, ImageBitmap>(24)
    fun get(url: String): ImageBitmap? = cache.get(url)
    fun put(url: String, bmp: ImageBitmap) {
        cache.put(url, bmp)
    }
}

@Composable
fun BrokerAvatar(
    avatarUrl: String,
    initials: String,
    size: Dp,
    api: OidcsApiClient,
    modifier: Modifier = Modifier,
) {
    val cleanUrl = avatarUrl.trim()
    var bitmap by remember(cleanUrl) { mutableStateOf(if (cleanUrl.isNotEmpty()) AvatarBitmapCache.get(cleanUrl) else null) }

    LaunchedEffect(cleanUrl) {
        if (cleanUrl.isEmpty() || bitmap != null) return@LaunchedEffect
        val bytes = api.fetchBytes(cleanUrl) ?: return@LaunchedEffect
        val decoded = withContext(Dispatchers.Default) {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }
        if (decoded != null) {
            AvatarBitmapCache.put(cleanUrl, decoded)
            bitmap = decoded
        }
    }

    val current = bitmap
    if (current != null) {
        MochiAvatar(modifier = modifier, size = size) {
            Image(
                bitmap = current,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    } else {
        MochiAvatar(initials = initials, modifier = modifier, size = size)
    }
}

/**
 * 读取用户选择的图片，居中裁切为正方形并缩放到不超过 512x512，
 * 转为 WebP 格式且严格控制在 2MB 以内。
 */
suspend fun prepareAvatarWebPBytes(context: Context, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
    val maxBytes = 2 * 1024 * 1024
    val resolver = context.contentResolver

    val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
    val rawW = boundsOpts.outWidth
    val rawH = boundsOpts.outHeight
    if (rawW <= 0 || rawH <= 0) {
        error("无法读取所选图片")
    }

    var sample = 1
    while (rawW / (sample * 2) >= 1024 && rawH / (sample * 2) >= 1024) {
        sample *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
    val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        ?: error("图片解码失败")

    val side = min(decoded.width, decoded.height)
    val startX = (decoded.width - side) / 2
    val startY = (decoded.height - side) / 2
    val cropped = Bitmap.createBitmap(decoded, startX, startY, side, side)
    if (cropped !== decoded) decoded.recycle()

    val targetSize = min(side, 512)
    val scaled = if (side > targetSize) {
        Bitmap.createScaledBitmap(cropped, targetSize, targetSize, true).also {
            if (it !== cropped) cropped.recycle()
        }
    } else {
        cropped
    }

    val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Bitmap.CompressFormat.WEBP_LOSSY
    } else {
        @Suppress("DEPRECATION")
        Bitmap.CompressFormat.WEBP
    }

    var quality = 86
    var bytes: ByteArray
    while (true) {
        val out = ByteArrayOutputStream()
        scaled.compress(format, quality, out)
        bytes = out.toByteArray()
        if (bytes.size <= maxBytes || quality <= 30) break
        quality -= 15
    }
    scaled.recycle()

    if (bytes.size > maxBytes) {
        error("图片压缩后仍超过 2MB 限制")
    }
    bytes
}
