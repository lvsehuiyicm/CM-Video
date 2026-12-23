package com.github.tvbox.osc.mobile.data

/** Match refreshed quality names before falling back to the previous array position. */
internal fun refreshedQualityIndex(
    names: List<String>,
    preferredName: String?,
    preferredIndex: Int,
): Int {
    if (preferredName != null) {
        names.indexOf(preferredName).takeIf { it >= 0 }?.let { return it }
    }
    return preferredIndex.takeIf { it in names.indices } ?: 0
}
