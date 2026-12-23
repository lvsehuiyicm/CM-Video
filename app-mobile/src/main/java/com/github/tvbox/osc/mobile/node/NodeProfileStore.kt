package com.github.tvbox.osc.mobile.node

import android.content.Context
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File

/**
 * 配置中心存档。
 * 源侧自己把设置写进接口目录（wexfnwconfig.json / default.db.json），另存文件快照，仅在文件缺失时恢复；
 * queryProfile 返回空对象，不用旧 profile 覆盖接口自己保存的数据库。
 * 手动清空当前接口缓存时一并删除快照。
 */
object NodeProfileStore {
    private const val PROFILE_FILE = "profile.json"
    private const val DB_DIR = "db"

    private val dbFiles = listOf("wexfnwconfig.json", "default.db.json", "config.json", "index.config.js")

    private fun dir(context: Context, url: String): File =
        File(NodeJsApiStore.profileDir(context), NodeJsApiStore.md5(NodeJsApiStore.normalizeUrlForCache(url)))
            .apply { mkdirs() }

    fun load(context: Context, url: String): JsonObject? {
        if (url.isEmpty()) return null
        val file = File(dir(context, url), PROFILE_FILE)
        if (!file.exists()) return null
        return runCatching { JsonParser.parseString(file.readText()).asJsonObject }.getOrNull()
    }

    @Synchronized
    fun save(context: Context, url: String, profile: JsonObject) {
        if (url.isEmpty()) return
        val target = File(dir(context, url), PROFILE_FILE)
        val temp = File(target.parentFile, "$PROFILE_FILE.tmp")
        try {
            temp.writeText(profile.toString())
            if (!temp.renameTo(target)) {
                target.writeText(profile.toString())
                temp.delete()
            }
        } finally { temp.delete() }
    }

    /** 把源侧数据库文件复制一份，防止运行时目录被清掉后设置全丢 */
    @Synchronized
    fun snapshotDatabase(context: Context, url: String, runtimeDir: File) {
        if (url.isEmpty() || !runtimeDir.exists()) return
        val target = File(dir(context, url), DB_DIR).apply { mkdirs() }
        dbFiles.forEach { name ->
            val source = File(runtimeDir, name)
            if (source.exists() && source.length() > 0) {
                runCatching {
                    val temp = File(target, "$name.tmp")
                    source.copyTo(temp, overwrite = true)
                    if (!temp.renameTo(File(target, name))) {
                        source.copyTo(File(target, name), overwrite = true)
                        temp.delete()
                    }
                }
            }
        }
    }

    /** 运行时目录里的库文件缺失（被清、写失败）时用它恢复 */
    @Synchronized
    fun restoreDatabaseIfMissing(context: Context, url: String, runtimeDir: File) {
        if (url.isEmpty()) return
        val backup = File(dir(context, url), DB_DIR)
        dbFiles.forEach { name ->
            val target = File(runtimeDir, name)
            val source = File(backup, name)
            if ((!target.exists() || target.length() == 0L) && source.exists() && source.length() > 0) {
                runCatching { source.copyTo(target, overwrite = true) }
            }
        }
        val local = File(runtimeDir, "wexfnwconfig.json")
        if (!local.exists()) {
            load(context, url)?.get("wexfnwconfig")?.takeIf { it.isJsonObject }?.let {
                NodeRuntimeFiles.atomicWrite(local, it.toString())
            }
        }
    }

    @Synchronized
    fun clear(context: Context, url: String) {
        if (url.isEmpty()) return
        if (!dir(context, url).deleteRecursively()) throw NodeServiceException("无法清空该接口配置快照")
    }
}
