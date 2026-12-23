package com.github.tvbox.osc.mobile.ui.adaptive

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest

/** Only the currently selected page consumes its own reselect event. */
val LocalNavigationKey = compositionLocalOf { "" }

object NavigationScrollRequests {
    private val requests = MutableSharedFlow<String>(extraBufferCapacity = 1)
    fun request(key: String) { requests.tryEmit(key) }
    suspend fun collect(key: String, scroll: suspend () -> Unit) {
        requests.collectLatest { if (it == key) scroll() }
    }
}

@Composable
fun NavigationScrollToTop(state: LazyGridState) {
    val key = LocalNavigationKey.current
    LaunchedEffect(key, state) {
        if (key.isNotEmpty()) NavigationScrollRequests.collect(key) { state.scrollToItem(0) }
    }
}

@Composable
fun NavigationScrollToTop(state: LazyListState) {
    val key = LocalNavigationKey.current
    LaunchedEffect(key, state) {
        if (key.isNotEmpty()) NavigationScrollRequests.collect(key) { state.scrollToItem(0) }
    }
}

@Composable
fun NavigationScrollToTop(state: ScrollState) {
    val key = LocalNavigationKey.current
    LaunchedEffect(key, state) {
        if (key.isNotEmpty()) NavigationScrollRequests.collect(key) { state.scrollTo(0) }
    }
}
