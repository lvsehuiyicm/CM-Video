package com.github.tvbox.osc.mobile.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.ui.modern.ModernIconButton
import com.github.tvbox.osc.mobile.ui.modern.ModernIcons
import com.github.tvbox.osc.mobile.ui.modern.ModernTileColors
import com.github.tvbox.osc.mobile.ui.modern.modernClick
import com.github.tvbox.osc.mobile.ui.modern.modernPalette
import com.github.tvbox.osc.mobile.ui.modern.rowClick

/*
 * 播放器弹层的「现代」外观（只是弹层，屏幕上的影院/经典控件不变）：
 * iOS 表格行（彩色图标方块 + 右侧值 + 箭头/勾）、粗标题 + 圆形关闭钮、胶囊选项、发丝线。
 * 由 PlayerPanel.kt 里的同名组件在现代风格下转进来，调用方不用改。
 *
 * 对齐：面板内容区左右 16，行本身不再缩进 → 面板标题、行文字、小节标题、选集胶囊都落在 16。
 */

private val TileColors = listOf(
    ModernTileColors.Blue, ModernTileColors.Orange, ModernTileColors.Green, ModernTileColors.Purple,
    ModernTileColors.Teal, ModernTileColors.Indigo, ModernTileColors.Pink, ModernTileColors.Red,
)

/** 同一个标题总是同一种颜色 */
internal fun tileColorOf(title: String) = TileColors[(title.hashCode() and 0x7fffffff) % TileColors.size]

@Composable
internal fun ModernPanelHeader(title: String, subtitle: String?, onBack: (() -> Unit)?, onDismiss: () -> Unit) {
    val palette = modernPalette()
    Row(
        Modifier.fillMaxWidth().padding(start = if (onBack != null) 10.dp else 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            ModernIconButton(ModernIcons.Back, "返回", onClick = onBack, size = 32.dp, iconSize = 16.dp)
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = palette.label, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = palette.secondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
            }
        }
        ModernIconButton(ModernIcons.Close, "关闭", onClick = onDismiss, size = 30.dp, iconSize = 15.dp, tint = palette.secondary)
    }
}

@Composable
internal fun ModernPanelRow(title: String, detail: String?, selected: Boolean, icon: ImageVector?, onClick: () -> Unit) {
    val palette = modernPalette()
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(12.dp))
            .rowClick(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(tileColorOf(title)), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(12.dp))
        }
        Text(
            title,
            color = if (selected && icon == null) palette.accent else palette.label,
            fontSize = 16.sp,
            fontWeight = if (selected && icon == null) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!detail.isNullOrBlank()) {
            Text(detail, color = palette.secondary, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 170.dp))
        }
        when {
            selected -> {
                Spacer(Modifier.width(8.dp))
                Icon(ModernIcons.Check, contentDescription = "已选", tint = palette.accent, modifier = Modifier.size(19.dp))
            }
            icon != null -> {
                Spacer(Modifier.width(4.dp))
                Icon(ModernIcons.ChevronRight, contentDescription = null, tint = palette.tertiary, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
internal fun ModernPanelDivider() {
    Box(Modifier.fillMaxWidth().height(0.6.dp).background(modernPalette().separator))
}

@Composable
internal fun ModernPanelSection(title: String) {
    Text(
        title,
        color = modernPalette().secondary,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp),
    )
}

@Composable
internal fun ModernPanelChip(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val palette = modernPalette()
    Box(
        modifier
            .height(34.dp)
            .modernClick(pressed = 0.94f, onClick = onClick)
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) palette.accent else palette.fill)
            .padding(horizontal = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (selected) palette.onAccent else palette.label, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
    }
}

@Composable
internal fun ModernPanelInfo(key: String, value: String, maxLines: Int = Int.MAX_VALUE, onClick: (() -> Unit)? = null) {
    val palette = modernPalette()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.rowClick(onClick = onClick) else Modifier)
            .padding(vertical = 9.dp),
    ) {
        Text(key, color = palette.secondary, fontSize = 14.sp, modifier = Modifier.width(72.dp))
        Text(value, color = palette.label, fontSize = 14.sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (onClick != null) {
            Text("复制", color = palette.accent, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 8.dp))
        }
    }
}
