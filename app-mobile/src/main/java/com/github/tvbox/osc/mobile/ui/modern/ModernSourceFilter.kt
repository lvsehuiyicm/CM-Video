package com.github.tvbox.osc.mobile.ui.modern

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.mobile.data.SearchUiState
import com.github.tvbox.osc.mobile.data.SearchViewModel
import com.github.tvbox.osc.mobile.data.visibleSources

/** 指定搜索源：全选/全不选、过滤框、两列开关网格，底部「只搜默认源」 */
@Composable
internal fun ModernSourceFilterSheet(state: SearchUiState, vm: SearchViewModel, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val sources = remember(state.blockedSources) {
        ApiConfig.get().sourceBeanList.visibleSources().map { Triple(it.key, it.name, it.isSearchable()) }
    }
    val filtered = if (query.isBlank()) sources else sources.filter { it.second.contains(query, ignoreCase = true) }
    val enabledCount = sources.count { it.third && it.first !in state.blockedSources }
    val gridHeight = com.github.tvbox.osc.mobile.ui.adaptive.adaptiveSheetHeight(0.5f, 0.55f)

    ModernSheet(onDismiss = onDismiss, title = "指定搜索源", subtitle = "已启用 $enabledCount / ${sources.size}") {
        // 面板内取色，跟 ModernSheet 恢复的实底主题一致
        val palette = modernPalette()
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ModernButton("全选", onClick = { vm.setAllSourcesBlocked(false) }, prominent = false, height = 38.dp, modifier = Modifier.weight(1f))
            ModernButton("全不选", onClick = { vm.setAllSourcesBlocked(true) }, prominent = false, height = 38.dp, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        ModernSearchField(query, { query = it }, "过滤站源", Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        Box(Modifier.fillMaxWidth().height(gridHeight)) {
            if (filtered.isEmpty()) {
                ModernEmpty(
                    icon = ModernIcons.Search,
                    title = if (query.isEmpty()) "暂无站源" else "未找到匹配的站源",
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filtered.size) { index ->
                        val (key, name, searchable) = filtered[index]
                        val on = searchable && key !in state.blockedSources
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.fill)
                                .rowClick(enabled = searchable) { vm.toggleSourceBlocked(key) }
                                .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    name,
                                    color = if (on) palette.label else palette.tertiary,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!searchable) Text("不可搜索", color = palette.tertiary, fontSize = 11.sp)
                            }
                            Spacer(Modifier.width(6.dp))
                            ModernSwitch(checked = on, enabled = searchable, onCheckedChange = { vm.toggleSourceBlocked(key) })
                        }
                    }
                }
            }
        }
        Hairline()
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("只搜默认源", color = palette.label, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(
                    if (state.onlyDefaultSource) "当前只搜索：" + (ApiConfig.get().homeSourceBean?.name ?: "默认源")
                    else "打开后只搜首页选中的站源，一般不建议开启",
                    color = palette.secondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            ModernSwitch(checked = state.onlyDefaultSource, onCheckedChange = vm::setOnlyDefaultSource)
        }
    }
}
