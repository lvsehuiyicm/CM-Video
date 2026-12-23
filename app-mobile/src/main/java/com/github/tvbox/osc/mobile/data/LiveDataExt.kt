package com.github.tvbox.osc.mobile.data

import android.os.Handler
import android.os.Looper
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

private fun runOnMain(block: () -> Unit) {
    if (Looper.myLooper() == Looper.getMainLooper()) {
        block()
    } else {
        mainHandler.post { runCatching(block) }
    }
}

/** 等 LiveData 的下一次回调，跳过注册时已有的旧值。需在主线程调用 */
suspend fun <T> LiveData<T>.awaitNext(): T = suspendCancellableCoroutine { cont ->
    var registered = false
    val observer = object : Observer<T> {
        override fun onChanged(value: T) {
            if (!registered) return
            runOnMain { removeObserver(this) }
            if (cont.isActive) cont.resume(value)
        }
    }
    observeForever(observer)
    registered = true
    // invokeOnCancellation 可能在任意线程（例如搜索超时定时器线程）被触发，
    // removeObserver 必须在主线程调用，且取消处理器里绝不能抛异常，否则会 直接 kill 进程。
    cont.invokeOnCancellation { runOnMain { removeObserver(observer) } }
}
