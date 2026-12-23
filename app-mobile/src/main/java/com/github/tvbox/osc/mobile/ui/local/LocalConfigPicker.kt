package com.github.tvbox.osc.mobile.ui.local

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.github.tvbox.osc.mobile.ui.settings.SettingsFormDialog
import com.github.tvbox.osc.mobile.ui.settings.SettingsTint

internal enum class LocalConfigTarget { FILE, FOLDER }

data class LocalConfigActions(
    val choose: () -> Unit,
    val busy: Boolean,
)

/** 本地配置只直接读原文件：选文件后登记原路径，配套资源从原目录读取，不复制文件。 */
@Composable
fun rememberLocalConfigActions(title: String, onPicked: (api: String, name: String) -> Unit): LocalConfigActions {
    val linkedPicker = rememberLegacyLocalConfigPicker(onPicked = onPicked)

    if (linkedPicker.busy) SettingsFormDialog(
        icon = Icons.Rounded.FolderOpen, iconColor = SettingsTint.Blue,
        title = "正在读取配置…", subtitle = title,
        confirmText = "处理中", confirmEnabled = false, loading = true,
        dismissText = null, onConfirm = {}, onDismiss = {},
    ) { Text("正在读取原配置文件，请稍候。") }

    return LocalConfigActions(
        choose = { linkedPicker.launch(LocalConfigTarget.FILE) },
        busy = linkedPicker.busy,
    )
}
