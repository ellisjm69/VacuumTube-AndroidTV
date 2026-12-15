package io.github.ellisjm69.vacuumtube

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONObject
import java.util.UUID

/**
 * Port of upstream src/config.js. The config the page sees is
 *     upstream defaults  <  Android default changes  <  the user's saved values
 * Defaults come from assets/config-defaults.json, generated from upstream's `defaults` by
 * js/build.mjs. Only values the page has set are stored, as one JSON object in
 * SharedPreferences, so new upstream defaults apply to keys the user never touched.
 */
class ConfigStore(
    private val defaults: JSONObject,
    private val prefs: SharedPreferences,
) {
    private val lock = Any()
    private val overrides: JSONObject = load()

    init {
        synchronized(lock) {
            // sponsorblock wants a stable per-user id; upstream generates it into the defaults once
            if (!overrides.has(SPONSORBLOCK_UUID) || overrides.optString(SPONSORBLOCK_UUID).isEmpty()) {
                overrides.put(SPONSORBLOCK_UUID, UUID.randomUUID().toString())
                save()
            }
        }
    }

    /** The full merged config, as upstream's get-config / set-config return it. */
    fun get(): JSONObject = synchronized(lock) {
        val merged = JSONObject()
        for (key in defaults.keys()) merged.put(key, defaults.get(key))
        for (key in overrides.keys()) merged.put(key, overrides.get(key))
        merged
    }

    /** Upstream: config = { ...defaults, ...config, ...newConfig }. Returns the merged config. */
    fun update(newConfig: JSONObject): JSONObject {
        synchronized(lock) {
            for (key in newConfig.keys()) overrides.put(key, newConfig.get(key))
            save()
        }
        return get()
    }

    private fun load(): JSONObject {
        val stored = prefs.getString(KEY_OVERRIDES, null) ?: return JSONObject()
        return try {
            JSONObject(stored)
        } catch (_: Exception) {
            // upstream backs up an invalid config and starts over; there's nothing to back up to here
            JSONObject()
        }
    }

    private fun save() {
        prefs.edit { putString(KEY_OVERRIDES, overrides.toString()) }
    }

    companion object {
        private const val PREFS = "vacuumtube_config"
        private const val KEY_OVERRIDES = "overrides"
        private const val SPONSORBLOCK_UUID = "sponsorblock_uuid"

        fun create(context: Context): ConfigStore {
            val generated = context.assets.open("config-defaults.json").bufferedReader().use { JSONObject(it.readText()) }
            return ConfigStore(mergeDefaults(generated), context.getSharedPreferences(PREFS, Context.MODE_PRIVATE))
        }

        /** upstream `defaults` with the `android` changes applied on top. */
        fun mergeDefaults(generated: JSONObject): JSONObject {
            val merged = JSONObject()
            val upstream = generated.getJSONObject("defaults")
            for (key in upstream.keys()) merged.put(key, upstream.get(key))
            generated.optJSONObject("android")?.let { android ->
                for (key in android.keys()) merged.put(key, android.get(key))
            }
            return merged
        }
    }
}
