package com.github.tvbox.osc.mobile.ui.local

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import java.io.File

/**
 * core 的本地地址仍使用 clan://localhost；本地配置保留原路径，直接读原文件不复制。
 */
object LocalConfig {
    val storageRoot: File get() = Environment.getExternalStorageDirectory()

    internal fun isNodeEntry(name: String): Boolean = name.equals("index.js.md5", ignoreCase = true)

    internal fun isNodePackageFile(name: String): Boolean = isNodeEntry(name) || name.equals("index.js", ignoreCase = true)

    internal fun isConfigEntry(name: String): Boolean = isNodeEntry(name) ||
        name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT) in CONFIG_EXTENSIONS

    private val CONFIG_EXTENSIONS = setOf("json", "json5", "txt", "m3u", "m3u8", "conf", "cfg")

    fun hasStoragePermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }

    /** 绝对路径 → clan://localhost/xxx；不在外部存储下返回 null */
    fun toApi(file: File): String? {
        val root = storageRoot.canonicalPath.trimEnd('/')
        val path = file.canonicalPath
        if (!path.startsWith("$root/")) return null
        return "clan://localhost/" + Uri.encode(path.removePrefix("$root/"), "/")
    }

    /** clan://localhost/xxx 或 file://xxx → 文件，其它返回 null */
    fun fromApi(api: String): File? {
        val rel = when {
            api.startsWith("clan://localhost/") -> api.removePrefix("clan://localhost/")
            api.startsWith("file://") -> api.removePrefix("file://")
            else -> return null
        }
        val decoded = Uri.decode(rel)
        return if (decoded.startsWith("/")) File(decoded) else File(storageRoot, decoded)
    }

    fun isLocal(api: String): Boolean = api.startsWith("clan://localhost/") || api.startsWith("file://")

    /** 列表里显示用：clan://localhost/Pictures/悠悠/a.json → 本地 · Pictures/悠悠/a.json */
    fun display(api: String): String =
        if (isLocal(api)) "本地 · " + Uri.decode(api.removePrefix("clan://localhost/").removePrefix("file://")) else api

    /** content:// → 真实路径，解析失败返回 null */
    fun fromContentUri(context: Context, uri: Uri): String? = runCatching {
        when {
            uri.scheme == "file" -> uri.path
            DocumentsContract.isDocumentUri(context, uri) -> documentPath(context, uri)
            else -> dataColumn(context, uri)
        }
    }.getOrNull()?.takeIf { it.isNotBlank() && File(it).isFile }

    /** 系统选择的目录 → 真实目录；直接读原目录，不复制。 */
    fun fromTreeUri(context: Context, uri: Uri): File? = runCatching {
        val path = when {
            uri.scheme == "file" -> uri.path
            DocumentsContract.isTreeUri(uri) -> documentPath(
                context,
                DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri)),
            )
            DocumentsContract.isDocumentUri(context, uri) -> documentPath(context, uri)
            else -> dataColumn(context, uri)
        }
        path?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isDirectory }
    }.getOrNull()

    private fun documentPath(context: Context, uri: Uri): String? {
        val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return dataColumn(context, uri)
        return when (uri.authority) {
            "com.android.externalstorage.documents" -> {
                val parts = docId.split(":", limit = 2)
                if (parts.size != 2) return null
                val volume = if (parts[0].equals("primary", ignoreCase = true)) {
                    storageRoot.absolutePath
                } else {
                    "/storage/" + parts[0]
                }
                "$volume/${parts[1]}"
            }
            "com.android.providers.downloads.documents" ->
                if (docId.startsWith("raw:")) docId.removePrefix("raw:") else dataColumn(context, uri)
            else -> dataColumn(context, uri)
        }
    }

    private fun dataColumn(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}

