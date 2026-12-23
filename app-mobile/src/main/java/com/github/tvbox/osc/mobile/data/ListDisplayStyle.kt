package com.github.tvbox.osc.mobile.data

/** 首页列表样式，枚举顺序即点击样式按钮时循环的顺序 */
enum class ListDisplayStyle(val key: String, val label: String, val toastLabel: String) {
    Grid("grid", "海报网格", "网格"),
    LargeGrid("largeGrid", "大海报", "大网格"),
    Banner("banner", "横向剧照", "横图"),
    List("list", "图文列表", "列表"),
    List2("list2", "紧凑列表", "列表二"),
    TextList("textList", "无图文字", "纯文字"),
    Card("card", "宽幅卡片", "卡片");

    companion object {
        fun of(key: String?): ListDisplayStyle =
            entries.firstOrNull { it.key == key } ?: Grid
    }
}
