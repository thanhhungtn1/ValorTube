package com.valortube.android.data.core

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.javascriptengine.IsolateStartupParameters
import androidx.javascriptengine.JavaScriptSandbox
import com.valortube.android.data.prefs.AppSettings
import com.valortube.android.data.prefs.SbCategory
import com.valortube.android.data.services.Segment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uniffi.rusttube_android_ffi.AndroidCoreException
import uniffi.rusttube_android_ffi.FfiJsEvaluator
import uniffi.rusttube_android_ffi.FfiStreamInfo
import java.io.File
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Bridge to the Rust core (`crates/rusttube-core`, built by
 * `android/build-rust.ps1` and called through UniFFI/JNA), following the
 * ytm-rs workflow: the core owns stream resolution and third-party
 * services; Kotlin keeps the UI, Media3 playback, Room and fallback paths.
 * Every call is best-effort — `null` means "use the existing Kotlin path".
 */
object RustCore {
    private const val TAG = "RustCore"

    @Volatile
    private var initialized = false

    @Volatile
    private var appContext: Context? = null

    @Volatile
    var tvTokenProvider: (suspend () -> String?)? = null

    /**
     * The browser ("Sign in with Google") session: youtube.com's cookies joined
     * for a `Cookie` header, and the brand-account page id when there is one.
     * Playback uses it exactly as the TV sign-in's token, so Made for Kids
     * videos resolve to full quality instead of the anonymous 360p fallback.
     */
    @Volatile
    var webSessionProvider: (() -> Pair<String, String?>?)? = null

    @Volatile
    private var lastSyncedTvToken: String? = null

    @Volatile
    private var lastSyncedWebSession: String? = null

    private object AndroidJsEvaluator : FfiJsEvaluator {
        override fun eval(script: String): String {
            val ctx = appContext ?: throw AndroidCoreException.RequestFailed("missing application context")
            if (JavaScriptSandbox.isSupported()) {
                try {
                    return evalInSandbox(ctx, script)
                } catch (e: Throwable) {
                    Log.w(TAG, "JavaScriptSandbox eval failed, falling back to WebView", e)
                }
            }
            return try {
                evalInWebView(ctx, script)
            } catch (e: Throwable) {
                throw AndroidCoreException.RequestFailed(e.message ?: e.toString())
            }
        }

        private fun evalInSandbox(ctx: Context, script: String): String {
            val startMs = System.currentTimeMillis()
            val sandbox = JavaScriptSandbox.createConnectedInstanceAsync(ctx).get(15, TimeUnit.SECONDS)
            var tmpFile: File? = null
            var pfd: ParcelFileDescriptor? = null
            try {
                val params = IsolateStartupParameters().apply {
                    if (sandbox.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_ISOLATE_MAX_HEAP_SIZE)) {
                        setMaxHeapSizeBytes(128L * 1024 * 1024)
                    }
                    if (sandbox.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_EVALUATE_WITHOUT_TRANSACTION_LIMIT)) {
                        setMaxEvaluationReturnSizeBytes(8 * 1024 * 1024)
                    }
                }
                val isolate = sandbox.createIsolate(params)
                try {
                    val future = if (sandbox.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_EVALUATE_FROM_FD)) {
                        tmpFile = File.createTempFile("jsc-", ".js", ctx.cacheDir).apply {
                            writeText(script, Charsets.UTF_8)
                        }
                        pfd = ParcelFileDescriptor.open(tmpFile, ParcelFileDescriptor.MODE_READ_ONLY)
                        isolate.evaluateJavaScriptAsync(pfd)
                    } else if (script.length < 512 * 1024) {
                        isolate.evaluateJavaScriptAsync(script)
                    } else {
                        throw IllegalStateException("JS_FEATURE_EVALUATE_FROM_FD unsupported for large script")
                    }
                    val res = future.get(45, TimeUnit.SECONDS)
                    Log.i(TAG, "JS challenge solved via JavaScriptSandbox in ${System.currentTimeMillis() - startMs}ms")
                    return res
                } finally {
                    isolate.close()
                }
            } finally {
                runCatching { pfd?.close() }
                runCatching { tmpFile?.delete() }
                sandbox.close()
            }
        }

        private fun evalInWebView(ctx: Context, script: String): String {
            val startMs = System.currentTimeMillis()
            val future = CompletableFuture<String>()
            val mainHandler = Handler(Looper.getMainLooper())
            var webView: WebView? = null
            val bridge = object {
                @JavascriptInterface
                fun getScript(): String = script

                @JavascriptInterface
                fun resolve(result: String) {
                    future.complete(result)
                }

                @JavascriptInterface
                fun reject(error: String) {
                    future.completeExceptionally(IllegalStateException(error))
                }
            }
            mainHandler.post {
                try {
                    val wv = WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.allowFileAccess = false
                        settings.blockNetworkLoads = true
                        addJavascriptInterface(bridge, "__vtJsc")
                    }
                    webView = wv
                    val html = "<!doctype html><html><body><script>try{var __r=(0,eval)(__vtJsc.getScript());__vtJsc.resolve(typeof __r==='string'?__r:String(__r??''));}catch(e){__vtJsc.reject(String(e&&(e.stack||e.message)||e));}</script></body></html>"
                    wv.loadDataWithBaseURL("https://localhost/", html, "text/html", "UTF-8", null)
                } catch (t: Throwable) {
                    future.completeExceptionally(t)
                }
            }
            return try {
                val res = future.get(45, TimeUnit.SECONDS)
                Log.i(TAG, "JS challenge solved via WebView in ${System.currentTimeMillis() - startMs}ms")
                res
            } finally {
                mainHandler.post {
                    runCatching {
                        webView?.stopLoading()
                        webView?.removeJavascriptInterface("__vtJsc")
                        webView?.destroy()
                    }
                }
            }
        }
    }

    fun init(context: Context, s: AppSettings, resolvedRegion: String) {
        appContext = context.applicationContext
        if (initialized) {
            applySettings(s, resolvedRegion)
            return
        }
        runCatching {
            uniffi.rusttube_android_ffi.initCore(
                context.filesDir.absolutePath,
                context.cacheDir.absolutePath,
                proxyUrl(s),
                s.ipv4Only,
                languageOf(s),
                regionOf(s, resolvedRegion),
                s.forceOriginalAudio,
            )
            runCatching {
                uniffi.rusttube_android_ffi.setJsEvaluator(AndroidJsEvaluator)
            }.onFailure { e -> Log.w(TAG, "setJsEvaluator failed, JS-challenged clients disabled", e) }
            initialized = true
            Log.i(TAG, "rusttube-core initialized")
        }.onFailure { e -> Log.w(TAG, "core init failed, Kotlin paths only", e) }
    }

    /** Pushes changed settings into the core; cheap no-ops until initialized. */
    fun applySettings(s: AppSettings, resolvedRegion: String) {
        if (!initialized) return
        runCatching {
            uniffi.rusttube_android_ffi.setNetworkConfig(proxyUrl(s), s.ipv4Only)
            uniffi.rusttube_android_ffi.setLocale(languageOf(s), regionOf(s, resolvedRegion))
            uniffi.rusttube_android_ffi.setOriginalAudio(s.forceOriginalAudio)
        }
    }

    fun invalidateStream(videoId: String) {
        if (!initialized) return
        runCatching { uniffi.rusttube_android_ffi.invalidateStream(videoId) }
            .onFailure { e -> Log.w(TAG, "invalidateStream($videoId) failed", e) }
    }

    suspend fun syncTvToken(): Boolean {
        val token = runCatching { tvTokenProvider?.invoke() }.getOrNull()
        if (initialized && token != lastSyncedTvToken) {
            runCatching { uniffi.rusttube_android_ffi.setTvAccessToken(token) }
                .onFailure { e -> Log.w(TAG, "setTvAccessToken failed", e) }
            lastSyncedTvToken = token
        }
        return !token.isNullOrBlank()
    }

    /**
     * Pushes the browser sign-in into the core when it changed. Returns whether
     * a Google session is connected (its cookies are what signed-in playback
     * needs — the TV sign-in is optional).
     */
    fun syncWebSession(): Boolean {
        val session = runCatching { webSessionProvider?.invoke() }.getOrNull()
        val cookies = session?.first
        val pageId = session?.second
        val key = cookies?.let { "$it\u0000${pageId.orEmpty()}" }
        if (initialized && key != lastSyncedWebSession) {
            runCatching { uniffi.rusttube_android_ffi.setWebSession(cookies, pageId) }
                .onFailure { e -> Log.w(TAG, "setWebSession failed", e) }
            lastSyncedWebSession = key
        }
        return !cookies.isNullOrBlank()
    }

    /** Syncs both sign-ins; true when either can authenticate a request. */
    suspend fun syncAccount(): Boolean {
        val web = syncWebSession()
        return syncTvToken() || web
    }

    suspend fun resolveStreams(videoId: String, forceRefresh: Boolean = false): FfiStreamInfo? = withContext(Dispatchers.IO) {
        if (!initialized) return@withContext null
        syncAccount()
        runCatching {
            if (forceRefresh) uniffi.rusttube_android_ffi.invalidateStream(videoId)
            uniffi.rusttube_android_ffi.resolveStreams(videoId)
        }
            .onFailure { e -> Log.w(TAG, "resolveStreams($videoId) failed", e) }
            .getOrNull()
    }

    suspend fun sponsorSegments(server: String, videoId: String): List<Segment>? = withContext(Dispatchers.IO) {
        if (!initialized) return@withContext null
        runCatching {
            uniffi.rusttube_android_ffi.sponsorSegments(
                videoId,
                server,
                SbCategory.entries.map { it.key },
            ).mapNotNull { seg ->
                val cat = SbCategory.of(seg.category) ?: return@mapNotNull null
                Segment(
                    uuid = seg.uuid,
                    category = cat,
                    startMs = (seg.startSecs * 1000).toLong(),
                    endMs = (seg.endSecs * 1000).toLong(),
                    actionType = seg.action,
                )
            }.sortedBy { it.startMs }
        }.onFailure { e -> Log.w(TAG, "sponsorSegments($videoId) failed", e) }.getOrNull()
    }

    private fun proxyUrl(s: AppSettings): String {
        if (s.proxyType == "none" || s.proxyHost.isBlank() || s.proxyPort <= 0) return ""
        val scheme = if (s.proxyType == "socks") "socks5" else "http"
        return "$scheme://${s.proxyHost}:${s.proxyPort}"
    }

    private fun languageOf(s: AppSettings): String =
        s.contentLanguage.ifBlank { Locale.getDefault().language }.ifBlank { "en" }

    // [resolvedRegion] already folds in device location + locale fallback
    // (see DeviceRegion.resolveRegion); the core just takes the final code.
    private fun regionOf(s: AppSettings, resolvedRegion: String): String =
        s.region.ifBlank { resolvedRegion }.ifBlank { "US" }
}
