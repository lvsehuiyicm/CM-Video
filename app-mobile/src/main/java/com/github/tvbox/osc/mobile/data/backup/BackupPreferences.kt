package com.github.tvbox.osc.mobile.data.backup

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.util.Base64
import com.facebook.android.crypto.keychain.AndroidConceal
import com.facebook.android.crypto.keychain.SharedPrefsBackedKeyChain
import com.facebook.crypto.CryptoConfig
import com.facebook.crypto.Entity
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

internal typealias PreferenceValues = Map<String, Map<String, Any>>

/** 备份里可携带的偏好设置（当前全部可携带）。 */
internal fun portablePreferences(values: PreferenceValues): PreferenceValues = values

internal fun encodePreferences(values: PreferenceValues): JSONObject = JSONObject().apply {
    values.toSortedMap().forEach { (name, entries) ->
        put(name, JSONObject().apply {
            entries.toSortedMap().forEach { (key, value) ->
                val item = JSONObject()
                when (value) {
                    is String -> item.put("type", "string").put("value", value)
                    is Boolean -> item.put("type", "boolean").put("value", value)
                    is Int -> item.put("type", "int").put("value", value.toString())
                    is Long -> item.put("type", "long").put("value", value.toString())
                    is Float -> item.put("type", "float").put("value", value.toRawBits().toString())
                    is Set<*> -> {
                        if (value.any { it !is String }) throw IOException("不支持的偏好设置类型")
                        item.put("type", "set").put("value", JSONArray(value.filterIsInstance<String>().sorted()))
                    }
                    else -> throw IOException("不支持的偏好设置类型")
                }
                put(key, item)
            }
        })
    }
}

internal fun decodePreferences(json: JSONObject): PreferenceValues {
    if (json.length() > 512) throw IOException("备份中的偏好设置文件过多")
    val result = linkedMapOf<String, Map<String, Any>>()
    var total = 0
    json.keys().forEach { name ->
        if (name.isBlank() || name.length > 240 || name.any { it == '/' || it == '\\' || it.isISOControl() } || name == "." || name == "..") {
            throw IOException("备份中的偏好设置名称无效")
        }
        val entries = json.getJSONObject(name)
        total += entries.length()
        if (total > 100_000) throw IOException("备份中的设置项过多")
        result[name] = entries.keys().asSequence().associateWith { key ->
            val item = entries.getJSONObject(key)
            val value = item.get("value")
            when (item.getString("type")) {
                "string" -> value as? String ?: throw IOException("字符串设置格式错误")
                "boolean" -> value as? Boolean ?: throw IOException("开关设置格式错误")
                "int" -> (value as? String)?.toIntOrNull() ?: throw IOException("整数设置格式错误")
                "long" -> (value as? String)?.toLongOrNull() ?: throw IOException("长整数设置格式错误")
                "float" -> Float.fromBits((value as? String)?.toIntOrNull() ?: throw IOException("小数设置格式错误"))
                "set" -> {
                    val array = value as? JSONArray ?: throw IOException("集合设置格式错误")
                    if (array.length() > 100_000) throw IOException("集合设置过大")
                    (0 until array.length()).map { array.get(it) as? String ?: throw IOException("集合设置格式错误") }.toSet()
                }
                else -> throw IOException("备份含有不支持的设置类型")
            }
        }
    }
    if (!result.containsKey("Hawk2") || !result.containsKey("crypto.KEY_256")) {
        throw IOException("备份缺少设置数据或加密密钥")
    }
    return result
}

internal fun replacePreferences(preferences: SharedPreferences, entries: Map<String, Any>): Boolean {
    val editor = preferences.edit().clear()
    entries.forEach { (key, value) ->
        when (value) {
            is String -> editor.putString(key, value)
            is Boolean -> editor.putBoolean(key, value)
            is Int -> editor.putInt(key, value)
            is Long -> editor.putLong(key, value)
            is Float -> editor.putFloat(key, value)
            is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
            else -> throw IOException("不支持的偏好设置类型")
        }
    }
    return editor.commit()
}

/** 只在内存副本中解密和更新迁移后的路径，不切换正在运行的 Hawk 实例。 */
internal fun relocatePreferences(context: Context, values: PreferenceValues, paths: Map<String, String>, configPaths: Map<String, String> = emptyMap()): PreferenceValues {
    val replacements = paths.filter { (old, new) -> old != new }.toList()
    val configReplacements = configPaths.filter { (old, new) -> old != new }.toList()
    val timePrefix = "total_watched_ms:"
    val watchTimes = values["watch_time"]
    val restored = if (watchTimes != null && configReplacements.isNotEmpty()) {
        values + ("watch_time" to watchTimes.mapKeys { (key, _) ->
            if (key.startsWith(timePrefix)) timePrefix + relocateConfigAddress(key.removePrefix(timePrefix), configReplacements) else key
        })
    } else values
    if (restored["Hawk2"].isNullOrEmpty()) return restored
    val memory = restored.mapValues { MemoryPreferences(it.value) }.toMutableMap()
    val isolatedContext = object : ContextWrapper(context) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = memory.getOrPut(name) { MemoryPreferences(emptyMap()) }
    }
    val crypto = AndroidConceal.get().createDefaultCrypto(SharedPrefsBackedKeyChain(isolatedContext, CryptoConfig.KEY_256))
    val wasEncrypted = !values["crypto.KEY_256"].isNullOrEmpty()
    val canEncrypt = crypto.isAvailable
    if (wasEncrypted && !canEncrypt) throw IOException("当前设备无法读取此备份的加密设置")
    val pathKeys = listOf("wallpaperLocalPath", "wallpaperCachedNetworkPath", "wallpaperHistory", "danmu_font", "cmvideo_local_script_sources", "koreplay_local_script_sources")
    val configKeys = setOf("api_url", "api_history", "api_line_list", "api_line_source", "live_api_url", "live_api_history", "mobile_live_configs", "mobile_live_current")
    for ((key, value) in values.getValue("Hawk2")) {
        val raw = value as? String ?: throw IOException("备份中的加密设置格式无效")
        val delimiter = raw.indexOf('@')
        if (delimiter < 0 || !raw.substring(0, delimiter).matches(Regex("[^#@]*#[^#@]*#[0-3]V"))) {
            throw IOException("备份中的加密设置格式无效")
        }
        val payload = Base64.decode(raw.substring(delimiter + 1), Base64.DEFAULT)
        val original = String(if (wasEncrypted) crypto.decrypt(payload, Entity.create(key)) else payload, Charsets.UTF_8)
        // 只解析 JSON 语法，不根据备份中的类名加载或实例化类型。
        val parsed = JsonParser.parseString(original)
        var adjusted = original
        if (key in pathKeys) replacements.forEach { (old, new) ->
            adjusted = adjusted.replace("$old/", "$new/").replace(old.replace("/", "\\/") + "\\/", new.replace("/", "\\/") + "\\/")
        }
        // Only addresses under the managed package root move. User-managed clan paths and
        // remote subscriptions remain unchanged, including inside encrypted line/live lists.
        if (key in configKeys && configReplacements.isNotEmpty()) {
            val relocated = relocateConfigJson(parsed, configReplacements, key)
            if (relocated != parsed) adjusted = relocated.toString()
        }
        if (adjusted != original || wasEncrypted != canEncrypt) {
            val bytes = adjusted.toByteArray(Charsets.UTF_8)
            val encoded = Base64.encodeToString(if (canEncrypt) crypto.encrypt(bytes, Entity.create(key)) else bytes, Base64.NO_WRAP)
            memory.getValue("Hawk2").edit().putString(key, raw.substring(0, delimiter + 1) + encoded).commit()
        }
    }
    return memory.mapValues { (_, prefs) -> prefs.snapshot() }
}

/** Lists can be Hawk collections or a JSON document stored as a Hawk string. */
private fun relocateConfigJson(value: JsonElement, replacements: List<Pair<String, String>>, field: String, depth: Int = 0): JsonElement = when {
    depth > 64 -> throw IOException("备份中的配置设置层级过深")
    value.isJsonObject && field == "mobile_live_configs" -> JsonObject().apply {
        value.asJsonObject.entrySet().forEach { (key, child) ->
            val childField = when (key) {
                "url", "epg", "logo" -> "address"
                "id" -> "mobile_live_current"
                else -> null
            }
            add(key, if (childField == null) child else relocateConfigJson(child, replacements, childField, depth + 1))
        }
    }
    value.isJsonArray -> JsonArray().apply { value.asJsonArray.forEach { add(relocateConfigJson(it, replacements, field, depth + 1)) } }
    value.isJsonPrimitive && value.asJsonPrimitive.isString -> {
        val text = value.asString
        if (field == "mobile_live_configs") {
            val nested = runCatching { JsonParser.parseString(text) }.getOrNull()
            if (nested != null && (nested.isJsonObject || nested.isJsonArray)) {
                val relocated = relocateConfigJson(nested, replacements, field, depth + 1)
                if (relocated == nested) value else JsonPrimitive(relocated.toString())
            } else value
        } else {
            val relocated = when (field) {
                "api_line_list" -> {
                    val split = text.indexOf('\t')
                    if (split < 0) relocateConfigAddress(text, replacements)
                    else text.substring(0, split + 1) + relocateConfigAddress(text.substring(split + 1), replacements)
                }
                "mobile_live_current" -> if (text.startsWith("api:")) "api:" + relocateConfigAddress(text.removePrefix("api:"), replacements) else text
                else -> relocateConfigAddress(text, replacements)
            }
            if (relocated == text) value else JsonPrimitive(relocated)
        }
    }
    else -> value
}

internal fun relocateConfigAddress(value: String, replacements: List<Pair<String, String>>): String {
    val replacement = replacements.firstOrNull { (old, _) -> value.startsWith("$old/") } ?: return value
    return replacement.second + value.removePrefix(replacement.first)
}

private class MemoryPreferences(initial: Map<String, Any>) : SharedPreferences {
    private val values = initial.toMutableMap()
    fun snapshot(): Map<String, Any> = values.toMap()
    override fun getAll(): MutableMap<String, *> = values.toMutableMap()
    override fun contains(key: String?) = values.containsKey(key)
    override fun getString(key: String?, defValue: String?) = values[key] as? String ?: defValue
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, defValues: MutableSet<String>?) = (values[key] as? Set<String>)?.toMutableSet() ?: defValues
    override fun getInt(key: String?, defValue: Int) = values[key] as? Int ?: defValue
    override fun getLong(key: String?, defValue: Long) = values[key] as? Long ?: defValue
    override fun getFloat(key: String?, defValue: Float) = values[key] as? Float ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean) = values[key] as? Boolean ?: defValue
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val pending = linkedMapOf<String, Any?>()
        private var clear = false
        override fun putString(key: String?, value: String?) = apply { pending[requireNotNull(key)] = value }
        override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { pending[requireNotNull(key)] = values?.toSet() }
        override fun putInt(key: String?, value: Int) = apply { pending[requireNotNull(key)] = value }
        override fun putLong(key: String?, value: Long) = apply { pending[requireNotNull(key)] = value }
        override fun putFloat(key: String?, value: Float) = apply { pending[requireNotNull(key)] = value }
        override fun putBoolean(key: String?, value: Boolean) = apply { pending[requireNotNull(key)] = value }
        override fun remove(key: String?) = apply { pending[requireNotNull(key)] = null }
        override fun clear() = apply { clear = true }
        override fun commit(): Boolean {
            if (clear) values.clear()
            pending.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
            return true
        }
        override fun apply() { commit() }
    }
}
