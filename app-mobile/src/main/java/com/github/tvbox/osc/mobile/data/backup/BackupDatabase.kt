package com.github.tvbox.osc.mobile.data.backup

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

internal val BACKUP_TABLES = listOf("cache", "vodRecord", "vodCollect")

internal data class BackupTable(val name: String, val sql: String, val columns: String, val indexes: List<String>)
internal data class BackupSchema(val version: Int, val identity: String, val tables: List<BackupTable>)

internal fun readBackupSchema(database: SupportSQLiteDatabase): BackupSchema {
    val tables = BACKUP_TABLES.map { name ->
        val sql = database.query("SELECT sql FROM sqlite_master WHERE type='table' AND name=?", arrayOf(name)).use { cursor ->
            if (!cursor.moveToFirst()) throw IOException("当前数据库缺少必要的数据表")
            cursor.getString(0)
        }
        val columns = JSONArray()
        database.query("PRAGMA table_info(`$name`)").use { cursor ->
            while (cursor.moveToNext()) {
                columns.put(JSONObject().put("name", cursor.getString(1)).put("type", cursor.getString(2))
                    .put("notNull", cursor.getInt(3)).put("default", if (cursor.isNull(4)) JSONObject.NULL else cursor.getString(4))
                    .put("primaryKey", cursor.getInt(5)))
            }
        }
        val indexes = mutableListOf<String>()
        database.query("SELECT sql FROM sqlite_master WHERE type='index' AND tbl_name=? AND sql IS NOT NULL ORDER BY name", arrayOf(name)).use { cursor ->
            while (cursor.moveToNext()) indexes += cursor.getString(0)
        }
        BackupTable(name, sql, columns.toString(), indexes)
    }
    val identity = database.query("SELECT identity_hash FROM room_master_table WHERE id=42").use { cursor ->
        if (!cursor.moveToFirst()) throw IOException("无法确认当前数据库结构")
        cursor.getString(0)
    }
    return BackupSchema(database.version, identity, tables)
}

internal fun exportDatabase(database: SupportSQLiteDatabase, schema: BackupSchema): JSONObject {
    var count = 0
    var serializedBytes = 0L
    return JSONObject().put("version", schema.version).put("identity", schema.identity).put("tables", JSONArray().apply {
        schema.tables.forEach { table ->
            val rows = JSONArray()
            database.query("SELECT * FROM `${table.name}`").use { cursor ->
                while (cursor.moveToNext()) {
                    if (++count > 200_000) throw IOException("记录数量超过备份上限")
                    val row = JSONArray().apply {
                        for (column in 0 until cursor.columnCount) {
                            put(when (cursor.getType(column)) {
                                Cursor.FIELD_TYPE_NULL -> JSONObject().put("type", "null")
                                Cursor.FIELD_TYPE_INTEGER -> JSONObject().put("type", "integer").put("value", cursor.getLong(column).toString())
                                Cursor.FIELD_TYPE_FLOAT -> JSONObject().put("type", "real").put("value", cursor.getDouble(column).toString())
                                Cursor.FIELD_TYPE_BLOB -> JSONObject().put("type", "blob").put("value", Base64.encodeToString(cursor.getBlob(column), Base64.NO_WRAP))
                                else -> JSONObject().put("type", "text").put("value", cursor.getString(column))
                            })
                        }
                    }
                    serializedBytes += row.toString().toByteArray(Charsets.UTF_8).size
                    if (serializedBytes > 32L * 1024 * 1024) throw IOException("数据库记录超过 32 MB 备份上限")
                    rows.put(row)
                }
            }
            put(JSONObject().put("name", table.name).put("sql", table.sql).put("columns", JSONArray(table.columns))
                .put("indexes", JSONArray(table.indexes)).put("rows", rows))
        }
    })
}

internal data class ValidatedDatabase(val schema: BackupSchema, val rows: Map<String, List<Array<Any?>>>)

/** 在独立 SQLite 数据库中执行相同的约束，验证失败不触碰用户数据库。 */
internal fun validateDatabase(
    json: JSONObject, expected: BackupSchema, configReplacements: List<Pair<String, String>> = emptyList(),
): ValidatedDatabase {
    // Version 1 stored no interface for history. Validate its original schema before adding the nullable column.
    if (expected.version == 2 && json.getInt("version") == 1 && json.getString("identity") == "d1c2780b5424f0e960fe2364f63c86b8") {
        val oldTables = expected.tables.map { table ->
            if (table.name != "vodRecord") return@map table
            val columns = JSONArray(table.columns).apply { remove(length() - 1) }
            table.copy(
                sql = "CREATE TABLE `vodRecord` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vodId` TEXT, `updateTime` INTEGER NOT NULL, `sourceKey` TEXT, `dataJson` TEXT)",
                columns = columns.toString(),
                indexes = emptyList(),
            )
        }
        val old = validateDatabase(json, BackupSchema(1, json.getString("identity"), oldTables))
        val history = old.rows.getValue("vodRecord").map { it.copyOf(it.size + 1) }
        return ValidatedDatabase(expected, old.rows + ("vodRecord" to history))
    }
    if (json.getInt("version") != expected.version || json.getString("identity") != expected.identity) {
        throw IOException("备份的数据库版本与当前应用不兼容")
    }
    val tables = json.getJSONArray("tables")
    if (tables.length() != expected.tables.size) throw IOException("备份的数据表不完整")
    var total = 0
    val validated = linkedMapOf<String, List<Array<Any?>>>()
    expected.tables.forEachIndexed { index, expectedTable ->
        val table = tables.getJSONObject(index)
        if (table.getString("name") != expectedTable.name || table.getString("sql") != expectedTable.sql ||
            table.getJSONArray("columns").toString() != expectedTable.columns ||
            table.getJSONArray("indexes").toString() != JSONArray(expectedTable.indexes).toString()
        ) throw IOException("备份的数据表结构与当前应用不兼容")
        val columns = JSONArray(expectedTable.columns)
        val columnCount = columns.length()
        val apiColumn = if (expectedTable.name == "vodRecord" && configReplacements.isNotEmpty()) {
            (0 until columnCount).firstOrNull { columns.getJSONObject(it).getString("name") == "apiUrl" }
        } else null
        val rows = table.getJSONArray("rows")
        total += rows.length()
        if (total > 200_000) throw IOException("备份记录数量过多")
        validated[expectedTable.name] = (0 until rows.length()).map { rowIndex ->
            val row = rows.getJSONArray(rowIndex)
            if (row.length() != columnCount) throw IOException("备份记录的字段数量错误")
            Array<Any?>(columnCount) { column ->
                val cell = row.getJSONObject(column)
                when (cell.getString("type")) {
                    "null" -> null
                    "integer" -> cell.getString("value").toLongOrNull() ?: throw IOException("备份中的整数记录无效")
                    "real" -> cell.getString("value").toDoubleOrNull()?.takeIf { it.isFinite() } ?: throw IOException("备份中的小数记录无效")
                    "text" -> {
                        val text = cell.get("value") as? String ?: throw IOException("备份中的文本记录无效")
                        if (column == apiColumn) relocateConfigAddress(text, configReplacements) else text
                    }
                    "blob" -> Base64.decode(cell.getString("value"), Base64.NO_WRAP)
                    else -> throw IOException("备份含有不支持的数据库类型")
                }
            }
        }
    }
    SQLiteDatabase.create(null).use { scratch ->
        scratch.beginTransaction()
        try {
            expected.tables.forEach { table ->
                scratch.execSQL(table.sql)
                table.indexes.forEach(scratch::execSQL)
                val rows = validated.getValue(table.name)
                if (rows.isNotEmpty()) {
                    val sql = insertSql(table.name, rows.first().size)
                    rows.forEach { scratch.execSQL(sql, it) }
                }
            }
            scratch.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                if (!cursor.moveToFirst() || cursor.getString(0) != "ok") throw IOException("备份数据库校验失败")
            }
            scratch.setTransactionSuccessful()
        } finally {
            scratch.endTransaction()
        }
    }
    return ValidatedDatabase(expected, validated)
}

internal fun restoreDatabase(database: SupportSQLiteDatabase, validated: ValidatedDatabase) {
    validated.schema.tables.forEach { table ->
        database.execSQL("DELETE FROM `${table.name}`")
        database.execSQL("DELETE FROM sqlite_sequence WHERE name=?", arrayOf(table.name))
        val rows = validated.rows.getValue(table.name)
        if (rows.isNotEmpty()) {
            val sql = insertSql(table.name, rows.first().size)
            rows.forEach { database.execSQL(sql, it) }
        }
    }
}

private fun insertSql(table: String, columns: Int) = "INSERT INTO `$table` VALUES (${List(columns) { "?" }.joinToString(",")})"
