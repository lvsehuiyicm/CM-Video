package com.github.tvbox.osc.mobile.ui.detail

import com.github.tvbox.osc.mobile.ui.adaptive.horizontalSafePadding
import com.github.tvbox.osc.mobile.ui.adaptive.readableWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.compose.rememberAsyncImagePainter
import com.github.tvbox.osc.mobile.data.DetailArticle
import com.github.tvbox.osc.mobile.data.DetailArticleBlock
import com.github.tvbox.osc.mobile.ui.image.rememberPicModel

/** 图文视频块定位键：源 + 播放地址 */
fun articleVideoKey(block: DetailArticleBlock): String = "${block.source}|${block.mediaUrl}"

/**
 * 图文详情页：源返回 vod_content_json 时整页换成
 * 标题 + 内容块（正文/小标题/配图/视频），不铺播放器、不显示页签。
 */
@Composable
fun ArticleDetailPage(
    article: DetailArticle,
    title: String,
    onBack: () -> Unit,
    onOpenImage: (String, String) -> Unit,
    onPlayVideo: (DetailArticleBlock) -> Unit,
    onOpenLink: (VodLinkSpan) -> Unit = {},
    activeVideoKey: String? = null,
    onVideoBounds: (String, androidx.compose.ui.geometry.Rect) -> Unit = { _, _ -> },
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = scheme.onSurface,
                )
            }
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // 横屏/平板：让开挖孔，正文限宽居中，长文行宽保持可读
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .horizontalSafePadding()
                .readableWidth()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp),
        ) {
            Text(
                text = article.title.ifBlank { title },
                fontSize = 24.sp,
                lineHeight = 31.sp,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
            )
            Spacer(Modifier.height(18.dp))
            article.blocks.forEach { block ->
                ArticleBlockView(
                    block = block,
                    active = block.type == "video" && activeVideoKey == articleVideoKey(block),
                    onOpenImage = onOpenImage,
                    onPlayVideo = onPlayVideo,
                    onOpenLink = onOpenLink,
                    onVideoBounds = onVideoBounds,
                )
            }
        }
    }
}

@Composable
private fun ArticleBlockView(
    block: DetailArticleBlock,
    active: Boolean,
    onOpenImage: (String, String) -> Unit,
    onPlayVideo: (DetailArticleBlock) -> Unit,
    onOpenLink: (VodLinkSpan) -> Unit,
    onVideoBounds: (String, androidx.compose.ui.geometry.Rect) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    when (block.type) {
        "image" -> {
            if (block.url.isBlank()) return
            val model = rememberPicModel(block.url)
            val painter = rememberAsyncImagePainter(model)
            val intrinsic = painter.intrinsicSize
            val ratio = if (intrinsic.width > 0f && intrinsic.height > 0f) {
                (intrinsic.width / intrinsic.height).coerceIn(0.4f, 3f)
            } else {
                16f / 9f
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .aspectRatio(ratio)
                    .clip(RoundedCornerShape(10.dp))
                    .background(scheme.surfaceContainerHighest.copy(alpha = 0.5f))
                    .clickable { onOpenImage(block.url, block.alt) },
            ) {
                AsyncImage(
                    model = model,
                    contentDescription = block.alt.ifEmpty { "正文图片" },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        "video" -> {
            val label = block.title.ifBlank { "正文视频" }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black)
                    .then(if (active) Modifier else Modifier.clickable { onPlayVideo(block) })
                    .onGloballyPositioned { coords -> onVideoBounds(articleVideoKey(block), coords.boundsInWindow()) },
            ) {
                // 选中那块由浮层播放器盖住，其余块只留黑底 + 标题
                val poster = block.poster.ifBlank { block.url }
                if (poster.isNotBlank() && poster != block.url) {
                    AsyncImage(
                        model = rememberPicModel(poster),
                        contentDescription = label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)))
                }
                if (!active) Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(52.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(32.dp),
                    )
                }
                Text(
                    text = label,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        "heading", "title" -> {
            if (block.text.isBlank()) return
            Text(
                text = block.text,
                modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
                fontSize = if (block.level == 3) 15.sp else 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
            )
        }

        "text" -> {
            if (block.text.isBlank()) return
            VodLinkText(
                text = block.text,
                modifier = Modifier.padding(bottom = 12.dp),
                fontSize = 14.sp,
                lineHeight = 24.sp,
                color = scheme.onSurface,
                onOpenLink = onOpenLink,
            )
        }
    }
}

/** 正文配图整屏查看 */
@Composable
fun ArticleImageViewer(url: String, alt: String, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable { onDismiss() },
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = rememberPicModel(url),
                contentDescription = alt.ifEmpty { "正文图片" },
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
