package com.github.tvbox.osc.mobile.ui.wallpaper

import com.github.tvbox.osc.mobile.ui.adaptive.horizontalSafePadding
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import kotlinx.coroutines.launch

/**
 * 壁纸库页：
 * 分类 Tab（远程配置 + 内置默认）+ 壁纸网格 + 滚动翻页，点卡片直接设为壁纸。
 */
@Composable
fun WallpaperLibraryScreen(
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val categories = remember { mutableStateListOf(*WallpaperLibraryApi.defaultCategories.toTypedArray()) }
    var selectedCategoryIndex by remember { mutableIntStateOf(0) }
    val items = remember { mutableStateListOf<JsonElement>() }
    var page by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var loadMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var categoriesLoaded by remember { mutableStateOf(false) }

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.screenWidthDp > configuration.screenHeightDp
    val crossAxisCount = when {
        // 平板横放 / 折叠屏展开后的大横屏再多排两列
        isLandscape && configuration.screenWidthDp > 1100 -> 6
        isLandscape && configuration.screenWidthDp > 800 -> 4
        isLandscape -> 3
        configuration.screenWidthDp > 600 -> 3
        else -> 2
    }
    val spacing = if (isLandscape) 10.dp else 12.dp
    val horizontalPadding = if (isLandscape) 12.dp else 16.dp
    val aspectRatio = if (isLandscape) 0.82f else 0.72f
    val cardRadius = if (isLandscape) 10.dp else 14.dp

    suspend fun fetchPage(pageIndex: Int) {
        val cat = categories.getOrNull(selectedCategoryIndex)
        val result = if (cat != null) {
            WallpaperLibraryApi.getFeedByCategory(cat, pageIndex, 30)
        } else {
            WallpaperLibraryApi.getHomeFeed(pageIndex, 30)
        }
        if (result.success && result.data != null) {
            var raw: JsonElement = result.data
            if (raw.isJsonPrimitive) {
                raw = runCatching { JsonParser.parseString(raw.asString) }.getOrElse { JsonNull }
            }
            val list = if (raw.isJsonArray) raw.asJsonArray.toList() else emptyList()
            val usable = list.filter { WallpaperLibraryApi.getDisplayUrlCandidates(it).isNotEmpty() }
            if (pageIndex == 0) {
                items.clear()
                items.addAll(usable)
                page = 0
            } else {
                items.addAll(usable)
                page = pageIndex
            }
            error = null
        } else if (pageIndex == 0) {
            items.clear()
            error = result.error ?: "加载失败"
        }
    }

    fun loadFirstPage() {
        scope.launch {
            page = 0
            items.clear()
            error = null
            loading = true
            fetchPage(0)
            loading = false
        }
    }

    fun loadMorePage() {
        if (loading || loadMore) return
        scope.launch {
            loadMore = true
            fetchPage(page + 1)
            loadMore = false
        }
    }

    // 远程分类配置（成功则替换内置分类）
    LaunchedEffect(Unit) {
        if (categoriesLoaded) return@LaunchedEffect
        categoriesLoaded = true
        val result = WallpaperLibraryApi.getCategories()
        val parsed = WallpaperLibraryApi.parseCategories(result.data)
        if (parsed.isNotEmpty()) {
            categories.clear()
            categories.addAll(parsed)
            selectedCategoryIndex = 0
        }
        loadFirstPage()
    }

    // 滚动距离底部 200px 时提前翻页
    val gridState = rememberLazyGridState()
    val nearEnd by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= info.totalItemsCount - 6 && info.totalItemsCount > 0
        }
    }
    LaunchedEffect(nearEnd) {
        if (nearEnd && !loading) loadMorePage()
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(scheme.background)
            .horizontalSafePadding(),
    ) {
        com.github.tvbox.osc.mobile.ui.settings.SettingsTopBar(title = "壁纸库", onBack = onBack)
        // 分类 Tab
        Column(
            Modifier
                .fillMaxWidth()
                .background(scheme.background),
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
            ) {
                items(categories.size) { index ->
                    val cat = categories[index]
                    com.github.tvbox.osc.mobile.ui.settings.SettingsChip(
                        label = cat.name,
                        selected = index == selectedCategoryIndex,
                        onClick = {
                            selectedCategoryIndex = index
                            loadFirstPage()
                        },
                    )
                }
            }
        }

        when {
            loading && items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = scheme.primary)
            }
            error != null && items.isEmpty() -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Outlined.CloudOff, null, tint = scheme.outline, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(20.dp))
                Text(error ?: "加载失败", color = scheme.error, textAlign = TextAlign.Center)
                Spacer(Modifier.height(24.dp))
                Button(onClick = { loadFirstPage() }) {
                    Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("重试")
                }
            }
            items.isEmpty() -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Outlined.PhotoLibrary, null, tint = scheme.outline, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(12.dp))
                Text("暂无壁纸", color = scheme.outline)
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(crossAxisCount),
                state = gridState,
                contentPadding = PaddingValues(
                    start = horizontalPadding, end = horizontalPadding, top = 12.dp, bottom = 24.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalArrangement = Arrangement.spacedBy(spacing),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(items) { _, item ->
                    LibraryWallpaperCard(
                        item = item,
                        radius = cardRadius,
                        aspect = aspectRatio,
                        titleSize = if (isLandscape) 11.sp else 12.sp,
                        onTap = {
                            val url = WallpaperLibraryApi.extractImageUrl(item)
                            if (url.isNullOrEmpty()) {
                                Toast.makeText(context, "无法获取图片地址", Toast.LENGTH_SHORT).show()
                            } else {
                                val title = WallpaperLibraryApi.itemTitle(item).ifEmpty { "壁纸" }
                                scope.launch {
                                    WallpaperStore.setNetworkUrl(context, url, title)
                                    WallpaperStore.setType(WallpaperType.NETWORK)
                                    if (!WallpaperStore.state.value.enabled) WallpaperStore.setEnabled(true)
                                    Toast.makeText(context, "已设为壁纸", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onAllFailed = { items.remove(item) },
                    )
                }
                if (loadMore) {
                    item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(crossAxisCount) }) {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 2.dp,
                                color = scheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 网格卡片：候选 URL 依次尝试 + 底部标题渐变 + 右上设壁纸角标 */
@Composable
private fun LibraryWallpaperCard(
    item: JsonElement,
    radius: androidx.compose.ui.unit.Dp,
    aspect: Float,
    titleSize: androidx.compose.ui.unit.TextUnit,
    onTap: () -> Unit,
    onAllFailed: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val title = WallpaperLibraryApi.itemTitle(item)

    val urlCandidates = remember(item) {
        val raw = WallpaperLibraryApi.getDisplayUrlCandidates(item)
        val list = raw.toMutableList()
        if (raw.isNotEmpty()) {
            val thumb = WallpaperLibraryApi.transformToThumbUrl(raw.first())
            if (thumb != raw.first() && !list.contains(thumb)) list.add(0, thumb)
        }
        list
    }
    var urlIndex by remember(item) { mutableIntStateOf(0) }
    var allFailed by remember(item) { mutableStateOf(false) }
    val currentUrl = urlCandidates.getOrNull(urlIndex) ?: ""

    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(aspect)
            .clip(RoundedCornerShape(radius))
            .background(scheme.surfaceContainerHighest)
            .clickable(onClick = onTap),
    ) {
        when {
            currentUrl.isEmpty() || allFailed -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.PhotoLibrary, null,
                    tint = scheme.outline,
                    modifier = Modifier.size(32.dp),
                )
            }
            else -> AsyncImage(
                model = remember(currentUrl, context) {
                    ImageRequest.Builder(context)
                        .data(currentUrl)
                        .crossfade(true)
                        .httpHeaders(
                            NetworkHeaders.Builder().apply {
                                WallpaperLibraryApi.getImageHeaders(currentUrl).forEach { (k, v) -> set(k, v) }
                            }.build(),
                        )
                        .build()
                },
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = {
                    if (urlIndex + 1 < urlCandidates.size) {
                        urlIndex++
                    } else if (!allFailed) {
                        allFailed = true
                        onAllFailed()
                    }
                },
            )
        }
        // 底部标题渐变
        if (title.isNotEmpty()) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0xCC000000)),
                        ),
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(
                    title,
                    color = Color.White,
                    fontSize = titleSize,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // 右上设壁纸角标
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .background(Color.Black.copy(alpha = 0.38f), RoundedCornerShape(6.dp))
                .padding(5.dp),
        ) {
            Icon(Icons.Rounded.Wallpaper, "设为壁纸", tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}

private val JsonNull = JsonParser.parseString("null")
