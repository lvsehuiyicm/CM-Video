package com.github.tvbox.osc.mobile.ui.wallpaper

import android.content.Context
import android.net.Uri
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.orhanobut.hawk.Hawk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** 壁纸类型：本地图片 / 网络图片 / 渐变色 */
enum class WallpaperType(val value: Int, val label: String) {
    LOCAL(0, "本地图片"),
    NETWORK(1, "网络图片"),
    GRADIENT(2, "渐变色");

    companion object {
        fun fromValue(value: Int): WallpaperType =
            entries.firstOrNull { it.value == value } ?: LOCAL
    }
}

/** 渐变方向 */
enum class GradientDirection(val value: Int, val label: String) {
    TOP_TO_BOTTOM(0, "从上到下"),
    LEFT_TO_RIGHT(1, "从左到右"),
    TOP_LEFT_TO_BOTTOM_RIGHT(2, "左上到右下"),
    TOP_RIGHT_TO_BOTTOM_LEFT(3, "右上到左下");

    companion object {
        fun fromValue(value: Int): GradientDirection =
            entries.firstOrNull { it.value == value } ?: TOP_TO_BOTTOM
    }
}

/** 壁纸历史记录项 */
data class WallpaperHistoryItem(
    val id: String,
    val type: Int,
    val path: String,
    val originalUrl: String? = null,
    val name: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
) {
    val typeName: WallpaperType get() = WallpaperType.fromValue(type)
}

/** 壁纸全部状态 */
data class WallpaperState(
    val enabled: Boolean = false,
    val type: WallpaperType = WallpaperType.LOCAL,
    val localPath: String = "",
    val networkUrl: String = "",
    val cachedNetworkPath: String = "",
    val gradientColors: List<Color> = listOf(
        Color(0xFF6366F1), Color(0xFF8B5CF6), Color(0xFFEC4899),
    ),
    val gradientDirection: GradientDirection = GradientDirection.TOP_TO_BOTTOM,
    val opacity: Float = 1.0f,
    val blur: Float = 0.0f,
    val darkOverlay: Float = 0.0f,
    /** 0=浅色文字(适合深色壁纸) 1=深色文字(适合浅色壁纸) */
    val textMode: Int = 0,
    val history: List<WallpaperHistoryItem> = emptyList(),
    val isDownloading: Boolean = false,
)

/**
 * 壁纸服务：管理类型、效果、历史与持久化；
 * 状态走 StateFlow，Hawk 持久化。
 */
object WallpaperStore {
    private const val KEY_ENABLED = "wallpaperEnabled"
    private const val KEY_TYPE = "wallpaperType"
    private const val KEY_LOCAL_PATH = "wallpaperLocalPath"
    private const val KEY_NETWORK_URL = "wallpaperNetworkUrl"
    private const val KEY_CACHED_PATH = "wallpaperCachedNetworkPath"
    private const val KEY_GRADIENT_COLORS = "wallpaperGradientColors"
    private const val KEY_GRADIENT_DIRECTION = "wallpaperGradientDirection"
    private const val KEY_OPACITY = "wallpaperOpacity"
    private const val KEY_BLUR = "wallpaperBlur"
    private const val KEY_DARK_OVERLAY = "wallpaperDarkOverlay"
    private const val KEY_TEXT_MODE = "wallpaperTextMode"
    private const val KEY_HISTORY = "wallpaperHistory"
    private const val MAX_HISTORY = 20

    private val gson = Gson()
    private val http = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow(load())
    val state: StateFlow<WallpaperState> = _state.asStateFlow()

    private fun load(): WallpaperState {
        val colorsJson = Hawk.get<String>(KEY_GRADIENT_COLORS, "") ?: ""
        val colors = runCatching {
            val list = gson.fromJson<List<Long>>(
                colorsJson,
                // 必须装箱：Long::class.java 是基本类型 long，getParameterized 会抛 IllegalArgumentException
                TypeToken.getParameterized(List::class.java, Long::class.javaObjectType).type,
            )
            if (list.isNullOrEmpty()) null else list.map { Color(it.toInt()) }
        }.getOrNull()
        val historyJson = Hawk.get<String>(KEY_HISTORY, "") ?: ""
        val history = runCatching {
            gson.fromJson<List<WallpaperHistoryItem>>(
                historyJson,
                TypeToken.getParameterized(List::class.java, WallpaperHistoryItem::class.java).type,
            )
        }.getOrNull().orEmpty().filter { item ->
            // 过滤掉已经不存在的文件
            item.typeName == WallpaperType.GRADIENT || File(item.path).exists()
        }
        return WallpaperState(
            enabled = Hawk.get<Boolean>(KEY_ENABLED, false) ?: false,
            type = WallpaperType.fromValue(Hawk.get<Int>(KEY_TYPE, 0) ?: 0),
            localPath = Hawk.get<String>(KEY_LOCAL_PATH, "") ?: "",
            networkUrl = Hawk.get<String>(KEY_NETWORK_URL, "") ?: "",
            cachedNetworkPath = Hawk.get<String>(KEY_CACHED_PATH, "") ?: "",
            gradientColors = colors ?: listOf(
                Color(0xFF6366F1), Color(0xFF8B5CF6), Color(0xFFEC4899),
            ),
            gradientDirection = GradientDirection.fromValue(
                Hawk.get<Int>(KEY_GRADIENT_DIRECTION, 0) ?: 0,
            ),
            opacity = Hawk.get<Float>(KEY_OPACITY, 1.0f) ?: 1.0f,
            blur = Hawk.get<Float>(KEY_BLUR, 0.0f) ?: 0.0f,
            darkOverlay = Hawk.get<Float>(KEY_DARK_OVERLAY, 0.0f) ?: 0.0f,
            textMode = Hawk.get<Int>(KEY_TEXT_MODE, 0) ?: 0,
            history = history,
        )
    }

    private fun update(transform: (WallpaperState) -> WallpaperState) {
        _state.value = transform(_state.value)
    }

    // ──────── 设置项（全部落 Hawk） ────────

    fun setEnabled(value: Boolean) {
        update { it.copy(enabled = value) }
        Hawk.put(KEY_ENABLED, value)
    }

    fun setType(value: WallpaperType) {
        update { it.copy(type = value) }
        Hawk.put(KEY_TYPE, value.value)
    }

    fun setTextMode(value: Int) {
        update { it.copy(textMode = value) }
        Hawk.put(KEY_TEXT_MODE, value)
    }

    fun setOpacity(value: Float) {
        update { it.copy(opacity = value) }
        Hawk.put(KEY_OPACITY, value)
    }

    fun setBlur(value: Float) {
        update { it.copy(blur = value) }
        Hawk.put(KEY_BLUR, value)
    }

    fun setDarkOverlay(value: Float) {
        update { it.copy(darkOverlay = value) }
        Hawk.put(KEY_DARK_OVERLAY, value)
    }

    fun setGradientColors(colors: List<Color>) {
        update { it.copy(gradientColors = colors) }
        Hawk.put(KEY_GRADIENT_COLORS, gson.toJson(colors.map { it.toArgbLong() }))
    }

    fun setGradientDirection(direction: GradientDirection) {
        update { it.copy(gradientDirection = direction) }
        Hawk.put(KEY_GRADIENT_DIRECTION, direction.value)
    }

    /**
     * 设置本地壁纸：pickedUri 复制到持久化 wallpaper_cache 目录，
     * 防止清理缓存时被删。
     */
    suspend fun setLocalImage(context: Context, pickedUri: Uri): Boolean = withContext(Dispatchers.IO) {
        val dir = cacheDir(context)
        val id = md5(pickedUri.toString())
        val ext = ".jpg"
        val dest = File(dir, "local_$id$ext")
        runCatching {
            context.contentResolver.openInputStream(pickedUri)?.use { input ->
                dest.outputStream().use { input.copyTo(it) }
            } ?: return@withContext false
        }.getOrElse { return@withContext false }
        applyLocalPath(dest.absolutePath)
        true
    }

    /** 直接采用缓存目录内已有文件（历史切换同路径） */
    private fun applyLocalPath(path: String) {
        update { it.copy(localPath = path) }
        Hawk.put(KEY_LOCAL_PATH, path)
        addToHistory(
            WallpaperHistoryItem(
                id = md5(path),
                type = WallpaperType.LOCAL.value,
                path = path,
                name = path.substringAfterLast('/'),
            ),
        )
    }

    /** 清除本地壁纸 */
    fun resetLocalPath() {
        update { it.copy(localPath = "") }
        Hawk.put(KEY_LOCAL_PATH, "")
    }

    /** 清除网络壁纸 */
    fun resetNetworkUrl() {
        update { it.copy(networkUrl = "", cachedNetworkPath = "") }
        Hawk.put(KEY_NETWORK_URL, "")
        Hawk.put(KEY_CACHED_PATH, "")
    }

    /** 设置网络壁纸 URL 并缓存：有缓存先用缓存，否则下载 */
    suspend fun setNetworkUrl(context: Context, url: String, name: String? = null) =
        withContext(Dispatchers.IO) {
            if (url.isEmpty()) {
                update { it.copy(networkUrl = "", cachedNetworkPath = "") }
                Hawk.put(KEY_NETWORK_URL, "")
                Hawk.put(KEY_CACHED_PATH, "")
                return@withContext
            }
            update { it.copy(networkUrl = url) }
            Hawk.put(KEY_NETWORK_URL, url)

            val id = md5(url)
            val existing = _state.value.history.firstOrNull { it.id == id }
            if (existing != null && File(existing.path).exists()) {
                update { it.copy(cachedNetworkPath = existing.path) }
                Hawk.put(KEY_CACHED_PATH, existing.path)
                return@withContext
            }
            downloadAndCache(context, url, name)
        }

    private suspend fun downloadAndCache(context: Context, url: String, name: String?) =
        withContext(Dispatchers.IO) {
            update { it.copy(isDownloading = true) }
            try {
                val request = okhttp3.Request.Builder()
                    .url(url)
                    .apply {
                        WallpaperLibraryApi.getImageHeaders(url).forEach { (k, v) -> header(k, v) }
                    }
                    .build()
                http.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val body = response.body()?.bytes() ?: return@use
                        val id = md5(url)
                        val contentType = response.header("Content-Type") ?: ""
                        val ext = when {
                            contentType.contains("png") -> ".png"
                            contentType.contains("gif") -> ".gif"
                            contentType.contains("webp") -> ".webp"
                            else -> ".jpg"
                        }
                        val file = File(cacheDir(context), "$id$ext")
                        file.writeBytes(body)
                        update { it.copy(cachedNetworkPath = file.absolutePath) }
                        Hawk.put(KEY_CACHED_PATH, file.absolutePath)
                        addToHistory(
                            WallpaperHistoryItem(
                                id = id,
                                type = WallpaperType.NETWORK.value,
                                path = file.absolutePath,
                                originalUrl = url,
                                name = name ?: extractNameFromUrl(url),
                            ),
                        )
                    }
                }
            } catch (_: Exception) {
                update { it.copy(cachedNetworkPath = "") }
            } finally {
                update { it.copy(isDownloading = false) }
            }
        }

    private fun extractNameFromUrl(url: String): String =
        url.substringBefore('?').substringAfterLast('/').substringBefore('.')
            .ifEmpty { "网络壁纸" }

    // ──────── 历史 ────────

    private fun addToHistory(item: WallpaperHistoryItem) {
        val current = _state.value.history.toMutableList()
        current.removeAll { it.id == item.id }
        current.add(0, item)
        while (current.size > MAX_HISTORY) {
            val removed = current.removeAt(current.lastIndex)
            // 溢出的缓存网络图连文件一起删
            if (removed.typeName == WallpaperType.NETWORK &&
                removed.path.contains("wallpaper_cache")
            ) {
                runCatching { File(removed.path).delete() }
            }
        }
        update { it.copy(history = current) }
        saveHistory(current)
    }

    /** 从历史切换壁纸：文件存在才切，切完自动启用 */
    fun switchToHistoryItem(item: WallpaperHistoryItem) {
        if (!File(item.path).exists()) {
            val current = _state.value.history.filterNot { it.id == item.id }
            update { it.copy(history = current) }
            saveHistory(current)
            return
        }
        setType(item.typeName)
        if (item.typeName == WallpaperType.LOCAL) {
            update { it.copy(localPath = item.path) }
            Hawk.put(KEY_LOCAL_PATH, item.path)
        } else {
            update { it.copy(networkUrl = item.originalUrl ?: "", cachedNetworkPath = item.path) }
            Hawk.put(KEY_NETWORK_URL, item.originalUrl ?: "")
            Hawk.put(KEY_CACHED_PATH, item.path)
        }
        val current = _state.value.history.toMutableList()
        current.removeAll { it.id == item.id }
        current.add(0, item)
        update { it.copy(history = current) }
        saveHistory(current)
        if (!_state.value.enabled) setEnabled(true)
    }

    fun removeHistoryItem(item: WallpaperHistoryItem) {
        val current = _state.value.history.filterNot { it.id == item.id }
        if (item.typeName == WallpaperType.NETWORK && item.path.contains("wallpaper_cache")) {
            runCatching { File(item.path).delete() }
        }
        update { it.copy(history = current) }
        saveHistory(current)
    }

    fun clearHistory() {
        _state.value.history.forEach { item ->
            if (item.typeName == WallpaperType.NETWORK && item.path.contains("wallpaper_cache")) {
                runCatching { File(item.path).delete() }
            }
        }
        update { it.copy(history = emptyList()) }
        saveHistory(emptyList())
    }

    private fun saveHistory(history: List<WallpaperHistoryItem>) {
        Hawk.put(KEY_HISTORY, gson.toJson(history))
    }

    /** 重置为默认 */
    fun resetToDefault() {
        setEnabled(false)
        setType(WallpaperType.LOCAL)
        update {
            it.copy(
                localPath = "",
                networkUrl = "",
                cachedNetworkPath = "",
                gradientColors = listOf(
                    Color(0xFF6366F1), Color(0xFF8B5CF6), Color(0xFFEC4899),
                ),
                gradientDirection = GradientDirection.TOP_TO_BOTTOM,
                opacity = 1.0f,
                blur = 0.0f,
                darkOverlay = 0.0f,
                textMode = 0,
            )
        }
        Hawk.put(KEY_LOCAL_PATH, "")
        Hawk.put(KEY_NETWORK_URL, "")
        Hawk.put(KEY_CACHED_PATH, "")
        setGradientColors(listOf(Color(0xFF6366F1), Color(0xFF8B5CF6), Color(0xFFEC4899)))
        setGradientDirection(GradientDirection.TOP_TO_BOTTOM)
        setOpacity(1.0f)
        setBlur(0.0f)
        setDarkOverlay(0.0f)
        setTextMode(0)
    }

    // ──────── 工具 ────────

    private fun cacheDir(context: Context): File =
        File(context.filesDir, "wallpaper_cache").apply { mkdirs() }

    internal fun md5(input: String): String =
        MessageDigest.getInstance("MD5").digest(input.toByteArray())
            .joinToString("") { "%02x".format(it) }

    private fun Color.toArgbLong(): Long = (android.graphics.Color.argb(
        (alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt(),
    )).toLong() and 0xFFFFFFFFL
}

// ──────── 派生态（顶层扩展供全局取色） ────────

/** 是否使用浅色文字（深色壁纸模式） */
val WallpaperState.useLightText: Boolean get() = textMode == 0

/** 检查当前壁纸是否有效 */
val WallpaperState.hasValidWallpaper: Boolean
    get() = when (type) {
        WallpaperType.LOCAL -> localPath.isNotEmpty() && File(localPath).exists()
        WallpaperType.NETWORK ->
            (cachedNetworkPath.isNotEmpty() && File(cachedNetworkPath).exists()) ||
                networkUrl.isNotEmpty()
        WallpaperType.GRADIENT -> gradientColors.isNotEmpty()
    }

val WallpaperState.isActive: Boolean get() = enabled && hasValidWallpaper

/** 壁纸模式主文字色：浅色文字=白 / 深色文字=黑 */
fun WallpaperState.textColor(alpha: Float = 1f): Color =
    if (useLightText) Color.White.copy(alpha = alpha) else Color.Black.copy(alpha = alpha)

/** 壁纸模式次要文字色 */
fun WallpaperState.secondaryTextColor(): Color =
    if (useLightText) Color.White.copy(alpha = 0.7f) else Color.Black.copy(alpha = 0.54f)

/** 壁纸模式主/次图标色 */
fun WallpaperState.iconColor(isPrimary: Boolean = true): Color =
    if (useLightText) {
        if (isPrimary) Color.White else Color.White.copy(alpha = 0.7f)
    } else {
        if (isPrimary) Color.Black.copy(alpha = 0.87f) else Color.Black.copy(alpha = 0.54f)
    }

/** 壁纸模式边框色 */
fun WallpaperState.borderColor(): Color =
    if (useLightText) Color.White.copy(alpha = 0.3f) else Color.Black.copy(alpha = 0.2f)

/** 壁纸模式卡片描边色 */
fun WallpaperState.cardBorderColor(): Color =
    if (useLightText) Color.White.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.15f)

/** 按实际绘制尺寸算渐变起止点（Compose 偏移量是像素，等价 Flutter Alignment 语义） */
fun WallpaperState.gradientBrush(size: Size): Brush {
    val (start, end) = when (gradientDirection) {
        GradientDirection.TOP_TO_BOTTOM -> Offset(size.width / 2f, 0f) to Offset(size.width / 2f, size.height)
        GradientDirection.LEFT_TO_RIGHT -> Offset(0f, size.height / 2f) to Offset(size.width, size.height / 2f)
        GradientDirection.TOP_LEFT_TO_BOTTOM_RIGHT -> Offset.Zero to Offset(size.width, size.height)
        GradientDirection.TOP_RIGHT_TO_BOTTOM_LEFT -> Offset(size.width, 0f) to Offset(0f, size.height)
    }
    return Brush.linearGradient(
        0f to gradientColors.getOrElse(0) { Color.Gray },
        (if (gradientColors.size > 1) 0.5f else 1f) to gradientColors.getOrElse(1) {
            gradientColors.first()
        },
        1f to gradientColors.last(),
        start = start,
        end = end,
    )
}

/** 预设方案 */
object WallpaperPresets {
    data class GradientPreset(val name: String, val colors: List<Color>)
    data class NetworkPreset(val name: String, val url: String)

    val gradients = listOf(
        GradientPreset("梦幻紫", listOf(Color(0xFF6366F1), Color(0xFF8B5CF6), Color(0xFFEC4899))),
        GradientPreset("海洋蓝", listOf(Color(0xFF0EA5E9), Color(0xFF06B6D4), Color(0xFF14B8A6))),
        GradientPreset("日落橙", listOf(Color(0xFFF97316), Color(0xFFEF4444), Color(0xFFEC4899))),
        GradientPreset("森林绿", listOf(Color(0xFF10B981), Color(0xFF059669), Color(0xFF0D9488))),
        GradientPreset("暗夜黑", listOf(Color(0xFF1F2937), Color(0xFF111827), Color(0xFF030712))),
        GradientPreset("极光紫", listOf(Color(0xFF7C3AED), Color(0xFFA855F7), Color(0xFFD946EF))),
        GradientPreset("金色黎明", listOf(Color(0xFFF59E0B), Color(0xFFEAB308), Color(0xFFA3E635))),
        GradientPreset("玫瑰粉", listOf(Color(0xFFF472B6), Color(0xFFEC4899), Color(0xFFDB2777))),
        GradientPreset("深空蓝", listOf(Color(0xFF1E3A5F), Color(0xFF0F172A), Color(0xFF020617))),
        GradientPreset("赛博朋克", listOf(Color(0xFF06B6D4), Color(0xFFD946EF), Color(0xFFF97316))),
    )

    val networkWallpapers = listOf(
        NetworkPreset("星空", "https://images.unsplash.com/photo-1419242902214-272b3f66ee7a?w=1080"),
        NetworkPreset("山脉", "https://images.unsplash.com/photo-1506905925346-21bda4d32df4?w=1080"),
        NetworkPreset("海洋", "https://images.unsplash.com/photo-1505118380757-91f5f5632de0?w=1080"),
        NetworkPreset("森林", "https://images.unsplash.com/photo-1448375240586-882707db888b?w=1080"),
        NetworkPreset("城市夜景", "https://images.unsplash.com/photo-1514565131-fce0801e5785?w=1080"),
    )
}
