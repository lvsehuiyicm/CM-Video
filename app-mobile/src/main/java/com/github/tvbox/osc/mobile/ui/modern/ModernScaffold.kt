package com.github.tvbox.osc.mobile.ui.modern

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 二级页导航栏：左圆形返回钮，中间小标题随 [collapsed] 淡入（配合正文里的大标题，
 * iOS 大标题收起效果），右侧操作，收起后底部浮出发丝线。
 */
@Composable
fun ModernNavBar(
    title: String,
    onBack: () -> Unit,
    collapsed: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val palette = modernPalette()
    val titleAlpha by animateFloatAsState(if (collapsed) 1f else 0f, tween(180), label = "navTitle")
    Column(Modifier.fillMaxWidth().background(palette.canvas)) {
        Box(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(52.dp)
                .padding(horizontal = 10.dp),
        ) {
            ModernIconButton(
                ModernIcons.Back,
                "返回",
                onClick = onBack,
                modifier = Modifier.align(Alignment.CenterStart),
                iconSize = 18.dp,
            )
            Text(
                title,
                color = palette.label,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 96.dp)
                    .graphicsLayer { alpha = titleAlpha },
            )
            Row(
                Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = actions,
            )
        }
        Box(Modifier.graphicsLayer { alpha = titleAlpha }) { Hairline() }
    }
}

/** 页面大标题（34 粗体级别），可带一行副标题 */
@Composable
fun ModernLargeTitle(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    val palette = modernPalette()
    Column(modifier.padding(top = 4.dp, bottom = 10.dp)) {
        Text(
            title,
            color = palette.label,
            fontSize = ModernTokens.LargeTitle,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.6).sp,
            maxLines = 1,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, color = palette.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** 分组小标题 + 右侧文字操作 */
@Composable
fun ModernSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTint: androidx.compose.ui.graphics.Color? = null,
    action: String? = null,
    onAction: () -> Unit = {},
    trailing: (@Composable () -> Unit)? = null,
) {
    val palette = modernPalette()
    Row(modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = iconTint ?: palette.accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(title, color = palette.label, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null) {
            Text(
                action,
                color = palette.accent,
                fontSize = 15.sp,
                modifier = Modifier.modernClick(onClick = onAction).padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
        trailing?.invoke()
    }
}

/** 空/错误状态：圆底图标 + 标题 + 说明 + 操作 */
@Composable
fun ModernEmpty(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    actions: (@Composable () -> Unit)? = null,
) {
    val palette = modernPalette()
    Column(
        modifier.fillMaxWidth().padding(horizontal = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(76.dp).clip(CircleShape).background(palette.fill), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = palette.tertiary, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(title, color = palette.label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        if (!message.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(message, color = palette.secondary, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
        }
        if (actions != null) {
            Spacer(Modifier.height(20.dp))
            actions()
        }
    }
}

/** 匹配影视信息时的居中 HUD：黑玻璃方块 + 转圈 + 片名（iOS 系统 HUD） */
@Composable
fun ModernMatchingHud(name: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .width(176.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                .background(androidx.compose.ui.graphics.Color(0xE61C1C1E))
                .padding(horizontal = 16.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(
                color = androidx.compose.ui.graphics.Color.White,
                trackColor = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.18f),
                strokeWidth = 2.6.dp,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.height(14.dp))
            Text("正在匹配影视信息", color = androidx.compose.ui.graphics.Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                name,
                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.62f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

/** 居中的小转圈 */
@Composable
fun ModernSpinner(modifier: Modifier = Modifier.fillMaxSize(), size: androidx.compose.ui.unit.Dp = 26.dp) {
    val palette = modernPalette()
    Box(modifier, contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            color = palette.secondary,
            trackColor = palette.fill,
            strokeWidth = 2.4.dp,
            modifier = Modifier.size(size),
        )
    }
}
