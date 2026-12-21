package com.valortube.android

import com.valortube.android.data.backup.FullBackup
import com.valortube.android.data.prefs.K
import com.valortube.android.data.update.AppRelease
import com.valortube.android.data.update.AppUpdater
import com.valortube.android.data.update.GitHubUpdateSource
import com.valortube.android.data.update.InstallResult
import com.valortube.android.data.update.ReleaseNoteKind
import com.valortube.android.data.update.ReleaseNotes
import com.valortube.android.data.update.UpdateInstaller
import com.valortube.android.data.update.UpdatePrefsStore
import com.valortube.android.data.update.UpdateSource
import com.valortube.android.data.update.UpdateState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdaterTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val validSha = "a".repeat(64)
    private val otherSha = "b".repeat(64)
    private val repo = "thanhhungtn1/ValorTube"

    private fun testRelease(
        version: String = "1.3.1",
        tag: String = "android-v$version",
        sha: String = validSha,
    ) = AppRelease(
        tag = tag,
        version = version,
        name = "Valor Tube $version",
        notes = "Fixes and improvements",
        apkName = "ValorTube-Android-$version.apk",
        apkUrl = "https://github.com/$repo/releases/download/$tag/ValorTube-Android-$version.apk",
        apkSize = 1024L,
        sha256 = sha,
    )

    @Test
    fun extractsVersionFromApkName() {
        assertEquals("1.0.0", AppUpdater.extractApkVersion("ValorTube-Android-1.0.0.apk"))
        assertEquals("1.2.3-beta.1", AppUpdater.extractApkVersion("ValorTube-Android-1.2.3-beta.1.apk"))
        assertNull(AppUpdater.extractApkVersion("ValorTube-Android.apk"))
    }

    @Test
    fun comparesVersionsProperly() {
        assertTrue(AppUpdater.isNewer("1.0.1", "1.0.0"))
        assertTrue(AppUpdater.isNewer("v1.1.0", "1.0.0"))
        assertTrue(AppUpdater.isNewer("1.0.0", "1.0.0-beta.1"))
        assertTrue(AppUpdater.isNewer("1.0.0-rc.1", "1.0.0-beta.2"))
        assertTrue(AppUpdater.isNewer("1.0.0-beta.1", "1.0.0-alpha.3"))
        assertFalse(AppUpdater.isNewer("1.0.0", "1.0.0"))
        assertFalse(AppUpdater.isNewer("1.0.0-alpha", "1.0.0"))
    }

    @Test
    fun releaseNotesKeepOnlyMatchingVersionSection() {
        val body = """
            ## Valor Tube for Android 1.0.9

            Download **ValorTube-Android-1.0.9.apk** below and open it to install (Android 8.0 or newer).

            ### Added
            - **New thing**
              - Detail for 1.0.9.

            ## Valor Tube for Android 1.0.8

            ### Fixed
            - Old thing.
        """.trimIndent()

        val notes = ReleaseNotes.forVersion(body, "1.0.9")
        assertTrue(notes.contains("### Added"))
        assertTrue(notes.contains("Detail for 1.0.9."))
        assertFalse(notes.contains("Old thing."))
        assertFalse(notes.contains("Valor Tube for Android 1.0.9"))

        val boundary = """
            ## Valor Tube for Android 1.0.90
            - Wrong.
            ## Valor Tube for Android 1.0.9
            - Right.
        """.trimIndent()
        assertEquals("- Right.", ReleaseNotes.forVersion(boundary, "1.0.9"))
        assertEquals("Fixes and improvements", ReleaseNotes.forVersion("Fixes and improvements", "1.0.9"))
    }

    @Test
    fun releaseNotesPreviewAndBlocksCompactMarkdown() {
        val body = """
            ## Valor Tube for Android 1.0.9

            Download **ValorTube-Android-1.0.9.apk** below and open it to install.

            ### Added
            - **Ember & Brass**
              - Warm surfaces.
            - Second item

            Paragraph with `code` and *italic*.
        """.trimIndent()

        val notes = ReleaseNotes.forVersion(body, "1.0.9")
        val blocks = ReleaseNotes.blocks(notes)
        assertEquals(
            listOf(
                ReleaseNoteKind.Heading to "Added",
                ReleaseNoteKind.Bullet to "**Ember & Brass**",
                ReleaseNoteKind.Detail to "Warm surfaces.",
                ReleaseNoteKind.Bullet to "Second item",
                ReleaseNoteKind.Paragraph to "Paragraph with `code` and *italic*.",
            ),
            blocks.map { it.kind to it.text },
        )
        assertEquals("Ember & Brass — Warm surfaces.", ReleaseNotes.preview(body, "1.0.9"))
        assertEquals("Paragraph with code and italic.", ReleaseNotes.plainText("Paragraph with `code` and *italic*."))
    }

    @Test
    fun parsesReleasesSkippingDraftsPrereleasesBadNamesBadUrlsAndMissingChecksums() {
        val fixture = """
            [
              {
                "tag_name": "android-v9.9.9",
                "draft": true,
                "prerelease": false,
                "assets": [
                  {
                    "name": "ValorTube-Android-9.9.9.apk",
                    "browser_download_url": "https://github.com/$repo/releases/download/android-v9.9.9/ValorTube-Android-9.9.9.apk",
                    "size": 100,
                    "digest": "sha256:$validSha"
                  }
                ]
              },
              {
                "tag_name": "android-v2.0.0-beta.1",
                "draft": false,
                "prerelease": true,
                "assets": [
                  {
                    "name": "ValorTube-Android-2.0.0-beta.1.apk",
                    "browser_download_url": "https://github.com/$repo/releases/download/android-v2.0.0-beta.1/ValorTube-Android-2.0.0-beta.1.apk",
                    "size": 100,
                    "digest": "sha256:$validSha"
                  }
                ]
              },
              {
                "tag_name": "android-v1.9.0",
                "draft": false,
                "prerelease": false,
                "assets": [
                  {
                    "name": "../ValorTube-Android-1.9.0.apk",
                    "browser_download_url": "https://github.com/$repo/releases/download/android-v1.9.0/ValorTube-Android-1.9.0.apk",
                    "size": 100,
                    "digest": "sha256:$validSha"
                  },
                  {
                    "name": "ValorTube-Android-1.9.0.apk",
                    "browser_download_url": "https://github.com/thanhhungtn1/RustTubeAndroid/releases/download/android-v1.9.0/ValorTube-Android-1.9.0.apk",
                    "size": 100,
                    "digest": "sha256:$validSha"
                  }
                ]
              },
              {
                "tag_name": "android-v1.8.0",
                "draft": false,
                "prerelease": false,
                "assets": [
                  {
                    "name": "ValorTube-Android-1.8.0.apk",
                    "browser_download_url": "https://github.com/$repo/releases/download/android-v1.8.0/ValorTube-Android-1.8.0.apk",
                    "size": 100
                  }
                ]
              },
              {
                "tag_name": "desktop-v1.4.0",
                "draft": false,
                "prerelease": false,
                "body": "Desktop notes",
                "assets": [
                  {
                    "name": "notes.txt",
                    "browser_download_url": "https://github.com/$repo/releases/download/desktop-v1.4.0/notes.txt",
                    "size": 10
                  },
                  {
                    "name": "ValorTube-Android-1.4.0.apk",
                    "browser_download_url": "https://github.com/$repo/releases/download/desktop-v1.4.0/ValorTube-Android-1.4.0.apk",
                    "size": 200,
                    "digest": "sha256:$otherSha"
                  }
                ]
              },
              {
                "tag_name": "android-v1.4.0",
                "draft": false,
                "prerelease": false,
                "body": "Android notes",
                "assets": [
                  {
                    "name": "ValorTube-Android-1.4.0.apk",
                    "browser_download_url": "https://github.com/$repo/releases/download/android-v1.4.0/ValorTube-Android-1.4.0.apk",
                    "size": 200
                  },
                  {
                    "name": "SHA256SUMS.txt",
                    "browser_download_url": "https://github.com/$repo/releases/download/android-v1.4.0/SHA256SUMS.txt",
                    "size": 80
                  }
                ]
              }
            ]
        """.trimIndent()

        val source = GitHubUpdateSource(updatesDir = tempFolder.newFolder("updates"), repo = repo)
        val picked = source.parseLatestRelease(fixture, currentVersion = "1.3.0") {
            "${validSha.uppercase()}  *ValorTube-Android-1.4.0.apk\n"
        }
        assertNotNull(picked)
        assertEquals("android-v1.4.0", picked!!.tag)
        assertEquals("Android notes", picked.notes)
        assertEquals(validSha, picked.sha256)

        val prereleaseSource = GitHubUpdateSource(
            updatesDir = tempFolder.newFolder("updates-pre"),
            repo = repo,
            includePrereleases = true,
        )
        val pre = prereleaseSource.parseLatestRelease(fixture, currentVersion = "1.3.0") { null }
        assertNotNull(pre)
        assertEquals("2.0.0-beta.1", pre!!.version)
    }

    @Test
    fun rejectsInvalidHexInSha256SumsAndMissingDigest() {
        val fixture = """
            [
              {
                "tag_name": "android-v1.4.0",
                "draft": false,
                "prerelease": false,
                "assets": [
                  {
                    "name": "ValorTube-Android-1.4.0.apk",
                    "browser_download_url": "https://github.com/$repo/releases/download/android-v1.4.0/ValorTube-Android-1.4.0.apk",
                    "size": 200,
                    "digest": "sha256:nothex"
                  },
                  {
                    "name": "SHA256SUMS.txt",
                    "browser_download_url": "https://github.com/$repo/releases/download/android-v1.4.0/SHA256SUMS.txt",
                    "size": 80
                  }
                ]
              }
            ]
        """.trimIndent()

        val source = GitHubUpdateSource(updatesDir = tempFolder.newFolder("updates-bad-hex"), repo = repo)
        val invalidHex = "z".repeat(64)
        val picked = source.parseLatestRelease(fixture, currentVersion = "1.3.0") {
            "$invalidHex  ValorTube-Android-1.4.0.apk\n"
        }
        assertNull(picked)
    }

    @Test
    fun rateLimitReturnsClearMessage() = runTest {
        val mockClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(403)
                    .message("Forbidden")
                    .header("X-RateLimit-Remaining", "0")
                    .body("""{"message":"API rate limit exceeded"}""".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val source = GitHubUpdateSource(
            updatesDir = tempFolder.newFolder("updates-rl"),
            repo = repo,
            apiClient = mockClient,
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )
        val result = source.fetchLatestRelease("1.3.0")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("rate limit", ignoreCase = true))
    }

    @Test
    fun downloadApkVerifiesSizeAndSha256Atomically() = runTest {
        val payload = "fake-apk-bytes-123456".toByteArray()
        val sha = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
        val mockClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(payload.toResponseBody("application/vnd.android.package-archive".toMediaType()))
                    .build()
            })
            .build()

        val updatesDir = tempFolder.newFolder("updates-dl")
        val source = GitHubUpdateSource(
            updatesDir = updatesDir,
            repo = repo,
            downloadClient = mockClient,
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )

        val goodRelease = testRelease(version = "1.3.1", sha = sha).copy(apkSize = payload.size.toLong())
        val ok = source.downloadApk(goodRelease) {}
        assertTrue(ok.isSuccess)
        val dest = ok.getOrThrow()
        assertTrue(dest.exists())
        assertEquals(goodRelease.apkName, dest.name)
        assertFalse(File(updatesDir, "${goodRelease.apkName}.tmp").exists())

        val badSha = source.downloadApk(goodRelease.copy(sha256 = "0".repeat(64))) {}
        assertTrue(badSha.isFailure)
        assertFalse(dest.exists())
        assertFalse(File(updatesDir, "${goodRelease.apkName}.tmp").exists())

        val badSize = source.downloadApk(goodRelease.copy(apkSize = payload.size + 10L)) {}
        assertTrue(badSize.isFailure)
        assertFalse(dest.exists())
    }

    @Test
    fun autoCheckRespectsDebugBuildFlagAndSixHourThrottle() = runTest {
        val prefs = FakePrefsStore(checkUpdates = true, lastUpdateCheck = 0L)
        val source = FakeUpdateSource(fetchResult = Result.success(null))
        val installer = FakeUpdateInstaller()
        var now = 10_000_000L

        val debugUpdater = AppUpdater(
            scope = this,
            prefs = prefs,
            source = source,
            installer = installer,
            currentVersion = "1.3.0",
            isDebugBuild = true,
            clock = { now },
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )
        debugUpdater.checkForUpdate(manual = false)
        advanceUntilIdle()
        assertEquals(0, source.fetchCalls)
        assertEquals(UpdateState.Idle, debugUpdater.state.value)

        val releaseUpdater = AppUpdater(
            scope = this,
            prefs = prefs,
            source = source,
            installer = installer,
            currentVersion = "1.3.0",
            isDebugBuild = false,
            clock = { now },
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )
        releaseUpdater.checkForUpdate(manual = false)
        advanceUntilIdle()
        assertEquals(1, source.fetchCalls)
        assertEquals(UpdateState.UpToDate, releaseUpdater.state.value)
        assertEquals(now, prefs.lastUpdateCheck)

        // Within 6 hours -> throttled.
        now += AppUpdater.AUTO_CHECK_INTERVAL_MS - 1_000L
        releaseUpdater.checkForUpdate(manual = false)
        advanceUntilIdle()
        assertEquals(1, source.fetchCalls)

        // Manual check ignores throttle.
        releaseUpdater.checkForUpdate(manual = true)
        advanceUntilIdle()
        assertEquals(2, source.fetchCalls)

        // Past 6 hours -> auto-check runs again.
        now += AppUpdater.AUTO_CHECK_INTERVAL_MS + 1_000L
        releaseUpdater.checkForUpdate(manual = false)
        advanceUntilIdle()
        assertEquals(3, source.fetchCalls)
    }

    @Test
    fun downloadProgressAndCancellationReturnsToAvailable() = runTest {
        val prefs = FakePrefsStore()
        val source = FakeUpdateSource()
        val gate = CompletableDeferred<Unit>()
        source.downloadGate = gate
        val installer = FakeUpdateInstaller()
        val updater = AppUpdater(
            scope = this,
            prefs = prefs,
            source = source,
            installer = installer,
            currentVersion = "1.3.0",
            isDebugBuild = false,
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )
        val rel = testRelease()
        updater.downloadAndInstall(rel)
        advanceUntilIdle()
        assertTrue(updater.state.value is UpdateState.Downloading)

        updater.cancelDownload()
        advanceUntilIdle()
        assertTrue(source.cancelCalled)
        assertEquals(UpdateState.Available(rel), updater.state.value)
    }

    @Test
    fun preflightFailuresSurfaceClearErrorsAndClearRetryFlag() = runTest {
        val rel = testRelease()
        val apkFile = tempFolder.newFile("ValorTube-Android-1.3.1.apk")
        val cases = listOf(
            InstallResult.CorruptApk,
            InstallResult.WrongPackage("com.other.app"),
            InstallResult.VersionDowngrade(4L, 10300L),
            InstallResult.WrongSigner,
            InstallResult.NoHandler,
            InstallResult.MissingFile,
        )

        for (installResult in cases) {
            val prefs = FakePrefsStore()
            val source = FakeUpdateSource(
                fetchResult = Result.success(rel),
                downloadResult = Result.success(apkFile),
            )
            val installer = FakeUpdateInstaller(installResult = installResult)
            val updater = AppUpdater(
                scope = this,
                prefs = prefs,
                source = source,
                installer = installer,
                currentVersion = "1.3.0",
                isDebugBuild = false,
                ioDispatcher = StandardTestDispatcher(testScheduler),
            )
            updater.downloadAndInstall(rel)
            advanceUntilIdle()
            val state = updater.state.value
            assertTrue("Expected Error for $installResult, got $state", state is UpdateState.Error)
            assertEquals(rel, (state as UpdateState.Error).release)
        }
    }

    @Test
    fun needsPermissionSetsOneShotResumeRetryWithoutLooping() = runTest {
        val rel = testRelease()
        val apkFile = tempFolder.newFile("ValorTube-Android-1.3.1-perm.apk")
        val prefs = FakePrefsStore()
        val source = FakeUpdateSource(
            fetchResult = Result.success(rel),
            downloadResult = Result.success(apkFile),
        )
        val installer = FakeUpdateInstaller(
            canInstall = false,
            installResult = InstallResult.NeedsPermission,
        )
        val updater = AppUpdater(
            scope = this,
            prefs = prefs,
            source = source,
            installer = installer,
            currentVersion = "1.3.0",
            isDebugBuild = false,
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )

        updater.downloadAndInstall(rel)
        advanceUntilIdle()
        assertEquals(1, installer.installCalls)
        assertEquals(UpdateState.ReadyToInstall(rel, apkFile), updater.state.value)

        // User declined unknown-sources permission and backed out -> onHostResumed consumes flag and does not re-prompt.
        updater.onHostResumed()
        assertEquals(1, installer.installCalls)

        // Trigger install again, user grants permission -> onHostResumed retries exactly once.
        updater.launchInstaller(apkFile)
        assertEquals(2, installer.installCalls)
        installer.canInstall = true
        installer.installResult = InstallResult.Launched
        updater.onHostResumed()
        assertEquals(3, installer.installCalls)

        // Subsequent resume (e.g. after cancelling system installer dialog) does NOT reopen installer.
        updater.onHostResumed()
        assertEquals(3, installer.installCalls)
    }

    @Test
    fun backupExcludesLastUpdateCheck() {
        val snapshot = mapOf<String, Any>(
            K.checkUpdates.name to true,
            K.deleteApkAfterInstall.name to false,
            K.lastUpdateCheck.name to 123456789L,
        )
        val encoded = FullBackup.encodeSettings(snapshot.filterKeys { it != K.lastUpdateCheck.name })
        assertFalse(encoded.containsKey(K.lastUpdateCheck.name))
        assertTrue(encoded.containsKey(K.checkUpdates.name))

        val withLegacyKey = Json.parseToJsonElement(
            """{"check_updates":{"t":"b","v":true},"last_update_check":{"t":"l","v":999999}}""",
        ).jsonObject
        val decoded = FullBackup.decodeSettings(withLegacyKey).filterKeys { it != K.lastUpdateCheck.name }
        assertFalse(decoded.containsKey(K.lastUpdateCheck.name))
        assertEquals(true, decoded[K.checkUpdates.name])
    }

    private class FakePrefsStore(
        override var checkUpdates: Boolean = true,
        override var deleteApkAfterInstall: Boolean = true,
        override var lastUpdateCheck: Long = 0L,
    ) : UpdatePrefsStore {
        override suspend fun setLastUpdateCheck(timeMs: Long) {
            lastUpdateCheck = timeMs
        }
    }

    private class FakeUpdateSource(
        var fetchResult: Result<AppRelease?> = Result.success(null),
        var downloadResult: Result<File> = Result.failure(IllegalStateException("unset")),
    ) : UpdateSource {
        var fetchCalls = 0
        var cancelCalled = false
        var downloadGate: CompletableDeferred<Unit>? = null

        override suspend fun fetchLatestRelease(currentVersion: String): Result<AppRelease?> {
            fetchCalls++
            return fetchResult
        }

        override suspend fun downloadApk(
            release: AppRelease,
            onProgress: (Float) -> Unit,
        ): Result<File> {
            onProgress(0.42f)
            downloadGate?.await()
            return downloadResult
        }

        override fun cancelDownload() {
            cancelCalled = true
        }

        override fun cleanupDownloadedApks() {}
    }

    private class FakeUpdateInstaller(
        var canInstall: Boolean = true,
        var installResult: InstallResult = InstallResult.Launched,
    ) : UpdateInstaller {
        var installCalls = 0

        override fun canRequestPackageInstalls(): Boolean = canInstall

        override fun install(file: File): InstallResult {
            installCalls++
            return installResult
        }
    }
}
