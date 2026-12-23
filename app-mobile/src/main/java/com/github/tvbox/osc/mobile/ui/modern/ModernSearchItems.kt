package com.github.tvbox.osc.mobile.ui.modern

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.data.TrendingItem

/** 热搜四种视图：0 网格 / 1 列表 / 2 紧凑 / 3 仅标题，全部带名次 */
@Composable
internal fun TrendingItems(items: List<TrendingItem>, viewMode: Int, columns: Int, onOpen: (TrendingItem) -> Unit) {
    val palette = modernPalette()
    when (viewMode) {
        0 -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items.withIndex().chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { (index, item) ->
                        Column(Modifier.weight(1f).modernClick(pressed = 0.96f) { onOpen(item) }) {
                            val shape = RoundedCornerShape(ModernTokens.PosterRadius)
                            Box(Modifier.fillMaxWidth().aspectRatio(0.75f).clip(shape).border(0.6.dp, palette.separator, shape)) {
                                ModernPoster(item.cover, item.title, Modifier.fillMaxSize())
                                RankBadge(index, Modifier.align(Alignment.TopStart))
                            }
                            Text(item.title, color = palette.label, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 7.dp, start = 2.dp))
                            if (item.pv.isNotEmpty()) {
                                Text(item.pv, color = palette.secondary, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(start = 2.dp, top = 1.dp))
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        else -> ModernGroup {
            items.forEachIndexed { index, item ->
                TrendingRow(index, item, viewMode, divider = index != items.lastIndex) { onOpen(item) }
            }
        }
    }
}

@Composable
private fun TrendingRow(index: Int, item: TrendingItem, viewMode: Int, divider: Boolean, onClick: () -> Unit) {
    val palette = modernPalette()
    val cover: Pair<Dp, Dp>? = when (viewMode) {
        1 -> 64.dp to 86.dp
        2 -> 40.dp to 54.dp
        else -> null
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .rowClick(onClick = onClick)
                .padding(start = 12.dp, end = 14.dp, top = if (cover != null) 10.dp else 13.dp, bottom = if (cover != null) 10.dp else 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RankNumber(index, Modifier.width(30.dp))
            if (cover != null) {
                ModernPoster(item.cover, item.title, Modifier.size(cover.first, cover.second).clip(RoundedCornerShape(8.dp)), iconSize = 18.dp)
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(item.title, color = palette.label, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = if (viewMode == 1) 2 else 1, overflow = TextOverflow.Ellipsis)
                if (viewMode == 1 && item.comment.isNotEmpty()) {
                    Text(item.comment, color = palette.secondary, fontSize = 12.5.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                }
                if (viewMode == 1 && item.upinfo.isNotEmpty()) {
                    Text(item.upinfo, color = palette.accent, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
                }
                if (viewMode != 3 && item.pv.isNotEmpty()) {
                    Text(item.pv, color = palette.tertiary, fontSize = 11.5.sp, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
                }
            }
            if (viewMode == 3 && item.pv.isNotEmpty()) {
                Text(item.pv, color = palette.tertiary, fontSize = 12.sp, maxLines = 1, modifier = Modifier.widthIn(max = 110.dp).padding(start = 8.dp))
            }
        }
        if (divider) Hairline(start = 42.dp)
    }
}

/** 列表里的名次：前三名金银铜粗斜体，其余次要色 */
@Composable
internal fun RankNumber(index: Int, modifier: Modifier = Modifier) {
    val palette = modernPalette()
    Text(
        "${index + 1}",
        color = ModernRankColors.getOrNull(index) ?: palette.tertiary,
        fontSize = if (index < 3) 18.sp else 15.sp,
        fontWeight = if (index < 3) FontWeight.Black else FontWeight.SemiBold,
        style = TextStyle(fontStyle = if (index < 3) FontStyle.Italic else FontStyle.Normal, fontFeatureSettings = "tnum"),
        modifier = modifier,
    )
}

/** 海报左上角的名次角标 */
@Composable
private fun RankBadge(index: Int, modifier: Modifier) {
    val color = ModernRankColors.getOrNull(index) ?: Color.Black.copy(alpha = 0.55f)
    Box(
        modifier
            .clip(RoundedCornerShape(topStart = ModernTokens.PosterRadius, bottomEnd = 10.dp))
            .background(color)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text("${index + 1}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, style = TextStyle(fontFeatureSettings = "tnum"))
    }
}

/** 小号进行中胶囊：转圈 + 文字 */
@Composable
internal fun ModernMatchingPill(text: String) {
    val palette = modernPalette()
    Row(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (palette.glass) palette.card else androidx.compose.material3.MaterialTheme.colorScheme.surface)
            .border(0.6.dp, palette.separator, RoundedCornerShape(999.dp))
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(color = palette.secondary, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}
