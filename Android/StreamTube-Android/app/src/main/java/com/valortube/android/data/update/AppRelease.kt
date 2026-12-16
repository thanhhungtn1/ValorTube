package com.valortube.android.data.update

import java.io.File

data class AppRelease(
    val tag: String,
    val version: String,
    val name: String,
    val notes: String,
    val apkName: String,
    val apkUrl: String,
    val apkSize: Long,
    val sha256: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: AppRelease) : UpdateState
    data class Downloading(val release: AppRelease, val progress: Float) : UpdateState
    data class ReadyToInstall(val release: AppRelease, val file: File) : UpdateState
    data class Error(val message: String, val release: AppRelease? = null) : UpdateState
}

sealed interface InstallResult {
    data object Launched : InstallResult
    data object NeedsPermission : InstallResult
    data object MissingFile : InstallResult
    data object CorruptApk : InstallResult
    data class WrongPackage(val actual: String) : InstallResult
    data class VersionDowngrade(val apkVersionCode: Long, val currentVersionCode: Long) : InstallResult
    data object WrongSigner : InstallResult
    data object NoHandler : InstallResult
}
