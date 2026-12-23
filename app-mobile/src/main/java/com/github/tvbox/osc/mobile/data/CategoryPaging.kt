package com.github.tvbox.osc.mobile.data

/** 分类翻页上限，避免源用极大值占位 */
private const val MaxTrustedPageCount = 9_999

/** 单页条数上限，源常把 limit 报成 2147483647 */
internal const val MaxTrustedPageSize = 1_000

/** 总页数缺失时只预留下一页；空页收尾，源明确声明的末页照常生效。 */
internal fun pageCountOf(raw: Int, page: Int, pageEmpty: Boolean): Int {
    if (pageEmpty || page >= MaxTrustedPageCount) return page
    if (raw <= 0) return page + 1
    return raw.coerceIn(page, MaxTrustedPageCount)
}

/** 有的源不管请求第几页，回显的 page 永远是 1；页码以请求为准，取两者较大值 */
internal fun loadedPageOf(echoed: Int, requested: Int): Int = maxOf(echoed, requested)
