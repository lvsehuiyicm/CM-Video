package com.github.tvbox.osc.mobile.ui.local

import android.Manifest
import android.content.Context
import android.content.Intent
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

    /**
     * 选文件/选文件夹的系统选择器（照 Pro 的做法）：定位到内部存储根、
     * 露出「内部存储」入口；选文件不带 CATEGORY_OPENABLE（部分 vivo 系统带了选不了）。
     */
    fun documentIntent(): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        type = "*/*"
        putExtra("android.provider.extra.SHOW_ADVANCED", true)
        putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri())
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
    }

    fun treeIntent(): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
        putExtra("android.provider.extra.SHOW_ADVANCED", true)
        putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri())
        addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
        )
    }

    private fun initialUri(): Uri = DocumentsContract.buildDocumentUri(
        "com.android.externalstorage.documents", "primary:",
    )

    /** 把选择器给的授权持久化，重启后还能认这个路径。 */
    fun takePersistable(context: Context, uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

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
            "com.android.providers.downloads.documents" -> when {
                docId.startsWith("raw:") -> docId.removePrefix("raw:")
                docId.startsWith("msf:") -> dataColumn(context, uri)
                else -> dataColumn(context, uri) ?: downloadsPath(context, docId)
            }
            "com.android.providers.media.documents" -> mediaPath(context, docId) ?: dataColumn(context, uri)
            else -> dataColumn(context, uri)
        }
    }

    private fun downloadsPath(context: Context, docId: String): String? = runCatching {
        val id = docId.toLongOrNull() ?: return null
        val uri = android.content.ContentUris.withAppendedId(
            Uri.parse("content://downloads/public_downloads"), id,
        )
        dataColumn(context, uri)
    }.getOrNull()

    private fun mediaPath(context: Context, docId: String): String? = runCatching {
        val parts = docId.split(":", limit = 2)
        if (parts.size != 2) return null
        val collection = when (parts[0]) {
            "image" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            else -> return null
        }
        val id = parts[1].toLongOrNull() ?: return null
        dataColumn(context, android.content.ContentUris.withAppendedId(collection, id))
    }.getOrNull()

    private fun dataColumn(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}

