package com.github.tvbox.osc.mobile.ui.modern

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.data.VodItem
import com.github.tvbox.osc.mobile.ui.theme.themedShape

/** 年份 · 类型 · 地区 */
internal fun modernMeta(item: VodItem): String = listOfNotNull(
    item.yearText.ifBlank { if (item.year > 0) "${item.year}" else "" }.takeIf { it.isNotBlank() },
    item.type.takeIf { it.isNotBlank() },
    item.area.takeIf { it.isNotBlank() },
).joinToString(" · ")

/** 图文列表卡：竖海报 + 两行片名 + 元信息 + 备注胶囊 */
@Composable
fun ModernListCard(item: VodItem, modifier: Modifier = Modifier, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    val palette = modernPalette()
    Row(
        modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .modernClick(pressed = 0.98f, onLongClick = onLongClick, onClick = onClick)
            .clip(themedShape(ModernTokens.CardRadius))
            .background(palette.card)
            .padding(10.dp),
    ) {
        ModernPoster(item.pic, item.name, Modifier.size(width = 78.dp, height = 104.dp).clip(themedShape(10.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).heightIn(min = 104.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text(stripTags(item.name), color = palette.label, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val meta = modernMeta(item)
                if (meta.isNotBlank()) {
                    Text(meta, color = palette.secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                }
            }
            if (item.note.isNotBlank()) {
                AccentPill(stripTags(item.note), Modifier.padding(top = 6.dp))
            }
        }
    }
}

/** 紧凑列表卡：方形小图 + 片名/元信息 + 右侧备注 */
@Composable
fun ModernCompactCard(item: VodItem, modifier: Modifier = Modifier, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    val palette = modernPalette()
    Row(
        modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .modernClick(pressed = 0.98f, onLongClick = onLongClick, onClick = onClick)
            .clip(themedShape(14.dp))
            .background(palette.card)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModernPoster(item.pic, item.name, Modifier.size(48.dp).clip(themedShape(10.dp)), iconSize = 20.dp)
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(stripTags(item.name), color = palette.label, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = modernMeta(item)
            if (meta.isNotBlank()) {
                Text(meta, color = palette.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (item.note.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            AccentPill(stripTags(item.note), Modifier.widthIn(max = 110.dp))
        }
    }
}

/** 无图文字行：片名 + 元信息 + 备注 + 箭头 */
@Composable
fun ModernTextCard(item: VodItem, modifier: Modifier = Modifier, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    val palette = modernPalette()
    Row(
        modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .modernClick(pressed = 0.985f, onLongClick = onLongClick, onClick = onClick)
            .clip(themedShape(12.dp))
            .background(palette.card)
            .padding(start = 14.dp, end = 10.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stripTags(item.name), color = palette.label, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = modernMeta(item)
            if (meta.isNotBlank()) {
                Text(meta, color = palette.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (item.note.isNotBlank()) {
            Text(
                stripTags(item.note),
                color = palette.secondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 96.dp).padding(start = 8.dp),
            )
        }
        Icon(ModernIcons.ChevronRight, contentDescription = null, tint = palette.tertiary, modifier = Modifier.padding(start = 4.dp).size(14.dp))
    }
}

/** 宽幅卡片：大图 + 底部渐变里白字片名 + 右下玻璃播放钮 */
@Composable
fun ModernLargeCard(item: VodItem, modifier: Modifier = Modifier, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    val palette = modernPalette()
    val shape = themedShape(18.dp)
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .modernClick(pressed = 0.98f, onLongClick = onLongClick, onClick = onClick)
            .clip(shape)
            .border(0.6.dp, palette.separator, shape),
    ) {
        ModernPoster(item.pic, item.name, Modifier.fillMaxSize(), iconSize = 40.dp)
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f))),
        )
        if (item.note.isNotBlank()) {
            PosterCornerLabel(stripTags(item.note), Modifier.align(Alignment.TopEnd))
        }
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 14.dp, end = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stripTags(item.name), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val meta = modernMeta(item)
                if (meta.isNotBlank()) {
                    Text(meta, color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
                }
            }
            Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                Icon(ModernIcons.Play, contentDescription = "播放", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** 强调色淡底胶囊（备注、更新到第几集） */
@Composable
fun AccentPill(text: String, modifier: Modifier = Modifier) {
    val palette = modernPalette()
    Text(
        text,
        color = palette.accent,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(palette.accentSoft)
            .padding(horizontal = 9.dp, vertical = 3.dp),
    )
}
