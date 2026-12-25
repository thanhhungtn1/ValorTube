package com.valortube.android.data.update

import com.valortube.android.BuildConfig
import com.valortube.android.data.net.Http
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicReference
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

interface UpdateSource {
    suspend fun fetchLatestRelease(currentVersion: String): Result<AppRelease?>
    suspend fun downloadApk(release: AppRelease, onProgress: (Float) -> Unit): Result<File>
    fun cancelDownload()
    fun cleanupDownloadedApks()
}

class GitHubUpdateSource(
    private val updatesDir: File,
    private val repo: String = BuildConfig.UPDATE_REPO,
    private val includePrereleases: Boolean = false,
    private val apiClient: OkHttpClient = Http.client,
    private val downloadClient: OkHttpClient = Http.mediaClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : UpdateSource {
    private val json = Json { ignoreUnknownKeys = true }
    private val activeCall = AtomicReference<Call?>(null)
    private val allowedDownloadPrefix = "https://github.com/$repo/releases/download/"

    override suspend fun fetchLatestRelease(currentVersion: String): Result<AppRelease?> =
        withContext(ioDispatcher) {
            runCatching {
                val req = Request.Builder()
                    .url("https://api.github.com/repos/$repo/releases?per_page=15")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", Http.BROWSER_UA)
                    .build()
                val body = apiClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val rateLimited = resp.code == 403 || resp.code == 429 ||
                            resp.header("X-RateLimit-Remaining") == "0"
                        if (rateLimited) {
                            error("GitHub API rate limit reached. Try again later.")
                        }
                        error("GitHub returned HTTP ${resp.code}")
                    }
                    resp.body.string()
                }
                parseLatestRelease(body, currentVersion)
            }
        }

    internal fun parseLatestRelease(
        body: String,
        currentVersion: String,
        fetchSums: (String) -> String? = ::fetchSumsText,
    ): AppRelease? {
        val releases = json.parseToJsonElement(body).jsonArray
        var best: AppRelease? = null
        for (item in releases) {
            val obj = item.jsonObject
            if (obj["draft"]?.jsonPrimitive?.booleanOrNull == true) continue
            if (!includePrereleases && obj["prerelease"]?.jsonPrimitive?.booleanOrNull == true) continue
            val tag = obj["tag_name"]?.jsonPrimitive?.content ?: continue
            val assets = obj["assets"] as? JsonArray ?: continue
            val parsed = pickApkAsset(tag, obj, assets, fetchSums) ?: continue
            if (!AppUpdater.isNewer(parsed.version, currentVersion)) continue
            // If an APK is mirrored on another release, prefer the dedicated android-* release notes.
            val cmp = if (best == null) 1 else AppUpdater.compareVersions(parsed.version, best.version)
            if (cmp > 0 || (cmp == 0 && best != null && parsed.tag.startsWith("android-") && !best.tag.startsWith("android-"))) {
                best = parsed
            }
        }
        return best
    }

    private fun pickApkAsset(
        tag: String,
        releaseObj: JsonObject,
        assets: JsonArray,
        fetchSums: (String) -> String?,
    ): AppRelease? {
        var cachedSumsText: String? = null
        var sumsFetched = false

        for (a in assets) {
            val obj = a.jsonObject
            val name = obj["name"]?.jsonPrimitive?.content ?: continue
            if (!isSafeApkName(name)) continue
            val url = obj["browser_download_url"]?.jsonPrimitive?.content ?: continue
            if (!url.startsWith(allowedDownloadPrefix)) continue

            val directDigest = normalizeSha256(obj["digest"]?.jsonPrimitive?.content?.removePrefix("sha256:"))
            val sha256 = directDigest ?: run {
                if (!sumsFetched) {
                    sumsFetched = true
                    cachedSumsText = findSumsUrl(assets)?.let(fetchSums)
                }
                cachedSumsText?.let { parseSha256FromSums(it, name) }
            } ?: continue // Refuse unverified releases without a valid SHA-256 checksum.

            val version = AppUpdater.extractApkVersion(name) ?: tag.trim().trimStart('v', 'V')
            val size = obj["size"]?.jsonPrimitive?.longOrNull ?: 0L

            return AppRelease(
                tag = tag,
                version = version,
                name = releaseObj["name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: tag,
                notes = releaseObj["body"]?.jsonPrimitive?.content.orEmpty(),
                apkName = name,
                apkUrl = url,
                apkSize = size,
                sha256 = sha256,
            )
        }
        return null
    }

    private fun findSumsUrl(assets: JsonArray): String? = assets.firstNotNullOfOrNull { a ->
        val o = a.jsonObject
        val n = o["name"]?.jsonPrimitive?.content
        val u = o["browser_download_url"]?.jsonPrimitive?.content
        if (n == "SHA256SUMS.txt" && u != null && u.startsWith(allowedDownloadPrefix)) u else null
    }

    private fun fetchSumsText(sumsUrl: String): String? {
        if (!sumsUrl.startsWith(allowedDownloadPrefix)) return null
        return runCatching {
            val req = Request.Builder()
                .url(sumsUrl)
                .header("User-Agent", Http.BROWSER_UA)
                .build()
            apiClient.newCall(req).execute().use { r ->
                if (r.isSuccessful) r.body.string() else null
            }
        }.getOrNull()
    }

    override suspend fun downloadApk(
        release: AppRelease,
        onProgress: (Float) -> Unit,
    ): Result<File> = withContext(ioDispatcher) {
        if (!isSafeApkName(release.apkName)) {
            return@withContext Result.failure(IllegalArgumentException("Unsafe APK filename"))
        }
        if (!release.apkUrl.startsWith(allowedDownloadPrefix)) {
            return@withContext Result.failure(IllegalArgumentException("Disallowed APK download URL"))
        }
        val expectedSha = normalizeSha256(release.sha256)
            ?: return@withContext Result.failure(IllegalArgumentException("Missing valid SHA-256 checksum for APK"))

        if (updatesDir.exists()) updatesDir.deleteRecursively()
        updatesDir.mkdirs()

        val tmp = File(updatesDir, "${release.apkName}.tmp")
        val dest = File(updatesDir, release.apkName)
        val req = Request.Builder()
            .url(release.apkUrl)
            .header("User-Agent", Http.BROWSER_UA)
            .build()
        val call = downloadClient.newCall(req)
        activeCall.set(call)
        val cancelHook = coroutineContext.job.invokeOnCompletion { cause ->
            if (cause != null) call.cancel()
        }

        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) error("Download failed (HTTP ${resp.code})")
                val body = resp.body
                val total = body.contentLength().takeIf { it > 0 } ?: release.apkSize
                val digest = MessageDigest.getInstance("SHA-256")
                var written = 0L
                body.byteStream().use { input ->
                    tmp.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            written += n
                            if (total > 0) {
                                onProgress((written.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
                coroutineContext.ensureActive()
                if (release.apkSize > 0 && tmp.length() != release.apkSize) {
                    error("Downloaded APK is incomplete")
                }
                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                if (actualSha != expectedSha) {
                    error("APK checksum verification failed")
                }
                if (dest.exists()) dest.delete()
                if (!tmp.renameTo(dest)) {
                    error("Could not save downloaded APK")
                }
            }
            Result.success(dest)
        } catch (ce: CancellationException) {
            tmp.delete()
            throw ce
        } catch (t: Throwable) {
            tmp.delete()
            dest.delete()
            Result.failure(t)
        } finally {
            cancelHook.dispose()
            activeCall.compareAndSet(call, null)
        }
    }

    override fun cancelDownload() {
        activeCall.getAndSet(null)?.cancel()
    }

    override fun cleanupDownloadedApks() {
        if (updatesDir.exists()) updatesDir.deleteRecursively()
    }

    companion object {
        private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")

        internal fun normalizeSha256(raw: String?): String? =
            raw?.trim()?.lowercase()?.takeIf { SHA256_REGEX.matches(it) }

        internal fun isSafeApkName(name: String): Boolean {
            if (!name.endsWith(".apk", ignoreCase = true)) return false
            if (name.contains('/') || name.contains('\\') || name.contains("..") || name.startsWith('.')) return false
            return name.length > 4
        }

        internal fun parseSha256FromSums(text: String, targetName: String): String? =
            text.lineSequence()
                .map { it.trim() }
                .firstNotNullOfOrNull { line ->
                    val parts = line.split(Regex("\\s+"), limit = 2)
                    if (parts.size == 2 && parts[1].trimStart('*') == targetName) {
                        normalizeSha256(parts[0])
                    } else null
                }
    }
}
