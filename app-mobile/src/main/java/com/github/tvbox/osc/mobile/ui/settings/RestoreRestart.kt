package com.github.tvbox.osc.mobile.ui.settings

import android.content.Context
import android.widget.Toast
import com.github.tvbox.osc.mobile.bootstrap.RestoreRestartActivity

fun restartAfterRestore(context: Context) {
    runCatching { RestoreRestartActivity.restart(context) }.onFailure {
        Toast.makeText(context, "无法重新启动，请关闭应用后重新打开", Toast.LENGTH_LONG).show()
    }
}
