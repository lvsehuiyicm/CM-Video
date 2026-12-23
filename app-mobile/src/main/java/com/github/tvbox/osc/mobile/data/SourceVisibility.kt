package com.github.tvbox.osc.mobile.data

import com.github.tvbox.osc.bean.SourceBean

/** 接口给源配的 hide:1：首页源列表、搜索页都不显示 */
internal fun List<SourceBean>?.visibleSources(): List<SourceBean> = orEmpty().filter { it.hide != 1 }
