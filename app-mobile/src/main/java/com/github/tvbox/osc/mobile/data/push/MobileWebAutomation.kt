package com.github.tvbox.osc.mobile.data.push

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** 页面规则的脚本按顺序完成，再以真实触摸事件触发依赖用户手势的播放器。 */
internal object MobileWebAutomation {
    private const val MAX_ATTEMPTS = 20
    private const val RETRY_DELAY_MS = 250L
    private const val UP_DELAY_MS = 50L

    /** 返回主线程取消函数；导航和销毁时调用，清理此轮规则的所有延迟任务。 */
    fun apply(view: WebView, scripts: List<String>, clicks: List<String>, current: () -> Boolean): () -> Unit {
        val run = Automation(view, scripts.toList(), clicks.toList(), current)
        run.start()
        return run::cancel
    }

    private class Automation(
        private val view: WebView,
        private val scripts: List<String>,
        private val clicks: List<String>,
        private val pageCurrent: () -> Boolean,
    ) {
        // 临时 WebView 没有 attach；View.postDelayed 会等到 attach，必须使用主线程 Handler。
        private val handler = Handler(Looper.getMainLooper())
        private var cancelled = false
        private var touch: Touch? = null

        fun start() {
            if (!current()) return
            ensureViewport(view)
            evaluate(0)
        }

        fun cancel() {
            if (cancelled) return
            cancelled = true
            handler.removeCallbacksAndMessages(null)
            touch?.let { dispatchEvent(view, it.downTime, MotionEvent.ACTION_CANCEL, it.x, it.y) }
            touch = null
        }

        private fun current(): Boolean {
            if (cancelled) return false
            if (pageCurrent()) return true
            cancel()
            return false
        }

        private fun evaluate(index: Int) {
            if (!current()) return
            if (index >= scripts.size) {
                click(0, 0)
                return
            }
            val script = scripts[index]
            if (script.isBlank()) {
                evaluate(index + 1)
                return
            }
            runCatching {
                view.evaluateJavascript(script) {
                    if (current()) evaluate(index + 1)
                }
            }.onFailure {
                if (current()) evaluate(index + 1)
            }
        }

        private fun click(index: Int, attempt: Int) {
            if (!current() || index >= clicks.size) return
            val selector = clicks[index]
            if (selector.isBlank()) {
                click(index + 1, 0)
                return
            }
            val script = """
                (function() {
                  var e = document.querySelector(${JSONObject.quote(selector)});
                  if (!e) return null;
                  e.scrollIntoView({block: 'center', inline: 'center'});
                  var r = e.getBoundingClientRect(), s = getComputedStyle(e);
                  if (r.width <= 0 || r.height <= 0 || s.display === 'none' || s.visibility === 'hidden') return null;
                  return JSON.stringify([r.left + r.width / 2, r.top + r.height / 2, window.innerWidth, window.innerHeight]);
                })();
            """.trimIndent()
            runCatching {
                view.evaluateJavascript(script) { value ->
                    if (!current()) return@evaluateJavascript
                    val point = decodePoint(value)
                    if (point == null) {
                        if (attempt + 1 < MAX_ATTEMPTS) {
                            handler.postDelayed({
                                if (current()) click(index, attempt + 1)
                            }, RETRY_DELAY_MS)
                        } else click(index + 1, 0)
                        return@evaluateJavascript
                    }
                    dispatchClick(point)
                    handler.postDelayed({
                        if (current()) click(index + 1, 0)
                    }, RETRY_DELAY_MS)
                }
            }
        }

        private fun dispatchClick(point: FloatArray) {
            if (!current() || point[2] <= 0 || point[3] <= 0) return
            val x = point[0] * view.width / point[2]
            val y = point[1] * view.height / point[3]
            if (!x.isFinite() || !y.isFinite() || x < 0 || y < 0 || x >= view.width || y >= view.height) return
            val downTime = SystemClock.uptimeMillis()
            touch = Touch(downTime, x, y)
            dispatchEvent(view, downTime, MotionEvent.ACTION_DOWN, x, y)
            handler.postDelayed({
                if (current()) {
                    touch = null
                    dispatchEvent(view, downTime, MotionEvent.ACTION_UP, x, y)
                }
            }, UP_DELAY_MS)
        }
    }

    private data class Touch(val downTime: Long, val x: Float, val y: Float)

    private fun decodePoint(value: String?): FloatArray? {
        if (value == null) return null
        return runCatching {
            val json = JSONTokener(value).nextValue() as? String ?: return@runCatching null
            val array = JSONArray(json)
            if (array.length() != 4) return@runCatching null
            FloatArray(4) { array.getDouble(it).toFloat() }.takeIf { point -> point.all { it.isFinite() } }
        }.getOrNull()
    }

    private fun dispatchEvent(view: WebView, downTime: Long, action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
        try {
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            runCatching { view.dispatchTouchEvent(event) }
        } finally {
            event.recycle()
        }
    }

    private fun ensureViewport(view: WebView) {
        if (view.width > 0 && view.height > 0) return
        val metrics = view.resources.displayMetrics
        view.measure(
            View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
    }
}
