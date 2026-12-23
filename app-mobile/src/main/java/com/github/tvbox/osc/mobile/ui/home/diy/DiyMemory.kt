package com.github.tvbox.osc.mobile.ui.home.diy

import com.github.tvbox.osc.mobile.ui.home.rfw.RfwThemeStore

/**
 * DIY 页的进程级记忆：离开 DIY（回到设置页、切 Tab）再进来，主题库的筛选、搜索词、滚动位置，
 * 以及每套主题预览里选的设备/样式/数据开关都还在。页面内来回跳转由 SaveableStateHolder 负责。
 */
object DiyMemory {
    var libraryFilter: String = "All"
    var libraryQuery: String = ""
    var gridIndex: Int = 0
    var gridOffset: Int = 0

    private val previewModels = HashMap<String, DiyPreviewModel>()

    fun previewModel(themeId: String): DiyPreviewModel =
        previewModels.getOrPut(themeId) { DiyPreviewModel(RfwThemeStore.latestHomeState) }
}
