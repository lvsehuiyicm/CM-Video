package com.github.tvbox.osc.mobile.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.github.tvbox.osc.mobile.ui.anim.AppMotion
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.res.Configuration
import com.github.tvbox.osc.mobile.ui.theme.isModernUi
import kotlinx.coroutines.delay

/** 面板与页面平级（详情页竖屏）：直角、无遮罩、铺满播放器下方整块区域 */
internal val LocalPlayerPanelInline = staticCompositionLocalOf { false }

/**
 * 播放器所有弹层的统一外壳：
 * 竖屏从底部升起、占屏高 70%；横屏贴右、占半屏宽。
 * - title 非 null：显示标准标题栏；scrollable = true 时内容区自动加滚动和边距。
 * - title = null：面板自带工具栏和滚动（选集、弹幕搜索），内容区整块给出。
 */
@Composable
internal fun PlayerPanel(
    title: String? = null,
    subtitle: String? = null,
    scrollable: Boolean = true,
    /** 面板最大高度；非全屏（播放器 16:9 内）时由调用方传入，防止面板越过播放器底边 */
    maxPanelHeight: Dp? = null,
    /** 锚定在播放器下缘时，从屏幕顶端到面板上沿的距离。 */
    anchorTop: Dp? = null,
    /** 底部弹层（时延等）：横屏也从底部升，不做右抽屉 */
    alwaysBottom: Boolean = false,
    /** 进出动画开关（配合宿主两段式关闭，统一 320ms 规范） */
    visible: Boolean = true,
    onBack: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 按窗口宽高比判横屏：平板横放、折叠屏展开后的横向窗口都走右侧抽屉
    val landscape = com.github.tvbox.osc.mobile.ui.adaptive.windowLayout().landscape
    val scheme = MaterialTheme.colorScheme
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val screenH = LocalConfiguration.current.screenHeightDp.dp
    val useBottom = !landscape || alwaysBottom
    val cinema = PlaybackPrefs.iosPanels()
    val panelRadius = if (cinema) 24.dp else 16.dp
    // 详情页竖屏：面板直接占住播放器下方那块区域，没有遮罩、没有圆角、不自己升起
    if (LocalPlayerPanelInline.current) {
        Column(
            Modifier
                .fillMaxSize()
                .background(scheme.surface)
                .padding(bottom = navBottom)
                // 整块吃掉触点，别穿透到下面还留着的页签内容
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            if (title != null) {
                PanelHeader(title = title, subtitle = subtitle, onBack = onBack, onDismiss = onDismiss)
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(
                        if (scrollable) {
                            Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp)
                        } else {
                            Modifier
                        },
                    ),
                content = content,
            )
        }
        return
    }
    // 打开面板的那一下不能被刚出现的遮罩当成“点外面”，否则面板会一闪就关
    var scrimReady by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (visible) {
            scrimReady = false
            delay(220)
            scrimReady = true
        } else {
            scrimReady = false
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val anchoredPanelHeight = anchorTop?.let { (maxHeight - it).coerceAtLeast(0.dp) }
        // 遮罩：淡入淡出
        AnimatedVisibility(
            visible = visible,
            enter = AppMotion.scrimEnter(),
            exit = AppMotion.scrimExit(),
            modifier = if (anchorTop != null) {
                Modifier.align(Alignment.TopStart).fillMaxSize().padding(top = anchorTop)
            } else {
                Modifier
            },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.4f))
                    .clickable(
                        enabled = scrimReady,
                        interactionSource = androidx.compose.foundation.interaction.MutableInteractionSource(),
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }
        // 面板：竖屏底部升起 / 横屏右侧滑入（统一规范）
        AnimatedVisibility(
            visible = visible,
            enter = if (useBottom) AppMotion.sheetEnter() else AppMotion.panelEnter(),
            exit = if (useBottom) AppMotion.sheetExit() else AppMotion.panelExit(),
            modifier = when {
                anchorTop != null -> Modifier.align(Alignment.TopCenter).padding(top = anchorTop)
                useBottom -> Modifier.align(Alignment.BottomCenter)
                else -> Modifier.align(Alignment.CenterEnd)
            },
        ) {
        Column(
            Modifier
            .then(
                    if (anchoredPanelHeight != null) {
                        Modifier.fillMaxWidth().height(anchoredPanelHeight)
                    } else if (useBottom) {
                        Modifier
                            .fillMaxWidth()
                            .height(screenH * (if (landscape) 0.62f else 0.7f))
                    } else {
                        // 右侧抽屉：半屏宽，平板上不超过 480dp
                        Modifier
                            .fillMaxHeight()
                            .width(minOf(LocalConfiguration.current.screenWidthDp.dp * 0.5f, 480.dp))
                    },
                )
                .then(
                    if (useBottom) {
                        Modifier.clip(RoundedCornerShape(topStart = panelRadius, topEnd = panelRadius))
                    } else {
                        Modifier.clip(RoundedCornerShape(topStart = panelRadius, bottomStart = panelRadius))
                    },
                )
                .background(scheme.surface)
                .padding(bottom = navBottom),
        ) {
            // 影院样式：底部面板顶上的抓手条
            if (cinema && useBottom) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 8.dp)
                        .size(width = 36.dp, height = 5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(scheme.onSurfaceVariant.copy(alpha = 0.35f)),
                )
            }
            if (title != null) {
                PanelHeader(
                    title = title,
                    subtitle = subtitle,
                    onBack = onBack,
                    onDismiss = onDismiss,
                )
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(
                        if (scrollable) {
                            Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp)
                        } else {
                            Modifier
                        },
                    ),
                content = content,
            )
        }
        }
    }
}

@Composable
private fun PanelHeader(title: String, subtitle: String?, onBack: (() -> Unit)?, onDismiss: () -> Unit) {
    if (isModernUi()) return ModernPanelHeader(title, subtitle, onBack, onDismiss)
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = if (onBack != null) 8.dp else 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = scheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(4.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = "关闭",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** 面板里的一行：左标题，右侧值或勾 */
@Composable
internal fun PanelRow(
    title: String,
    detail: String? = null,
    selected: Boolean = false,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    if (isModernUi()) return ModernPanelRow(title, detail, selected, icon, onClick)
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) scheme.primary else scheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
        }
        Text(
            text = title,
            fontSize = 14.sp,
            color = if (selected) scheme.primary else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!detail.isNullOrBlank()) {
            Text(
                text = detail,
                fontSize = 12.sp,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** 行间分隔线，克制一点 */
@Composable
internal fun PanelDivider() {
    if (isModernUi()) return ModernPanelDivider()
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
    )
}

@Composable
internal fun PanelSection(title: String) {
    if (isModernUi()) return ModernPanelSection(title)
    Text(
        text = title,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 8.dp, top = 14.dp, bottom = 6.dp),
    )
}

/** 小胶囊开关 */
@Composable
internal fun PanelChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    if (isModernUi()) return ModernPanelChip(label, selected, modifier, onClick)
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) scheme.primary.copy(alpha = 0.12f) else Color.Transparent)
            .border(
                1.dp,
                if (selected) scheme.primary.copy(alpha = 0.5f) else scheme.outlineVariant.copy(alpha = 0.6f),
                RoundedCornerShape(999.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) scheme.primary else scheme.onSurfaceVariant,
        )
    }
}

/** 面板里的键值信息行 */
@Composable
internal fun PanelInfo(key: String, value: String) {
    if (isModernUi()) return ModernPanelInfo(key, value)
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp)) {
        Text(
            text = key,
            fontSize = 12.sp,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.width(64.dp),
        )
        Text(
            text = value,
            fontSize = 12.sp,
            color = scheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun CopyablePanelInfo(key: String, value: String, onClick: () -> Unit) {
    if (isModernUi()) return ModernPanelInfo(key, value, maxLines = 3, onClick = onClick)
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = key,
            fontSize = 12.sp,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.width(64.dp),
        )
        Text(
            text = value,
            fontSize = 12.sp,
            color = scheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun PanelSpacer(height: Int = 4) = Spacer(Modifier.height(height.dp))

/** 贴着按钮的小下拉：简单单选用它，不占全屏、不加暗遮罩 */
@Composable
internal fun Popover(
    alignment: Alignment,
    offsetY: Dp,
    onDismiss: () -> Unit,
    visible: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val ios = PlaybackPrefs.iosPanels()
    val radius = if (ios) 14.dp else 12.dp
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = androidx.compose.foundation.interaction.MutableInteractionSource(),
                    indication = null,
                    onClick = onDismiss,
                ),
        )
        AnimatedVisibility(
            visible = visible,
            enter = AppMotion.scrimEnter(),
            exit = AppMotion.scrimExit(),
            modifier = Modifier.align(alignment),
        ) {
        Column(
            Modifier
                .padding(12.dp)
                .offset(y = offsetY)
                .widthIn(min = if (ios) 180.dp else 140.dp, max = 260.dp)
                .clip(RoundedCornerShape(radius))
                .background(scheme.surface.copy(alpha = 0.97f))
                .border(1.dp, scheme.outlineVariant.copy(alpha = 0.4f), RoundedCornerShape(radius))
                .padding(vertical = 6.dp),
            content = content,
        )
        }
    }
}

/** 下拉里的一行 */
@Composable
internal fun PopoverRow(
    title: String,
    detail: String? = null,
    selected: Boolean = false,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = if (PlaybackPrefs.iosPanels()) 12.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = title,
            fontSize = 13.sp,
            color = if (selected) scheme.primary else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!detail.isNullOrBlank()) {
            Text(detail, fontSize = 11.sp, color = scheme.onSurfaceVariant)
        }
        if (selected) {
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Rounded.Check, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(16.dp))
        }
    }
}
