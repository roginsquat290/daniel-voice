package com.pasapasdev.guidage.testutil

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import java.io.File

/**
 * Contexte minimal pour les tests JVM (sans Robolectric) : préférences en mémoire et dossiers temporaires.
 * Suffit pour Prefs, Shortcuts et AiRouter.
 */
class FakeContext(private val root: File = createTempDir()) : ContextWrapper(null) {
    private val stores = HashMap<String, MemoryPrefs>()

    override fun getApplicationContext(): Context = this
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
        stores.getOrPut(name) { MemoryPrefs() }
    override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
    override fun getExternalFilesDir(type: String?): File = File(root, "ext").apply { mkdirs() }
    override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
    override fun getPackageName(): String = "com.pasapasdev.guidage"

    companion object {
        private fun createTempDir(): File =
            java.nio.file.Files.createTempDirectory("guidage-test").toFile().apply { deleteOnExit() }
    }
}

/** SharedPreferences en mémoire, à écriture immédiate. */
class MemoryPrefs : SharedPreferences {
    private val map = HashMap<String, Any?>()
    private val listeners = mutableSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()

    override fun getAll(): Map<String, *> = HashMap(map)
    override fun getString(key: String, defValue: String?): String? = if (map.containsKey(key)) map[key] as String? else defValue
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, defValues: Set<String>?): Set<String>? =
        if (map.containsKey(key)) map[key] as Set<String>? else defValues
    override fun getInt(key: String, defValue: Int): Int = (map[key] as Int?) ?: defValue
    override fun getLong(key: String, defValue: Long): Long = (map[key] as Long?) ?: defValue
    override fun getFloat(key: String, defValue: Float): Float = (map[key] as Float?) ?: defValue
    override fun getBoolean(key: String, defValue: Boolean): Boolean = (map[key] as Boolean?) ?: defValue
    override fun contains(key: String): Boolean = map.containsKey(key)
    override fun edit(): SharedPreferences.Editor = Ed()
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener) { listeners.add(l) }
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener) { listeners.remove(l) }

    private inner class Ed : SharedPreferences.Editor {
        private val pending = HashMap<String, Any?>()
        private val removed = mutableSetOf<String>()
        private var clear = false
        override fun putString(key: String, value: String?) = apply { pending[key] = value }
        override fun putStringSet(key: String, values: Set<String>?) = apply { pending[key] = values?.toSet() }
        override fun putInt(key: String, value: Int) = apply { pending[key] = value }
        override fun putLong(key: String, value: Long) = apply { pending[key] = value }
        override fun putFloat(key: String, value: Float) = apply { pending[key] = value }
        override fun putBoolean(key: String, value: Boolean) = apply { pending[key] = value }
        override fun remove(key: String) = apply { removed.add(key) }
        override fun clear() = apply { clear = true }
        override fun commit(): Boolean {
            if (clear) map.clear()
            removed.forEach { map.remove(it) }
            map.putAll(pending)
            return true
        }
        override fun apply() { commit() }
    }
}
