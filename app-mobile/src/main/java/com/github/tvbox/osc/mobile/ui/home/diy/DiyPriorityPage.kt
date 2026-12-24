package com.github.tvbox.osc.mobile.ui.home.diy

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.ui.adaptive.readableWidth
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwRuleText
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwThemeStore
import com.github.tvbox.osc.mobile.ui.settings.SettingsEmpty
import com.github.tvbox.osc.mobile.ui.settings.SettingsIntro
import com.github.tvbox.osc.mobile.ui.settings.SettingsListPage
import com.github.tvbox.osc.mobile.ui.settings.SettingsTint
import com.github.tvbox.osc.mobile.ui.settings.SettingsTopAction
import com.github.tvbox.osc.mobile.ui.settings.settingsAccent
import com.github.tvbox.osc.mobile.ui.settings.settingsGroupItem
import com.github.tvbox.osc.mobile.ui.settings.settingsSwitchColors

/** 规则优先级：从上往下比较，第一条命中的主题生效；最后兜底是CM Video 默认首页 */
@Composable
fun DiyPriorityPage(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val revision by RfwThemeStore.revision.collectAsState()
    val rules = remember(revision) { RfwThemeStore.rules() }
    val themes = rememberThemes()
    val env = rememberDiyEnv()
    val active = remember(revision, env) { RfwThemeStore.resolve(context, env) }
    val scheme = MaterialTheme.colorScheme

    SettingsListPage("规则与优先级", onBack, actions = {
        SettingsTopAction("按精确度排序", onClick = { RfwThemeStore.sortRulesBySpecificity(); DiyActions.toast(context, "条件越多的规则越靠前") }, enabled = rules.size > 1)
    }) {
        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            item {
                Column(Modifier.readableWidth().padding(horizontal = 16.dp)) {
                    SettingsIntro("首页按从上到下的顺序比较规则，第一条命中当前接口、站源和环境的主题生效；都不命中时使用CM Video 默认首页。")
                    Spacer(Modifier.padding(4.dp))
                }
            }
            if (rules.isEmpty()) {
                item {
                    SettingsEmpty(Icons.Rounded.Layers, "还没有规则", detail = "在主题设置里打开“启用这套主题”，就会出现在这里。")
                }
            }
            itemsIndexed(rules, key = { _, r -> r.themeId }) { index, rule ->
                val theme = themes.firstOrNull { it.id == rule.themeId }
                val shadow = RfwThemeStore.shadowedBy(rules, index)
                val live = active?.first?.themeId == rule.themeId
                Column(Modifier.readableWidth().padding(horizontal = 16.dp)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .settingsGroupItem(first = index == 0, last = false)
                            .clickable { onOpen(rule.themeId) }
                            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${index + 1}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (live) settingsAccent() else scheme.onSurfaceVariant,
                            modifier = Modifier.width(22.dp),
                        )
                        if (theme != null) {
                            ThemeTile(theme, Modifier.size(40.dp))
                            Spacer(Modifier.width(12.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    theme?.name ?: "已删除的主题",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (theme == null) scheme.error else scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (live) {
                                    Spacer(Modifier.width(6.dp))
                                    DiyDot(SettingsTint.Green)
                                }
                            }
                            Text(
                                RfwRuleText.summary(rule, RfwThemeStore::apiName, RfwThemeStore::siteName),
                                fontSize = 12.sp,
                                color = scheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (shadow != null && rule.enabled) {
                                Text(
                                    "被「${themes.firstOrNull { it.id == shadow.themeId }?.name ?: shadow.themeId}」挡住，不会生效",
                                    fontSize = 11.sp,
                                    color = scheme.error,
                                )
                            }
                        }
                        Column {
                            IconButton(onClick = { RfwThemeStore.moveRule(rule.themeId, -1) }, enabled = index > 0, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.KeyboardArrowUp, "上移")
                            }
                            IconButton(onClick = { RfwThemeStore.moveRule(rule.themeId, 1) }, enabled = index < rules.lastIndex, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.KeyboardArrowDown, "下移")
                            }
                        }
                        Switch(
                            checked = rule.enabled,
                            onCheckedChange = { RfwThemeStore.upsertRule(rule.copy(enabled = it)) },
                            colors = settingsSwitchColors(),
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                    com.github.tvbox.osc.mobile.ui.settings.SettingsDivider(inset = false)
                }
            }
            item {
                Column(Modifier.readableWidth().padding(horizontal = 16.dp)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .settingsGroupItem(first = rules.isEmpty(), last = true)
                            .padding(horizontal = 12.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Rounded.Home, null, tint = scheme.onSurfaceVariant)
                        Column(Modifier.weight(1f)) {
                            Text("CM Video 默认首页", fontSize = 15.sp, color = scheme.onSurface)
                            Text("以上都不命中时使用", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                        }
                        if (active == null) DiyDot(SettingsTint.Green)
                    }
                }
            }
        }
    }
}
