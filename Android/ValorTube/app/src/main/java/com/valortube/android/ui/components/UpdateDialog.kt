package com.valortube.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.valortube.android.AppContainer
import com.valortube.android.data.prefs.K
import com.valortube.android.data.update.AppRelease
import com.valortube.android.data.update.ReleaseNotes
import com.valortube.android.data.update.UpdateState
import com.valortube.android.ui.ActivityHooks
import com.valortube.android.ui.FormFactor
import com.valortube.android.ui.LocalFormFactor
import com.valortube.android.ui.tv.tvActivateOnCenter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import androidx.compose.ui.focus.focusRequester

@Composable
fun UpdateHost(container: AppContainer, hooks: ActivityHooks) {
    val settings by container.settings.settings.collectAsState()
    val updateState by container.updater.state.collectAsState()
    val showDialog by container.updater.showDialog.collectAsState()
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val locationPromptThisLaunch = remember(container) {
        !container.settings.current.locationAsked && container.settings.current.region.isBlank()
    }

    LaunchedEffect(container.updater) {
        container.updater.cleanupDownloadedApks()
        // Defer automatic check past startup and skip when the first-launch location dialog runs.
        delay(3_000L)
        if (!locationPromptThisLaunch && container.settings.current.checkUpdates) {
            container.updater.checkForUpdate(manual = false)
        }
    }

    DisposableEffect(lifecycleOwner, container.updater) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                container.updater.onHostResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showDialog && !hooks.isInPictureInPicture) {
        AppUpdateDialog(
            state = updateState,
            deleteAfterInstall = settings.deleteApkAfterInstall,
            onToggleDeleteAfterInstall = { enabled ->
                scope.launch { container.settings.set(K.deleteApkAfterInstall, enabled) }
            },
            onUpdate = { rel -> container.updater.downloadAndInstall(rel) },
            onInstall = { file -> container.updater.launchInstaller(file) },
            onCancel = { container.updater.cancelDownload() },
            onRetryCheck = { container.updater.checkForUpdate(manual = true) },
            onDismiss = { container.updater.dismissDialog() },
        )
    }
}

@Composable
fun AppUpdateDialog(
    state: UpdateState,
    deleteAfterInstall: Boolean,
    onToggleDeleteAfterInstall: (Boolean) -> Unit,
    onUpdate: (AppRelease) -> Unit,
    onInstall: (File) -> Unit,
    onCancel: () -> Unit,
    onRetryCheck: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val (title, release) = when (state) {
        is UpdateState.Available -> "New update available" to state.release
        is UpdateState.Downloading -> "Downloading update" to state.release
        is UpdateState.ReadyToInstall -> "Ready to install" to state.release
        is UpdateState.Error -> "Update failed" to state.release
        else -> return
    }
    val formFactor = LocalFormFactor.current
    val isTv = formFactor == FormFactor.Tv
    val isCar = formFactor == FormFactor.CarBox
    val isDownloading = state is UpdateState.Downloading
    val primaryFocus = remember { FocusRequester() }
    val releaseNotes = remember(release?.version, release?.notes) {
        release?.let { ReleaseNotes.forVersion(it.notes, it.version) }.orEmpty()
    }
    var showReleaseNotes by remember { mutableStateOf(false) }

    if (showReleaseNotes && release != null) {
        ReleaseNotesDialog(
            version = release.version,
            notes = releaseNotes,
            onDismiss = { showReleaseNotes = false },
        )
        return
    }

    LaunchedEffect(state::class, isTv) {
        if (isTv) runCatching { primaryFocus.requestFocus() }
    }

    AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !isDownloading,
            dismissOnClickOutside = !isDownloading,
        ),
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (release != null) {
                    Text(
                        "Valor Tube ${release.version} is available.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (releaseNotes.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        ReleaseNotesPreview(
                            version = release.version,
                            notes = releaseNotes,
                            isTv = isTv,
                            isCar = isCar,
                            onViewNotes = { showReleaseNotes = true },
                        )
                    }
                }
                if (state is UpdateState.Downloading) {
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("${(state.progress * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                }
                if (state is UpdateState.Error) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        state.message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.height(8.dp))
                var checkboxFocused by remember { mutableStateOf(false) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .then(if (isCar) Modifier.heightIn(min = 56.dp) else Modifier)
                        .clip(RoundedCornerShape(8.dp))
                        .then(
                            if (isTv) {
                                Modifier
                                    .background(if (checkboxFocused) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                    .onFocusChanged { checkboxFocused = it.isFocused }
                                    .focusable()
                                    .tvActivateOnCenter { onToggleDeleteAfterInstall(!deleteAfterInstall) }
                            } else {
                                Modifier
                            },
                        )
                        .clickable(role = Role.Checkbox) { onToggleDeleteAfterInstall(!deleteAfterInstall) }
                        .padding(vertical = 4.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = deleteAfterInstall, onCheckedChange = null)
                    Spacer(Modifier.size(6.dp))
                    Text("Delete APK after installation", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            when (state) {
                is UpdateState.Available -> UpdateDialogButton(
                    text = "Update",
                    isTv = isTv,
                    isCar = isCar,
                    modifier = Modifier.focusRequester(primaryFocus),
                    onClick = { onUpdate(state.release) },
                )
                is UpdateState.ReadyToInstall -> UpdateDialogButton(
                    text = "Install",
                    isTv = isTv,
                    isCar = isCar,
                    modifier = Modifier.focusRequester(primaryFocus),
                    onClick = { onInstall(state.file) },
                )
                is UpdateState.Error -> UpdateDialogButton(
                    text = "Retry",
                    isTv = isTv,
                    isCar = isCar,
                    modifier = Modifier.focusRequester(primaryFocus),
                    onClick = { state.release?.let(onUpdate) ?: onRetryCheck() },
                )
                is UpdateState.Downloading -> {}
                else -> {}
            }
        },
        dismissButton = {
            if (state is UpdateState.Downloading) {
                UpdateDialogButton(
                    text = "Cancel",
                    isTv = isTv,
                    isCar = isCar,
                    modifier = Modifier.focusRequester(primaryFocus),
                    onClick = onCancel,
                )
            } else {
                UpdateDialogButton(
                    text = "Update later",
                    isTv = isTv,
                    isCar = isCar,
                    onClick = onDismiss,
                )
            }
        },
    )
}

@Composable
internal fun UpdateDialogButton(
    text: String,
    isTv: Boolean,
    isCar: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val buttonModifier = modifier
        .then(if (isCar) Modifier.heightIn(min = 56.dp) else Modifier)
        .then(
            if (isTv) {
                Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (focused) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .onFocusChanged { focused = it.isFocused || it.hasFocus }
                    .tvActivateOnCenter(onClick)
            } else {
                Modifier
            },
        )
    TextButton(onClick = onClick, modifier = buttonModifier) {
        Text(text)
    }
}
