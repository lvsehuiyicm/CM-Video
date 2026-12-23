package com.github.tvbox.osc.mobile.ui.modern

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.data.VodItem
import com.github.tvbox.osc.mobile.ui.theme.themedShape

/** 海报卡：圆角海报 + 底部渐变里的备注 + 右上年份玻璃角标 + 下方片名 */
@Composable
fun ModernPosterCard(
    item: VodItem,
    modifier: Modifier = Modifier,
    ratio: Float = 0.75f,
    oval: Boolean = false,
    caption: String? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val palette = modernPalette()
    val shape = if (oval) CircleShape else themedShape(ModernTokens.PosterRadius)
    Column(modifier.modernClick(pressed = 0.965f, onLongClick = onLongClick, onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(shape)
                .border(0.6.dp, palette.separator, shape),
        ) {
            ModernPoster(item.pic, item.name, Modifier.fillMaxSize())
            val year = item.yearText.ifBlank { if (item.year > 0) "${item.year}" else "" }
            if (year.isNotBlank() && !oval) {
                PosterCornerLabel(year, Modifier.align(Alignment.TopEnd))
            }
            if (item.isFolder && !oval) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp)
                        .size(22.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(palette.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(ModernIcons.Folder, contentDescription = "文件夹", tint = palette.onAccent, modifier = Modifier.size(14.dp))
                }
            }
            if (item.note.isNotBlank() && !oval) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                        .padding(start = 7.dp, end = 7.dp, top = 18.dp, bottom = 5.dp),
                ) {
                    Text(
                        stripTags(item.note),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            stripTags(item.name),
            color = palette.label,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        // 传了 caption 的列表（搜索「全部」页的站源名）每张都占这一行，哪怕某张为空，同一行卡片底边对齐
        val sub = caption ?: if (oval) stripTags(item.note) else null
        if (sub != null) {
            Text(
                sub,
                color = palette.secondary,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 1.dp),
            )
        }
    }
}

/** 横向剧照卡：16:9 + 备注浮在左下 + 片名年份 */
@Composable
fun ModernBannerCard(item: VodItem, modifier: Modifier = Modifier, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    val palette = modernPalette()
    val shape = themedShape(14.dp)
    Column(modifier.modernClick(pressed = 0.97f, onLongClick = onLongClick, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).border(0.6.dp, palette.separator, shape)) {
            ModernPoster(item.pic, item.name, Modifier.fillMaxSize())
            if (item.note.isNotBlank()) {
                PosterCornerLabel(stripTags(item.note), Modifier.align(Alignment.TopEnd))
            }
        }
        Row(Modifier.padding(start = 2.dp, end = 2.dp, top = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stripTags(item.name),
                color = palette.label,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            val year = item.yearText.ifBlank { if (item.year > 0) "${item.year}" else "" }
            if (year.isNotBlank()) {
                Text("  $year", color = palette.secondary, fontSize = 12.sp, maxLines = 1)
            }
        }
    }
}

/**
 * 海报右上角的年份/标签：不画色块，只在角上铺一层从角落散开的柔和暗渐变，
 * 白字带轻投影、等宽数字，压在任何海报上都清楚但不抢画面。
 */
@Composable
fun PosterCornerLabel(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(width = 76.dp, height = 40.dp)
            .drawBehind {
                // 圆心放在右上角，半径取宽度，暗部只在角落
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.42f), Color.Transparent),
                        center = androidx.compose.ui.geometry.Offset(size.width, 0f),
                        radius = size.width,
                    ),
                )
            },
        contentAlignment = Alignment.TopEnd,
    ) {
        Text(
            text,
            color = Color.White,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.2.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = androidx.compose.ui.text.TextStyle(
                fontFeatureSettings = "tnum",
                shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.55f), blurRadius = 6f),
            ),
            modifier = Modifier.padding(top = 6.dp, end = 7.dp).widthIn(max = 70.dp),
        )
    }
}

/** 海报上的小标签（站源名等）：半透明暗底 + 细白边，字号与年份角标一致 */
@Composable
fun PosterBadge(text: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(5.dp)
    Text(
        text,
        color = Color.White,
        fontSize = 10.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .widthIn(max = 96.dp)
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.36f))
            .border(0.5.dp, Color.White.copy(alpha = 0.22f), shape)
            .padding(horizontal = 5.dp, vertical = 1.5.dp),
    )
}

/** 片名/备注里常带 HTML 标签 */
fun stripTags(text: String): String = text.replace(Regex("<[^>]*>"), "")
