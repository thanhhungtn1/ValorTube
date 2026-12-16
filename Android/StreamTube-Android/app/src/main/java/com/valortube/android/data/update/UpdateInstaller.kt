package com.valortube.android.data.update

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.valortube.android.BuildConfig
import java.io.File
import java.security.MessageDigest

interface UpdateInstaller {
    fun canRequestPackageInstalls(): Boolean
    fun install(file: File): InstallResult
}

class AndroidUpdateInstaller(private val context: Context) : UpdateInstaller {
    override fun canRequestPackageInstalls(): Boolean =
        context.packageManager.canRequestPackageInstalls()

    override fun install(file: File): InstallResult {
        if (!file.exists() || !file.isFile) return InstallResult.MissingFile

        val pm = context.packageManager
        val archiveInfo = readArchivePackageInfo(pm, file)
        if (archiveInfo == null) {
            file.delete()
            return InstallResult.CorruptApk
        }
        if (archiveInfo.packageName != BuildConfig.APPLICATION_ID) {
            val actualPkg = archiveInfo.packageName.orEmpty()
            file.delete()
            return InstallResult.WrongPackage(actualPkg)
        }

        val installedInfo = readInstalledPackageInfo(pm)
        val installedVersionCode = installedInfo?.let(PackageInfoCompat::getLongVersionCode)
            ?: BuildConfig.VERSION_CODE.toLong()
        val apkVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
        if (apkVersionCode <= installedVersionCode) {
            file.delete()
            return InstallResult.VersionDowngrade(apkVersionCode, installedVersionCode)
        }

        val apkSigners = extractSignerDigests(archiveInfo)
        val installedSigners = installedInfo?.let(::extractSignerDigests).orEmpty()
        if (apkSigners.isEmpty() || installedSigners.isEmpty() || apkSigners != installedSigners) {
            file.delete()
            return InstallResult.WrongSigner
        }

        if (!canRequestPackageInstalls()) {
            openInstallPermissionSettings()
            return InstallResult.NeedsPermission
        }

        val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.files", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            clipData = ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            InstallResult.Launched
        } catch (_: ActivityNotFoundException) {
            InstallResult.NoHandler
        } catch (_: SecurityException) {
            InstallResult.NeedsPermission
        }
    }

    private fun openInstallPermissionSettings() {
        val permIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(permIntent)
        } catch (_: ActivityNotFoundException) {
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(fallback) }
        }
    }

    @Suppress("DEPRECATION")
    private fun readArchivePackageInfo(pm: PackageManager, file: File): PackageInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                file.absolutePath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNATURES)
        }

    @Suppress("DEPRECATION")
    private fun readInstalledPackageInfo(pm: PackageManager): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        }
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun extractSignerDigests(info: PackageInfo): Set<String> {
        val signatures: Array<out Signature> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            if (signingInfo != null) {
                if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.apkContentsSigners?.takeIf { it.isNotEmpty() }
                        ?: signingInfo.signingCertificateHistory
                } ?: emptyArray()
            } else {
                emptyArray()
            }
        } else {
            info.signatures ?: emptyArray()
        }
        val md = MessageDigest.getInstance("SHA-256")
        return signatures.mapTo(mutableSetOf()) { sig ->
            md.reset()
            md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }
    }
}
