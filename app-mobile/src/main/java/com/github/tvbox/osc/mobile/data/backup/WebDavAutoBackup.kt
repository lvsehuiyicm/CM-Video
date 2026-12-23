package com.github.tvbox.osc.mobile.data.backup

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.PersistableBundle
import androidx.annotation.Keep
import com.github.tvbox.osc.mobile.bootstrap.WebDavBackupJobService
import com.github.tvbox.osc.mobile.ui.settings.BackupSyncStatus
import com.orhanobut.hawk.Hawk
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class AutoBackupStatus(
    val lastAttemptAt: Long? = null,
    val lastSuccessAt: Long? = null,
    val lastError: String? = null,
)

/** The platform scheduler owns the timer, so it survives leaving the app and rebooting. */
internal object WebDavAutoBackup {
    const val MIN_INTERVAL_MINUTES = 15L
    const val MAX_INTERVAL_MINUTES = 365L * 24 * 60
    private const val DEFAULT_INTERVAL_MINUTES = 24L * 60
    private const val JOB_ID = 0x4b504201
    private const val KEY_ENABLED = "webdav_auto_backup_enabled"
    private const val KEY_INTERVAL = "webdav_auto_backup_interval_minutes"
    private const val KEY_GENERATION = "webdav_auto_backup_generation"
    private const val KEY_ATTEMPT = "webdav_auto_backup_last_attempt_at"
    private const val KEY_SUCCESS = "webdav_auto_backup_last_success_at"
    private const val KEY_ERROR = "webdav_auto_backup_last_error"
    private const val EXTRA_GENERATION = "generation"
    private val configurationLock = Any()

    val enabled: Boolean get() = Hawk.get(KEY_ENABLED, false)
    val intervalMinutes: Long get() = Hawk.get(KEY_INTERVAL, DEFAULT_INTERVAL_MINUTES)
        .coerceIn(MIN_INTERVAL_MINUTES, MAX_INTERVAL_MINUTES)

    private val _status = MutableStateFlow(readStatus())
    val status: StateFlow<AutoBackupStatus> = _status.asStateFlow()

    /** Validate and schedule before reporting the setting as enabled. */
    fun configure(context: Context, enabled: Boolean, intervalMinutes: Long) = synchronized(configurationLock) {
        configureLocked(context, enabled, intervalMinutes)
    }

    /** Replacing an account also stops any upload that still belongs to the old account. */
    fun saveConnection(context: Context, connection: WebDavBackupClient.Connection) = synchronized(configurationLock) {
        if (sameConnection(connection)) return@synchronized
        val oldAddress = Hawk.get("webdav_backup_directory", "")
        val oldUsername = Hawk.get("webdav_backup_username", "")
        val oldPassword = Hawk.get("webdav_backup_password", "")
        try {
            check(Hawk.put("webdav_backup_directory", connection.directory.toString()) &&
                Hawk.put("webdav_backup_username", connection.username) && Hawk.put("webdav_backup_password", connection.password)) {
                "无法保存 WebDAV 设置"
            }
            if (enabled) configureLocked(context, enabled = true, intervalMinutes = intervalMinutes, forceNewGeneration = true)
            clearStatus()
            BackupSyncStatus.setWebDavAddress(connection.directory.toString())
        } catch (failure: Exception) {
            Hawk.put("webdav_backup_directory", oldAddress)
            Hawk.put("webdav_backup_username", oldUsername)
            Hawk.put("webdav_backup_password", oldPassword)
            throw failure
        }
    }

    private fun configureLocked(context: Context, enabled: Boolean, intervalMinutes: Long, forceNewGeneration: Boolean = false) {
        require(intervalMinutes in MIN_INTERVAL_MINUTES..MAX_INTERVAL_MINUTES) {
            "自动备份间隔须为 15 分钟至 365 天"
        }
        if (enabled) savedConnection()
        val scheduler = scheduler(context)
        val previousJob = scheduler.getPendingJob(JOB_ID)
        val previousEnabled = this.enabled
        val previousInterval = this.intervalMinutes
        val previousGeneration = Hawk.get(KEY_GENERATION, "")
        val generation = previousGeneration.takeIf {
            !forceNewGeneration && it.isNotEmpty() && previousEnabled == enabled && previousInterval == intervalMinutes
        } ?: UUID.randomUUID().toString()
        val job = if (enabled) jobInfo(context, intervalMinutes, generation) else null
        if (job != null && !sameSchedule(previousJob, job)) {
            check(scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS) { "系统未能安排自动备份，请稍后重试" }
        }
        try {
            check(Hawk.put(KEY_INTERVAL, intervalMinutes) && Hawk.put(KEY_GENERATION, generation) && Hawk.put(KEY_ENABLED, enabled)) {
                "无法保存自动备份设置"
            }
        } catch (failure: Exception) {
            Hawk.put(KEY_ENABLED, previousEnabled)
            Hawk.put(KEY_INTERVAL, previousInterval)
            Hawk.put(KEY_GENERATION, previousGeneration)
            scheduler.cancel(JOB_ID)
            if (previousJob != null) scheduler.schedule(previousJob)
            throw failure
        }
        if (!enabled) scheduler.cancel(JOB_ID)
    }

    /** Called through the host bridge after preferences and the database are initialized. */
    @Keep
    @JvmStatic
    fun reschedule(context: Context) = synchronized(configurationLock) {
        if (!enabled) {
            scheduler(context).cancel(JOB_ID)
            return@synchronized
        }
        configure(context, enabled = true, intervalMinutes = intervalMinutes)
    }

    /** A restored snapshot must never opt a different device into overwriting cloud backups. */
    fun onBackupRestored(context: Context) = synchronized(configurationLock) {
        Hawk.put(KEY_ENABLED, false)
        Hawk.put(KEY_GENERATION, UUID.randomUUID().toString())
        clearStatus()
        scheduler(context).cancel(JOB_ID)
    }

    private fun clearStatus() {
        Hawk.delete(KEY_ATTEMPT)
        Hawk.delete(KEY_SUCCESS)
        Hawk.delete(KEY_ERROR)
        _status.value = readStatus()
    }

    /** A stale or cancelled job must not publish failure over a newer configuration. */
    @Keep
    @JvmStatic
    suspend fun runScheduled(context: Context, generation: String): Boolean {
        if (!isCurrent(generation)) return false
        val connection = try {
            savedConnection()
        } catch (failure: IllegalArgumentException) {
            recordFailure(generation, "自动备份的目录或账号设置无效，请重新保存 WebDAV 设置")
            return false
        }
        fun validate() {
            if (!isCurrent(generation) || !sameConnection(connection)) throw ObsoleteBackup()
        }
        return try {
            synchronized(configurationLock) {
                validate()
                Hawk.put(KEY_ATTEMPT, System.currentTimeMillis())
                _status.value = readStatus()
            }
            WebDavBackupRunner.upload(context, connection, ::validate)
            synchronized(configurationLock) {
                validate()
                Hawk.put(KEY_SUCCESS, System.currentTimeMillis())
                Hawk.delete(KEY_ERROR)
                _status.value = readStatus()
            }
            false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: ObsoleteBackup) {
            false
        } catch (_: Exception) {
            if (isCurrent(generation) && sameConnection(connection)) {
                recordFailure(generation, "自动备份失败，请检查网络、目录权限和 WebDAV 账号；系统将稍后重试")
                true
            } else false
        }
    }

    private fun isCurrent(generation: String): Boolean = enabled &&
        generation.isNotEmpty() && Hawk.get(KEY_GENERATION, "") == generation

    private fun savedConnection() = WebDavBackupClient.Connection(
        Hawk.get("webdav_backup_directory", ""),
        Hawk.get("webdav_backup_username", ""),
        Hawk.get("webdav_backup_password", ""),
    )

    private fun sameConnection(connection: WebDavBackupClient.Connection): Boolean =
        runCatching {
            val current = savedConnection()
            current.directory == connection.directory && current.username == connection.username && current.password == connection.password
        }.getOrDefault(false)

    private fun recordFailure(generation: String, message: String) = synchronized(configurationLock) {
        if (!isCurrent(generation)) return@synchronized
        Hawk.put(KEY_ATTEMPT, System.currentTimeMillis())
        Hawk.put(KEY_ERROR, message)
        _status.value = readStatus()
    }

    private fun readStatus() = AutoBackupStatus(
        Hawk.get(KEY_ATTEMPT, 0L).takeIf { it > 0 },
        Hawk.get(KEY_SUCCESS, 0L).takeIf { it > 0 },
        Hawk.get(KEY_ERROR, "").takeIf { it.isNotBlank() },
    )

    private fun scheduler(context: Context): JobScheduler =
        context.getSystemService(JobScheduler::class.java) ?: throw IOException("此设备无法安排后台备份")

    private fun jobInfo(context: Context, minutes: Long, generation: String): JobInfo {
        val interval = TimeUnit.MINUTES.toMillis(minutes)
        val flex = (interval / 5).coerceIn(TimeUnit.MINUTES.toMillis(5), TimeUnit.MINUTES.toMillis(30))
        return JobInfo.Builder(JOB_ID, ComponentName(context, WebDavBackupJobService::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .setPeriodic(interval, flex)
            .setBackoffCriteria(TimeUnit.MINUTES.toMillis(15), JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .setExtras(PersistableBundle().apply { putString(EXTRA_GENERATION, generation) })
            .build()
    }

    private fun sameSchedule(existing: JobInfo?, desired: JobInfo): Boolean = existing != null &&
        existing.service == desired.service && existing.isPeriodic && existing.isPersisted &&
        existing.intervalMillis == desired.intervalMillis && existing.flexMillis == desired.flexMillis &&
        existing.networkType == desired.networkType &&
        existing.extras.getString(EXTRA_GENERATION) == desired.extras.getString(EXTRA_GENERATION)

    private class ObsoleteBackup : Exception()
}

/** Manual and scheduled uploads share one lock and always remove their temporary archive. */
internal object WebDavBackupRunner {
    private val uploadLock = Mutex()
    private val client = WebDavBackupClient()

    suspend fun upload(
        context: Context,
        connection: WebDavBackupClient.Connection,
        validate: () -> Unit = {},
    ): BackupSummary = withContext(Dispatchers.IO) {
        uploadLock.withLock {
            currentCoroutineContext().ensureActive()
            validate()
            val archive = File.createTempFile("webdav-upload-", ".korebackup", context.cacheDir)
            try {
                val summary = LocalBackupManager.export(context, Uri.fromFile(archive))
                currentCoroutineContext().ensureActive()
                validate()
                client.upload(connection, archive)
                BackupSyncStatus.recordWebDavSync()
                summary
            } finally {
                archive.delete()
            }
        }
    }
}
