package com.github.tvbox.osc.mobile.ui.settings

import com.orhanobut.hawk.Hawk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 「备份与同步」页要展示的活状态：本地备份/恢复的上次时间、WebDAV 是否已配置、上次同步时间。
 *
 * 真正执行备份/恢复/同步的逻辑仍然在 BackupActions.kt 的 BackupViewModel 和
 * WebDavBackupDialog.kt 的 WebDavBackupViewModel 里，一个字都没动；这里只是在它们各自
 * 成功之后顺手记一笔，让这个设置页能展示真实状态，而不是一个只有按钮、点完什么反馈都没有的空壳页。
 */
internal object BackupSyncStatus {
    private const val KEY_LOCAL_BACKUP_AT = "backup_last_local_export_at"
    private const val KEY_LOCAL_RESTORE_AT = "backup_last_local_restore_at"
    private const val KEY_WEBDAV_SYNC_AT = "backup_last_webdav_sync_at"

    private val _localBackupAt = MutableStateFlow(Hawk.get(KEY_LOCAL_BACKUP_AT, 0L).takeIf { it > 0 })
    val localBackupAt: StateFlow<Long?> = _localBackupAt.asStateFlow()

    private val _localRestoreAt = MutableStateFlow(Hawk.get(KEY_LOCAL_RESTORE_AT, 0L).takeIf { it > 0 })
    val localRestoreAt: StateFlow<Long?> = _localRestoreAt.asStateFlow()

    // WebDAV 地址本身仍然只存在 WebDavBackupDialog 的 Hawk key 里；这里只镜像一份只读副本供页面展示。
    private val _webDavAddress = MutableStateFlow(Hawk.get("webdav_backup_directory", ""))
    val webDavAddress: StateFlow<String> = _webDavAddress.asStateFlow()

    private val _webDavSyncAt = MutableStateFlow(Hawk.get(KEY_WEBDAV_SYNC_AT, 0L).takeIf { it > 0 })
    val webDavSyncAt: StateFlow<Long?> = _webDavSyncAt.asStateFlow()

    fun recordLocalBackup() {
        val now = System.currentTimeMillis()
        Hawk.put(KEY_LOCAL_BACKUP_AT, now)
        _localBackupAt.value = now
    }

    fun recordLocalRestore() {
        val now = System.currentTimeMillis()
        Hawk.put(KEY_LOCAL_RESTORE_AT, now)
        _localRestoreAt.value = now
    }

    fun setWebDavAddress(address: String) {
        _webDavAddress.value = address
    }

    fun recordWebDavSync() {
        val now = System.currentTimeMillis()
        Hawk.put(KEY_WEBDAV_SYNC_AT, now)
        _webDavSyncAt.value = now
    }
}
