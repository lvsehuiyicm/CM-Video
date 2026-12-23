package com.github.tvbox.osc.mobile.data.live

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.tvbox.osc.util.HawkConfig
import com.google.gson.JsonObject
import com.orhanobut.hawk.Hawk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LiveUiState(
    val loading: Boolean = false,
    val error: String = "",
    val hasConfig: Boolean = LiveConfigStore.current != null,
    val configName: String = LiveConfigStore.current?.name.orEmpty(),
    val pendingConfigId: String = "",
    val groups: List<LiveGroup> = emptyList(),
    val unlocked: Set<Int> = emptySet(),
    val favoriteKeys: Set<String> = emptySet(),
    val favoriteStoreKey: String = "",
    /** 正在浏览的分组（列表左栏），可以和正在播的分组不同 */
    val browseGroup: Int = 0,
    val playGroup: Int = -1,
    val playChannel: Int = -1,
    val playLine: Int = 0,
    val logo: String = "",
    val epgLoading: Boolean = false,
    val programs: List<LiveEpgProgram> = emptyList(),
    /** 节目单看的是哪一天，"yyyy-MM-dd"，空 = 今天 */
    val epgDay: String = "",
    val replay: LiveEpgProgram? = null,
    val notice: String = "",
    val playback: LivePlayback? = null,
    val variants: List<String> = emptyList(),
    val variantIndex: Int = 0,
    val darkLogo: Boolean = false,
    val supportsCatchup: Boolean = false,
    val revision: Int = -1,
) {
    val channel: LiveChannel? get() = groups.getOrNull(playGroup)?.channels?.getOrNull(playChannel)
    val playingGroup: LiveGroup? get() = groups.getOrNull(playGroup)
    val browsing: LiveGroup? get() = groups.getOrNull(browseGroup)
    val browseLocked: Boolean get() = isLocked(browseGroup)
    val hasData: Boolean get() = groups.isNotEmpty()
    val lineCount: Int get() = channel?.urls?.size ?: 0
    val lineTitle: String
        get() = when (lineCount) {
            0 -> "暂无线路"
            1 -> "默认线路"
            else -> "线路 ${playLine + 1}"
        }
    val lineName: String get() = channel?.lineNames?.getOrNull(playLine).orEmpty()

    fun isLocked(index: Int): Boolean = groups.getOrNull(index)?.locked == true && index !in unlocked

    fun favoriteKey(group: Int, channel: Int): String? {
        val g = groups.getOrNull(group) ?: return null
        val name = g.channels.getOrNull(channel)?.name ?: return null
        return "${g.name.length}:${g.name}$name"
    }

    fun favoriteChannels(): List<Pair<Int, Int>> = buildList {
        groups.forEachIndexed { group, item ->
            if (!isLocked(group)) item.channels.indices.forEach { channel ->
                if (favoriteKey(group, channel) in favoriteKeys) add(group to channel)
            }
        }
    }

    fun currentProgram(): LiveEpgProgram? = programs.firstOrNull { it.isCurrent() }
    fun nextProgram(): LiveEpgProgram? {
        val current = currentProgram()
        if (current != null) programs.getOrNull(programs.indexOf(current) + 1)?.let { return it }
        return programs.firstOrNull { it.isUpcoming() }
    }

    val headline: String
        get() = replay?.let { "${it.timeRange()} ${it.title}" }
            ?: currentProgram()?.let { "${it.timeRange()} ${it.title}" }
            ?: if (epgLoading) "节目单加载中…" else "暂无节目单信息"

    val subline: String
        get() = if (replay != null) "点击「返回直播」回到实时节目"
        else nextProgram()?.let { "下一档 ${it.timeRange()} ${it.title}" } ?: "暂无下一档信息"
}

internal const val FAVORITES_GROUP = -1
private const val KEY_DARK_LOGO = "mobile_live_dark_logo"
private const val KEY_LINE_PREFIX = "mobile_live_line_"
/** 线路全轮一遍算一轮，最多扛几轮才报「都无法播放」 */
private const val MAX_STALL_ROUNDS = 1
/** 出画面撑过这么久才算这一轮稳了，自愈阶梯重新计 */
private const val STABLE_PLAY_MS = 60_000L

/**
 * 频道页状态机：浏览分组 / 播放分组分离、按频道记线路、失败依次换线、看门狗重连、回看。
 * 解析、请求头、EPG、回看地址由 LiveRepository / LiveEpg / LiveCatchup 处理。
 */
class LiveViewModel : ViewModel() {
    private val _state = MutableStateFlow(LiveUiState())
    val state: StateFlow<LiveUiState> = _state.asStateFlow()

    private var configCatchup: JsonObject? = null
    private var logoTemplate: String? = null
    private val failedLines = HashSet<Int>()
    private var decoderSwitchedForLine = false
    private var reconnectedForLine = false
    /** 线路全轮一遍算一轮，撑过一轮才算全挂 */
    private var stallRounds = 0
    /** 本次尝试出画面的时刻，0 = 还没出过画面 */
    private var startedAt = 0L
    private var token = 0
    private var loadJob: Job? = null
    private var epgJob: Job? = null
    private var loadedRevision = -1

    /** 台标底色按源存：每个直播源（含 JSON 子配置）各记一份 */
    private fun darkLogoKey(url: String, variant: Int) = KEY_DARK_LOGO + "_" + url + "_" + variant

    private fun savedDarkLogo(url: String, variant: Int): Boolean = Hawk.get(darkLogoKey(url, variant), false)

    /** 首次进入或配置页改过当前源（revision 变化）才重新加载 */
    fun ensureLoaded() {
        val current = LiveConfigStore.current
        if (current == null) {
            loadedRevision = LiveConfigStore.revision.value
            _state.update { LiveUiState(hasConfig = false, revision = loadedRevision) }
            return
        }
        if (loadedRevision == LiveConfigStore.revision.value && (_state.value.hasData || _state.value.loading)) return
        load(force = false)
    }

    fun load(force: Boolean) {
        loadedRevision = LiveConfigStore.revision.value
        val entry = LiveConfigStore.current
        if (entry == null) {
            _state.update { LiveUiState(hasConfig = false, revision = loadedRevision) }
            return
        }
        loadJob?.cancel()
        epgJob?.cancel()
        // 换了源就清掉上一个源的画面和频道，加载失败也不会残留
        val switching = entry.name != _state.value.configName || !_state.value.hasData
        val darkLogo = savedDarkLogo(entry.url, LiveConfigStore.variantIndex(entry))
        _state.update {
            if (switching) {
                LiveUiState(
                    loading = true,
                    hasConfig = true,
                    configName = entry.name,
                    pendingConfigId = it.pendingConfigId,
                    darkLogo = darkLogo,
                    revision = loadedRevision,
                )
            } else {
                it.copy(
                    loading = true,
                    error = "",
                    hasConfig = true,
                    configName = entry.name,
                    notice = "",
                    darkLogo = darkLogo,
                    revision = loadedRevision,
                )
            }
        }
        loadJob = viewModelScope.launch {
            val result = LiveRepository.load(useCache = !force)
            result.onSuccess { apply(entry, it) }
                .onFailure { e -> fail(e.message ?: "直播源加载失败") }
        }
    }

    private fun fail(message: String) {
        _state.update {
            LiveUiState(
                hasConfig = true,
                configName = it.configName,
                error = message,
                darkLogo = it.darkLogo,
                variants = it.variants,
                variantIndex = it.variantIndex,
                revision = it.revision,
            )
        }
    }

    fun selectConfig(id: String) {
        if (id == LiveConfigStore.currentId.value && _state.value.hasData) return
        _state.update { it.copy(pendingConfigId = id) }
        LiveConfigStore.setCurrent(id)
        load(force = false)
    }

    fun selectVariant(index: Int) {
        val entry = LiveConfigStore.current ?: return
        if (index == _state.value.variantIndex) return
        loadJob?.cancel()
        epgJob?.cancel()
        _state.update {
            LiveUiState(
                loading = true,
                hasConfig = true,
                configName = it.configName,
                darkLogo = savedDarkLogo(entry.url, index),
                variants = it.variants,
                variantIndex = index,
                revision = it.revision,
            )
        }
        loadJob = viewModelScope.launch {
            LiveRepository.switchVariant(index)
                .onSuccess {
                    loadedRevision = LiveConfigStore.revision.value
                    apply(entry, it)
                }
                .onFailure { e -> fail(e.message ?: "该子配置加载失败") }
        }
    }

    private fun apply(entry: LiveConfigEntry, result: LiveLoadResult) {
        configCatchup = result.configCatchup
        logoTemplate = entry.logo.ifBlank { null } ?: result.logoTemplate
        if (result.variants.isNotEmpty() && entry.variants != result.variants) {
            LiveConfigStore.updateMeta(entry.id, "JSON", result.variants)
        }
        if (result.variants.isNotEmpty()) LiveConfigStore.syncVariantIndex(entry.url, result.variantIndex)
        val favoritesKey = "mobile_live_favorites_${result.variantIndex}_${entry.url}"
        val groups = result.groups
        val saved = Hawk.get(HawkConfig.LIVE_CHANNEL, "").orEmpty()
        var g = -1
        var c = -1
        groups.forEachIndexed { gi, group ->
            if (g >= 0 || group.locked) return@forEachIndexed
            val ci = group.channels.indexOfFirst { it.name == saved }
            if (ci >= 0) { g = gi; c = ci }
        }
        if (g < 0) {
            g = groups.indexOfFirst { !it.locked }.coerceAtLeast(0)
            c = 0
        }
        _state.update {
            it.copy(
                loading = false,
                error = "",
                pendingConfigId = "",
                configName = entry.name,
                groups = groups,
                favoriteStoreKey = favoritesKey,
                favoriteKeys = Hawk.get(favoritesKey, arrayListOf<String>()).toSet(),
                unlocked = emptySet(),
                browseGroup = g,
                variants = result.variants,
                variantIndex = result.variantIndex,
                darkLogo = savedDarkLogo(entry.url, result.variantIndex),
                revision = loadedRevision,
            )
        }
        playChannel(g, c, rememberedLine(groups[g].channels.getOrNull(c)))
    }

    /** 浏览分组，不打断当前播放 */
    fun browseGroup(index: Int) {
        if (index != FAVORITES_GROUP && index !in _state.value.groups.indices) return
        _state.update { it.copy(browseGroup = index) }
    }

    fun toggleFavorite(group: Int, channel: Int) {
        val state = _state.value
        if (state.loading || state.favoriteStoreKey.isEmpty() || state.isLocked(group)) return
        val key = state.favoriteKey(group, channel) ?: return
        val next = if (key in state.favoriteKeys) state.favoriteKeys - key else state.favoriteKeys + key
        if (Hawk.put(state.favoriteStoreKey, ArrayList(next))) _state.update { it.copy(favoriteKeys = next) }
    }

    fun unlock(index: Int, password: String): Boolean {
        val group = _state.value.groups.getOrNull(index) ?: return false
        if (group.password != password) return false
        _state.update { it.copy(unlocked = it.unlocked + index, browseGroup = index) }
        return true
    }

    fun selectChannel(groupIndex: Int, channelIndex: Int) {
        val group = _state.value.groups.getOrNull(groupIndex) ?: return
        if (_state.value.isLocked(groupIndex)) return
        val channel = group.channels.getOrNull(channelIndex) ?: return
        if (groupIndex == _state.value.playGroup && channelIndex == _state.value.playChannel && _state.value.replay == null) return
        val inFavorites = _state.value.browseGroup == FAVORITES_GROUP
        playChannel(groupIndex, channelIndex, rememberedLine(channel))
        if (inFavorites) browseGroup(FAVORITES_GROUP)
    }

    fun selectLine(index: Int) {
        val st = _state.value
        if (index !in 0 until st.lineCount) return
        failedLines.clear()
        stallRounds = 0
        _state.update { it.copy(notice = "") }
        playLine(index)
    }

    fun nextChannel() = stepChannel(1)
    fun previousChannel() = stepChannel(-1)

    val canPrevious: Boolean get() = _state.value.playChannel > 0
    val canNext: Boolean
        get() = _state.value.playingGroup?.channels?.let { _state.value.playChannel < it.lastIndex } == true

    private fun stepChannel(delta: Int) {
        val st = _state.value
        val list = st.playingGroup?.channels ?: return
        val next = st.playChannel + delta
        if (next !in list.indices) return
        playChannel(st.playGroup, next, rememberedLine(list[next]))
    }

    private fun playChannel(groupIndex: Int, channelIndex: Int, line: Int) {
        val channel = _state.value.groups.getOrNull(groupIndex)?.channels?.getOrNull(channelIndex) ?: return
        failedLines.clear()
        stallRounds = 0
        decoderSwitchedForLine = false
        reconnectedForLine = false
        Hawk.put(HawkConfig.LIVE_CHANNEL, channel.name)
        val resolved = LiveEpg.resolve(channel, logoTemplate)
        _state.update {
            it.copy(
                playGroup = groupIndex,
                playChannel = channelIndex,
                browseGroup = groupIndex,
                replay = null,
                epgDay = "",
                notice = "",
                logo = resolved.logo,
                programs = LiveEpg.cached(channel).orEmpty(),
            )
        }
        playLine(line.coerceIn(0, (channel.urls.size - 1).coerceAtLeast(0)))
        loadEpg(channel, resolved.tagName)
    }

    private fun playLine(line: Int) {
        val st = _state.value
        val channel = st.channel ?: return
        val url = channel.urls.getOrNull(line).orEmpty()
        if (url.isBlank()) {
            _state.update { it.copy(playLine = line, notice = "当前频道没有可用线路") }
            return
        }
        decoderSwitchedForLine = false
        reconnectedForLine = false
        startedAt = 0L
        _state.update {
            it.copy(
                playLine = line,
                replay = null,
                supportsCatchup = LiveCatchup.supported(url, channel.catchup, configCatchup),
                playback = LivePlayback(
                    token = ++token,
                    url = url,
                    headers = LiveRepository.playHeaders(channel, LiveConfigStore.current?.ua.orEmpty()),
                    title = channel.name,
                    replay = false,
                ),
            )
        }
    }

    /** 起播成功：清失败记录，记住本频道线路 */
    fun onPlaybackStarted() {
        val st = _state.value
        if (st.replay != null) return
        if (startedAt == 0L) startedAt = SystemClock.elapsedRealtime()
        st.channel?.let { Hawk.put(KEY_LINE_PREFIX + it.name, st.playLine) }
        // 真的出画面了，卡顿/全挂这类提示都过期（换线提示留给它自己收）
        if (st.notice == LiveNotice.FATAL || st.notice == LiveNotice.STALL || st.notice == LiveNotice.SWITCH_DECODER) {
            _state.update { it.copy(notice = "") }
        }
    }

    /**
     * 卡住/出错后的自愈阶梯：播放中卡住先用同一解码重连一次，
     * 再换一次解码内核，还不行才依次切到下一条没试过的线路；
     * 线路轮完从头再来一轮，撑过一轮才算全挂。
     */
    fun onPlaybackStalled(wasPlaying: Boolean = false): Boolean {
        val st = _state.value
        if (st.replay != null) return false
        // 上次出画面撑够一分钟，之前攒的失败都作废
        val stable = startedAt > 0 && SystemClock.elapsedRealtime() - startedAt >= STABLE_PLAY_MS
        if (stable) {
            failedLines.clear()
            stallRounds = 0
            decoderSwitchedForLine = false
            reconnectedForLine = false
        }
        if (wasPlaying && !reconnectedForLine) {
            reconnectedForLine = true
            startedAt = 0L
            _state.update { it.copy(notice = LiveNotice.STALL, playback = it.playback?.copy(token = ++token)) }
            return true
        }
        if (!decoderSwitchedForLine) {
            decoderSwitchedForLine = true
            startedAt = 0L
            _state.update {
                it.copy(notice = LiveNotice.SWITCH_DECODER, playback = it.playback?.copy(token = ++token, switchDecoder = true))
            }
            return true
        }
        val channel = st.channel ?: return false
        failedLines.add(st.playLine)
        val next = channel.urls.indices.firstOrNull { it != st.playLine && it !in failedLines && channel.urls[it].isNotBlank() }
        if (next != null) {
            val from = st.playLine + 1
            playLine(next)
            _state.update { it.copy(notice = "线路 $from 无法播放，已切到线路 ${next + 1}") }
            return true
        }
        stallRounds++
        if (stallRounds > MAX_STALL_ROUNDS) {
            _state.update { it.copy(notice = LiveNotice.FATAL) }
            return false
        }
        failedLines.clear()
        playLine(st.playLine)
        _state.update { it.copy(notice = LiveNotice.STALL) }
        return true
    }

    fun retry() {
        failedLines.clear()
        stallRounds = 0
        decoderSwitchedForLine = false
        _state.update { it.copy(notice = "") }
        val replay = _state.value.replay
        if (replay != null) playReplay(replay) else playLine(_state.value.playLine)
    }

    fun clearNotice() = _state.update { it.copy(notice = "") }

    fun toggleDarkLogo() {
        val entry = LiveConfigStore.current ?: return
        val next = !_state.value.darkLogo
        Hawk.put(darkLogoKey(entry.url, _state.value.variantIndex), next)
        _state.update { it.copy(darkLogo = next) }
    }

    // ---------------- 回看 ----------------

    fun replayUnsupportedReason(program: LiveEpgProgram): String {
        val st = _state.value
        val channel = st.channel ?: return "当前频道暂不支持回看"
        val url = channel.urls.getOrNull(st.playLine).orEmpty()
        if (!LiveCatchup.supported(url, channel.catchup, configCatchup)) return "当前频道暂不支持回看"
        if (program.isUpcoming()) return "节目尚未开始，暂时无法回看"
        return ""
    }

    fun playReplay(program: LiveEpgProgram): String? {
        val reason = replayUnsupportedReason(program)
        if (reason.isNotEmpty()) return reason
        val st = _state.value
        val channel = st.channel ?: return "当前频道暂不支持回看"
        val url = channel.urls.getOrNull(st.playLine).orEmpty()
        val replayUrl = LiveCatchup.build(url, program, channel.catchup, configCatchup)
            ?: return "生成回看地址失败"
        _state.update {
            it.copy(
                replay = program,
                notice = "",
                playback = LivePlayback(
                    token = ++token,
                    url = replayUrl,
                    headers = LiveRepository.playHeaders(channel, LiveConfigStore.current?.ua.orEmpty()),
                    title = channel.name,
                    replay = true,
                ),
            )
        }
        return null
    }

    fun resumeLive() {
        if (_state.value.replay == null) return
        failedLines.clear()
        stallRounds = 0
        playLine(_state.value.playLine)
    }

    // ---------------- 节目单 ----------------

    fun selectEpgDay(key: String) {
        if (key == _state.value.epgDay) return
        _state.update { it.copy(epgDay = key) }
    }

    private fun loadEpg(channel: LiveChannel, tagName: String) {
        epgJob?.cancel()
        if (LiveEpg.cached(channel) != null) {
            _state.update { it.copy(epgLoading = false) }
            return
        }
        _state.update { it.copy(epgLoading = true, programs = emptyList()) }
        epgJob = viewModelScope.launch {
            // 快速连续换台时不为每一台都发 EPG 请求
            delay(800)
            val programs = withContext(Dispatchers.IO) {
                LiveEpg.fetch(channel, tagName, LiveConfigStore.current?.epg.orEmpty())
            }
            if (_state.value.channel?.name != channel.name) return@launch
            _state.update { it.copy(epgLoading = false, programs = programs) }
        }
    }

    private fun rememberedLine(channel: LiveChannel?): Int {
        channel ?: return 0
        val saved = Hawk.get(KEY_LINE_PREFIX + channel.name, 0)
        return if (saved in channel.urls.indices) saved else 0
    }
}
