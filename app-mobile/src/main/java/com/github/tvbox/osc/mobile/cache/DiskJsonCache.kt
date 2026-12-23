package com.github.tvbox.osc.mobile.cache

import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.security.MessageDigest

/**
 * 小块 JSON 的磁盘缓存：一条一个文件，前面再垫一层内存 LRU。
 *
 * 文件格式：第一行写入时间（毫秒），第二行原始 key（防哈希碰撞），其余是正文。
 * 写入先落临时文件再改名，进程被杀也不会留下半截文件。
 * 文件的修改时间当作「最近使用」：读到时刷新一次，超出 [maxBytes] 时先淘汰最久没用的。
 * 只用 JVM 自带的类，单元测试里可以直接跑。
 */
class DiskJsonCache(
    private val directory: () -> File,
    private val maxBytes: Long,
    private val memoryChars: Long = 2L * 1024 * 1024,
) {
    class Entry(val savedAt: Long, val body: String)

    /** 条目数、总字节数，以及写入早于给定时间的那部分字节数 */
    class Usage(val files: Int, val bytes: Long, val expiredBytes: Long)

    private val lock = Any()
    private val memory = LinkedHashMap<String, Entry>(64, 0.75f, true)
    private var memoryUsed = 0L
    @Volatile private var writesSinceTrim = 0
    private val tempSeq = java.util.concurrent.atomic.AtomicLong()

    /** 只查内存，供首帧同步恢复已加载内容；未命中时不会访问磁盘。 */
    fun peek(key: String): Entry? = synchronized(lock) { memory[key] }

    fun read(key: String): Entry? {
        peek(key)?.let { return it }
        val file = fileOf(key)
        if (!file.isFile) return null
        val entry = runCatching { parse(file, key) }.getOrNull() ?: return null
        remember(key, entry)
        file.setLastModified(System.currentTimeMillis())
        return entry
    }

    fun write(key: String, body: String, savedAt: Long = System.currentTimeMillis()) {
        remember(key, Entry(savedAt, body))
        val dir = directory()
        if (!dir.isDirectory && !dir.mkdirs()) return
        val target = File(dir, nameOf(key))
        val temp = File(dir, "${target.name}.${tempSeq.incrementAndGet()}.tmp")
        try {
            temp.writeText("$savedAt\n${keyLine(key)}\n$body", Charsets.UTF_8)
            if (!temp.renameTo(target)) {
                target.delete()
                if (!temp.renameTo(target)) temp.delete()
            }
        } catch (_: Exception) {
            temp.delete()
        }
        if (++writesSinceTrim >= TRIM_EVERY) {
            writesSinceTrim = 0
            trim()
        }
    }

    fun remove(key: String) {
        synchronized(lock) { memory.remove(key)?.let { memoryUsed -= it.body.length } }
        fileOf(key).delete()
    }

    fun clear() {
        synchronized(lock) {
            memory.clear()
            memoryUsed = 0
        }
        directory().listFiles()?.forEach { it.delete() }
    }

    /** 内存层清掉，磁盘保留（内存紧张时用） */
    fun dropMemory() = synchronized(lock) {
        memory.clear()
        memoryUsed = 0
    }

    /**
     * 删掉写入早于 [olderThan] 的条目和遗留的临时文件，再把总量压回 [maxBytes] 以内。
     * 返回释放的字节数。
     */
    fun trim(olderThan: Long = 0L): Long {
        val files = directory().listFiles() ?: return 0L
        var freed = 0L
        val now = System.currentTimeMillis()
        val alive = ArrayList<File>(files.size)
        for (file in files) {
            if (!file.isFile) continue
            val name = file.name
            if (name.endsWith(".tmp")) {
                if (now - file.lastModified() > 60_000L) freed += deleted(file)
                continue
            }
            if (!name.endsWith(SUFFIX)) continue
            if (olderThan > 0L && savedAtOf(file).let { it in 1 until olderThan }) {
                freed += deleted(file)
                forgetFile(name)
            } else {
                alive += file
            }
        }
        var total = alive.sumOf { it.length() }
        if (total > maxBytes) {
            alive.sortBy { it.lastModified() }
            for (file in alive) {
                if (total <= maxBytes * 9 / 10) break
                val size = file.length()
                if (file.delete()) {
                    total -= size
                    freed += size
                    forgetFile(file.name)
                }
            }
        }
        return freed
    }

    fun usage(expiredBefore: Long = 0L): Usage {
        val files = directory().listFiles() ?: return Usage(0, 0L, 0L)
        var count = 0
        var bytes = 0L
        var expired = 0L
        for (file in files) {
            if (!file.isFile) continue
            val size = file.length()
            bytes += size
            if (file.name.endsWith(SUFFIX)) {
                count++
                if (expiredBefore > 0L && savedAtOf(file).let { it in 1 until expiredBefore }) expired += size
            } else {
                expired += size
            }
        }
        return Usage(count, bytes, expired)
    }

    private fun remember(key: String, entry: Entry) = synchronized(lock) {
        memory.put(key, entry)?.let { memoryUsed -= it.body.length }
        memoryUsed += entry.body.length
        val iterator = memory.entries.iterator()
        while (memoryUsed > memoryChars && iterator.hasNext()) {
            val eldest = iterator.next()
            if (eldest.key == key) continue
            memoryUsed -= eldest.value.body.length
            iterator.remove()
        }
    }

    /** 磁盘上按文件名删掉的条目，内存里也不能再留着 */
    private fun forgetFile(name: String) = synchronized(lock) {
        val iterator = memory.entries.iterator()
        while (iterator.hasNext()) {
            val item = iterator.next()
            if (nameOf(item.key) == name) {
                memoryUsed -= item.value.body.length
                iterator.remove()
            }
        }
    }

    private fun parse(file: File, key: String): Entry? {
        val text = file.readText(Charsets.UTF_8)
        val first = text.indexOf('\n')
        if (first <= 0) return null
        val second = text.indexOf('\n', first + 1)
        if (second < 0) return null
        if (text.substring(first + 1, second) != keyLine(key)) return null
        val savedAt = text.substring(0, first).toLongOrNull() ?: return null
        return Entry(savedAt, text.substring(second + 1))
    }

    private fun savedAtOf(file: File): Long = runCatching {
        BufferedReader(InputStreamReader(FileInputStream(file), Charsets.UTF_8)).use { it.readLine()?.toLongOrNull() }
    }.getOrNull() ?: 0L

    private fun deleted(file: File): Long {
        val size = file.length()
        return if (file.delete()) size else 0L
    }

    private fun fileOf(key: String) = File(directory(), nameOf(key))

    private fun keyLine(key: String) = key.replace('\n', ' ')

    companion object {
        private const val SUFFIX = ".json"
        private const val TRIM_EVERY = 64

        fun nameOf(key: String): String = sha1(key) + SUFFIX

        fun sha1(text: String): String {
            val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
            val out = StringBuilder(digest.size * 2)
            for (b in digest) {
                val v = b.toInt() and 0xff
                out.append(HEX[v ushr 4]).append(HEX[v and 0x0f])
            }
            return out.toString()
        }

        private val HEX = "0123456789abcdef".toCharArray()
    }
}
