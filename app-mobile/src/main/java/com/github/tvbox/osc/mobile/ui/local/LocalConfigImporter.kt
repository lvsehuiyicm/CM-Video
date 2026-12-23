package com.github.tvbox.osc.mobile.ui.local

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import com.github.tvbox.osc.mobile.node.NodeJsApiStore
import com.github.tvbox.osc.util.LocalConfigSources
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * 已保存本地配置包的刷新与备份快照。新的本地配置直接读原文件，不再经这里导入；
 * 这里只服务以前已保存的配置包数据，刷新/备份时不删用户数据。
 */
class LocalConfigImporter(
    private val context: Context,
    private val limits: Limits = Limits(),
) {
    data class Limits(
        val maxFiles: Int = 4096,
        val maxEntries: Int = 8192,
        val maxDepth: Int = 32,
        val maxFileBytes: Long = 64L * 1024 * 1024,
        val maxTotalBytes: Long = 256L * 1024 * 1024,
        val maxConfigBytes: Long = 8L * 1024 * 1024,
    )

    class NeedDirectoryException(message: String) : IOException(message)

    /** Backup LINK packages from their current sources; COPY packages retain their saved snapshot. */
    suspend fun snapshotLinkedPackages(targetRoot: File): Set<String> {
        val created = mutableListOf<File>()
        try {
            return withContext(Dispatchers.IO) {
                currentCoroutineContext().ensureActive()
                val active = managedRoot().canonicalFile
                if (targetRoot.canonicalFile.toPath().startsWith(active.toPath())) {
                    throw IOException("备份临时目录不能位于正在使用的配置目录内")
                }
                makeDirectory(targetRoot)
                val sources = LocalConfigSources.list(context).filter { source ->
                    source.readThrough && source.root.isDirectory && source.root.canonicalFile.parentFile == active
                }
                val ids = linkedSetOf<String>()
                for (source in sources) {
                    currentCoroutineContext().ensureActive()
                    requireOwnedPackage(source.root)
                    val destination = File(targetRoot, source.root.name)
                    if (destination.exists()) throw IOException("备份配置快照目录已存在：${source.root.name}")
                    created += destination
                    copySource(source, destination)
                    validateSourceEntry(source, destination)
                    ids += source.root.name
                }
                ids
            }
        } catch (error: Throwable) {
            withContext(NonCancellable + Dispatchers.IO) { created.forEach { runCatching { deleteTree(it) } } }
            when (error) {
                is CancellationException -> throw error
                is IOException -> throw error
                is Exception -> throw IOException("无法读取关联配置的原文件，请检查文件和授权后重试备份", error)
                else -> throw error
            }
        }
    }

    /** Refresh a saved package transactionally; no partial source read can replace the previous copy. */
    suspend fun refreshPackage(root: File) = withContext(Dispatchers.IO) {
        requireOwnedPackage(root)
        val source = LocalConfigSources.list(context).firstOrNull { it.root.canonicalFile == root.canonicalFile }
            ?: throw IOException("该配置没有保存来源，请重新选择原文件或文件夹")
        val stagingRoot = File(managedRoot().parentFile, ".local_config_imports")
        makeDirectory(stagingRoot)
        val token = UUID.randomUUID().toString()
        val staging = File(stagingRoot, "$token-refresh")
        val rollback = File(stagingRoot, "$token-previous")
        var installed = false
        try {
            copySource(source, staging)
            validateSourceEntry(source, staging)
            val coroutine = currentCoroutineContext()
            coroutine.ensureActive()
            synchronized(LocalConfigSources.IO_LOCK) {
                coroutine.ensureActive()
                val current = LocalConfigSources.list(context).firstOrNull { it.root.canonicalFile == root.canonicalFile }
                if (current == null || current.uri != source.uri || current.tree != source.tree ||
                    current.entryName != source.entryName || current.readThrough != source.readThrough || !root.isDirectory
                ) throw IOException("配置来源已变更，请重新刷新")
                if (!root.renameTo(rollback)) throw IOException("无法保留现有已保存配置，刷新未生效")
                try {
                    if (!staging.renameTo(root)) throw IOException("无法保存新配置")
                    installed = true
                } catch (error: Throwable) {
                    if (!rollback.renameTo(root)) throw IOException("新配置未保存，旧配置保留在 ${rollback.absolutePath}", error)
                    throw error
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            throw error
        } catch (error: Exception) {
            throw IOException("无法读取原配置，已保留现有配置，请检查文件和授权", error)
        } finally {
            runCatching { deleteTree(staging) }
            if (installed) runCatching { deleteTree(rollback) }
        }
    }

    private suspend fun copySource(source: LocalConfigSources.Source, destination: File) {
        makeDirectory(destination)
        if (source.tree) {
            val document = DocumentsContract.buildDocumentUriUsingTree(source.uri, DocumentsContract.getTreeDocumentId(source.uri))
            if (!isDirectory(document)) throw IOException("原配置文件夹已不存在或无权读取，请重新授权")
            copyDirectory(document, destination, destination, "", 0, Budget(), mutableSetOf(), mutableListOf())
        } else {
            requireName(source.entryName)
            copyFile(source.uri, File(destination, source.entryName), Budget())
        }
    }

    /** An incomplete or newly invalid entry must never replace a working copy or become a backup. */
    private fun validateSourceEntry(source: LocalConfigSources.Source, directory: File) {
        if (source.entryName.isBlank()) throw IOException("配置文件夹尚未选择入口，请先选择要使用的配置")
        val root = directory.canonicalFile
        val entry = File(root, source.entryName).canonicalFile
        if (entry == root || !entry.toPath().startsWith(root.toPath()) || !entry.isFile) {
            throw IOException("原配置入口已不存在或路径无效：${source.entryName}，已保留现有配置")
        }
        if (source.tree) {
            validatePackageReferences(root, entry, source.entryName)
        } else {
            val references = localReferences(entry)
            if (references.isNotEmpty()) {
                throw NeedDirectoryException("原配置新增了本地配套文件引用（${references.first().take(120)}），请重新选择包含全部依赖的“配置文件夹”；已保留现有配置。")
            }
        }
    }

    private fun requireOwnedPackage(root: File) {
        val owned = managedRoot()
        if (root.name != runCatching { UUID.fromString(root.name).toString() }.getOrNull() ||
            root.absoluteFile.parentFile?.canonicalFile != owned.canonicalFile ||
            root.canonicalFile.parentFile != owned.canonicalFile || Files.isSymbolicLink(root.toPath())
        ) throw IOException("不能删除导入目录之外的文件")
    }

    private fun managedRoot(): File {
        val external = context.getExternalFilesDir(null) ?: throw IOException("应用存储不可用，暂时无法导入本地配置")
        val primary = Environment.getExternalStorageDirectory().canonicalFile
        if (!external.canonicalFile.toPath().startsWith(primary.toPath())) {
            throw IOException("应用存储不在主存储卷，无法通过本地配置服务读取")
        }
        return File(external, "local_configs")
    }

    private fun isDirectory(uri: Uri): Boolean = context.contentResolver.query(uri,
        arrayOf(DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { cursor ->
        val column = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
        column >= 0 && cursor.moveToFirst() && cursor.getString(column) == DocumentsContract.Document.MIME_TYPE_DIR
    } ?: false

    private data class Child(val uri: Uri, val name: String, val directory: Boolean)

    private fun children(uri: Uri, budget: Budget): List<Child> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(uri, DocumentsContract.getDocumentId(uri))
        val cursor = context.contentResolver.query(childrenUri, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)
            ?: throw IOException("文件提供方无法读取所选文件夹")
        return cursor.use {
            val idColumn = it.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameColumn = it.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeColumn = it.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val names = hashSetOf<String>()
            val result = mutableListOf<Child>()
            while (it.moveToNext()) {
                budget.entries++
                if (budget.entries > limits.maxEntries) throw IOException("配置包文件和目录数量超过 ${limits.maxEntries} 项上限")
                val id = it.getString(idColumn) ?: throw IOException("文件提供方返回了空文档 ID")
                val name = it.getString(nameColumn) ?: throw IOException("文件提供方返回了空文件名")
                requireName(name)
                // Case-insensitive duplicates cannot be represented reliably on shared storage.
                if (!names.add(name.lowercase(java.util.Locale.ROOT))) throw IOException("配置包包含重复文件名：$name")
                result += Child(DocumentsContract.buildDocumentUriUsingTree(uri, id), name,
                    it.getString(mimeColumn) == DocumentsContract.Document.MIME_TYPE_DIR)
            }
            result
        }
    }

    private suspend fun copyDirectory(uri: Uri, output: File, staging: File, relative: String, depth: Int,
        budget: Budget, ancestors: MutableSet<String>, candidates: MutableList<String>) {
        currentCoroutineContext().ensureActive()
        if (depth > limits.maxDepth) throw IOException("配置包目录嵌套超过 ${limits.maxDepth} 层上限")
        val id = DocumentsContract.getDocumentId(uri)
        if (!ancestors.add(id)) throw IOException("文件提供方返回了循环目录")
        try {
            makeDirectory(output)
            for (child in children(uri, budget)) {
                currentCoroutineContext().ensureActive()
                val childRelative = if (relative.isEmpty()) child.name else "$relative/${child.name}"
                val target = File(output, child.name)
                if (!target.canonicalFile.toPath().startsWith(staging.canonicalFile.toPath()) || target.exists()) {
                    throw IOException("配置包包含越界或重复路径：$childRelative")
                }
                if (child.directory) copyDirectory(child.uri, target, staging, childRelative, depth + 1, budget, ancestors, candidates)
                else {
                    copyFile(child.uri, target, budget)
                    // Empty/large .txt files can be package resources without being selectable configs.
                    if (depth == 0 && LocalConfig.isConfigEntry(target.name) &&
                        target.length() in 1..limits.maxConfigBytes) candidates += childRelative
                }
            }
        } finally {
            ancestors.remove(id)
        }
    }

    private class Budget(var files: Int = 0, var entries: Int = 0, var bytes: Long = 0)

    private suspend fun copyFile(uri: Uri, target: File, budget: Budget) {
        currentCoroutineContext().ensureActive()
        if (++budget.files > limits.maxFiles) throw IOException("配置包文件数量超过 ${limits.maxFiles} 个上限")
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("文件提供方无法打开所选文件")
        input.use { source ->
            target.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var bytes = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = source.read(buffer)
                    if (count < 0) break
                    if (count == 0) continue
                    bytes += count
                    budget.bytes += count
                    if (bytes > limits.maxFileBytes) throw IOException("配置包中的文件超过 ${limits.maxFileBytes / (1024 * 1024)} MB 上限：${target.name}")
                    if (budget.bytes > limits.maxTotalBytes) throw IOException("配置包大小超过 ${limits.maxTotalBytes / (1024 * 1024)} MB 上限")
                    output.write(buffer, 0, count)
                }
            }
        }
    }

    private fun localReferences(file: File): List<String> {
        if (LocalConfig.isNodePackageFile(file.name)) {
            throw NeedDirectoryException("这是 Node.js 接口包，请选择包含 index.js.md5、index.js 和配套文件的完整文件夹。")
        }
        if (file.length() == 0L) throw IOException("所选配置文件为空：${file.name}")
        if (file.length() > limits.maxConfigBytes) throw IOException("配置文本超过 ${limits.maxConfigBytes / (1024 * 1024)} MB 上限：${file.name}")
        val content = file.readText(Charsets.UTF_8).removePrefix("\uFEFF")
        val references = linkedSetOf<String>()
        fun addReference(value: String) {
            val trimmed = value.trim()
            if (isLocalReference(trimmed)) references += trimmed
        }
        fun collect(value: Any?, readStrings: Boolean = false, depth: Int = 0) {
            if (depth > 64) throw IOException("配置字段嵌套过深：${file.name}")
            when (value) {
                is String -> if (readStrings) {
                    addReference(value)
                    // ext may contain a serialized object; its resource fields still need a whole package.
                    val nested = value.trim()
                    if (nested.startsWith('{') || nested.startsWith('[')) {
                        val parsed = runCatching { JSONTokener(nested).nextValue() }.getOrNull()
                        if (parsed is JSONObject || parsed is JSONArray) collect(parsed, true, depth + 1)
                    }
                }
                is JSONArray -> for (index in 0 until value.length()) collect(value.opt(index), readStrings, depth + 1)
                is JSONObject -> value.keys().forEach { key ->
                    val normalized = key.lowercase(java.util.Locale.ROOT)
                    if (normalized !in DESCRIPTIVE_FIELDS) {
                        collect(value.opt(key), normalized in RESOURCE_FIELDS || readStrings, depth + 1)
                    }
                }
            }
        }
        val parsed = runCatching { JSONTokener(content).nextValue() }.getOrNull()
        if (parsed is JSONObject || parsed is JSONArray) {
            // Names, explanations, matching rules and other free text are not resource paths.
            collect(parsed)
        } else {
            // Playlist bodies and name,url live lists contain URLs on their own lines. Avoid scanning prose.
            content.lineSequence().forEach { line ->
                val text = line.trim()
                if (!text.startsWith('#')) {
                    addReference(text.trim('"', '\''))
                    if (',' in text) addReference(text.substringAfter(',').trim())
                    if ('=' in text && text.substringBefore('=').trim().lowercase(java.util.Locale.ROOT) in RESOURCE_FIELDS) {
                        addReference(text.substringAfter('=').trim().trim('"', '\''))
                    }
                } else {
                    PLAYLIST_RESOURCE.findAll(text).forEach { addReference(it.groupValues[1]) }
                }
            }
            // Keep explicit loader fields in commented or nonstandard JSON detectable without treating
            // every quoted value (such as a description of /storage/) as a dependency.
            RESOURCE_FIELD_TEXT.findAll(content.replace("\\/", "/")).forEach { addReference(it.groupValues[1]) }
        }
        return references.toList()
    }

    private fun validatePackageReferences(root: File, file: File, relative: String) {
        if (LocalConfig.isNodeEntry(file.name)) {
            NodeJsApiStore.validateLocalPackage(file)
            return
        }
        for (reference in localReferences(file)) {
            if (!reference.startsWith("./") && !reference.startsWith("../")) {
                throw IOException("$relative 使用绝对本地路径（${reference.take(120)}），无法保证依赖位于授权文件夹内。请将配置改为 ./ 或 ../ 相对路径后重新导入，或在已有存储权限下原地打开。")
            }
            val path = Uri.decode(reference.substringBefore('?').substringBefore('#').substringBefore(';'))
            val target = File(file.parentFile, path).canonicalFile
            if (!target.toPath().startsWith(root.canonicalFile.toPath())) {
                throw IOException("$relative 引用了所选文件夹之外的文件（${reference.take(120)}），请选择同时包含配置和依赖的上级文件夹")
            }
        }
    }

    private fun isLocalReference(value: String): Boolean = value.startsWith("./") || value.startsWith("../") ||
        value.startsWith("file:", true) || value.startsWith("clan://localhost", true) ||
        value.startsWith("/storage/", true) || value.startsWith("/sdcard/", true) ||
        value.startsWith("/mnt/", true) || value.startsWith("/data/", true) ||
        value.startsWith("content://", true)

    private fun requireName(name: String) {
        if (name.isBlank() || name == "." || name == ".." || name.toByteArray(Charsets.UTF_8).size > 240 ||
            name.any { it == '/' || it == '\\' || it == ':' || it.isISOControl() }
        ) throw IOException("文件提供方返回了无效文件名：${name.take(80)}")
    }

    private fun makeDirectory(directory: File) {
        if (Files.isSymbolicLink(directory.toPath()) || (!directory.isDirectory && !directory.mkdirs())) {
            throw IOException("无法创建配置导入目录")
        }
    }

    private fun deleteTree(file: File) {
        if (!Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) return
        if (!Files.isSymbolicLink(file.toPath()) && file.isDirectory) {
            val children = file.listFiles() ?: throw IOException("无法清理配置导入目录")
            children.forEach(::deleteTree)
        }
        Files.delete(file.toPath())
    }

    private companion object {
        val RESOURCE_FIELDS = setOf("spider", "api", "jar", "ext", "url", "urls", "playurl", "epg", "logo",
            "wallpaper", "danmaku", "script", "file", "path", "uri", "src", "source", "catchup-source")
        val DESCRIPTIVE_FIELDS = setOf("name", "key", "description", "desc", "note", "notes", "remark", "remarks",
            "comment", "comments", "header", "headers", "ua", "user-agent", "referer", "cookie", "regex", "rule", "filter")
        val RESOURCE_FIELD_TEXT = Regex("[\\\"'](?:" + RESOURCE_FIELDS.joinToString("|") +
            ")[\\\"']\\s*:\\s*[\\\"']([^\\\"'\\r\\n]*)", RegexOption.IGNORE_CASE)
        val PLAYLIST_RESOURCE = Regex("(?:URI|tvg-logo|url-tvg|x-tvg-url|catchup-source)\\s*=\\s*[\\\"']([^\\\"']*)", RegexOption.IGNORE_CASE)
    }
}
