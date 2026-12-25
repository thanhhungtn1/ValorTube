package com.valortube.android.data.update

import android.content.Context
import com.valortube.android.BuildConfig
import com.valortube.android.data.prefs.K
import com.valortube.android.data.prefs.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.valortube.android.data.net.Http
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Request
import java.security.MessageDigest

interface UpdatePrefsStore {
    val checkUpdates: Boolean
    val deleteApkAfterInstall: Boolean
    val lastUpdateCheck: Long
    suspend fun setLastUpdateCheck(timeMs: Long)
}

private class SettingsUpdatePrefsStore(
    private val settings: SettingsRepository,
) : UpdatePrefsStore {
    override val checkUpdates: Boolean get() = settings.current.checkUpdates
    override val deleteApkAfterInstall: Boolean get() = settings.current.deleteApkAfterInstall
    override val lastUpdateCheck: Long get() = settings.current.lastUpdateCheck
    override suspend fun setLastUpdateCheck(timeMs: Long) {
        settings.set(K.lastUpdateCheck, timeMs)
    }
}

class AppUpdater(
    private val scope: CoroutineScope,
    private val prefs: UpdatePrefsStore,
    private val source: UpdateSource,
    private val installer: UpdateInstaller,
    private val currentVersion: String = BuildConfig.VERSION_NAME,
    private val isDebugBuild: Boolean = BuildConfig.DEBUG,
    private val clock: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    constructor(
        context: Context,
        scope: CoroutineScope,
        settings: SettingsRepository,
    ) : this(
        scope = scope,
        prefs = SettingsUpdatePrefsStore(settings),
        source = GitHubUpdateSource(updatesDir = File(context.cacheDir, "updates")),
        installer = AndroidUpdateInstaller(context),
    )

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val _showDialog = MutableStateFlow(false)
    val showDialog: StateFlow<Boolean> = _showDialog.asStateFlow()

    private var downloadJob: Job? = null
    private var pendingPermissionRetry = false

    fun dismissDialog() {
        _showDialog.value = false
    }

    fun openDialog() {
        _showDialog.value = true
    }

    fun cleanupDownloadedApks() {
        if (!prefs.deleteApkAfterInstall) return
        scope.launch(ioDispatcher) {
            runCatching { source.cleanupDownloadedApks() }
        }
    }

    fun checkForUpdate(manual: Boolean) {
        if (_state.value is UpdateState.Checking || _state.value is UpdateState.Downloading) return
        if (!manual) {
            if (isDebugBuild || !prefs.checkUpdates) return
            val lastCheck = prefs.lastUpdateCheck
            if (lastCheck > 0L && clock() - lastCheck < AUTO_CHECK_INTERVAL_MS) return
        }
        _state.value = UpdateState.Checking
        scope.launch {
            val result = try {
                source.fetchLatestRelease(currentVersion)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }
            result.fold(
                onSuccess = { release ->
                    runCatching { prefs.setLastUpdateCheck(clock()) }
                    if (release != null) {
                        _state.value = UpdateState.Available(release)
                        _showDialog.value = true
                    } else {
                        _state.value = UpdateState.UpToDate
                    }
                },
                onFailure = { e ->
                    _state.value = if (manual) {
                        UpdateState.Error(e.message ?: "Could not check for updates")
                    } else {
                        UpdateState.Idle
                    }
                },
            )
        }
    }

    fun downloadAndInstall(release: AppRelease) {
        if (_state.value is UpdateState.Downloading) return
        pendingPermissionRetry = false
        _state.value = UpdateState.Downloading(release, 0f)
        downloadJob = scope.launch {
            val result = try {
                source.downloadApk(release) { progress ->
                    if (_state.value is UpdateState.Downloading) {
                        _state.value = UpdateState.Downloading(release, progress)
                    }
                }
            } catch (ce: CancellationException) {
                if (_state.value is UpdateState.Downloading) {
                    _state.value = UpdateState.Available(release)
                }
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }
            result.fold(
                onSuccess = { file ->
                    _state.value = UpdateState.ReadyToInstall(release, file)
                    installAndHandle(release, file)
                },
                onFailure = { e ->
                    _state.value = UpdateState.Error(e.message ?: "Update download failed", release)
                },
            )
        }
    }

    fun cancelDownload() {
        val current = _state.value as? UpdateState.Downloading ?: return
        pendingPermissionRetry = false
        source.cancelDownload()
        downloadJob?.cancel()
        downloadJob = null
        _state.value = UpdateState.Available(current.release)
    }

    fun launchInstaller(file: File): InstallResult {
        val ready = (_state.value as? UpdateState.ReadyToInstall)?.takeIf { it.file == file }
        val release = ready?.release
        return if (release != null) {
            installAndHandle(release, file)
        } else {
            val res = installer.install(file)
            pendingPermissionRetry = (res == InstallResult.NeedsPermission)
            res
        }
    }

    /**
     * One-shot retry after returning from Android's "Install unknown apps" settings screen.
     * Consumes the flag immediately so declining permission or cancelling the installer never loops.
     */
    fun onHostResumed() {
        if (!pendingPermissionRetry) return
        pendingPermissionRetry = false
        val ready = _state.value as? UpdateState.ReadyToInstall ?: return
        if (installer.canRequestPackageInstalls()) {
            installAndHandle(ready.release, ready.file)
        }
    }

    private fun installAndHandle(release: AppRelease, file: File): InstallResult {
        val res = installer.install(file)
        when (res) {
            InstallResult.Launched -> {
                pendingPermissionRetry = false
            }
            InstallResult.NeedsPermission -> {
                pendingPermissionRetry = true
            }
            InstallResult.MissingFile -> {
                pendingPermissionRetry = false
                _state.value = UpdateState.Error("Downloaded APK is missing. Download again to install.", release)
            }
            InstallResult.CorruptApk -> {
                pendingPermissionRetry = false
                _state.value = UpdateState.Error("Downloaded APK is invalid or corrupted.", release)
            }
            is InstallResult.WrongPackage -> {
                pendingPermissionRetry = false
                _state.value = UpdateState.Error(
                    "APK package (${res.actual.ifBlank { "unknown" }}) does not match this app.",
                    release,
                )
            }
            is InstallResult.VersionDowngrade -> {
                pendingPermissionRetry = false
                _state.value = UpdateState.Error(
                    "APK version (${res.apkVersionCode}) is not newer than installed (${res.currentVersionCode}).",
                    release,
                )
            }
            InstallResult.WrongSigner -> {
                pendingPermissionRetry = false
                _state.value = UpdateState.Error(
                    "APK signing key does not match this installation. Uninstall once before installing.",
                    release,
                )
            }
            InstallResult.NoHandler -> {
                pendingPermissionRetry = false
                _state.value = UpdateState.Error("No package installer is available on this device.", release)
            }
        }
        return res
    }

    companion object {
        const val AUTO_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L

        internal fun extractApkVersion(fileName: String): String? {
            val stem = fileName.removeSuffix(".apk").removeSuffix(".APK")
            val m = Regex("""(\d+\.\d+\.\d+(?:-[A-Za-z0-9.]+)?)""").find(stem)
            return m?.groupValues?.getOrNull(1)
        }

        internal fun isNewer(remote: String, current: String): Boolean = compareVersions(remote, current) > 0

        internal fun compareVersions(a: String, b: String): Int {
            val pa = parseVersion(a)
            val pb = parseVersion(b)
            for (i in pa.indices) {
                val c = pa[i].compareTo(pb[i])
                if (c != 0) return c
            }
            return 0
        }

        private fun parseVersion(v: String): LongArray {
            val clean = v.trim().trimStart('v', 'V')
            val parts = clean.split('-', limit = 2)
            val nums = parts[0].split('.').map { it.toLongOrNull() ?: 0L }
            val pre = parts.getOrNull(1)?.lowercase().orEmpty()
            val stage = when {
                pre.isEmpty() -> 9L
                pre.startsWith("rc") -> 3L
                pre.startsWith("beta") -> 2L
                pre.startsWith("alpha") -> 1L
                else -> 0L
            }
            val preNum = pre.filter { it.isDigit() }.toLongOrNull() ?: 0L
            return longArrayOf(
                nums.getOrElse(0) { 0L },
                nums.getOrElse(1) { 0L },
                nums.getOrElse(2) { 0L },
                stage,
                preNum,
            )
        }
    }
}
