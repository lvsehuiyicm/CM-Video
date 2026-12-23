package com.github.tvbox.osc.mobile.ui.home.rfw

import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import com.github.tvbox.osc.mobile.data.CategoryItem
import com.github.tvbox.osc.mobile.data.HomeSection
import com.github.tvbox.osc.mobile.data.HomeUiState
import com.github.tvbox.osc.mobile.data.LoadPhase
import com.github.tvbox.osc.mobile.data.RECOMMEND_TYPE_ID
import com.github.tvbox.osc.mobile.data.VodItem

/**
 * 主题自己的骨架屏：首页首次加载（还没有任何数据）时，不再退回壳子原生的加载界面，
 * 而是把同一套主题喂上一份「占位数据」照常渲染——
 *
 * - 海报地址是 [PIC]，T4Image 画成主题自己占位色的呼吸色块（不画电影图标）；
 * - 片名、备注、分类名、站源名是若干个全角空格，Text 画成和文字同色、低透明度的呼吸圆角条；
 * - 版式、圆角、间距、配色全是主题自己的，所以每套内置主题、第三方主题都自动有和正式页面一模一样的骨架，
 *   数据到了原地换成真内容，不会从「通用骨架」跳到「另一套版式」。
 *
 * 主题想单独处理也可以：`data.home.booting` 为 true 表示正在首次加载，条目上的 `placeholder` 为 true 表示占位条目。
 */
object RfwSkeleton {

    /** 占位海报地址 */
    const val PIC = "rfwskeleton:"
    private const val ID_PREFIX = "rfwskeleton-"
    /** 占位文字用的字符：全角空格，宽度和一个汉字一样 */
    const val BLANK = '\u3000'

    /** 骨架模式下的呼吸进度（0..1）；不在骨架模式时为 null */
    val LocalPulse = compositionLocalOf<State<Float>?> { null }

    fun text(chars: Int): String = BLANK.toString().repeat(chars.coerceAtLeast(1))

    fun isPlaceholder(v: VodItem): Boolean = v.id.startsWith(ID_PREFIX)

    fun isPlaceholderText(text: String): Boolean = text.indexOf(BLANK) >= 0

    fun isPlaceholderPic(url: String): Boolean = url.startsWith(PIC)

    private fun vod(index: Int, prefix: String, sourceKey: String) = VodItem(
        id = "$ID_PREFIX$prefix$index",
        // 长短错落一点，看起来更像真的片名
        name = text(3 + (index * 7) % 4),
        pic = PIC,
        // 备注留空：主题一般按有没有备注决定画不画角标，空着就不会出现一块块深色角标
        note = "",
        year = 0,
        type = "",
        area = "",
        sourceKey = sourceKey,
        tag = "",
    )

    /**
     * 按 [real] 里已经知道的东西（站源名、接口 logo、显示样式、站点列表）生成占位首页；
     * 分类已经有了（比如换站源时）就沿用真实分类。
     */
    fun state(real: HomeUiState): HomeUiState {
        val key = real.sourceKey
        val recommend = (0 until 8).map { vod(it, "r", key) }
        val classes = real.classes.ifEmpty {
            listOf(CategoryItem(RECOMMEND_TYPE_ID, text(2))) +
                (1..5).map { CategoryItem("${ID_PREFIX}c$it", text(2 + it % 2)) }
        }
        val selected = real.selectedTypeId.takeIf { id -> classes.any { it.id == id } } ?: classes.first().id
        val items = if (selected == RECOMMEND_TYPE_ID) recommend else (0 until 18).map { vod(it, "i", key) }
        val sections = classes
            .filter { it.id != RECOMMEND_TYPE_ID }
            .mapIndexed { n, c -> c.id to HomeSection(c.id, (0 until 8).map { vod(it, "s$n", key) }, LoadPhase.Ready) }
            .toMap()
        return real.copy(
            phase = LoadPhase.Ready,
            message = "",
            classes = classes,
            selectedTypeId = selected,
            canGoBack = false,
            filters = emptyList(),
            selectedFilters = emptyMap(),
            showFilters = false,
            items = items,
            recommend = recommend,
            listPhase = LoadPhase.Ready,
            listMessage = "",
            refreshing = false,
            page = 1,
            pageCount = 1,
            loadingMore = false,
            sections = sections,
        )
    }
}
