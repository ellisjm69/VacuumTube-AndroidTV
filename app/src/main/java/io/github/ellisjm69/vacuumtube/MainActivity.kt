package io.github.ellisjm69.vacuumtube

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.core.view.DisplayCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.webkit.ServiceWorkerClientCompat
import androidx.webkit.ServiceWorkerControllerCompat
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream

class MainActivity : ComponentActivity(), Bridge.Host {
    override lateinit var config: ConfigStore
        private set
    override lateinit var identity: Identity
        private set

    private lateinit var container: FrameLayout
    private lateinit var webView: WebView
    private lateinit var errorView: TextView
    private lateinit var bridge: Bridge
    private lateinit var interceptor: DocumentInterceptor
    private lateinit var navigation: NavigationPolicy
    private lateinit var fetcher: ThirdPartyFetcher
    private lateinit var preloadScript: String

    private var documentStartInjection = false
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    // read from the JavaBridge thread
    @Volatile private var topLevelHost: String? = null
    @Volatile private var leanbackReady = false
    @Volatile private var pendingDeeplink: String? = null
    @Volatile private var viewport: Viewport? = null
    @Volatile private var destroyed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        identity = Identity.load(this)
        config = ConfigStore.create(this)
        interceptor = DocumentInterceptor(identity)
        navigation = NavigationPolicy(identity)
        fetcher = ThirdPartyFetcher(identity)
        bridge = Bridge(this)
        pendingDeeplink = deeplinkFrom(intent)

        setUpWindow()
        createViews()
        configureWebView()
        installBackFallback()

        Log.i(TAG, "WebView ${WebViewCompat.getCurrentWebViewPackage(this)?.versionName}, UA: ${identity.userAgent}")
        loadLeanback()
    }

    //---- window, views ------------------------------------------------------------------

    private fun setUpWindow() {
        // draw edge to edge like Cobalt; leanback keeps its own title-safe margins.
        // If the device has system bars they're hidden, and any that can't be are padded around.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun createViews() {
        container = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        ViewCompat.setOnApplyWindowInsetsListener(container) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        webView = WebView(this)
        container.addView(webView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        errorView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.BLACK)
            textSize = 24f
            gravity = Gravity.CENTER
            text = getString(R.string.load_error)
            visibility = View.GONE
        }
        container.addView(errorView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        setContentView(container)

        webView.addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            updateViewport(right - left, bottom - top)
        }
    }

    //---- WebView --------------------------------------------------------------------------

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun configureWebView() {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false // leanback autoplays

            // a 1920 CSS px layout zoomed to fit (see Viewport.kt and the README)
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            textZoom = 100 // ignore the system font scale, as Cobalt does
            layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL // no text autosizing

            userAgentString = identity.userAgent
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            cacheMode = WebSettings.LOAD_DEFAULT
        }

        applyUserAgentMetadata(webView.settings)

        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(webView.settings, false)
        }

        webView.apply {
            setBackgroundColor(Color.BLACK)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isFocusable = true
            isFocusableInTouchMode = true
            // Android 8+ would draw its own highlight over a focused view; leanback draws focus itself
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) defaultFocusHighlightEnabled = false
            setInitialScale(currentViewport().initialScalePercent)
            webViewClient = Client()
            webChromeClient = Chrome()
            addJavascriptInterface(bridge, Bridge.JS_NAME)
            requestFocus()
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_BASIC_USAGE) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_SHOULD_INTERCEPT_REQUEST)
        ) {
            // the /tv document can also be fetched by YouTube's service worker
            ServiceWorkerControllerCompat.getInstance().setServiceWorkerClient(object : ServiceWorkerClientCompat() {
                override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? =
                    interceptRequest(request, fromServiceWorker = true)
            })
        }

        preloadScript = "globalThis.__vtBoot=${JSONObject().put("token", bridge.token)};\n" +
            assets.open("preload.js").bufferedReader().use { it.readText() }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(webView, preloadScript, setOf(NavigationPolicy.YOUTUBE_ORIGIN))
            documentStartInjection = true
        } else {
            Log.w(TAG, "addDocumentStartJavaScript unsupported (WebView too old); injecting in onPageStarted, which can be too late for some modules")
        }
    }

    /** Client hints as upstream sets them through CDP: brand VacuumTube, platform Starboard. */
    private fun applyUserAgentMetadata(settings: WebSettings) {
        try {
            val brand = UserAgentMetadata.BrandVersion.Builder()
                .setBrand(identity.brand)
                .setMajorVersion(identity.cobaltMajorVersion)
                .setFullVersion(identity.clientHintFullVersion)
                .build()

            val metadata = UserAgentMetadata.Builder()
                .setBrandVersionList(listOf(brand))
                .setFullVersion(identity.clientHintFullVersion)
                .setPlatform(identity.clientHintPlatform)
                .setPlatformVersion("")
                .setArchitecture(identity.clientHintArchitecture)
                .setModel("")
                .setMobile(false)
                .setBitness(identity.clientHintBitness)
                .setWow64(false)
                .build()

            if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
                WebSettingsCompat.setUserAgentMetadata(settings, metadata)
            } else {
                Log.w(TAG, "USER_AGENT_METADATA unsupported; client hints will be WebView's own")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Could not set user agent metadata", e)
        }
    }

    private fun interceptRequest(request: WebResourceRequest, fromServiceWorker: Boolean): WebResourceResponse? {
        val url = request.url
        if (url.host in NavigationPolicy.BLOCKED_HOSTS) {
            return WebResourceResponse("text/plain", "utf-8", 204, "No Content", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }

        if (request.isForMainFrame) topLevelHost = url.host // before the document's scripts can call the bridge

        val isDocument = request.isForMainFrame || fromServiceWorker
        if (isDocument && interceptor.matches(request.method, url.toString())) {
            return interceptor.intercept(url.toString(), request.requestHeaders ?: emptyMap())
        }

        return null
    }

    private inner class Client : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            interceptRequest(request, fromServiceWorker = false)

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val allowed = navigation.allows(request.url.toString(), request.isForMainFrame)
            if (!allowed) Log.w(TAG, "Blocked navigation to ${request.url}")
            if (allowed && request.isForMainFrame) topLevelHost = request.url.host
            return !allowed
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            topLevelHost = url.toUri().host
            errorView.isVisible = false

            if (!documentStartInjection && topLevelHost == NavigationPolicy.YOUTUBE_HOST) {
                view.evaluateJavascript(preloadScript, null)
            }
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            topLevelHost = url.toUri().host
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (!request.isForMainFrame) return
            Log.w(TAG, "Main frame failed to load: ${error.errorCode} ${error.description}")
            leanbackReady = false
            showError()
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // the renderer crashed or was killed for memory; start over rather than crash the app
            val crashed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) detail.didCrash() else null
            Log.e(TAG, "Renderer gone (crashed: $crashed), recreating")
            container.removeView(webView)
            webView.destroy()
            recreate()
            return true
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            if (customView != null) {
                callback.onCustomViewHidden()
                return
            }

            customView = view
            customViewCallback = callback
            container.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            webView.visibility = View.INVISIBLE
            view.requestFocus()
        }

        override fun onHideCustomView() {
            hideCustomView()
        }

        // without this WebView shows a grey play-button poster before videos start
        override fun getDefaultVideoPoster(): Bitmap = createBitmap(1, 1)

        override fun onPermissionRequest(request: PermissionRequest) {
            // Widevine (protected media) for YouTube only; nothing else (no mic/camera)
            val wanted = request.resources.filter { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }
            if (request.origin.host == NavigationPolicy.YOUTUBE_HOST && wanted.isNotEmpty()) {
                request.grant(wanted.toTypedArray())
            } else {
                request.deny()
            }
        }

        override fun onConsoleMessage(message: ConsoleMessage): Boolean {
            if (BuildConfig.DEBUG || message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                Log.println(
                    if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) Log.ERROR else Log.DEBUG,
                    "VT.Console",
                    "${message.message()} (${message.sourceId()}:${message.lineNumber()})",
                )
            }
            return true
        }
    }

    private fun hideCustomView() {
        val view = customView ?: return
        container.removeView(view)
        customView = null
        webView.visibility = View.VISIBLE
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        webView.requestFocus()
    }

    private fun showError() {
        errorView.isVisible = true
        errorView.requestFocus()
    }

    private fun retry() {
        errorView.isVisible = false
        webView.requestFocus()
        loadLeanback()
    }

    private fun loadLeanback() {
        topLevelHost = NavigationPolicy.YOUTUBE_HOST
        webView.loadUrl(NavigationPolicy.YOUTUBE_TV_URL)
    }

    //---- input ----------------------------------------------------------------------------

    // Activity.dispatchKeyEvent is public API; lint flags it only because androidx's
    // ComponentActivity overrides it with a library-restricted annotation
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode

        if (KeyMapping.isBack(code)) return handleBack(event)

        if (errorView.isVisible) {
            if (event.action == KeyEvent.ACTION_UP && isSelect(code)) retry()
            return true
        }

        KeyMapping.gamepadReplacement(code)?.let { replacement ->
            return webView.dispatchKeyEvent(copyWithKeyCode(event, replacement))
        }

        KeyMapping.cobaltKeyCode(code)?.let { cobaltCode ->
            if (!leanbackReady) return super.dispatchKeyEvent(event)
            if (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP) {
                val type = if (event.action == KeyEvent.ACTION_DOWN) "keydown" else "keyup"
                emit("vt:key", JSONArray().put(JSONObject().put("type", type).put("keyCode", cobaltCode)))
            }
            return true
        }

        return super.dispatchKeyEvent(event)
    }

    /** Back is Escape to leanback (as on Cobalt); leanback decides what it means, including exiting at the root. */
    private fun handleBack(event: KeyEvent): Boolean {
        if (customView != null) {
            if (event.action == KeyEvent.ACTION_UP) hideCustomView()
            return true
        }

        val released = event.action == KeyEvent.ACTION_UP && !event.isCanceled

        // a page other than leanback (e.g. a Google sign-in page): browser-style back
        if (webView.url?.toUri()?.host != NavigationPolicy.YOUTUBE_HOST && !errorView.isVisible) {
            if (released) {
                if (webView.canGoBack()) webView.goBack() else finish()
            }
            return true
        }

        if (!leanbackReady || errorView.isVisible) {
            // nothing on screen that could handle it
            if (released) finish()
            return true
        }

        webView.dispatchKeyEvent(copyWithKeyCode(event, KeyEvent.KEYCODE_ESCAPE))
        return true
    }

    /**
     * If Back arrives as a back *gesture/callback* instead of a key event (predictive back), it
     * never reaches dispatchKeyEvent; send leanback a full Escape press from here instead.
     */
    private fun installBackFallback() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val now = android.os.SystemClock.uptimeMillis()
                handleBack(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 0))
                handleBack(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 0))
            }
        })
    }

    private fun isSelect(code: Int) =
        code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER ||
            code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BUTTON_A

    private fun copyWithKeyCode(event: KeyEvent, keyCode: Int) = KeyEvent(
        event.downTime, event.eventTime, event.action, keyCode, event.repeatCount,
        0, event.deviceId, 0, event.flags, event.source,
    )

    //---- lifecycle ------------------------------------------------------------------------

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        val link = deeplinkFrom(intent) ?: return
        if (leanbackReady) {
            emit("deeplink", JSONArray().put(link))
        } else {
            pendingDeeplink = link
        }
    }

    override fun onStart() {
        super.onStart()
        webView.onResume()
    }

    override fun onStop() {
        // leaving the app pauses playback, as the official app does
        emit("vt:pause-media", JSONArray())
        setPlaying(false)
        webView.onPause()
        CookieManager.getInstance().flush()
        super.onStop()
    }

    override fun onDestroy() {
        destroyed = true
        bridge.shutdown()
        if (::webView.isInitialized) {
            container.removeView(webView)
            webView.destroy()
        }
        super.onDestroy()
    }

    //---- viewport -------------------------------------------------------------------------

    private fun currentViewport(): Viewport {
        viewport?.let { return it }

        val metrics = resources.displayMetrics
        val (width, height) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            metrics.widthPixels to metrics.heightPixels
        }

        return buildViewport(width, height).also { viewport = it }
    }

    private fun updateViewport(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        viewport = buildViewport(width, height)
    }

    private fun buildViewport(width: Int, height: Int): Viewport {
        @Suppress("DEPRECATION")
        val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else windowManager.defaultDisplay
        // DisplayCompat reads the real panel size on Android TVs whose Display.getMode() reports the UI size
        val mode = display?.let { DisplayCompat.getMode(this, it) }

        return Viewport(
            viewWidthPx = width,
            viewHeightPx = height,
            density = resources.displayMetrics.density,
            physicalWidth = mode?.physicalWidth ?: 0,
            physicalHeight = mode?.physicalHeight ?: 0,
        )
    }

    //---- Bridge.Host ----------------------------------------------------------------------

    override fun topLevelHost(): String? = topLevelHost

    override fun deeplink(): String? {
        // read once at page load (h5vcc's initialDeepLink); a later reload shouldn't reopen it
        val link = pendingDeeplink
        pendingDeeplink = null
        return link
    }

    override fun displayInfo(): JSONObject {
        val v = currentViewport()
        return JSONObject()
            .put("viewWidthPx", v.viewWidthPx)
            .put("viewHeightPx", v.viewHeightPx)
            .put("density", v.density.toDouble())
            .put("cssWidth", v.cssWidth)
            .put("cssHeight", v.cssHeight)
            .put("physicalWidth", v.physicalWidth)
            .put("physicalHeight", v.physicalHeight)
    }

    override fun deviceInfo(): JSONObject {
        val name = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            Settings.Global.getString(contentResolver, Settings.Global.DEVICE_NAME)
        } else {
            null
        }

        return JSONObject()
            .put("deviceName", name?.takeIf { it.isNotBlank() } ?: Build.MODEL)
            .put("arch", Identity.nodeArch(identity.abi))
            .put("osRelease", Build.VERSION.RELEASE)
            .put("hardwareDecoders", hardwareDecoders?.let { org.json.JSONArray(it) } ?: JSONObject.NULL)
    }

    private val hardwareDecoders: List<String>? by lazy { VideoDecoders.hardwareFamilies() }

    override fun cspPatched(): Boolean = interceptor.lastDocumentPatched

    override fun aboutInfo(): JSONObject = JSONObject()
        .put("status", "unsupported")
        .put("currentVersion", identity.version)
        .put("latestVersion", "")
        .put("platform", "android")
        .put("arch", Identity.nodeArch(identity.abi))
        .put("installationType", "sideload")
        .put("canAutoUpdate", false)
        .put("progress", JSONObject.NULL)

    override fun fetchThirdParty(url: String): JSONObject = fetcher.fetch(url)

    override fun emit(channel: String, args: JSONArray) {
        // serialized now, on the caller's thread, so later changes to `args` don't leak in
        val script = "window.__vtEmit&&window.__vtEmit(${JSONObject.quote(channel)},${JSONObject.quote(args.toString())})"
        runOnUiThread {
            if (!destroyed) webView.evaluateJavascript(script, null)
        }
    }

    override fun reload() {
        runOnUiThread { if (!destroyed) webView.reload() }
    }

    override fun exit() {
        runOnUiThread { finish() }
    }

    override fun onLeanbackReady() {
        leanbackReady = true
    }

    override fun setPlaying(playing: Boolean) {
        runOnUiThread {
            if (playing) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    override fun showLink(url: String) {
        runOnUiThread { Toast.makeText(this, getString(R.string.open_link, url), Toast.LENGTH_LONG).show() }
    }

    private fun deeplinkFrom(intent: Intent?): String? {
        val raw = intent?.dataString ?: intent?.getStringExtra(EXTRA_DEEPLINK) ?: return null
        return Deeplinks.normalize(raw)
    }

    companion object {
        private const val TAG = "VT"
        const val EXTRA_DEEPLINK = "deeplink"
    }
}
