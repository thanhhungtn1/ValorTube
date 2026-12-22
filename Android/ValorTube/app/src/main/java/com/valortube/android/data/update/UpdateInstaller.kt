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
    internal fun readArchivePackageInfo(pm: PackageManager, file: File): PackageInfo? {
        val flags = signatureQueryFlags()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                file.absolutePath,
                PackageManager.PackageInfoFlags.of(flags.toLong()),
            )
        } else {
            pm.getPackageArchiveInfo(file.absolutePath, flags)
        }
    }

    @Suppress("DEPRECATION")
    internal fun readInstalledPackageInfo(pm: PackageManager): PackageInfo? = runCatching {
        val flags = signatureQueryFlags()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(flags.toLong()),
            )
        } else {
            pm.getPackageInfo(context.packageName, flags)
        }
    }.getOrNull()

    @Suppress("DEPRECATION")
    internal fun extractSignerDigests(info: PackageInfo): Set<String> {
        val fromSigningInfo: Array<out Signature>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            if (signingInfo != null) {
                if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.apkContentsSigners?.takeIf { it.isNotEmpty() }
                        ?: signingInfo.signingCertificateHistory
                }
            } else {
                null
            }
        } else {
            null
        }
        val signatures: Array<out Signature> = fromSigningInfo?.takeIf { it.isNotEmpty() }
            ?: info.signatures
            ?: emptyArray()
        val md = MessageDigest.getInstance("SHA-256")
        return signatures.mapTo(mutableSetOf()) { sig ->
            md.reset()
            md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }
    }

    companion object {
        /**
         * On Android 9–13 (API 28–33), PackageManager.getPackageArchiveInfo() only runs
         * PackageParser.collectCertificates() when legacy GET_SIGNATURES is also set
         * (AOSP #159537841, #243324820). Combining both flags avoids a null signingInfo
         * while preserving SigningInfo support on modern Android.
         */
        @Suppress("DEPRECATION")
        internal fun signatureQueryFlags(sdkInt: Int = Build.VERSION.SDK_INT): Int =
            if (sdkInt >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
            } else {
                PackageManager.GET_SIGNATURES
            }
    }
}
