package com.github.tvbox.osc.data

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.mobile.data.backup.exportDatabase
import com.github.tvbox.osc.mobile.data.backup.readBackupSchema
import com.github.tvbox.osc.mobile.data.backup.restoreDatabase
import com.github.tvbox.osc.mobile.data.backup.validateDatabase
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryMigrationTest {
    @Test fun upgradeAndRestorePreserveUnattributedHistoryWithoutShowingItOnAnyInterface() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "history-migration-${UUID.randomUUID()}.db"
        val old = object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE `cache` (`key` TEXT NOT NULL, `data` BLOB, PRIMARY KEY(`key`))")
                db.execSQL("CREATE TABLE `vodCollect` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vodId` TEXT, `updateTime` INTEGER NOT NULL, `sourceKey` TEXT, `name` TEXT, `pic` TEXT)")
                db.execSQL("CREATE TABLE `vodRecord` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vodId` TEXT, `updateTime` INTEGER NOT NULL, `sourceKey` TEXT, `dataJson` TEXT)")
                db.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                db.execSQL("INSERT INTO room_master_table VALUES (42,'d1c2780b5424f0e960fe2364f63c86b8')")
                db.execSQL("INSERT INTO vodRecord(vodId,updateTime,sourceKey,dataJson) VALUES('legacy',10,'same-site','{}')")
            }
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = error("Unexpected upgrade")
        }
        fun assertLegacy(db: AppDataBase) {
            db.openHelper.readableDatabase.query("SELECT vodId FROM vodRecord WHERE apiUrl IS NULL").use {
                assertTrue(it.moveToFirst())
                assertEquals("legacy", it.getString(0))
            }
            for (api in listOf("", "https://example.test/a", "https://example.test/b")) {
                assertTrue(db.vodRecordDao.getAll(api, 100).isEmpty())
            }
        }
        try {
            val config = SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(old).build()
            val backup = FrameworkSQLiteOpenHelperFactory().create(config).use {
                exportDatabase(it.writableDatabase, readBackupSchema(it.writableDatabase))
            }
            val upgraded = Room.databaseBuilder(context, AppDataBase::class.java, name)
                .addMigrations(AppDataManager.MIGRATION_1_2).build()
            val fresh = Room.inMemoryDatabaseBuilder(context, AppDataBase::class.java).build()
            try {
                assertLegacy(upgraded)
                val schema = readBackupSchema(fresh.openHelper.writableDatabase)
                assertEquals(schema, readBackupSchema(upgraded.openHelper.writableDatabase))
                val restored = validateDatabase(backup, schema)
                fresh.runInTransaction { restoreDatabase(fresh.openHelper.writableDatabase, restored) }
                assertLegacy(fresh)
            } finally {
                upgraded.close()
                fresh.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
