package io.github.ellisjm69.vacuumtube

import android.util.Log
import android.webkit.JavascriptInterface
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Replaces Electron IPC. Exposed to the page as `VacuumTubeAndroid` (addJavascriptInterface);
 * the JS side is js/src/bridge.js, wrapped as `electron.ipcRenderer` by js/src/shims/electron.js.
 *
 * addJavascriptInterface exposes the object to every frame of every origin, so each call must
 *  - carry [token], which is only ever given to documents on https://www.youtube.com (it's in
 *    the script injected with addDocumentStartJavaScript, restricted to that origin), and
 *  - arrive while the top-level document is on a YouTube/Google host, and
 *  - use a channel in [Channels] for its kind of call.
 */
class Bridge(private val host: Host) {
    /** What the bridge needs from the activity. Calls arrive on WebView's JavaBridge thread. */
    interface Host {
        val config: ConfigStore
        val identity: Identity
        fun topLevelHost(): String?
        fun deeplink(): String?
        fun displayInfo(): JSONObject
        fun deviceInfo(): JSONObject
        fun cspPatched(): Boolean
        fun aboutInfo(): JSONObject
        fun fetchThirdParty(url: String): JSONObject

        // these are called on the JavaBridge thread; implementations post to the UI thread
        fun emit(channel: String, args: JSONArray)
        fun reload()
        fun exit()
        fun onLeanbackReady()
        fun setPlaying(playing: Boolean)
        fun showLink(url: String)
    }

    val token: String = ByteArray(32).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    private val background: ExecutorService = Executors.newCachedThreadPool()

    @JavascriptInterface
    fun sendSync(token: String, channel: String, argsJson: String): String {
        val rejection = check(token, channel, Channels.SYNC)
        if (rejection != null) return failure(rejection)

        return try {
            success(handleSync(channel, JSONArray(argsJson)))
        } catch (e: Exception) {
            Log.e(TAG, "sendSync($channel) failed", e)
            failure(e.message ?: e.javaClass.simpleName)
        }
    }

    @JavascriptInterface
    fun invoke(token: String, channel: String, argsJson: String, id: Int) {
        val rejection = check(token, channel, Channels.INVOKE)
        if (rejection != null) {
            reply(id, ok = false, error = rejection)
            return
        }

        val args = try {
            JSONArray(argsJson)
        } catch (e: Exception) {
            reply(id, ok = false, error = "bad arguments")
            return
        }

        // network calls go to a background thread; the rest are quick
        if (channel == "vt:fetch") {
            background.execute { run(channel, args, id) }
        } else {
            run(channel, args, id)
        }
    }

    @JavascriptInterface
    fun send(token: String, channel: String, argsJson: String) {
        val rejection = check(token, channel, Channels.SEND)
        if (rejection != null) {
            Log.w(TAG, "send($channel) rejected: $rejection")
            return
        }

        try {
            handleSend(channel, JSONArray(argsJson))
        } catch (e: Exception) {
            Log.e(TAG, "send($channel) failed", e)
        }
    }

    fun shutdown() {
        background.shutdownNow()
    }

    private fun run(channel: String, args: JSONArray, id: Int) {
        try {
            reply(id, ok = true, value = handleInvoke(channel, args))
        } catch (e: Exception) {
            Log.e(TAG, "invoke($channel) failed", e)
            reply(id, ok = false, error = e.message ?: e.javaClass.simpleName)
        }
    }

    private fun handleSync(channel: String, args: JSONArray): Any? = when (channel) {
        "get-config" -> host.config.get()
        "set-config" -> {
            val update = args.optJSONObject(0) ?: JSONObject()
            val merged = host.config.update(update)
            host.emit("config-update", JSONArray().put(merged))
            merged
        }
        "get-deeplink" -> host.deeplink()
        "can-auto-update" -> false
        "vt:display-info" -> host.displayInfo()
        "vt:device-info" -> host.deviceInfo()
        "vt:csp-status" -> host.cspPatched()
        else -> error("unhandled channel")
    }

    private fun handleInvoke(channel: String, args: JSONArray): Any? = when (channel) {
        "get-about-info", "check-for-updates" -> host.aboutInfo()
        "is-steam" -> false
        "is-focused" -> true
        "reload" -> host.reload().let { null }
        "vt:fetch" -> host.fetchThirdParty(args.getString(0))
        "vt:open-external" -> host.showLink(args.getString(0)).let { null }
        "open-project-page", "open-release-page", "open-update-download" ->
            // no browser to open on most TVs; show where to go instead
            host.showLink(BuildConfig.PROJECT_URL).let { null }
        // the rows that use these are stripped from the overlay; harmless if called
        "download-update", "install-update", "set-fullscreen", "set-on-top" -> null
        else -> error("unhandled channel")
    }

    private fun handleSend(channel: String, args: JSONArray) {
        when (channel) {
            "vt:exit" -> host.exit()
            "vt:ready" -> host.onLeanbackReady()
            "vt:playback-state" -> host.setPlaying(args.optBoolean(0, false))
        }
    }

    private fun check(token: String, channel: String, allowed: Set<String>): String? {
        if (!MessageDigest.isEqual(token.toByteArray(), this.token.toByteArray())) return "bad token"
        // the token already limits callers to www.youtube.com documents; this also refuses
        // calls while the top-level page is somewhere navigation shouldn't have allowed
        if (!host.identity.isGoogleHost(host.topLevelHost())) return "top-level page is not YouTube/Google"
        if (channel !in allowed) return "channel not allowed: $channel"
        return null
    }

    private fun reply(id: Int, ok: Boolean, value: Any? = null, error: String? = null) {
        val result = JSONObject().put("id", id).put("ok", ok)
        if (ok) result.put("value", value ?: JSONObject.NULL) else result.put("error", error ?: "failed")
        host.emit(INVOKE_RESULT, JSONArray().put(result))
    }

    private fun success(value: Any?): String = JSONObject().put("ok", true).put("value", value ?: JSONObject.NULL).toString()

    private fun failure(error: String): String = JSONObject().put("ok", false).put("error", error).toString()

    /** The channels each kind of call may use. Anything else is refused. */
    object Channels {
        val SYNC = setOf(
            "get-config", "set-config", "get-deeplink", "can-auto-update",
            "vt:display-info", "vt:device-info", "vt:csp-status",
        )
        val INVOKE = setOf(
            "get-about-info", "check-for-updates", "is-steam", "is-focused", "reload",
            "open-project-page", "open-release-page", "open-update-download",
            "download-update", "install-update", "set-fullscreen", "set-on-top",
            "vt:open-external", "vt:fetch",
        )
        val SEND = setOf("vt:exit", "vt:ready", "vt:playback-state")
    }

    companion object {
        const val JS_NAME = "VacuumTubeAndroid"
        const val INVOKE_RESULT = "__vt:invoke-result"
        private const val TAG = "VT.Bridge"
    }
}
