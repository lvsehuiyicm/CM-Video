package com.github.tvbox.osc.mobile.ui.local

import android.Manifest
import android.content.Context
import android.content.ContentUris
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

    /** clan://localhost/xxx 或 file://xxx → 真实路径 /storage/emulated/0/xxx */
    fun realPath(api: String): String? = fromApi(api.trim())?.absolutePath

    /** 界面显示用：本地包一律显示真实路径，不露 clan:// 和 % 编码 */
    fun display(api: String): String = realPath(api) ?: api

    /**
     * 界面里填的真实路径 → 内部存储地址（clan://，core 靠它读原文件）。
     * 在线链接和已经是 clan/file 的原样保留。
     */
    fun toStored(input: String): String {
        val clean = input.trim()
        return when {
            clean.startsWith("/") -> toApi(File(clean)) ?: "file://$clean"
            else -> clean
        }
    }

    /**
     * 选文件/选文件夹的系统选择器（照 Pro 的做法）：定位到内部存储根、
     * 露出「内部存储」入口；选文件不带 CATEGORY_OPENABLE（部分 vivo 系统带了选不了）。
     */
    fun documentIntent(context: Context): Intent = pinDocumentsUi(context, Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        type = "*/*"
        putExtra("android.content.extra.SHOW_ADVANCED", true)
        putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri())
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
    })

    fun treeIntent(context: Context): Intent = pinDocumentsUi(context, Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
        putExtra("android.content.extra.SHOW_ADVANCED", true)
        putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri())
        addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
        )
    })

    /**
     * 钉标准 DocumentsUI（照 Pro 做法自己写）：vivo 等厂商文件管理会接管
     * ACTION_OPEN_* 并返回私有 provider URI，解不出真实路径（0.0.5 真机
     * 本地包/单源都报读不到真实路径的根因）。先探测哪个候选真能响应，
     * 只启动探测通过的；都不可用回落 chooser 面板让用户选入口。
     */
    private fun pinDocumentsUi(context: Context, intent: Intent): Intent {
        for (pkg in arrayOf("com.android.documentsui", "com.google.android.documentsui")) {
            val probe = Intent(intent).setPackage(pkg)
            val resolvable = runCatching {
                context.packageManager.queryIntentActivities(
                    probe, PackageManager.MATCH_DEFAULT_ONLY,
                ).isNotEmpty()
            }.getOrDefault(false)
            if (resolvable) return intent.setPackage(pkg)
        }
        return Intent.createChooser(intent, null)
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
    }.getOrNull()?.takeIf { it.startsWith("/") }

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
        path?.takeIf { it.startsWith("/") }?.let(::File)
    }.getOrNull()

    private fun documentPath(context: Context, uri: Uri): String? {
        val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
            ?: return dataColumn(context, uri)
        val resolved = when (uri.authority) {
            "com.android.externalstorage.documents" -> volumePath(docId)
            "com.android.providers.downloads.documents" -> when {
                docId.startsWith("raw:") -> docId.removePrefix("raw:")
                docId.startsWith("msf:") -> downloadsPath(context, docId.removePrefix("msf:"), mediaStore = true)
                else -> downloadsPath(context, docId, mediaStore = false)
            }
            "com.android.providers.media.documents" -> mediaPath(context, docId)
            else -> genericDocIdPath(docId)
        }
        return resolved?.takeIf { it.startsWith("/") } ?: dataColumn(context, uri)
    }

    /** primary:相对路径 / 卷名:相对路径 → 真实路径 */
    private fun volumePath(docId: String): String? {
        val parts = docId.split(":", limit = 2)
        if (parts.size != 2) return null
        val volume = if (parts[0].equals("primary", ignoreCase = true) || parts[0].equals("home", ignoreCase = true)) {
            storageRoot.absolutePath
        } else {
            "/storage/" + parts[0]
        }
        return "$volume/${parts[1]}"
    }

    /** 厂商私有 provider 的 docId 常见形态：本身是绝对路径，或带 primary: 前缀 */
    private fun genericDocIdPath(docId: String): String? = when {
        docId.startsWith("/") -> docId
        docId.startsWith("raw:/") -> docId.removePrefix("raw:")
        docId.contains(":") -> volumePath(docId.substringAfterLast('|', docId))
        else -> null
    }

    private fun downloadsPath(context: Context, docId: String, mediaStore: Boolean): String? = runCatching {
        val id = docId.toLongOrNull() ?: return null
        val bases = mutableListOf<Uri>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            bases += MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL)
        }
        if (!mediaStore) bases += Uri.parse("content://downloads/public_downloads")
        bases.firstNotNullOfOrNull { dataColumn(context, ContentUris.withAppendedId(it, id)) }
    }.getOrNull()

    private fun mediaPath(context: Context, docId: String): String? = runCatching {
        val parts = docId.split(":", limit = 2)
        if (parts.size != 2) return null
        val volume = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.VOLUME_EXTERNAL
        } else {
            "external"
        }
        val collection = when (parts[0]) {
            "image" -> MediaStore.Images.Media.getContentUri(volume)
            "video" -> MediaStore.Video.Media.getContentUri(volume)
            "audio" -> MediaStore.Audio.Media.getContentUri(volume)
            else -> MediaStore.Files.getContentUri(volume)
        }
        val id = parts[1].toLongOrNull() ?: return null
        dataColumn(context, ContentUris.withAppendedId(collection, id))
    }.getOrNull()

    private fun dataColumn(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf("_data"), null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null
            val idx = c.getColumnIndex("_data")
            if (idx < 0) null else c.getString(idx)?.takeIf { it.startsWith("/") }
        }
    }.getOrNull()
}
