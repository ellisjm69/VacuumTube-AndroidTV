package io.github.ellisjm69.vacuumtube

import android.content.SharedPreferences
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigStoreTest {
    private val generated = JSONObject(
        """{"defaults":{"adblock":true,"volume":100,"device_discoverability":true,"disabled_tabs":[]},
            "android":{"device_discoverability":false}}""",
    )

    @Test
    fun `defaults, android changes, then saved values`() {
        val prefs = FakePrefs()
        val store = ConfigStore(ConfigStore.mergeDefaults(generated), prefs)

        val config = store.get()
        assertTrue(config.getBoolean("adblock"))
        assertFalse(config.getBoolean("device_discoverability"))
        assertEquals(36, config.getString("sponsorblock_uuid").length)

        val updated = store.update(JSONObject().put("adblock", false))
        assertFalse(updated.getBoolean("adblock"))
        assertEquals(100, updated.getInt("volume"))

        // persisted, uuid stable, only touched keys stored
        val reloaded = ConfigStore(ConfigStore.mergeDefaults(generated), prefs)
        assertFalse(reloaded.get().getBoolean("adblock"))
        assertEquals(config.getString("sponsorblock_uuid"), reloaded.get().getString("sponsorblock_uuid"))
        assertEquals(setOf("adblock", "sponsorblock_uuid"), JSONObject(prefs.values["overrides"] as String).keys().asSequence().toSet())
    }

    @Test
    fun `corrupt saved config starts over`() {
        val prefs = FakePrefs().apply { values["overrides"] = "{not json" }
        assertTrue(ConfigStore(ConfigStore.mergeDefaults(generated), prefs).get().getBoolean("adblock"))
    }

    private class FakePrefs : SharedPreferences {
        val values = mutableMapOf<String, Any?>()
        override fun getAll(): Map<String, *> = values
        override fun getString(key: String, defValue: String?) = values[key] as String? ?: defValue
        override fun getStringSet(key: String, defValues: Set<String>?) = defValues
        override fun getInt(key: String, defValue: Int) = defValue
        override fun getLong(key: String, defValue: Long) = defValue
        override fun getFloat(key: String, defValue: Float) = defValue
        override fun getBoolean(key: String, defValue: Boolean) = defValue
        override fun contains(key: String) = key in values
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {}
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            override fun putString(key: String, value: String?) = apply { pending[key] = value }
            override fun putStringSet(key: String, values: Set<String>?) = apply { pending[key] = values }
            override fun putInt(key: String, value: Int) = apply { pending[key] = value }
            override fun putLong(key: String, value: Long) = apply { pending[key] = value }
            override fun putFloat(key: String, value: Float) = apply { pending[key] = value }
            override fun putBoolean(key: String, value: Boolean) = apply { pending[key] = value }
            override fun remove(key: String) = apply { pending[key] = null }
            override fun clear() = apply { values.clear() }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() { values.putAll(pending) }
        }
    }
}
