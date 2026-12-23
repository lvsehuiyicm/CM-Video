package com.github.tvbox.osc.mobile.cache

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DiskJsonCacheTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun cache(dir: File, maxBytes: Long = 1L shl 20, memory: Long = 1L shl 20) =
        DiskJsonCache({ dir }, maxBytes, memory)

    @Test
    fun survivesNewInstance() {
        val dir = temp.newFolder()
        cache(dir).write("/movie/1?language=zh-CN", """{"id":1}""", savedAt = 1234L)
        val entry = cache(dir).read("/movie/1?language=zh-CN")
        assertNotNull(entry)
        assertEquals("""{"id":1}""", entry!!.body)
        assertEquals(1234L, entry.savedAt)
    }

    @Test
    fun peekDoesNotReadDiskAndReturnsEntriesWarmedByRead() {
        val dir = temp.newFolder()
        cache(dir).write("a", "cached ratings", savedAt = 1234L)
        var allowDisk = false
        val c = DiskJsonCache({
            check(allowDisk) { "A memory lookup must not resolve the cache directory" }
            dir
        }, maxBytes = 1L shl 20)

        assertNull(c.peek("a"))
        allowDisk = true
        c.read("a")
        allowDisk = false
        val entry = c.peek("a")
        assertNotNull(entry)
        assertEquals("cached ratings", entry!!.body)
        assertEquals(1234L, entry.savedAt)
        assertNull(c.peek("missing"))
    }

    @Test
    fun dropMemoryInvalidatesPeekWhileKeepingTheDiskEntry() {
        val c = cache(temp.newFolder())
        c.write("a", "cached ratings")
        assertNotNull(c.peek("a"))

        c.dropMemory()
        assertNull(c.peek("a"))
        assertEquals("cached ratings", c.read("a")!!.body)
        assertEquals("cached ratings", c.peek("a")!!.body)
    }

    @Test
    fun bodyWithNewlinesRoundTrips() {
        val dir = temp.newFolder()
        val body = "{\n  \"overview\": \"第一行\\n第二行\"\n}"
        cache(dir).write("k", body)
        assertEquals(body, cache(dir).read("k")!!.body)
    }

    @Test
    fun keyMismatchIsAMiss() {
        val dir = temp.newFolder()
        cache(dir).write("a", "1")
        // Same file name with a different stored key must not be served.
        val file = File(dir, DiskJsonCache.nameOf("a"))
        file.writeText("1\nother\n1")
        assertNull(cache(dir).read("a"))
    }

    @Test
    fun corruptFileIsAMiss() {
        val dir = temp.newFolder()
        File(dir, DiskJsonCache.nameOf("x")).writeText("not a number")
        assertNull(cache(dir).read("x"))
    }

    @Test
    fun trimDropsExpiredAndLeastRecentlyUsed() {
        val dir = temp.newFolder()
        val c = cache(dir, maxBytes = 300)
        c.write("old", "x".repeat(50), savedAt = 1_000L)
        c.write("a", "a".repeat(100), savedAt = 10_000L)
        c.write("b", "b".repeat(100), savedAt = 10_000L)
        c.write("c", "c".repeat(100), savedAt = 10_000L)
        File(dir, DiskJsonCache.nameOf("a")).setLastModified(System.currentTimeMillis() - 100_000)
        val freed = c.trim(olderThan = 5_000L)
        assertTrue(freed > 0)
        val fresh = cache(dir, maxBytes = 300)
        assertNull("expired entry removed", fresh.read("old"))
        assertNull("least recently used removed to fit", fresh.read("a"))
        assertNotNull(fresh.read("c"))
        assertTrue(fresh.usage().bytes <= 300)
    }

    @Test
    fun usageCountsExpiredBytes() {
        val dir = temp.newFolder()
        val c = cache(dir)
        c.write("old", "x".repeat(10), savedAt = 1_000L)
        c.write("new", "y".repeat(10), savedAt = 9_000L)
        val usage = c.usage(expiredBefore = 5_000L)
        assertEquals(2, usage.files)
        assertTrue(usage.expiredBytes in 1 until usage.bytes)
    }

    @Test
    fun clearRemovesEverything() {
        val dir = temp.newFolder()
        val c = cache(dir)
        c.write("a", "1")
        c.clear()
        assertNull(c.peek("a"))
        assertNull(c.read("a"))
        assertEquals(0, c.usage().files)
    }
}
