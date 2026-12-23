package com.github.tvbox.osc.mobile.ui.adaptive

// Content width excludes navigation, side panels and horizontal padding.
internal fun standardPosterColumns(contentWidthDp: Int): Int = when {
    contentWidthDp >= 1200 -> 8
    contentWidthDp >= 1000 -> 7
    contentWidthDp >= 800 -> 6
    contentWidthDp >= 600 -> 5
    contentWidthDp >= 480 -> 4
    else -> 3
}
