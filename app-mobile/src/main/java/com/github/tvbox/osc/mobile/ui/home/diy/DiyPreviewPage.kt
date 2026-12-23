package com.github.tvbox.osc.mobile.ui.home.diy

import android.content.res.Resources
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.data.HomeUiState
import com.github.tvbox.osc.mobile.data.ListDisplayStyle
import com.github.tvbox.osc.mobile.data.LoadPhase
import com.github.tvbox.osc.mobile.ui.adaptive.horizontalSafePadding
import com.github.tvbox.osc.mobile.ui.adaptive.windowLayout
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwCompiledTheme
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwDemoData
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwElement
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwHomeCallbacks
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwThemeStore
import com.github.tvbox.osc.mobile.ui.settings.SettingsTopBar
import com.github.tvbox.osc.mobile.ui.settings.settingsAccent
import kotlinx.coroutines.delay

/** 预览设备：视口尺寸用 Flutter 逻辑像素，与真机断点一致 */
enum class DiyDevice(val label: String, val width: Float, val height: Float) {
    Phone("手机", 400f, 868f),
    Fold("折叠屏", 700f, 820f),
    Tablet("平板竖屏", 800f, 1280f),
    TabletLand("平板横屏", 1280f, 800f),
    Screen("本机", 0f, 0f),
}

/** 预览数据与交互状态；预览里的点击会真的切分类、切筛选、切样式，只是不跳转 */
class DiyPreviewModel(initialReal: HomeUiState?) {
    var useReal by mutableStateOf(initialReal != null)
    var style by mutableStateOf(initialReal?.displayStyle ?: ListDisplayStyle.Grid)
    var recommend by mutableStateOf(true)
    var filters by mutableStateOf(false)
    var empty by mutableStateOf(false)
    var typeId by mutableStateOf(initialReal?.selectedTypeId ?: "recommend")
    var selected by mutableStateOf(initialReal?.selectedFilters ?: emptyMap())
    var message by mutableStateOf<String?>(null)
    private val real = initialReal

    val hasReal: Boolean get() = real != null

    fun state(): HomeUiState {
        val base = if (useReal && real != null) {
            real.copy(displayStyle = style, showFilters = filters, selectedTypeId = typeId, selectedFilters = selected)
        } else {
            RfwDemoData.state(style = style, hasRecommend = recommend, showFilters = filters, selectedTypeId = typeId, selectedFilters = selected)
        }
        val withRecommend = if (recommend) base else base.copy(recommend = emptyList())
        return if (empty) withRecommend.copy(items = emptyList(), listPhase = LoadPhase.Empty) else withRecommend
    }

    fun callbacks() = RfwHomeCallbacks(
        onSelectCategory = { typeId = it },
        onSelectFilter = { k, v -> selected = selected + (k to v) },
        onToggleFilters = { filters = !filters },
        onCycleStyle = { style = ListDisplayStyle.entries[(style.ordinal + 1) % ListDisplayStyle.entries.size]; message = "显示样式：${style.label}" },
        onShowStylePicker = { style = ListDisplayStyle.entries[(style.ordinal + 1) % ListDisplayStyle.entries.size]; message = "显示样式：${style.label}" },
        onOpenItem = { message = "打开「${it.name}」" },
        onLongPressItem = { message = "长按「${it.name}」" },
        onOpenSitePicker = { message = "打开站源选择" },
        onOpenCategoryPicker = { message = "打开分类面板" },
        onOpenFilterPicker = { message = "打开筛选面板：$it" },
        onOpenApi = { message = "打开接口选择" },
        onShowNativeAppBar = { message = "显示原生顶栏" },
        onRefresh = { message = "刷新" },
        onLoadMore = { },
        onSearch = { message = "打开搜索" },
        onPush = { message = "打开推送" },
        onHistory = { message = "打开历史" },
        onFavorite = { message = "打开收藏" },
        onFolderBack = { message = "返回上一层" },
    )
}

@Composable
fun DiyPreviewPage(themeId: String, onBack: () -> Unit, onEdit: (String, Int) -> Unit) {
    val themes = rememberThemes()
    val theme = themes.firstOrNull { it.id == themeId }
    if (theme == null) {
        Column(Modifier.fillMaxSize().horizontalSafePadding()) { SettingsTopBar("预览", onBack) }
        return
    }
    val compiled = remember(theme.source) { RfwThemeStore.compile(theme) }
    val model = remember { DiyMemory.previewModel(themeId) }
    var inspect by rememberSaveable { mutableStateOf(false) }
    var picked by remember { mutableStateOf<RfwElement?>(null) }
    Column(Modifier.fillMaxSize().horizontalSafePadding()) {
        SettingsTopBar(theme.name, onBack) {
            IconButton(onClick = { inspect = !inspect; picked = null }) {
                Icon(Icons.Rounded.TouchApp, "检查模式", tint = if (inspect) settingsAccent() else MaterialTheme.colorScheme.onSurface)
            }
            IconButton(onClick = { onEdit(themeId, 0) }) { Icon(Icons.Rounded.Code, "源码", tint = MaterialTheme.colorScheme.onSurface) }
        }
        DiyPreviewWorkspace(
            compiled = compiled,
            model = model,
            inspect = inspect,
            onInspect = { picked = it },
            picked = picked,
            onJump = { line -> onEdit(themeId, line) },
            modifier = Modifier.weight(1f),
        )
    }
}

/** 预览工作区：画框 + 控制面板。宽屏控制面板在右侧，窄屏在下方。编辑器右栏也复用它 */
@Composable
fun DiyPreviewWorkspace(
    compiled: RfwCompiledTheme?,
    model: DiyPreviewModel,
    inspect: Boolean,
    onInspect: (RfwElement) -> Unit,
    picked: RfwElement?,
    onJump: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val layout = windowLayout()
    // 默认设备跟本机实际窗口走：用系统密度换算真实 dp（壳子改过 Compose 密度，Configuration 不准）
    val defaultDevice = remember {
        val m = Resources.getSystem().displayMetrics
        val w = m.widthPixels / m.density
        val h = m.heightPixels / m.density
        when {
            minOf(w, h) >= 600 && w > h -> DiyDevice.TabletLand
            minOf(w, h) >= 600 -> DiyDevice.Tablet
            else -> DiyDevice.Phone
        }
    }
    var device by rememberSaveable { mutableStateOf(defaultDevice) }
    var invert by rememberSaveable { mutableStateOf(false) }
    val config = LocalConfiguration.current
    val sys = remember { Resources.getSystem().displayMetrics.density }
    val appDensity = config.densityDpi / 160f
    val (vw, vh) = if (device == DiyDevice.Screen) (config.screenWidthDp * appDensity / sys) to (config.screenHeightDp * appDensity / sys) else device.width to device.height
    val baseScheme = MaterialTheme.colorScheme
    val dark = baseScheme.surface.luminance() < 0.5f
    val scheme = if (!invert) baseScheme else if (dark) lightColorScheme() else darkColorScheme()

    LaunchedEffect(model.message) {
        if (model.message != null) {
            delay(1600)
            model.message = null
        }
    }

    val frame: @Composable (Modifier) -> Unit = { m ->
        Box(m, contentAlignment = Alignment.Center) {
            MaterialTheme(colorScheme = scheme) {
                RfwPreviewFrame(
                    compiled = compiled,
                    state = model.state(),
                    viewportWidth = vw,
                    viewportHeight = vh,
                    callbacks = model.callbacks(),
                    inspector = if (inspect) onInspect else null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (compiled == null) {
                Text("主题无法渲染", color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
            }
            val toast = model.message ?: picked?.let { "${it.type} · 第 ${it.line} 行" }
            AnimatedVisibility(toast != null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp)) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xE6202228))
                        .padding(start = 16.dp, end = if (picked != null && model.message == null) 6.dp else 16.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(toast.orEmpty(), color = Color.White, fontSize = 13.sp)
                    if (picked != null && model.message == null) {
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "定位源码",
                            color = Color(0xFF9CC7FF),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { onJump(picked.line) }
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (inspect && picked == null && model.message == null) {
                Text(
                    "检查模式 · 点击元素定位源码",
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(settingsAccent())
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
    }
    val controls: @Composable ColumnScope.() -> Unit = {
        ControlLabel("设备")
        ChipRow {
            DiyDevice.entries.forEach { d -> DiyPill(d.label, selected = device == d, onClick = { device = d }) }
        }
        ControlLabel("显示样式")
        ChipRow {
            ListDisplayStyle.entries.forEach { s -> DiyPill(s.label, selected = model.style == s, onClick = { model.style = s }) }
        }
        ControlLabel("数据与状态")
        ChipRow {
            if (model.hasReal) DiyPill(if (model.useReal) "真实数据" else "演示数据", selected = model.useReal, onClick = { model.useReal = !model.useReal })
            DiyPill("轮播", selected = model.recommend, onClick = { model.recommend = !model.recommend })
            DiyPill("筛选展开", selected = model.filters, onClick = { model.filters = !model.filters })
            DiyPill("空列表", selected = model.empty, onClick = { model.empty = !model.empty })
            DiyPill(if (dark) "浅色配色" else "深色配色", selected = invert, onClick = { invert = !invert })
        }
    }
    if (layout.wide && layout.landscape && !compact) {
        Row(modifier.fillMaxWidth().navigationBarsPadding()) {
            frame(Modifier.weight(1f).fillMaxHeight().padding(16.dp))
            Column(
                Modifier.width(300.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(end = 16.dp, top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = controls,
            )
        }
    } else {
        Column(modifier.fillMaxWidth().navigationBarsPadding()) {
            frame(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = controls)
        }
    }
}

@Composable
private fun ControlLabel(text: String) {
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}
