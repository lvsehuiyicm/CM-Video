package com.github.tvbox.osc.mobile.ui.danmaku

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import com.github.tvbox.osc.player.danmu.DanmuStyle
import com.github.tvbox.osc.util.DanmuHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** 一个可选的弹幕字体；key 存进 DanmuHelper.setFont */
data class DanmakuFont(val key: String, val name: String, val imported: Boolean = false)

/**
 * 弹幕字体：系统字体族 + 用户导入的 TTF/OTF。导入的文件复制到 filesDir/danmaku_fonts，
 * 不依赖外部存储权限，原文件删了也不影响。
 */
object DanmakuFontStore {

    private const val DIR = "danmaku_fonts"
    private const val MAX_BYTES = 40L * 1024 * 1024

    val builtIn = listOf(
        DanmakuFont(DanmuStyle.FONT_DEFAULT, "系统默认"),
        DanmakuFont(DanmuStyle.FONT_SYSTEM_PREFIX + "sans-serif-medium", "无衬线·中粗"),
        DanmakuFont(DanmuStyle.FONT_SYSTEM_PREFIX + "sans-serif-condensed", "窄体"),
        DanmakuFont(DanmuStyle.FONT_SYSTEM_PREFIX + "serif", "衬线"),
        DanmakuFont(DanmuStyle.FONT_SYSTEM_PREFIX + "monospace", "等宽"),
        DanmakuFont(DanmuStyle.FONT_SYSTEM_PREFIX + "casual", "手写"),
    )

    private val _imported = MutableStateFlow<List<DanmakuFont>>(emptyList())
    val imported: StateFlow<List<DanmakuFont>> = _imported.asStateFlow()

    private fun dir(context: Context) = File(context.filesDir, DIR).apply { mkdirs() }

    fun refresh(context: Context) {
        _imported.value = dir(context).listFiles().orEmpty()
            .filter { it.isFile && it.extension.lowercase() in setOf("ttf", "otf", "ttc") }
            .sortedBy { it.lastModified() }
            .map { DanmakuFont(DanmuStyle.FONT_FILE_PREFIX + it.absolutePath, it.nameWithoutExtension, imported = true) }
    }

    sealed interface ImportResult {
        data class Ok(val font: DanmakuFont) : ImportResult
        data class Failed(val reason: String) : ImportResult
    }

    /** 复制并校验字体文件；能被 Typeface 加载才算成功 */
    suspend fun importFont(context: Context, uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val displayName = queryName(context, uri) ?: "font.ttf"
        val ext = displayName.substringAfterLast('.', "").lowercase()
        if (ext !in setOf("ttf", "otf", "ttc")) return@withContext ImportResult.Failed("只支持 TTF / OTF / TTC 字体文件")
        val base = displayName.substringBeforeLast('.').replace(Regex("[\\\\/:*?\"<>|]"), "_").take(48).ifBlank { "font" }
        val target = uniqueFile(dir(context), base, ext)
        val tmp = File(target.parentFile, target.name + ".tmp")
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: return@withContext ImportResult.Failed("无法读取文件")
            var total = 0L
            input.use { src ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = src.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) return@withContext ImportResult.Failed("字体文件超过 40MB")
                        out.write(buf, 0, n)
                    }
                }
            }
            val ok = runCatching { Typeface.createFromFile(tmp) }.getOrNull()
            if (ok == null || ok == Typeface.DEFAULT) return@withContext ImportResult.Failed("字体文件损坏或格式不支持")
            if (!tmp.renameTo(target)) return@withContext ImportResult.Failed("保存字体失败")
            refresh(context)
            ImportResult.Ok(DanmakuFont(DanmuStyle.FONT_FILE_PREFIX + target.absolutePath, base, imported = true))
        } catch (e: Exception) {
            ImportResult.Failed("导入失败：${e.message ?: e.javaClass.simpleName}")
        } finally {
            tmp.delete()
        }
    }

    /** 删除导入的字体；正在使用的话回退到系统默认 */
    fun delete(context: Context, font: DanmakuFont) {
        if (!font.imported) return
        File(font.key.removePrefix(DanmuStyle.FONT_FILE_PREFIX)).delete()
        DanmuStyle.forgetFont(font.key)
        if (DanmuHelper.getFont() == font.key) DanmuHelper.setFont(DanmuStyle.FONT_DEFAULT)
        refresh(context)
    }

    /** 设置页预览用的 Typeface（不含粗体） */
    fun preview(font: DanmakuFont): Typeface? = DanmuStyle.loadTypeface(font.key, false)

    fun nameOf(key: String): String =
        (builtIn + _imported.value).firstOrNull { it.key == key }?.name
            ?: key.substringAfterLast('/').substringBeforeLast('.').ifBlank { "系统默认" }

    private fun queryName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    private fun uniqueFile(dir: File, base: String, ext: String): File {
        var file = File(dir, "$base.$ext")
        var i = 2
        while (file.exists()) file = File(dir, "$base ($i).$ext").also { i++ }
        return file
    }
}
