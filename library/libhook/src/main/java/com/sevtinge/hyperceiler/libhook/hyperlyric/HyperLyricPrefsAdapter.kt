package com.sevtinge.hyperceiler.libhook.hyperlyric

import android.content.SharedPreferences
import com.sevtinge.hyperceiler.common.utils.PrefsBridge
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Exposes HyperCeiler's live hook preferences to the vendored HyperLyric engine through the
 * [SharedPreferences] contract its upstream code expects.
 *
 * Existing HyperCeiler lyrics switch -> HyperLyric master switch `key_hook_enable`.
 * HyperLyric source is pinned to `superlyric` (xposed injection + SuperLyric mode).
 *
 * Every other HyperLyric preference uses the caller's default unless the user stored an
 * override in HyperCeiler prefs under `hyperlyric_<upstream key>`.
 */
class HyperLyricPrefsAdapter : SharedPreferences {
    companion object {
        const val KEY_HOOK_ENABLE = "key_hook_enable"
        const val KEY_HOOK_LYRIC_SOURCE = "key_hook_lyric_source"
        const val KEY_HOOK_LYRIC_MODE = "key_hook_lyric_mode"
        const val SOURCE_SUPERLYRIC = "superlyric"
        private const val LEGACY_ENABLE_KEY = "system_ui_statusbar_music_switch"
        private const val LEGACY_ENABLE_STORAGE_KEY = "prefs_key_" + LEGACY_ENABLE_KEY
        private const val OVERRIDE_STORAGE_PREFIX = "prefs_key_hyperlyric_"
    }

    private val raw: SharedPreferences?
        get() = runCatching { PrefsBridge.getSharedPreferences() }.getOrNull()

    private val overlay = ConcurrentHashMap<String, Any>()
    private val listeners = CopyOnWriteArrayList<SharedPreferences.OnSharedPreferenceChangeListener>()

    private val rawListener = SharedPreferences.OnSharedPreferenceChangeListener { _, storageKey ->
        if (storageKey == null) return@OnSharedPreferenceChangeListener
        when {
            storageKey == LEGACY_ENABLE_STORAGE_KEY -> notifyChanged(KEY_HOOK_ENABLE)
            storageKey.startsWith(OVERRIDE_STORAGE_PREFIX) -> notifyChanged(storageKey.removePrefix(OVERRIDE_STORAGE_PREFIX))
        }
    }

    init {
        runCatching { raw?.registerOnSharedPreferenceChangeListener(rawListener) }
    }

    private fun localOverride(key: String?): Any? {
        if (key == null) return null
        return runCatching { raw?.all?.get(OVERRIDE_STORAGE_PREFIX + key) }.getOrNull()
    }

    private fun mappedBoolean(key: String?, defValue: Boolean): Boolean? = when (key) {
        KEY_HOOK_ENABLE -> runCatching { PrefsBridge.getBoolean(LEGACY_ENABLE_KEY, defValue) }.getOrDefault(defValue)
        else -> null
    }

    private fun mappedString(key: String?): String? = when (key) {
        KEY_HOOK_LYRIC_SOURCE -> SOURCE_SUPERLYRIC
        else -> null
    }

    override fun getAll(): MutableMap<String, *> {
        val result = HashMap<String, Any?>()
        raw?.all?.forEach { (storageKey, value) ->
            if (storageKey.startsWith(OVERRIDE_STORAGE_PREFIX)) {
                result[storageKey.removePrefix(OVERRIDE_STORAGE_PREFIX)] = value
            }
        }
        result.putAll(overlay)
        result[KEY_HOOK_ENABLE] = getBoolean(KEY_HOOK_ENABLE, false)
        result[KEY_HOOK_LYRIC_SOURCE] = SOURCE_SUPERLYRIC
        return result
    }

    override fun getString(key: String?, defValue: String?): String? {
        val local = localOverride(key)
        if (local != null) return local.toString()
        mappedString(key)?.let { return it }
        if (key != null) overlay[key]?.let { return it.toString() }
        return defValue
    }

    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? {
        val local = localOverride(key)
        if (local is Set<*>) return local.mapNotNull { it as? String }.toMutableSet()
        if (key != null) {
            val stored = overlay[key]
            if (stored is Set<*>) return stored.mapNotNull { it as? String }.toMutableSet()
        }
        return defValues?.let { LinkedHashSet(it) }
    }

    override fun getInt(key: String?, defValue: Int): Int {
        val local = localOverride(key)
        if (local != null) {
            return when (local) {
                is Number -> local.toInt()
                is String -> local.toIntOrNull() ?: defValue
                else -> defValue
            }
        }
        if (key != null) {
            val stored = overlay[key]
            if (stored is Number) return stored.toInt()
            if (stored is String) return stored.toIntOrNull() ?: defValue
        }
        return defValue
    }

    override fun getLong(key: String?, defValue: Long): Long {
        val local = localOverride(key)
        if (local != null) {
            return when (local) {
                is Number -> local.toLong()
                is String -> local.toLongOrNull() ?: defValue
                else -> defValue
            }
        }
        if (key != null) {
            val stored = overlay[key]
            if (stored is Number) return stored.toLong()
            if (stored is String) return stored.toLongOrNull() ?: defValue
        }
        return defValue
    }

    override fun getFloat(key: String?, defValue: Float): Float {
        val local = localOverride(key)
        if (local != null) {
            return when (local) {
                is Number -> local.toFloat()
                is String -> local.toFloatOrNull() ?: defValue
                else -> defValue
            }
        }
        if (key != null) {
            val stored = overlay[key]
            if (stored is Number) return stored.toFloat()
            if (stored is String) return stored.toFloatOrNull() ?: defValue
        }
        return defValue
    }

    override fun getBoolean(key: String?, defValue: Boolean): Boolean {
        val local = localOverride(key)
        if (local != null) {
            return when (local) {
                is Boolean -> local
                is String -> local.toBooleanStrictOrNull() ?: defValue
                is Number -> local.toInt() != 0
                else -> defValue
            }
        }
        mappedBoolean(key, defValue)?.let { return it }
        if (key != null) {
            val stored = overlay[key]
            if (stored is Boolean) return stored
            if (stored is String) return stored.toBooleanStrictOrNull() ?: defValue
            if (stored is Number) return stored.toInt() != 0
        }
        return defValue
    }

    override fun contains(key: String?): Boolean {
        if (key == null) return false
        if (localOverride(key) != null) return true
        if (mappedBoolean(key, false) != null) return true
        if (mappedString(key) != null) return true
        if (overlay.containsKey(key)) return true
        return runCatching { raw?.contains(key) == true }.getOrDefault(false)
    }

    override fun edit(): SharedPreferences.Editor = EditorImpl()

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
        if (listener != null && !listeners.contains(listener)) listeners.add(listener)
    }

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
        if (listener != null) listeners.remove(listener)
    }

    private fun notifyChanged(key: String) {
        listeners.forEach { listener -> runCatching { listener.onSharedPreferenceChanged(this, key) } }
    }

    private inner class EditorImpl : SharedPreferences.Editor {
        private val pending = LinkedHashMap<String, Any?>()
        private var clearAll = false
        private var committed = false

        private fun stage(key: String?, value: Any?): SharedPreferences.Editor {
            if (key != null) {
                pending[key] = value
                clearAll = false
            }
            return this
        }

        override fun putString(key: String?, value: String?): SharedPreferences.Editor = stage(key, value)
        override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = stage(key, values?.let { LinkedHashSet(it) })
        override fun putInt(key: String?, value: Int): SharedPreferences.Editor = stage(key, value)
        override fun putLong(key: String?, value: Long): SharedPreferences.Editor = stage(key, value)
        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = stage(key, value)
        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = stage(key, value)
        override fun remove(key: String?): SharedPreferences.Editor = stage(key, null)

        override fun clear(): SharedPreferences.Editor {
            pending.clear()
            clearAll = true
            return this
        }

        override fun commit(): Boolean {
            applyChanges()
            return true
        }

        override fun apply() {
            applyChanges()
        }

        private fun applyChanges() {
            if (committed) return
            committed = true
            val changedKeys = LinkedHashSet<String>()
            if (clearAll) {
                changedKeys.addAll(overlay.keys)
                overlay.clear()
            }
            pending.forEach { (key, value) ->
                if (value == null) overlay.remove(key) else overlay[key] = value
                changedKeys.add(key)
            }
            changedKeys.forEach(::notifyChanged)
        }
    }
}
