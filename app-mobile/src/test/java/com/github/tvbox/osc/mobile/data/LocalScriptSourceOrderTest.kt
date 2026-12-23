package com.github.tvbox.osc.mobile.data

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalScriptSourceOrderTest {

    private fun record(id: String, key: String, name: String = key) = LocalScriptSourceStore.Record(
        id = id,
        name = name,
        key = key,
        path = "/storage/emulated/0/Koreplay/peekpro_sources/$key.py",
        type = "py",
    )

    @Test
    fun reorderByKeys_reordersKnownAndPreservesUnknownTail() {
        val initial = listOf(
            record("1", "py_a"),
            record("2", "py_b"),
            record("3", "py_c"),
            record("4", "py_d"),
        )

        val result = LocalScriptSourceStore.reorderByKeys(initial, listOf("py_c", "py_missing", "py_a", "py_c"))

        assertEquals(listOf("py_c", "py_a", "py_b", "py_d"), result.map { it.key })
    }

    @Test
    fun pinByKey_movesTargetToFirstAndKeepsRelativeOrder() {
        val initial = listOf(
            record("1", "py_a"),
            record("2", "py_b"),
            record("3", "py_c"),
        )

        val result = LocalScriptSourceStore.pinByKey(initial, "py_c")

        assertEquals(listOf("py_c", "py_a", "py_b"), result.map { it.key })
    }

    @Test
    fun pinByKey_returnsUnchangedWhenAlreadyFirstOrMissing() {
        val initial = listOf(record("1", "py_a"), record("2", "py_b"))

        assertEquals(initial, LocalScriptSourceStore.pinByKey(initial, "py_a"))
        assertEquals(initial, LocalScriptSourceStore.pinByKey(initial, "py_unknown"))
    }

    @Test
    fun moveRecordAt_movesItemAcrossIndicesSafely() {
        val initial = listOf(record("1", "py_a"), record("2", "py_b"), record("3", "py_c"))

        assertEquals(
            listOf("py_b", "py_c", "py_a"),
            LocalScriptSourceStore.moveRecordAt(initial, 0, 2).map { it.key },
        )
        assertEquals(initial, LocalScriptSourceStore.moveRecordAt(initial, -1, 1))
        assertEquals(initial, LocalScriptSourceStore.moveRecordAt(initial, 1, 5))
    }
}
