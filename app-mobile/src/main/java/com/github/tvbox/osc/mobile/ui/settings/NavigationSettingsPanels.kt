package com.github.tvbox.osc.mobile.ui.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.ui.theme.*

@Composable
internal fun NavigationLayoutPanel(c: NavigationConfig) {
    val d = NavigationConfig()
    // 栏宽铺满屏幕时靠左、靠右没有可挪的余地，这时不摆这个选项
    val screenWidth = LocalConfiguration.current.screenWidthDp
    val alignable = c.layout != NavLayout.DOCKED && (c.widthPercent < 100 || c.maxWidthDp < screenWidth)
    NavSection(
        "外形",
        subtitle = "外形决定底栏是悬浮还是贴底；宽屏自动换成侧边栏。",
        onReset = { changeNav { it.copy(layout = d.layout, alignment = d.alignment, position = d.position, railOnRight = d.railOnRight) } },
    ) {
        NavChoices("导航外形", NavLayout.entries.map { it to it.label }, c.layout, { v -> changeNav { it.copy(layout = v) } }, divider = true)
        if (alignable) {
            NavChoices("对齐方式", NavAlignment.entries.map { it to it.label }, c.alignment, { v -> changeNav { it.copy(alignment = v) } },
                hint = "靠左、靠右时栏宽收到内容宽度，贴在那一侧", divider = true)
        }
        NavChoices("横屏与大屏", NavPosition.entries.map { it to it.label }, c.position, { v -> changeNav { it.copy(position = v) } },
            hint = "按实际窗口空间适配，旋转和分屏时保留当前页面", divider = true)
        SettingsSwitchRow("侧栏放在右侧", c.railOnRight, { v -> changeNav { it.copy(railOnRight = v) } },
            subtitle = "只在宽屏侧栏时生效", divider = false)
    }
    NavSection(
        "尺寸",
        subtitle = "系统手势区域自动让开；空间不足时会保护点击面积，大字体下导航栏可自动增高。",
        onReset = { changeNav { it.copy(heightDp = d.heightDp, itemGapDp = d.itemGapDp, maxVisibleItems = d.maxVisibleItems) } },
    ) {
        NavIntRange("栏高", c.heightDp, d.heightDp, 48..96) { v -> previewNav { it.copy(heightDp = v) } }
        NavIntRange("项目间距", c.itemGapDp, d.itemGapDp, 0..24) { v -> previewNav { it.copy(itemGapDp = v) } }
        NavChoices(
            "主栏按钮数",
            listOf(0 to "自动") + (3..7).map { it to "最多 $it 个" },
            c.maxVisibleItems,
            { v -> changeNav { it.copy(maxVisibleItems = v) } },
            hint = "按钮数含「更多」。自动：摆得下就全部直接显示，摆不下才收进「更多」；「更多」里至少放两个入口，不会为了一个入口单独占一格。",
        )
    }
    NavSection(
        "留白与宽度",
        onReset = { changeNav { it.copy(sideMarginDp = d.sideMarginDp, bottomGapDp = d.bottomGapDp, widthPercent = d.widthPercent,
            maxWidthDp = d.maxWidthDp, cornerDp = d.cornerDp, railWidthDp = d.railWidthDp) } },
    ) {
        if (c.layout != NavLayout.DOCKED) {
            NavIntRange("左右留白", c.sideMarginDp, d.sideMarginDp, 0..64) { v -> previewNav { it.copy(sideMarginDp = v) } }
            NavIntRange("底部悬浮距离", c.bottomGapDp, d.bottomGapDp, 0..48) { v -> previewNav { it.copy(bottomGapDp = v) } }
            NavIntRange("可用宽度占比", c.widthPercent, d.widthPercent, 50..100, unit = "%",
                hint = "扣除左右留白后计算；小于 100% 时可以用「对齐方式」决定靠左、居中还是靠右") { v -> previewNav { it.copy(widthPercent = v) } }
            NavIntRange("大屏最大宽度", c.maxWidthDp, d.maxWidthDp, 240..1200) { v -> previewNav { it.copy(maxWidthDp = v) } }
        }
        if (c.layout == NavLayout.FLOATING || c.layout == NavLayout.DOCKED) {
            NavIntRange("圆角", c.cornerDp, d.cornerDp, 0..48) { v -> previewNav { it.copy(cornerDp = v) } }
        }
        NavIntRange("侧栏宽度", c.railWidthDp, d.railWidthDp, 56..120, hint = "宽屏侧边栏的宽度", divider = false) { v -> previewNav { it.copy(railWidthDp = v) } }
    }
    if (c.layout == NavLayout.SPLIT) {
        NavSection("独立快捷按钮") {
            NavChoices("快捷操作", NavQuickAction.entries.map { it to it.label }, c.quickAction,
                { v -> changeNav { it.copy(quickAction = v) } }, hint = "快捷按钮打开相应页面，不占主导航的选中状态")
        }
    }
}

@Composable
internal fun NavigationIconsPanel(c: NavigationConfig) {
    val d = NavigationConfig()
    NavSection(
        "图标与文字",
        onReset = { changeNav { it.copy(labels = d.labels, iconStyle = d.iconStyle, iconSizeDp = d.iconSizeDp,
            labelSizeSp = d.labelSizeSp, labelGapDp = d.labelGapDp, horizontalLabels = false, expandSelected = false, boldSelected = true) } },
    ) {
        NavChoices("文字显示", NavLabels.entries.map { it to it.label }, c.labels, { v -> changeNav { it.copy(labels = v) } }, divider = true)
        NavChoices("图标风格", NavIconStyle.entries.map { it to it.label }, c.iconStyle, { v -> changeNav { it.copy(iconStyle = v) } }, divider = true)
        NavIntRange("图标大小", c.iconSizeDp, d.iconSizeDp, 16..36, divider = c.labels != NavLabels.NEVER) { v -> previewNav { it.copy(iconSizeDp = v) } }
        if (c.labels != NavLabels.NEVER) {
            NavIntRange("文字大小", c.labelSizeSp, d.labelSizeSp, 8..18, "sp") { v -> previewNav { it.copy(labelSizeSp = v) } }
            NavIntRange("图文间距", c.labelGapDp, d.labelGapDp, 0..12) { v -> previewNav { it.copy(labelGapDp = v) } }
            SettingsSwitchRow("图标与文字横排", c.horizontalLabels, { v -> changeNav { it.copy(horizontalLabels = v) } },
                subtitle = "适合项目较少的导航栏")
            SettingsSwitchRow("选中项展开", c.expandSelected, { v -> changeNav { it.copy(expandSelected = v) } },
                subtitle = "让当前页面拥有更多空间；窄屏自动保护其他入口")
            SettingsSwitchRow("选中文字加粗", c.boldSelected, { v -> changeNav { it.copy(boldSelected = v) } }, divider = false)
        }
    }
    NavSection(
        "选中标识",
        subtitle = "当前页面在导航栏里的标记方式，颜色在“配色”里调。",
        onReset = { changeNav { it.copy(indicator = d.indicator, indicatorOpacity = d.indicatorOpacity,
            indicatorInsetDp = d.indicatorInsetDp, indicatorBorder = d.indicatorBorder) } },
    ) {
        NavChoices("选中效果", NavIndicator.entries.map { it to it.label }, c.indicator, { v -> changeNav { it.copy(indicator = v) } },
            divider = c.indicator != NavIndicator.NONE)
        if (c.indicator != NavIndicator.NONE) {
            NavRange("选中背景浓度", c.indicatorOpacity, d.indicatorOpacity) { v -> previewNav { it.copy(indicatorOpacity = v) } }
            NavIntRange("选中背景内缩", c.indicatorInsetDp, d.indicatorInsetDp, 0..16) { v -> previewNav { it.copy(indicatorInsetDp = v) } }
            NavRange("选中背景描边", c.indicatorBorder, d.indicatorBorder, 0f..4f, "dp", divider = false) { v -> previewNav { it.copy(indicatorBorder = v) } }
        }
    }
}

@Composable
internal fun NavigationInteractionPanel(c: NavigationConfig) {
    val d = NavigationConfig()
    NavSection(
        "动画与触感",
        subtitle = "系统或全局关闭动画时，导航栏也停止动态效果；全局关闭触感时，导航触感同步关闭。",
        onReset = { changeNav { it.copy(motion = d.motion, haptics = d.haptics, animateIcons = d.animateIcons) } },
    ) {
        NavChoices("切换动画", NavMotion.entries.map { it to it.label }, c.motion, { v -> changeNav { it.copy(motion = v) } }, divider = true)
        SettingsSwitchRow("图标轻微缩放", c.animateIcons, { v -> changeNav { it.copy(animateIcons = v) } },
            subtitle = "选中时轻微放大图标")
        SettingsSwitchRow("导航触感反馈", c.haptics, { v -> changeNav { it.copy(haptics = v) } }, divider = false)
    }
    NavSection(
        "操作习惯",
        onReset = { changeNav { it.copy(swipeToSwitch = false, hideOnScroll = false, reselectScrollTop = false) } },
    ) {
        SettingsSwitchRow("沿底栏滑动切换", c.swipeToSwitch, { v -> changeNav { it.copy(swipeToSwitch = v) } },
            subtitle = "在导航区域横向滑动到相邻页面")
        SettingsSwitchRow("滚动时自动收起", c.hideOnScroll, { v -> changeNav { it.copy(hideOnScroll = v) } },
            subtitle = "向下浏览收起，向上滚动重新显示；侧栏保持可见")
        SettingsSwitchRow("再次点击返回顶部", c.reselectScrollTop, { v -> changeNav { it.copy(reselectScrollTop = v) } },
            subtitle = "对支持的主页面生效，不刷新页面内容", divider = false)
    }
}

@Composable
internal fun NavigationColorsPanel(c: NavigationConfig, dark: Boolean, currentDark: Boolean, onDarkChange: (Boolean) -> Unit) {
    val colors = if (dark) c.darkColors else c.lightColors
    val scheme = MaterialTheme.colorScheme
    fun update(transform: (NavColors) -> NavColors) = changeNav {
        if (dark) it.copy(darkColors = transform(it.darkColors), colorMode = NavColorMode.CUSTOM)
        else it.copy(lightColors = transform(it.lightColors), colorMode = NavColorMode.CUSTOM)
    }
    NavSection("颜色来源") {
        NavChoices("配色方式", NavColorMode.entries.map { it to it.label }, c.colorMode, { v -> changeNav { it.copy(colorMode = v) } },
            hint = "自定义时下面每一项都可以单独指定", divider = true)
        SettingsSwitchRow("自动增强对比", c.autoContrast, { v -> changeNav { it.copy(autoContrast = v) } },
            subtitle = "根据底色调整图标与文字，保留原始颜色", divider = false)
    }
    NavSection(
        "浅色与深色分开调",
        subtitle = "没有单独指定的颜色继续使用自动配色。改了任意一项就会切到自定义。",
        onReset = { update { NavColors() } },
    ) {
        SettingsBlock(title = if (dark) "深色这套" else "浅色这套", divider = true) {
            NavPaletteStrip(colors, dark)
        }
        NavChoices(
            "正在编辑",
            listOf(
                false to if (currentDark) "浅色" else "浅色 · 当前界面",
                true to if (currentDark) "深色 · 当前界面" else "深色",
            ),
            dark, onDarkChange, divider = true,
        )
        NavColorRow("玻璃与背景底色", colors.background, if (dark) Color(0xFF1C1C1E) else Color.White) { v -> update { it.copy(background = v) } }
        if (c.material == NavMaterial.GRADIENT) {
            NavColorRow("渐变结束色", colors.gradientEnd, scheme.primaryContainer) { v -> update { it.copy(gradientEnd = v) } }
        }
        NavColorRow("选中图标", colors.selected, scheme.primary) { v -> update { it.copy(selected = v) } }
        NavColorRow("普通图标", colors.inactive, scheme.onSurfaceVariant) { v -> update { it.copy(inactive = v) } }
        NavColorRow("选中文字", colors.selectedLabel, scheme.primary) { v -> update { it.copy(selectedLabel = v) } }
        NavColorRow("普通文字", colors.label, scheme.onSurfaceVariant) { v -> update { it.copy(label = v) } }
        NavColorRow("选中背景", colors.indicator, scheme.primary) { v -> update { it.copy(indicator = v) } }
        NavColorRow("外轮廓描边", colors.border, scheme.outlineVariant, divider = false) { v -> update { it.copy(border = v) } }
    }
    if (dark != currentDark) {
        NavNotice("正在编辑的是" + (if (dark) "深色" else "浅色") + "这套配色，界面现在是" +
            (if (currentDark) "深色" else "浅色") + "，切主题后才会用上。")
    }
    if (c.material == NavMaterial.FROSTED || c.material == NavMaterial.LIQUID) {
        NavNotice("磨砂和液态玻璃会把底色和背后的画面混在一起，同一组颜色看起来更淡；想看纯色效果可以把「材质与玻璃」的背景材质切成纯色。")
    }
    NavSection("轮廓") {
        val gradient = c.material == NavMaterial.GRADIENT
        NavRange("描边粗细", c.borderWidthDp, NavigationConfig().borderWidthDp, 0f..4f, "dp", divider = gradient) { v -> previewNav { it.copy(borderWidthDp = v) } }
        if (gradient) {
            NavIntRange("渐变方向", c.gradientAngle, 0, 0..360, "°", divider = false) { v -> previewNav { it.copy(gradientAngle = v) } }
        }
    }
}

/** 这套配色的实际颜色，改哪个都能在这一行看到 */
@Composable
private fun NavPaletteStrip(colors: NavColors, dark: Boolean) {
    val scheme = MaterialTheme.colorScheme
    fun pick(value: Int?, fallback: Color) = value?.let(::Color) ?: fallback
    val entries = listOf(
        "底色" to pick(colors.background, if (dark) Color(0xFF1C1C1E) else Color.White),
        "选中图标" to pick(colors.selected, scheme.primary),
        "普通图标" to pick(colors.inactive, scheme.onSurfaceVariant),
        "选中文字" to pick(colors.selectedLabel, scheme.primary),
        "普通文字" to pick(colors.label, scheme.onSurfaceVariant),
        "选中背景" to pick(colors.indicator, scheme.primary),
        "描边" to pick(colors.border, scheme.outlineVariant),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        entries.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (label, color) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.fillMaxWidth().height(26.dp)
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                                .background(color)
                                .border(1.dp, scheme.outlineVariant.copy(alpha = .5f), androidx.compose.foundation.shape.RoundedCornerShape(8.dp)),
                        )
                        Text(label, fontSize = 10.sp, color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp), maxLines = 1)
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
internal fun NavigationGlassPanel(c: NavigationConfig, dark: Boolean, currentDark: Boolean, onDarkChange: (Boolean) -> Unit) {
    var advanced by rememberSaveable { mutableStateOf(false) }
    val g = if (dark) c.darkGlass ?: c.glass else c.glass
    val d = NavGlass()
    fun updateGlass(save: Boolean = false, transform: (NavGlass) -> NavGlass) {
        val transformConfig: (NavigationConfig) -> NavigationConfig = {
            if (dark) it.copy(darkGlass = transform(it.darkGlass ?: it.glass)) else it.copy(glass = transform(it.glass))
        }
        if (save) changeNav(transformConfig) else previewNav(transformConfig)
    }
    NavSection("材质") {
        NavChoices("背景材质", NavMaterial.entries.map { it to it.label }, c.material, { v -> changeNav { it.copy(material = v) } },
            hint = "纯色、渐变之外都可以继续调玻璃参数", divider = false)
        if (c.material == NavMaterial.LIQUID && Build.VERSION.SDK_INT < 33) {
            NavEmpty("当前设备使用磨砂与光影效果，折射和色散配置会保留供支持的设备使用。")
        }
        if (c.material == NavMaterial.LIQUID && c.layout == NavLayout.ISLANDS) {
            NavEmpty("分离按钮使用共享磨砂与光影，兼顾清晰度和流畅度。完整折射可搭配悬浮圆角、胶囊或分体导航。")
        }
    }
    if (c.material == NavMaterial.SOLID || c.material == NavMaterial.GRADIENT) {
        NavSection("当前材质", subtitle = "背景颜色和渐变方向在“配色”里调。切到磨砂或液态玻璃后，可继续编辑已保存的玻璃参数。") {
            NavChoices("正在编辑", listOf(false to if (currentDark) "浅色" else "浅色 · 当前界面", true to if (currentDark) "深色 · 当前界面" else "深色"), dark, onDarkChange, divider = true)
            NavRange("悬浮阴影", g.shadow, d.shadow, divider = false) { v -> updateGlass { it.copy(shadow = v) } }
        }
        return
    }
    NavSection("玻璃方案", subtitle = "通透度控制背景透出多少，磨砂程度控制背景细节有多清楚；图标和文字不会跟着变透明。") {
        NavChoices("正在编辑", listOf(false to if (currentDark) "浅色玻璃" else "浅色玻璃 · 当前界面", true to if (currentDark) "深色玻璃 · 当前界面" else "深色玻璃"), dark, onDarkChange, divider = true)
        NavChoices("快速调配", listOf(
            0 to "清透", 1 to "轻磨砂", 2 to "柔和磨砂", 3 to "厚玻璃", 4 to "深染磨砂",
        ), -1, { index ->
            updateGlass(true) {
                when (index) {
                    0 -> NavGlass(transmission = .9f, frost = .05f, tintStrength = .08f, highlight = .3f)
                    1 -> NavGlass(transmission = .78f, frost = .25f, tintStrength = .14f)
                    2 -> NavGlass(transmission = .62f, frost = .72f, refraction = .3f, highlight = .22f)
                    3 -> NavGlass(transmission = .52f, frost = .38f, refraction = .8f, thickness = .85f, edgeWidth = .72f, edgeLight = .7f)
                    else -> NavGlass(transmission = .35f, frost = .6f, tintStrength = .52f, highlight = .15f, edgeLight = .2f)
                }
            }
        }, divider = true)
        if (dark) {
            SettingsSwitchRow("深色沿用浅色参数", c.darkGlass == null,
                { use -> changeNav { it.copy(darkGlass = if (use) null else it.glass) } }, divider = false)
        }
    }
    NavSection(
        "通透与磨砂",
        onReset = { updateGlass(true) { it.copy(transmission = d.transmission, frost = d.frost, tintStrength = d.tintStrength) } },
    ) {
        NavRange("通透度", g.transmission, d.transmission, hint = "越高，背后的亮度与色彩越明显") { v -> updateGlass { it.copy(transmission = v) } }
        if (c.material != NavMaterial.TRANSLUCENT) {
            NavRange("磨砂程度", g.frost, d.frost, hint = "越高，背景细节越朦胧") { v -> updateGlass { it.copy(frost = v) } }
        }
        NavRange("染色强度", g.tintStrength, d.tintStrength, hint = "底色可在“配色”中单独选择") { v -> updateGlass { it.copy(tintStrength = v) } }
        SettingsSwitchRow("展开高级光影", advanced, { advanced = it },
            subtitle = "折射、厚度、高光、色散、阴影与颗粒", divider = false)
    }
    if (advanced) {
        if (c.material == NavMaterial.LIQUID) {
            NavSection(
                "折射与厚度",
                onReset = { updateGlass(true) { it.copy(refraction = d.refraction, thickness = d.thickness, edgeWidth = d.edgeWidth, dispersion = d.dispersion) } },
            ) {
                NavRange("折射强度", g.refraction, d.refraction, hint = "调整背景经过玻璃时的弯曲程度") { v -> updateGlass { it.copy(refraction = v) } }
                NavRange("边缘厚度感", g.thickness, d.thickness) { v -> updateGlass { it.copy(thickness = v) } }
                NavRange("边缘折射范围", g.edgeWidth, d.edgeWidth) { v -> updateGlass { it.copy(edgeWidth = v) } }
                NavRange("色散程度", g.dispersion, d.dispersion, hint = "边缘的细微彩色折光，调到 0 即关闭", divider = false) { v -> updateGlass { it.copy(dispersion = v) } }
            }
        }
        NavSection(
            "高光与轮廓",
            onReset = { updateGlass(true) { it.copy(highlight = d.highlight, lightAngle = d.lightAngle, edgeLight = d.edgeLight) } },
        ) {
            NavRange("表面高光", g.highlight, d.highlight) { v -> updateGlass { it.copy(highlight = v) } }
            NavIntRange("光线方向", g.lightAngle, d.lightAngle, 0..360, "°") { v -> updateGlass { it.copy(lightAngle = v) } }
            NavRange("边缘亮线", g.edgeLight, d.edgeLight, divider = false) { v -> updateGlass { it.copy(edgeLight = v) } }
        }
        NavSection(
            "阴影与纹理",
            onReset = { updateGlass(true) { it.copy(innerShadow = d.innerShadow, shadow = d.shadow, grain = d.grain) } },
        ) {
            NavRange("内部阴影", g.innerShadow, d.innerShadow) { v -> updateGlass { it.copy(innerShadow = v) } }
            NavRange("悬浮阴影", g.shadow, d.shadow) { v -> updateGlass { it.copy(shadow = v) } }
            NavRange("磨砂颗粒", g.grain, d.grain, hint = "细微静态纹理，调到 0 即关闭", divider = false) { v -> updateGlass { it.copy(grain = v) } }
        }
    }
}
