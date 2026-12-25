@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.github.tvbox.osc.mobile.ui.home

import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.ui.modern.ModernIcons
import com.github.tvbox.osc.mobile.ui.wallpaper.wallpaperSurface

/** 顶栏高度，不含状态栏 */
val TopBarHeight = 56.dp

/** 当前接口名（左上角显示，点按切接口）。 */
fun currentApiName(): String {
    val url = com.orhanobut.hawk.Hawk.get(com.github.tvbox.osc.util.HawkConfig.API_URL, "") ?: ""
    val lines = com.orhanobut.hawk.Hawk.get(
        com.github.tvbox.osc.util.HawkConfig.API_LINE_LIST, ArrayList<String>(),
    ) ?: ArrayList()
    return lines.firstOrNull { com.github.tvbox.osc.util.HistoryHelper.getApiLineUrl(it) == url }
        ?.let { com.github.tvbox.osc.util.HistoryHelper.getApiLineName(it) }.orEmpty()
}

/** 顶栏：接口名 · 站源名（点按切接口、长按换站源）+ 推送/搜索/历史/收藏。 */
@Composable
fun HomeTopBar(
    sourceName: String,
    onLogoClick: () -> Unit,
    onTitleClick: () -> Unit,
    onSearch: () -> Unit,
    onPush: () -> Unit,
    onHistory: () -> Unit = {},
    onFavorite: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val floatingPush by HomePushPreferences.floating.collectAsStateWithLifecycle()
    Row(
        Modifier
            .fillMaxWidth()
            .background(wallpaperSurface(scheme.surface))
            .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
            .height(TopBarHeight)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .weight(1f)
                .combinedClickable(
                    onClick = onLogoClick,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onTitleClick()
                    },
                ),
            contentAlignment = Alignment.CenterStart,
        ) {
            val apiName = currentApiName()
            Text(
                text = when {
                    apiName.isNotBlank() && sourceName.isNotBlank() && apiName != sourceName -> "$apiName · $sourceName"
                    apiName.isNotBlank() -> apiName
                    else -> sourceName.ifBlank { "接口" }
                },
                style = MaterialTheme.typography.titleMedium,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.basicMarquee(velocity = 30.dp),
            )
        }
        if (!floatingPush) {
        Icon(
            ModernIcons.Push,
            contentDescription = "推送",
            tint = scheme.onSurfaceVariant,
            modifier = Modifier
                .size(24.dp)
                .clickable(onClick = onPush),
        )
        Spacer(Modifier.width(16.dp))
        }
        Icon(
            Icons.Rounded.Search,
            contentDescription = "搜索",
            tint = scheme.onSurfaceVariant,
            modifier = Modifier
                .size(24.dp)
                .clickable(onClick = onSearch),
        )
        Spacer(Modifier.width(16.dp))
        Icon(
            Icons.Outlined.History,
            contentDescription = "播放历史",
            tint = scheme.onSurfaceVariant,
            modifier = Modifier
                .size(24.dp)
                .clickable(onClick = onHistory),
        )
        Spacer(Modifier.width(16.dp))
        Icon(
            Icons.Outlined.FavoriteBorder,
            contentDescription = "我的收藏",
            tint = scheme.onSurfaceVariant,
            modifier = Modifier
                .size(24.dp)
                .clickable(onClick = onFavorite),
        )
        Spacer(Modifier.width(4.dp))
    }
}

/** 分类栏右侧的图标按钮，保持 24x32 的点击区 */
@Composable
fun BarIcon(
    icon: ImageVector,
    contentDescription: String?,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    size: Dp = 20.dp,
) {
    Box(
        Modifier
            .size(width = 24.dp, height = 32.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(size))
    }
}
