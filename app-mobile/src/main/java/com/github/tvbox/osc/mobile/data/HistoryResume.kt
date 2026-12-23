package com.github.tvbox.osc.mobile.data

import com.github.tvbox.osc.bean.VodInfo

/** 历史续播定位：按线路 flag + 集名/序号找上次播的那一集。 */
internal class HistoryResume(val historyApi: String, info: VodInfo) {
    val positionMs = info.playPosition.coerceAtLeast(0L)
    var consumed = false
    val flag = info.playFlag
    val index = info.playIndex
    private val reversed = info.reverseSort
    private val episodeName = info.watchedEpisodeName.orEmpty().ifBlank { info.playNote.orEmpty() }.trim()

    fun target(sources: List<PlaySource>): Pair<Int, Int>? {
        val line = if (flag.isNullOrBlank() && sources.size == 1) 0 else sources.indexOfFirst { it.flag == flag }
        val episodes = sources.getOrNull(line)?.episodes ?: return null
        val originalIndex = if (reversed) episodes.lastIndex - index else index
        if (originalIndex in episodes.indices && (episodeName.isEmpty() || episodes[originalIndex].name.trim() == episodeName)) {
            return line to originalIndex
        }
        // Source order may have changed. Only a unique original episode name identifies the same stream.
        if (episodeName.isEmpty()) return null
        val byName = episodes.indices.singleOrNull { episodes[it].name.trim() == episodeName } ?: return null
        return line to byName
    }
}
