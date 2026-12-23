package com.github.tvbox.osc.mobile.plugins.manager

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.plugins.*
import com.github.tvbox.osc.mobile.ui.theme.themedShape

/** Shared by the full home UI and the host's standalone file browser. */
@Composable
internal fun PluginUpdateNotice(
    names: List<String>,
    onOpenMarket: () -> Unit,
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit = {},
    onIgnoreVersions: () -> Unit = {},
    onDisableNotices: () -> Unit = {},
) {
    if (names.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val dark = pluginUiDark()
    var menu by remember { mutableStateOf(false) }

    Surface(
        onClick = onOpenMarket,
        modifier = modifier.widthIn(max = 620.dp).fillMaxWidth(),
        shape = themedShape(22.dp),
        color = opaquePluginSurface(),
        shadowElevation = 14.dp,
    ) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().pluginAmbientGlow(colors.primary, strength = if (dark) 0.16f else 0.14f),
        ) {
            val wide = maxWidth >= 460.dp
            if (wide) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PluginGlyph(Icons.Rounded.SystemUpdateAlt, colors.primary, size = 40.dp, radius = 12.dp)
                    Column(
                        Modifier.weight(1f).padding(start = 12.dp, end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("发现 ${names.size} 项更新", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.onSurface)
                            PluginChip("可升级", tone = PluginTone.Accent)
                        }
                        Text(
                            names.joinToString(" · "),
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    PluginButton(
                        text = "前往更新",
                        onClick = onOpenMarket,
                        style = PluginButtonStyle.Primary,
                        icon = Icons.AutoMirrored.Rounded.ArrowForward,
                        height = 36.dp,
                    )
                    Spacer(Modifier.width(4.dp))
                    UpdateNoticeMenu(
                        expanded = menu,
                        onExpand = { menu = true },
                        onDismiss = { menu = false },
                        onIgnoreVersions = onIgnoreVersions,
                        onDisableNotices = onDisableNotices,
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Close, "本次关闭更新提醒", Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                    }
                }
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().padding(start = 15.dp, end = 10.dp, top = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        PluginGlyph(Icons.Rounded.SystemUpdateAlt, colors.primary, size = 42.dp, radius = 13.dp)
                        Column(
                            Modifier.weight(1f).padding(start = 12.dp, end = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("发现 ${names.size} 项更新", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.onSurface)
                                PluginChip("新版本", tone = PluginTone.Accent)
                            }
                            Text(
                                names.joinToString(" · "),
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = colors.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        UpdateNoticeMenu(
                            expanded = menu,
                            onExpand = { menu = true },
                            onDismiss = { menu = false },
                            onIgnoreVersions = onIgnoreVersions,
                            onDisableNotices = onDisableNotices,
                        )
                        IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.Close, "本次关闭更新提醒", Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(end = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PluginButton(
                            text = "忽略此版本",
                            onClick = onIgnoreVersions,
                            modifier = Modifier.weight(1f),
                            style = PluginButtonStyle.Soft,
                            height = 38.dp,
                        )
                        PluginButton(
                            text = "前往插件市场",
                            onClick = onOpenMarket,
                            modifier = Modifier.weight(1.35f),
                            style = PluginButtonStyle.Primary,
                            icon = Icons.Rounded.Storefront,
                            height = 38.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateNoticeMenu(
    expanded: Boolean,
    onExpand: () -> Unit,
    onDismiss: () -> Unit,
    onIgnoreVersions: () -> Unit,
    onDisableNotices: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box {
        IconButton(onClick = onExpand, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Rounded.MoreVert, "更新提醒选项", Modifier.size(18.dp), tint = colors.onSurfaceVariant)
        }
        DropdownMenu(expanded, onDismissRequest = onDismiss) {
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Rounded.VisibilityOff, null, Modifier.size(18.dp)) },
                text = { Text("忽略这些版本") },
                onClick = { onDismiss(); onIgnoreVersions() },
            )
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Rounded.NotificationsOff, null, Modifier.size(18.dp)) },
                text = { Text("不再在首页提示") },
                onClick = { onDismiss(); onDisableNotices() },
            )
        }
    }
}
