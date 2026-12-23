package com.github.tvbox.osc.mobile.ui.modern

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.github.tvbox.osc.mobile.ui.image.rememberPicModel

/** 搜索框：圆角淡填充 + 放大镜 + 一键清空（UISearchBar） */
@Composable
fun ModernSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null,
    onClear: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    height: Dp = ModernTokens.FieldHeight,
) {
    val palette = modernPalette()
    Row(
        modifier
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.fill)
            .padding(start = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(ModernIcons.Search, contentDescription = null, tint = palette.secondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(7.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = palette.label, fontSize = 16.sp),
            cursorBrush = SolidColor(palette.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
            modifier = Modifier
                .weight(1f)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(placeholder, color = palette.tertiary, fontSize = 16.sp, maxLines = 1)
                    }
                    inner()
                }
            },
        )
        if (value.isNotEmpty()) {
            Box(
                Modifier
                    .size(28.dp)
                    .modernClick(pressed = 0.85f) { onClear?.invoke() ?: onValueChange("") },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(18.dp).clip(RoundedCornerShape(999.dp)).background(palette.tertiary), contentAlignment = Alignment.Center) {
                    Icon(ModernIcons.Close, contentDescription = "清空", tint = palette.canvas.takeIf { it.alpha > 0.5f } ?: Color.White, modifier = Modifier.size(11.dp))
                }
            }
        }
    }
}

/** 分组卡片（inset grouped）：可带标题与脚注，内容是若干 [ModernCell] */
@Composable
fun ModernGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    footer: String? = null,
    background: Color? = null,
    /** 分组标题左缩进：页面里与卡片内文字对齐用 16；面板里与面板标题对齐用 0 */
    titleInset: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = modernPalette()
    Column(modifier.fillMaxWidth()) {
        if (title != null) {
            Text(
                title,
                color = palette.secondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = titleInset, bottom = 6.dp, top = 6.dp),
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(background ?: palette.card),
            content = content,
        )
        if (footer != null) {
            Text(
                footer,
                color = palette.tertiary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
            )
        }
    }
}

/**
 * 设置式单元行：彩色图标方块 + 标题/副标题 + 右侧值 + 勾或箭头。
 * [trailing] 非空时替换右侧（开关等）。
 */
@Composable
fun ModernCell(
    title: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTile: Color? = null,
    subtitle: String? = null,
    value: String? = null,
    checked: Boolean = false,
    chevron: Boolean = false,
    titleColor: Color? = null,
    divider: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    val palette = modernPalette()
    val inset = if (icon != null) 56.dp else 16.dp
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .then(if (onClick != null) Modifier.rowClick(onClick = onClick) else Modifier)
                .padding(start = 16.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                if (iconTile != null) {
                    Box(Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)).background(iconTile), contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                    }
                } else {
                    Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, color = titleColor ?: palette.label, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, color = palette.secondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
                }
            }
            if (trailing != null) {
                trailing()
            } else {
                if (!value.isNullOrBlank()) {
                    Text(value, color = palette.secondary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp))
                }
                if (checked) {
                    Spacer(Modifier.width(8.dp))
                    Icon(ModernIcons.Check, contentDescription = "已选", tint = palette.accent, modifier = Modifier.size(19.dp))
                } else if (chevron) {
                    Spacer(Modifier.width(4.dp))
                    Icon(ModernIcons.ChevronRight, contentDescription = null, tint = palette.tertiary, modifier = Modifier.size(15.dp))
                }
            }
        }
        if (divider) Hairline(start = inset)
    }
}

/** 海报图：加载中淡填充、失败/无图给影片图标，不转圈（滚动列表里更安静） */
@Composable
fun ModernPoster(pic: String?, contentDescription: String?, modifier: Modifier = Modifier, iconSize: Dp = 28.dp) {
    val palette = modernPalette()
    Box(modifier.background(palette.fill)) {
        val placeholder: @Composable () -> Unit = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(ModernIcons.Tv, contentDescription = null, tint = palette.tertiary, modifier = Modifier.size(iconSize))
            }
        }
        if (pic.isNullOrBlank()) {
            placeholder()
        } else {
            SubcomposeAsyncImage(
                model = rememberPicModel(pic),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = { },
                error = { placeholder() },
            )
        }
    }
}
