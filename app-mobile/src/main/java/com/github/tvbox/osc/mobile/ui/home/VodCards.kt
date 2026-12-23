package com.github.tvbox.osc.mobile.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.github.tvbox.osc.mobile.ui.theme.themedShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.github.tvbox.osc.mobile.data.VodItem
import com.github.tvbox.osc.mobile.ui.image.rememberPicModel
import com.github.tvbox.osc.mobile.ui.modern.ModernBannerCard
import com.github.tvbox.osc.mobile.ui.modern.ModernCompactCard
import com.github.tvbox.osc.mobile.ui.modern.ModernLargeCard
import com.github.tvbox.osc.mobile.ui.modern.ModernListCard
import com.github.tvbox.osc.mobile.ui.modern.ModernPosterCard
import com.github.tvbox.osc.mobile.ui.modern.ModernTextCard
import com.github.tvbox.osc.mobile.ui.theme.isModernUi

/** 海报比例，与 T4Style 的默认 ratio 一致 */
const val POSTER_RATIO = 0.75f

/** 列表卡片里海报的固定宽高 */
private val LIST_IMAGE_WIDTH = 88.dp
private val LIST_IMAGE_HEIGHT = 110.dp

/** 图片：加载中转圈，失败给个占位图标，图片为空直接占位 */
@Composable
fun VodImage(
    item: VodItem,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val scheme = MaterialTheme.colorScheme
    val placeholder: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                Icons.Rounded.Movie,
                contentDescription = null,
                tint = scheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(32.dp),
            )
        }
    }

    if (item.pic.isBlank()) {
        Box(modifier, contentAlignment = Alignment.Center) { placeholder() }
        return
    }

    SubcomposeAsyncImage(
        model = rememberPicModel(item.pic),
        contentDescription = item.name,
        contentScale = contentScale,
        modifier = modifier,
        loading = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = scheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
        error = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.BrokenImage,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(24.dp),
                )
            }
        },
    )
}

/** 海报网格卡片：年份角标 + 底部备注渐变；ratio/oval 由源声明的 style 决定 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PosterCard(
    item: VodItem,
    modifier: Modifier = Modifier,
    ratio: Float = POSTER_RATIO,
    oval: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    if (isModernUi()) {
        ModernPosterCard(item, modifier, ratio = ratio, oval = oval, onClick = onClick, onLongClick = onLongClick)
        return
    }
    val scheme = MaterialTheme.colorScheme
    val shape = if (oval) CircleShape else themedShape(8.dp)
    Column(
        modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(shape)
                .background(scheme.surfaceVariant),
        ) {
            VodImage(item, Modifier.fillMaxSize())
            if (item.yearText.isNotBlank() || item.year > 0) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0x8A000000))
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                ) {
                    Text(item.yearText.ifBlank { "${item.year}" }, color = Color.White, fontSize = 10.sp)
                }
            }
            if (item.note.isNotBlank()) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD000000))),
                        )
                        .padding(start = 6.dp, end = 6.dp, top = 12.dp, bottom = 4.dp),
                ) {
                    Text(
                        text = item.note,
                        color = Color.White,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.name,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 横向剧照卡片：16:9 大图 + 一行标题 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BannerCard(
    item: VodItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    if (isModernUi()) {
        ModernBannerCard(item, modifier, onClick = onClick, onLongClick = onLongClick)
        return
    }
    val scheme = MaterialTheme.colorScheme
    Column(modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(themedShape(12.dp))
                .background(scheme.surfaceContainerHighest.copy(alpha = 0.35f)),
        ) {
            VodImage(item, Modifier.fillMaxSize())
            if (item.yearText.isNotBlank() || item.year > 0) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xA6000000))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(item.yearText.ifBlank { "${item.year}" }, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (item.note.isNotBlank()) {
                Text(
                    text = item.note,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        shadow = Shadow(Color(0xB3000000), blurRadius = 6f, offset = Offset(0f, 1f)),
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 6.dp, bottom = 8.dp),
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = item.name,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 1.dp),
        )
    }
}

/** 图文列表卡片 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListCard(
    item: VodItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    if (isModernUi()) {
        ModernListCard(item, modifier, onClick = onClick, onLongClick = onLongClick)
        return
    }
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(themedShape(12.dp))
            .background(scheme.surfaceContainer)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(12.dp),
    ) {
        Row {
            Box(
                Modifier
                    .size(LIST_IMAGE_WIDTH, LIST_IMAGE_HEIGHT)
                    .clip(themedShape(8.dp))
                    .background(scheme.surfaceVariant),
            ) {
                VodImage(item, Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.yearText.isNotBlank() || item.year > 0) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = item.yearText.ifBlank { "${item.year}" },
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                    )
                }
                if (item.note.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(scheme.primaryContainer.copy(alpha = 0.5f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = item.note,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = scheme.primary,
                        )
                    }
                }
            }
        }
    }
}

/** 紧凑列表卡片：小图 + 标题 + 元信息 + 右侧备注 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CompactCard(
    item: VodItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    if (isModernUi()) {
        ModernCompactCard(item, modifier, onClick = onClick, onLongClick = onLongClick)
        return
    }
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(themedShape(12.dp))
            .background(scheme.surfaceContainerHigh)
            .border(0.8.dp, scheme.outlineVariant.copy(alpha = 0.45f), themedShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(themedShape(10.dp))
                    .background(scheme.surfaceVariant),
            ) {
                VodImage(item, Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = metaLine(item)
                if (meta.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = meta,
                        fontSize = 11.5.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (item.note.isNotBlank()) {
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(scheme.primaryContainer.copy(alpha = 0.7f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = item.note,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** 无图文字卡片 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TextListCard(
    item: VodItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    if (isModernUi()) {
        ModernTextCard(item, modifier, onClick = onClick, onLongClick = onLongClick)
        return
    }
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(themedShape(12.dp))
            .background(scheme.surfaceContainer.copy(alpha = 0.72f))
            .border(0.8.dp, scheme.outlineVariant.copy(alpha = 0.35f), themedShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(scheme.onSurfaceVariant.copy(alpha = 0.7f)),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = metaLine(item, separator = "  ·  ")
                if (meta.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = meta,
                        fontSize = 11.5.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (item.note.isNotBlank()) {
                Spacer(Modifier.width(10.dp))
                Text(
                    text = item.note,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(76.dp),
                )
            }
        }
    }
}

/** 宽幅卡片：16:9 大图 + 标题 + 播放入口 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LargeCard(
    item: VodItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    if (isModernUi()) {
        ModernLargeCard(item, modifier, onClick = onClick, onLongClick = onLongClick)
        return
    }
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxWidth()
            .clip(themedShape(16.dp))
            .background(scheme.surfaceContainer)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(scheme.surfaceVariant),
        ) {
            VodImage(item, Modifier.fillMaxSize())
            if (item.note.isNotBlank()) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xB3000000))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = item.note,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.yearText.isNotBlank() || item.year > 0) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.yearText.ifBlank { "${item.year}" },
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Rounded.PlayCircle,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

/** 卡片副标题：年份 + 类型 */
private fun metaLine(item: VodItem, separator: String = "  "): String {
    val parts = ArrayList<String>(2)
    if (item.yearText.isNotBlank()) parts.add(item.yearText) else if (item.year > 0) parts.add("${item.year}")
    if (item.type.isNotBlank()) parts.add(item.type)
    return parts.joinToString(separator)
}
