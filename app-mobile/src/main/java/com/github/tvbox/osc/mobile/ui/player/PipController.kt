package com.github.tvbox.osc.mobile.ui.player

import android.app.Activity
import android.app.AppOpsManager
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.util.Rational
import android.view.View
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

/**
 * 画中画统一入口：点播、直播的播放器起播后登记为 [Target]，这里负责
 * 小窗参数（比例、起始区域、控制按钮）、自动进入和小窗按钮回调。
 *
 * 自动画中画：Android 12+ 交给系统 setAutoEnterEnabled（上滑回桌面有过渡动画），
 * 更低版本在 MainActivity.onUserLeaveHint 里手动进入。
 */
object PipController {

    /** 当前可进小窗的播放器 */
    class Target(
        val aspect: () -> Float,
        val playing: () -> Boolean,
        val hasPrev: () -> Boolean,
        val hasNext: () -> Boolean,
        val onToggle: () -> Unit,
        val onPrev: () -> Unit,
        val onNext: () -> Unit,
        /** 没有上一集/下一集时小窗按钮换成快退/快进；为空则不放 */
        val onSeekBack: (() -> Unit)? = null,
        val onSeekForward: (() -> Unit)? = null,
        /** 播放器画面所在的 View，用作进出小窗动画的起始区域 */
        val sourceView: () -> View? = { null },
    )

    private const val ACTION_CONTROL = "com.cmvideo.app.pip.CONTROL"
    private const val EXTRA_COMMAND = "command"
    private const val CMD_PREV = 1
    private const val CMD_TOGGLE = 2
    private const val CMD_NEXT = 3
    private const val CMD_SEEK_BACK = 4
    private const val CMD_SEEK_FORWARD = 5

    /** 由 MainActivity.onPictureInPictureModeChanged 即时更新，比轮询早一拍 */
    var inPip by mutableStateOf(false)
        private set

    private var activityRef: WeakReference<Activity>? = null
    private var target: Target? = null
    private var receiver: BroadcastReceiver? = null

    fun isSupported(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    /** 用户是否在系统设置里关掉了本应用的画中画 */
    fun isAllowedBySystem(context: Context): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return true
        val mode = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_PICTURE_IN_PICTURE, Process.myUid(), context.packageName)
            } else {
                @Suppress("DEPRECATION")
                ops.checkOpNoThrow(AppOpsManager.OPSTR_PICTURE_IN_PICTURE, Process.myUid(), context.packageName)
            }
        }.getOrDefault(AppOpsManager.MODE_ALLOWED)
        return mode == AppOpsManager.MODE_ALLOWED || mode == AppOpsManager.MODE_DEFAULT
    }

    /** 打开系统的画中画权限页，不认识的 ROM 退回应用详情页 */
    fun openSystemSettings(context: Context) {
        val uri = Uri.fromParts("package", context.packageName, null)
        val candidates = listOf(
            Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS", uri),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri),
        )
        val opened = candidates.any { intent ->
            runCatching {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
        }
        if (!opened) Toast.makeText(context, "无法打开系统设置", Toast.LENGTH_SHORT).show()
    }

    fun attach(activity: Activity) {
        activityRef = WeakReference(activity)
        if (receiver != null) return
        val control = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val t = target ?: return
                when (intent.getIntExtra(EXTRA_COMMAND, 0)) {
                    CMD_PREV -> t.onPrev()
                    CMD_TOGGLE -> t.onToggle()
                    CMD_NEXT -> t.onNext()
                    CMD_SEEK_BACK -> t.onSeekBack?.invoke()
                    CMD_SEEK_FORWARD -> t.onSeekForward?.invoke()
                }
                refresh()
            }
        }
        // 小窗按钮的 PendingIntent 以本应用身份发出，不导出也收得到
        ContextCompat.registerReceiver(
            activity,
            control,
            IntentFilter(ACTION_CONTROL),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiver = control
    }

    fun detach(activity: Activity) {
        if (activityRef?.get() !== activity) return
        receiver?.let { runCatching { activity.unregisterReceiver(it) } }
        receiver = null
        activityRef = null
        target = null
    }

    fun register(t: Target) {
        target = t
        refresh()
    }

    fun unregister(t: Target) {
        if (target !== t) return
        target = null
        refresh()
    }

    fun onModeChanged(inPictureInPicture: Boolean) {
        inPip = inPictureInPicture
    }

    /** 播放状态、画面比例、上下集变化后调用：同步小窗按钮图标和自动进入开关 */
    fun refresh() {
        val activity = activityRef?.get() ?: return
        if (!isSupported(activity)) return
        runCatching { activity.setPictureInPictureParams(buildParams(activity)) }
    }

    /** 手动进入（播放器上的画中画按钮） */
    fun enter(context: Context): Boolean {
        val activity = activityRef?.get() ?: return false
        if (!isSupported(context)) {
            Toast.makeText(context, "当前设备不支持画中画", Toast.LENGTH_SHORT).show()
            return false
        }
        if (!isAllowedBySystem(context)) {
            Toast.makeText(context, "画中画已被系统关闭，请在设置中允许", Toast.LENGTH_SHORT).show()
            openSystemSettings(context)
            return false
        }
        val ok = runCatching { activity.enterPictureInPictureMode(buildParams(activity)) }.getOrDefault(false)
        if (!ok) Toast.makeText(context, "进入画中画失败", Toast.LENGTH_SHORT).show()
        return ok
    }

    /** Android 12 以下的自动画中画：用户主动离开（回桌面/切应用）时进入 */
    fun onUserLeaveHint(activity: Activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return
        if (!shouldAutoEnter() || activity.isInPictureInPictureMode || !isSupported(activity)) return
        runCatching { activity.enterPictureInPictureMode(buildParams(activity)) }
    }

    private fun shouldAutoEnter(): Boolean =
        PlaybackPrefs.autoPip && target?.playing?.invoke() == true

    private fun buildParams(activity: Activity): PictureInPictureParams {
        val t = target
        val builder = PictureInPictureParams.Builder()
        // 系统只接受 1:2.39 ~ 2.39:1
        val aspect = t?.aspect?.invoke()?.takeIf { it > 0f }?.coerceIn(0.42f, 2.39f) ?: (16f / 9f)
        builder.setAspectRatio(Rational((aspect * 1000).roundToInt(), 1000))
        builder.setActions(if (t != null && PlaybackPrefs.pipActions) actions(activity, t) else emptyList())
        t?.sourceView?.invoke()?.let { view ->
            val rect = Rect()
            if (view.isAttachedToWindow && view.getGlobalVisibleRect(rect) && !rect.isEmpty) {
                builder.setSourceRectHint(rect)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(shouldAutoEnter())
            // 视频内容不需要无缝缩放，关掉可避免缩放时画面拉伸闪烁
            builder.setSeamlessResizeEnabled(false)
        }
        return builder.build()
    }

    private fun actions(activity: Activity, t: Target): List<RemoteAction> {
        val max = runCatching { activity.maxNumPictureInPictureActions }.getOrDefault(3)
        val playing = t.playing()
        val toggle = action(
            activity,
            CMD_TOGGLE,
            if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            if (playing) "暂停" else "播放",
        )
        if (max < 3) return listOf(toggle)
        val left = when {
            t.hasPrev() -> action(activity, CMD_PREV, android.R.drawable.ic_media_previous, "上一集")
            t.onSeekBack != null -> action(activity, CMD_SEEK_BACK, android.R.drawable.ic_media_rew, "快退")
            else -> null
        }
        val right = when {
            t.hasNext() -> action(activity, CMD_NEXT, android.R.drawable.ic_media_next, "下一集")
            t.onSeekForward != null -> action(activity, CMD_SEEK_FORWARD, android.R.drawable.ic_media_ff, "快进")
            else -> null
        }
        return listOfNotNull(left, toggle, right)
    }

    private fun action(context: Context, command: Int, icon: Int, title: String): RemoteAction {
        val intent = Intent(ACTION_CONTROL)
            .setPackage(context.packageName)
            .putExtra(EXTRA_COMMAND, command)
        val pending = PendingIntent.getBroadcast(
            context,
            command,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return RemoteAction(Icon.createWithResource("android", icon), title, title, pending)
    }
}
