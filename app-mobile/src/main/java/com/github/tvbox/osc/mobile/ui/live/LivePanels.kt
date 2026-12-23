package com.github.tvbox.osc.mobile.ui.live

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.IconButton
import com.github.tvbox.osc.mobile.data.live.FAVORITES_GROUP
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.tvbox.osc.mobile.data.live.LiveEpgDay
import com.github.tvbox.osc.mobile.data.live.LiveEpgDays
import com.github.tvbox.osc.mobile.data.live.LiveEpgProgram
import com.github.tvbox.osc.mobile.data.live.LiveUiState
import com.github.tvbox.osc.mobile.ui.wallpaper.WallpaperStore
import com.github.tvbox.osc.mobile.ui.wallpaper.isActive
import com.github.tvbox.osc.mobile.ui.wallpaper.useLightText
import java.util.Date

/** 列表配色：竖屏走 App 主题，全屏抽屉走暗色 */
data class LivePalette(
    val surface: Color,
    val rail: Color,
    val card: Color,
    val selected: Color,
    val accent: Color,
    val onAccent: Color,
    val text: Color,
    val textSub: Color,
    val textHint: Color,
    val line: Color,
)

@Composable
fun themePalette(): LivePalette {
    val s = MaterialTheme.colorScheme
    val wallpaper by WallpaperStore.state.collectAsStateWithLifecycle()
    val wallpaperActive = wallpaper.isActive
    val railTint = when {
        !wallpaperActive -> s.surfaceVariant.copy(alpha = 0.55f)
        else -> Color.Transparent
    }
    val selectionTint = when {
        !wallpaperActive -> s.primary.copy(alpha = 0.10f)
        wallpaper.useLightText -> Color.White.copy(alpha = 0.16f)
        else -> Color.Black.copy(alpha = 0.12f)
    }
    return LivePalette(
        surface = if (wallpaperActive) Color.Transparent else s.surface,
        rail = railTint,
        card = s.surfaceVariant.copy(alpha = 0.6f),
        selected = selectionTint,
        accent = s.primary,
        onAccent = s.onPrimary,
        text = s.onSurface,
        textSub = s.onSurfaceVariant,
        textHint = s.outline,
        line = s.outlineVariant.copy(alpha = 0.6f),
    )
}

/** 全屏抽屉配色；关闭主题里的「保留模块品牌色」后蓝色强调换成主题强调色 */
val DarkPalette: LivePalette
    @Composable
    @androidx.compose.runtime.ReadOnlyComposable
    get() = LiveDarkBase.let { base ->
        if (com.github.tvbox.osc.mobile.ui.theme.LocalThemeConfig.current.brandColors) base
        else {
            val tones = com.github.tvbox.osc.mobile.ui.theme.LocalAccentTones.current
            base.copy(selected = tones.dark.copy(alpha = 0.16f), accent = tones.dark, onAccent = tones.onDark)
        }
    }

private val LiveDarkBase = LivePalette(
    surface = Color.Transparent,
    rail = Color.White.copy(alpha = 0.04f),
    card = Color.White.copy(alpha = 0.06f),
    selected = LiveDark.Accent.copy(alpha = 0.16f),
    accent = LiveDark.Accent,
    onAccent = Color(0xFF0B1220),
    text = LiveDark.Text,
    textSub = LiveDark.TextSub,
    textHint = LiveDark.TextHint,
    line = LiveDark.Line,
)

// ---------------------------------------------------------------- 分组 + 频道

/**
 * 分组侧栏 + 频道列表（竖屏主页面与全屏抽屉共用）。
 * 浏览分组与播放分组分离：点分组只换列表，点频道才换台。
 */
@Composable
fun ChannelBrowser(
    state: LiveUiState,
    palette: LivePalette,
    onBrowseGroup: (Int) -> Unit,
    onSelectChannel: (Int, Int) -> Unit,
    onToggleFavorite: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    railWidth: Dp = 92.dp,
    bottomPadding: Dp = 12.dp,
    dense: Boolean = false,
) {
    Row(modifier) {
        GroupRail(state, palette, onBrowseGroup, Modifier.width(railWidth).fillMaxHeight(), bottomPadding)
        Box(Modifier.weight(1f).fillMaxHeight()) {
            if (state.browseLocked) {
                LockedHint(palette, onUnlock = { onBrowseGroup(state.browseGroup) })
            } else {
                ChannelList(state, palette, onSelectChannel, onToggleFavorite, bottomPadding, dense)
            }
        }
    }
}

@Composable
private fun GroupRail(
    state: LiveUiState,
    palette: LivePalette,
    onBrowseGroup: (Int) -> Unit,
    modifier: Modifier,
    bottomPadding: Dp,
) {
    val listState = rememberLazyListState()
    com.github.tvbox.osc.mobile.ui.adaptive.NavigationScrollToTop(listState)
    LaunchedEffect(state.groups) {
        if (state.browseGroup > 2) listState.scrollToItem((state.browseGroup - 2).coerceAtLeast(0))
    }
    LazyColumn(
        modifier.background(palette.rail),
        state = listState,
        contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding),
    ) {
        item(key = "favorite-channels") {
            Box(Modifier.fillMaxWidth().height(46.dp).clickable { onBrowseGroup(FAVORITES_GROUP) }, contentAlignment = Alignment.Center) {
                Text("我的收藏", color = if (state.browseGroup == FAVORITES_GROUP) palette.accent else palette.textSub, fontSize = 13.sp)
            }
        }
        itemsIndexed(state.groups, key = { i, g -> "$i:${g.name}" }) { index, group ->
            val selected = index == state.browseGroup
            val playing = index == state.playGroup
            val bg by animateColorAsState(if (selected) palette.surface.takeIf { it.alpha > 0f } ?: palette.selected else Color.Transparent, label = "rail")
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .background(bg)
                    .clickable { onBrowseGroup(index) },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .width(3.dp)
                            .height(18.dp)
                            .clip(RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp))
                            .background(palette.accent),
                    )
                }
                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = group.name,
                        color = when {
                            selected -> palette.text
                            playing -> palette.accent
                            else -> palette.textSub
                        },
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        lineHeight = 16.sp,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (state.isLocked(index)) {
                        Spacer(Modifier.width(2.dp))
                        Icon(Icons.Rounded.Lock, null, tint = palette.textHint, modifier = Modifier.size(11.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelList(
    state: LiveUiState,
    palette: LivePalette,
    onSelectChannel: (Int, Int) -> Unit,
    onToggleFavorite: (Int, Int) -> Unit,
    bottomPadding: Dp,
    dense: Boolean,
) {
    val browsingFavorites = state.browseGroup == FAVORITES_GROUP
    val favorites = remember(browsingFavorites, state.groups, state.unlocked, state.favoriteKeys) {
        if (browsingFavorites) state.favoriteChannels() else emptyList()
    }
    val channelCount = if (browsingFavorites) favorites.size else state.browsing?.channels?.size ?: 0
    if (channelCount == 0) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(if (browsingFavorites) "点击频道右侧的爱心即可收藏" else "当前分组暂无频道", color = palette.textHint, fontSize = 13.sp)
        }
        return
    }
    val listState = rememberLazyListState()
    com.github.tvbox.osc.mobile.ui.adaptive.NavigationScrollToTop(listState)
    val playingHere = state.browseGroup == state.playGroup
    LaunchedEffect(state.browseGroup, state.groups) {
        val target = if (playingHere) state.playChannel else 0
        listState.scrollToItem((target - 2).coerceAtLeast(0))
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 6.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(channelCount, key = { i ->
            if (browsingFavorites) "fav:${favorites[i].first}:${favorites[i].second}" else "${state.browseGroup}:$i"
        }) { row ->
            val group = if (browsingFavorites) favorites[row].first else state.browseGroup
            val index = if (browsingFavorites) favorites[row].second else row
            val channel = state.groups[group].channels[index]
            val current = group == state.playGroup && index == state.playChannel
            val bg by animateColorAsState(if (current) palette.selected else Color.Transparent, label = "ch")
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(bg)
                    .clickable { onSelectChannel(group, index) }
                    .padding(horizontal = 8.dp, vertical = if (dense) 6.dp else 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChannelLogo(
                    url = if (current) state.logo.ifBlank { channel.logo } else channel.logo,
                    name = channel.name,
                    height = if (dense) 28.dp else 32.dp,
                    dark = state.darkLogo,
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (channel.numberLabel.isNotEmpty()) {
                            Text(
                                channel.numberLabel,
                                color = if (current) palette.accent else palette.textHint,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            channel.name,
                            color = if (current) palette.accent else palette.text,
                            fontSize = 13.5.sp,
                            letterSpacing = (-0.2).sp,
                            fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (channel.urls.size > 1) {
                            Spacer(Modifier.width(4.dp))
                            TinyTag("${channel.urls.size}线", palette.textHint)
                        }
                        if (channel.catchup != null) {
                            Spacer(Modifier.width(4.dp))
                            TinyTag("回看", palette.accent)
                        }
                    }
                    val sub = if (current) state.currentProgram()?.title.orEmpty() else ""
                    if (sub.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            sub,
                            color = palette.textSub,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (current) {
                    Spacer(Modifier.width(6.dp))
                    PlayingBars(palette.accent)
                }
                val favorite = state.favoriteKey(group, index) in state.favoriteKeys
                IconButton(onClick = { onToggleFavorite(group, index) }, modifier = Modifier.size(36.dp)) {
                    Icon(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        if (favorite) "取消收藏${channel.name}" else "收藏${channel.name}",
                        tint = if (favorite) palette.accent else palette.textHint, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun LockedHint(palette: LivePalette, onUnlock: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.Lock, null, tint = palette.textHint, modifier = Modifier.size(30.dp))
        Spacer(Modifier.height(10.dp))
        Text("该分组已加密", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text("输入密码后查看频道", color = palette.textHint, fontSize = 12.sp)
        Spacer(Modifier.height(14.dp))
        Text(
            "输入密码",
            color = palette.onAccent,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(palette.accent)
                .clickable(onClick = onUnlock)
                .padding(horizontal = 18.dp, vertical = 8.dp),
        )
    }
}

// ---------------------------------------------------------------- 线路

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LineList(
    state: LiveUiState,
    palette: LivePalette,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val channel = state.channel
    if (channel == null || channel.urls.isEmpty()) {
        Box(modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
            Text("当前频道暂无可切换线路", color = palette.textHint, fontSize = 13.sp)
        }
        return
    }
    LazyColumn(
        modifier,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(channel.urls) { index, url ->
            val current = index == state.playLine
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (current) palette.selected else palette.card)
                    .then(if (current) Modifier.border(1.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp)) else Modifier)
                    .clickable { onSelect(index) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (current) palette.accent else palette.line),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "${index + 1}",
                        color = if (current) palette.onAccent else palette.textSub,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        channel.lineNames.getOrNull(index).orEmpty().ifBlank { "线路 ${index + 1}" },
                        color = if (current) palette.accent else palette.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(lineHost(url), color = palette.textHint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (current) Icon(Icons.Rounded.CheckCircle, null, tint = palette.accent, modifier = Modifier.size(18.dp))
            }
        }
    }
}

private fun lineHost(url: String): String {
    val scheme = url.substringBefore("://", "")
    val host = url.substringAfter("://").substringBefore('/').substringBefore('?')
    val ext = url.substringBefore('?').substringAfterLast('.', "").takeIf { it.length in 2..5 }?.uppercase()
    return listOfNotNull(scheme.uppercase().takeIf { it.isNotEmpty() }, host.takeIf { it.isNotEmpty() }, ext).joinToString(" · ")
}

// ---------------------------------------------------------------- 节目单

/**
 * 时间轴节目单：顶部按天切换（今天 / 昨天 / 具体日期），
 * 左侧状态色条 + 时间列 + 标题，当前节目带进度；
 * 支持回看时已结束节目可点。
 */
@Composable
fun ProgramList(
    state: LiveUiState,
    palette: LivePalette,
    replayReason: (LiveEpgProgram) -> String,
    onReplay: (LiveEpgProgram) -> Unit,
    onResumeLive: () -> Unit,
    onSelectDay: (String) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 8.dp,
) {
    val programs = state.programs
    if (programs.isEmpty()) {
        Box(modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
            if (state.epgLoading) {
                CircularProgressIndicator(Modifier.size(26.dp), color = palette.accent, strokeWidth = 2.4.dp)
            } else {
                Text("当前线路暂无可展示的节目单", color = palette.textHint, fontSize = 13.sp)
            }
        }
        return
    }
    val today = remember(programs) { Date() }
    val days = remember(programs) { LiveEpgDays.groups(programs) }
    // 没选过、或选中的那天这个频道没节目，就先看最新的一天
    val selected = state.epgDay.takeIf { key -> days.any { it.key == key } }
        ?: days.firstOrNull()?.key
        ?: LiveEpgDays.key(today)

    Column(modifier.fillMaxSize()) {
        DayBar(days, selected, today, palette, onSelect = onSelectDay)
        ProgramTimeline(
            day = days.first { it.key == selected },
            today = today,
            state = state,
            palette = palette,
            replayReason = replayReason,
            onReplay = onReplay,
            onResumeLive = onResumeLive,
            bottomPadding = bottomPadding,
        )
    }
}

@Composable
private fun DayBar(
    days: List<LiveEpgDay>,
    selected: String,
    today: Date,
    palette: LivePalette,
    onSelect: (String) -> Unit,
) {
    LazyRow(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(days, key = { it.key }) { day ->
            OptionChip(LiveEpgDays.label(day.key, today), day.key == selected, palette) { onSelect(day.key) }
        }
    }
}

@Composable
private fun ProgramTimeline(
    day: LiveEpgDay,
    today: Date,
    state: LiveUiState,
    palette: LivePalette,
    replayReason: (LiveEpgProgram) -> String,
    onReplay: (LiveEpgProgram) -> Unit,
    onResumeLive: () -> Unit,
    bottomPadding: Dp,
) {
    val programs = day.programs
    val listState = rememberLazyListState()
    com.github.tvbox.osc.mobile.ui.adaptive.NavigationScrollToTop(listState)
    val target = remember(day.key, programs, state.replay) {
        when {
            day.key != LiveEpgDays.key(today) -> 0
            state.replay != null -> programs.indexOfFirst { it == state.replay }.coerceAtLeast(0)
            else -> programs.indexOfFirst { it.isCurrent(today) }.takeIf { it >= 0 }
                ?: programs.indexOfFirst { it.isUpcoming(today) }.takeIf { it >= 0 }
                ?: programs.lastIndex.coerceAtLeast(0)
        }
    }
    LaunchedEffect(day.key, target) { listState.scrollToItem((target - 2).coerceAtLeast(0)) }
    LazyColumn(
        Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(programs) { _, program ->
            ProgramRow(state, program, today, palette, replayReason, onReplay, onResumeLive)
        }
    }
}

@Composable
private fun ProgramRow(
    state: LiveUiState,
    program: LiveEpgProgram,
    now: Date,
    palette: LivePalette,
    replayReason: (LiveEpgProgram) -> String,
    onReplay: (LiveEpgProgram) -> Unit,
    onResumeLive: () -> Unit,
) {
    val current = program.isCurrent(now)
    val upcoming = program.isUpcoming(now)
    val replaying = state.replay == program
    val canReplay = state.supportsCatchup && replayReason(program).isEmpty()
    val barColor = when {
        replaying || current -> palette.accent
        upcoming -> palette.textHint.copy(alpha = 0.5f)
        else -> palette.textHint
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    replaying -> palette.selected
                    current -> palette.selected.copy(alpha = palette.selected.alpha * 0.7f)
                    else -> Color.Transparent
                },
            )
            .clickable(enabled = canReplay || (current && state.replay != null)) {
                if (current && state.replay != null && !canReplay) onResumeLive() else onReplay(program)
            }
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(34.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(barColor),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.width(78.dp)) {
            Text(
                LiveEpgProgram.hourMinute(program.start),
                color = if (current || replaying) palette.accent else if (upcoming) palette.text else palette.textSub,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                when {
                    replaying -> "回看中"
                    current -> "直播中"
                    upcoming -> "即将播出"
                    else -> "已结束"
                },
                color = if (current || replaying) palette.accent else palette.textHint,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                program.title,
                color = if (upcoming) palette.text else if (current || replaying) palette.text else palette.textSub,
                fontSize = 14.sp,
                fontWeight = if (current || replaying) FontWeight.Bold else FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (current) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { program.progress(now) },
                    modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                    color = palette.accent,
                    trackColor = palette.line,
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }
        }
        if (state.supportsCatchup) {
            Spacer(Modifier.width(8.dp))
            val label = when {
                replaying -> "回看中"
                current && canReplay -> "从头看"
                canReplay -> "回看"
                upcoming -> "未开播"
                else -> ""
            }
            if (label.isNotEmpty()) {
                Text(
                    label,
                    color = if (canReplay || replaying) palette.accent else palette.textHint,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .border(0.8.dp, (if (canReplay || replaying) palette.accent else palette.textHint).copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 播放设置

data class LiveSettingsModel(
    val scale: Int,
    val decoder: Int,
    val timeout: Int,
    val speed: Float,
    val showSpeed: Boolean,
    val url: String,
)

private val LiveSpeeds = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

/**
 * 播放设置：每项一张卡片，选项用等宽分段控件铺满一行，不再换行堆按钮。
 * 竖屏底部弹层和全屏右侧抽屉共用，配色由 [palette] 决定。
 */
@Composable
fun LiveSettingsContent(
    model: LiveSettingsModel,
    palette: LivePalette,
    onScale: (Int) -> Unit,
    onDecoder: (Int) -> Unit,
    onTimeout: (Int) -> Unit,
    onSpeed: (Float) -> Unit,
    onCopyUrl: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingCard("画面比例", LiveScaleLabels[model.scale.coerceIn(0, LiveScaleLabels.lastIndex)], palette) {
            Segmented(LiveScaleLabels, model.scale, palette, onScale)
        }
        SettingCard("解码方式", LiveDecoderLabels[model.decoder.coerceIn(0, LiveDecoderLabels.lastIndex)], palette, hint = "画面卡顿或黑屏时换一个试试") {
            Segmented(LiveDecoderLabels, model.decoder, palette, onDecoder)
        }
        SettingCard("超时换源", LiveTimeoutLabels[model.timeout.coerceIn(0, LiveTimeoutLabels.lastIndex)], palette, hint = "连接超过这个时间自动切下一条线路") {
            Segmented(LiveTimeoutLabels, model.timeout, palette, onTimeout)
        }
        if (model.showSpeed) {
            SettingCard("播放倍速", formatSpeed(model.speed), palette) {
                Segmented(LiveSpeeds.map(::formatSpeed), LiveSpeeds.indexOf(model.speed), palette) { onSpeed(LiveSpeeds[it]) }
            }
        }
        if (model.url.isNotBlank()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.card)
                    .clickable(onClick = onCopyUrl)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("播放地址", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(3.dp))
                    Text(model.url, color = palette.textHint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    "复制",
                    color = palette.accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.accent.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun SettingCard(
    title: String,
    value: String,
    palette: LivePalette,
    hint: String = "",
    content: @Composable () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.card)
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(value, color = palette.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        if (hint.isNotEmpty()) {
            Spacer(Modifier.height(2.dp))
            Text(hint, color = palette.textHint, fontSize = 11.sp)
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

/** 等宽分段选择：选中项是浮起的白块，其余平铺在浅底上（iOS 分段控件风格） */
@Composable
private fun Segmented(labels: List<String>, selected: Int, palette: LivePalette, onSelect: (Int) -> Unit) {
    val dark = palette.surface == Color.Transparent
    Row(
        Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (dark) Color.White.copy(alpha = 0.06f) else palette.line.copy(alpha = 0.55f))
            .padding(3.dp),
    ) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            val bg by animateColorAsState(
                when {
                    !on -> Color.Transparent
                    dark -> palette.accent.copy(alpha = 0.9f)
                    else -> palette.surface
                },
                label = "seg",
            )
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .background(bg)
                    .clickable { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = when {
                        on && dark -> palette.onAccent
                        on -> palette.accent
                        else -> palette.textSub
                    },
                    fontSize = 12.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun OptionChip(label: String, selected: Boolean, palette: LivePalette, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) palette.onAccent else palette.text,
        fontSize = 13.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) palette.accent else palette.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

internal fun formatSpeed(v: Float): String =
    (if (v == v.toInt().toFloat()) v.toInt().toString() else v.toString().trimEnd('0')) + "x"
