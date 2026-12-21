package com.valortube.android

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.valortube.android.data.model.VideoItem
import com.valortube.android.data.update.AppRelease
import com.valortube.android.data.update.UpdateState
import com.valortube.android.ui.AppActions
import com.valortube.android.ui.FormFactor
import com.valortube.android.ui.LocalActions
import com.valortube.android.ui.LocalContainer
import com.valortube.android.ui.LocalFormFactor
import com.valortube.android.ui.LocalSettings
import com.valortube.android.ui.components.AppUpdateDialog
import com.valortube.android.ui.screens.settings.SettingsScreen
import com.valortube.android.ui.theme.StreamTubeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

private const val DIALOG_PHONE_QUALIFIERS = "w411dp-h891dp-normal-long-notround-port-night-420dpi-keyshidden-nonav"
private const val DIALOG_CAR_QUALIFIERS = "w853dp-h411dp-normal-long-notround-land-night-320dpi-keyshidden-nonav"

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DIALOG_PHONE_QUALIFIERS)
class UpdateDialogTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val c get() = ApplicationProvider.getApplicationContext<StreamTubeApp>().container

    private val sampleRelease = AppRelease(
        tag = "android-v1.3.1",
        version = "1.3.1",
        name = "Valor Tube 1.3.1",
        notes = "Faster TV focus and verified updates.",
        apkName = "ValorTube-Android-1.3.1.apk",
        apkUrl = "https://github.com/thanhhungtn1/ValorTube/releases/download/android-v1.3.1/ValorTube-Android-1.3.1.apk",
        apkSize = 1024L,
        sha256 = "a".repeat(64),
    )

    private val actions = object : AppActions {
        override fun playVideo(video: VideoItem, queue: List<VideoItem>?, queueTitle: String?, startMs: Long?) {}
        override fun playOffline(video: VideoItem, uri: Uri) {}
        override fun openShort(video: VideoItem, list: List<VideoItem>) {}
        override fun openChannel(url: String, name: String?) {}
        override fun openPlaylist(url: String) {}
        override fun openLocalPlaylist(id: Long) {}
        override fun openSearch(query: String?) {}
        override fun openSettings(category: String?) {}
        override fun openHistory() {}
        override fun openAccount() {}
        override fun openDownloads() {}
        override fun openSubscriptionsManager() {}
        override fun showVideoMenu(video: VideoItem, playlistId: Long?, fromHistory: Boolean) {}
        override fun share(title: String, url: String) {}
        override fun openUrl(url: String) {}
        override fun toast(message: String, actionLabel: String?, action: (() -> Unit)?) {}
        override fun back() {}
        override fun handleLink(url: String) = false
    }

    @Before
    fun setUp() {
        warmUpNativeGraphics()
    }

    private fun host(
        formFactor: FormFactor = FormFactor.Phone,
        content: @Composable () -> Unit,
    ) = compose.setContent {
        val s by c.settings.settings.collectAsState()
        StreamTubeTheme(s) {
            CompositionLocalProvider(
                LocalContainer provides c,
                LocalSettings provides s,
                LocalActions provides actions,
                LocalFormFactor provides formFactor,
            ) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    content()
                }
            }
        }
    }

    @Test
    fun availableShowsNotesAndButtons() {
        var updated: AppRelease? = null
        var dismissed = 0
        var toggled = false
        host {
            AppUpdateDialog(
                state = UpdateState.Available(sampleRelease),
                deleteAfterInstall = true,
                onToggleDeleteAfterInstall = { toggled = true },
                onUpdate = { updated = it },
                onInstall = {},
                onCancel = {},
                onDismiss = { dismissed++ },
            )
        }

        compose.onNode(hasText("New update available")).assertIsDisplayed()
        compose.onNode(hasText("Valor Tube 1.3.1 is available.")).assertIsDisplayed()
        compose.onNode(hasText("Faster TV focus and verified updates.")).assertIsDisplayed()
        compose.onNode(hasText("Delete APK after installation")).performClick()
        assertTrue(toggled)

        compose.onNode(hasText("Update")).performClick()
        assertEquals(sampleRelease, updated)

        compose.onNode(hasText("Update later")).performClick()
        assertEquals(1, dismissed)
    }

    @Test
    fun detailedReleaseNotesOpenInCompactViewer() {
        val release = sampleRelease.copy(
            tag = "android-v1.0.9",
            version = "1.0.9",
            name = "Valor Tube 1.0.9",
            notes = """
                ## Valor Tube for Android 1.0.9

                Download **ValorTube-Android-1.0.9.apk** below and open it to install (Android 8.0 or newer).

                ### Changed
                - **Ember & Brass redesign**
                  - Warm charcoal and parchment surfaces across phone, TV, and CarBox.
                - **Shorts everywhere**
                  - Home now has a paged Shorts shelf with its own feed.

                ## Valor Tube for Android 1.0.8

                Old release notes that should not appear.
            """.trimIndent(),
            apkName = "ValorTube-Android-1.0.9.apk",
            apkUrl = "https://github.com/thanhhungtn1/ValorTube/releases/download/android-v1.0.9/ValorTube-Android-1.0.9.apk",
        )
        host {
            AppUpdateDialog(
                state = UpdateState.Available(release),
                deleteAfterInstall = true,
                onToggleDeleteAfterInstall = {},
                onUpdate = {},
                onInstall = {},
                onCancel = {},
                onDismiss = {},
            )
        }

        compose.onNode(hasText("Ember & Brass redesign", substring = true)).assertIsDisplayed()
        compose.onNode(hasText("Home now has a paged Shorts shelf", substring = true)).assertDoesNotExist()
        compose.onNode(hasText("Old release notes that should not appear.", substring = true)).assertDoesNotExist()

        compose.onNode(hasText("View release notes")).performClick()
        compose.onNode(hasText("What's new in 1.0.9")).assertIsDisplayed()
        compose.onNode(hasText("Warm charcoal and parchment surfaces across phone, TV, and CarBox.", substring = true))
            .assertIsDisplayed()
        compose.onNode(hasText("Home now has a paged Shorts shelf with its own feed.", substring = true))
            .assertIsDisplayed()
        compose.onNode(hasText("Old release notes that should not appear.", substring = true)).assertDoesNotExist()
        compose.onNode(hasText("Download ValorTube-Android-1.0.9.apk", substring = true)).assertDoesNotExist()

        compose.onNode(hasText("Close")).performClick()
        compose.onNode(hasText("New update available")).assertIsDisplayed()
    }

    @Test
    fun downloadingShowsProgressAndCancelWithoutUpdateLater() {
        var cancelled = 0
        host {
            AppUpdateDialog(
                state = UpdateState.Downloading(sampleRelease, 0.45f),
                deleteAfterInstall = true,
                onToggleDeleteAfterInstall = {},
                onUpdate = {},
                onInstall = {},
                onCancel = { cancelled++ },
                onDismiss = {},
            )
        }

        compose.onNode(hasText("Downloading update")).assertIsDisplayed()
        compose.onNode(hasText("45%")).assertIsDisplayed()
        compose.onNode(hasText("Update later")).assertDoesNotExist()
        compose.onNode(hasText("Cancel")).performClick()
        assertEquals(1, cancelled)
    }

    @Test
    fun readyToInstallShowsInstallButton() {
        var installedFile: File? = null
        val apk = File("ValorTube-Android-1.3.1.apk")
        host {
            AppUpdateDialog(
                state = UpdateState.ReadyToInstall(sampleRelease, apk),
                deleteAfterInstall = true,
                onToggleDeleteAfterInstall = {},
                onUpdate = {},
                onInstall = { installedFile = it },
                onCancel = {},
                onDismiss = {},
            )
        }
        compose.onNode(hasText("Ready to install")).assertIsDisplayed()
        compose.onNode(hasText("Install")).performClick()
        assertEquals(apk, installedFile)
    }

    @Test
    fun errorStateShowsMessageAndRetry() {
        var retried: AppRelease? = null
        host {
            AppUpdateDialog(
                state = UpdateState.Error("GitHub API rate limit reached.", sampleRelease),
                deleteAfterInstall = true,
                onToggleDeleteAfterInstall = {},
                onUpdate = { retried = it },
                onInstall = {},
                onCancel = {},
                onDismiss = {},
            )
        }
        compose.onNode(hasText("Update failed")).assertIsDisplayed()
        compose.onNode(hasText("GitHub API rate limit reached.")).assertIsDisplayed()
        compose.onNode(hasText("Retry")).performClick()
        assertEquals(sampleRelease, retried)
    }

    @Test
    @Config(qualifiers = DIALOG_CAR_QUALIFIERS)
    fun carBoxDialogButtonsMeetTouchTargetHeight() {
        host(formFactor = FormFactor.CarBox) {
            AppUpdateDialog(
                state = UpdateState.Available(sampleRelease),
                deleteAfterInstall = true,
                onToggleDeleteAfterInstall = {},
                onUpdate = {},
                onInstall = {},
                onCancel = {},
                onDismiss = {},
            )
        }
        val density = compose.density.density
        val updateHeightDp = compose.onNode(hasText("Update")).fetchSemanticsNode().boundsInRoot.height / density
        val laterHeightDp = compose.onNode(hasText("Update later")).fetchSemanticsNode().boundsInRoot.height / density
        assertTrue("Expected Update button >= 56dp on CarBox, was $updateHeightDp", updateHeightDp >= 55.5f)
        assertTrue("Expected Update later button >= 56dp on CarBox, was $laterHeightDp", laterHeightDp >= 55.5f)
    }

    @Test
    fun aboutSettingsDisplaysUpdatesGroup() {
        host { SettingsScreen("about") }
        assertEquals(2, compose.onAllNodes(hasText("Updates")).fetchSemanticsNodes().size)
        compose.onNode(hasText("Check GitHub Releases for a newer APK")).assertIsDisplayed()
        compose.onNode(hasText("Check")).assertIsDisplayed()
        compose.onNode(hasText("Check for updates at startup")).assertIsDisplayed()
        compose.onNode(hasText("Delete APK after installation")).assertIsDisplayed()
    }
}
