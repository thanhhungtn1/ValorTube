package com.valortube.android

import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ChangedPackages
import android.content.pm.FeatureInfo
import android.content.pm.InstrumentationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.PermissionGroupInfo
import android.content.pm.PermissionInfo
import android.content.pm.ProviderInfo
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.content.pm.SharedLibraryInfo
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.content.pm.VersionedPackage
import android.content.res.Resources
import android.content.res.XmlResourceParser
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.UserHandle
import androidx.test.core.app.ApplicationProvider
import com.valortube.android.data.update.AndroidUpdateInstaller
import com.valortube.android.data.update.InstallResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowSigningInfo
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
class UpdateInstallerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var baseContext: Context

    private val primarySig = Signature(byteArrayOf(0x01, 0x02, 0x03, 0x04))
    private val otherSig = Signature(byteArrayOf(0x09, 0x08, 0x07, 0x06))

    @Before
    fun setUp() {
        baseContext = ApplicationProvider.getApplicationContext()
    }

    @Suppress("DEPRECATION")
    @Test
    fun signatureQueryFlagsCombineLegacyFlagOnApi28Plus() {
        assertEquals(
            PackageManager.GET_SIGNATURES,
            AndroidUpdateInstaller.signatureQueryFlags(Build.VERSION_CODES.O),
        )
        assertEquals(
            PackageManager.GET_SIGNATURES,
            AndroidUpdateInstaller.signatureQueryFlags(Build.VERSION_CODES.O_MR1),
        )

        val expectedModern = PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        listOf(
            Build.VERSION_CODES.P,
            Build.VERSION_CODES.Q,
            Build.VERSION_CODES.R,
            Build.VERSION_CODES.S_V2,
            Build.VERSION_CODES.TIRAMISU,
            Build.VERSION_CODES.BAKLAVA,
        ).forEach { sdk ->
            assertEquals("SDK $sdk", expectedModern, AndroidUpdateInstaller.signatureQueryFlags(sdk))
        }
    }

    @Suppress("DEPRECATION")
    @Test
    fun extractSignerDigestsFallsBackToLegacySignaturesWhenSigningInfoNullOrEmpty() {
        val installer = AndroidUpdateInstaller(baseContext)
        val expectedDigest = sha256Hex(primarySig.toByteArray())

        val nullSigningInfo = PackageInfo().apply {
            signingInfo = null
            signatures = arrayOf(primarySig)
        }
        assertEquals(setOf(expectedDigest), installer.extractSignerDigests(nullSigningInfo))

        val emptySigningInfo = PackageInfo().apply {
            signingInfo = SigningInfo()
            signatures = arrayOf(primarySig)
        }
        assertEquals(setOf(expectedDigest), installer.extractSignerDigests(emptySigningInfo))
    }

    @Suppress("DEPRECATION")
    @Test
    fun extractSignerDigestsUsesSigningInfoWhenPresent() {
        val installer = AndroidUpdateInstaller(baseContext)
        val expectedDigest = sha256Hex(primarySig.toByteArray())
        val sigInfo = SigningInfo().also {
            (Shadows.shadowOf(it) as ShadowSigningInfo).setSignatures(arrayOf(primarySig))
        }
        val info = PackageInfo().apply {
            signingInfo = sigInfo
            signatures = arrayOf(otherSig)
        }
        assertEquals(setOf(expectedDigest), installer.extractSignerDigests(info))
    }

    @Suppress("DEPRECATION")
    @Test
    fun readArchivePackageInfoPassesBothSigningFlags() {
        val pm = BuggyArchivePackageManager(
            delegate = baseContext.packageManager,
            archiveSignature = primarySig,
            installedSignature = primarySig,
        )
        val installer = AndroidUpdateInstaller(pmContext(pm))
        val apkFile = tempFolder.newFile("update.apk")

        val info = installer.readArchivePackageInfo(pm, apkFile)

        assertNotNull(info)
        val expectedFlags = (PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES).toLong()
        assertEquals(listOf(expectedFlags), pm.archiveFlagsRequested)
        assertNotNull(info!!.signatures)
    }

    @Test
    fun installSucceedsPastSignerCheckWhenDeviceExhibitsAndroid9To13ArchiveBug() {
        val pm = BuggyArchivePackageManager(
            delegate = baseContext.packageManager,
            archiveSignature = primarySig,
            installedSignature = primarySig,
            canInstall = false,
        )
        val installer = AndroidUpdateInstaller(pmContext(pm))
        val apkFile = tempFolder.newFile("update-matching.apk")

        val result = installer.install(apkFile)

        assertEquals(InstallResult.NeedsPermission, result)
        assertTrue(apkFile.exists())
    }

    @Test
    fun installRejectsMismatchedSignerAndDeletesApk() {
        val pm = BuggyArchivePackageManager(
            delegate = baseContext.packageManager,
            archiveSignature = otherSig,
            installedSignature = primarySig,
            canInstall = false,
        )
        val installer = AndroidUpdateInstaller(pmContext(pm))
        val apkFile = tempFolder.newFile("update-mismatch.apk")

        val result = installer.install(apkFile)

        assertEquals(InstallResult.WrongSigner, result)
        assertFalse(apkFile.exists())
    }

    private fun pmContext(pm: PackageManager): Context = object : ContextWrapper(baseContext) {
        override fun getPackageManager(): PackageManager = pm
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    /**
     * Simulates AOSP #159537841 / #243324820 on Android 9–13:
     * getPackageArchiveInfo leaves signingInfo == null unless GET_SIGNATURES is set,
     * and only populates legacy signatures when GET_SIGNATURES is requested.
     */
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    private class BuggyArchivePackageManager(
        private val delegate: PackageManager,
        private val archiveSignature: Signature,
        private val installedSignature: Signature,
        private val canInstall: Boolean = false,
    ) : PackageManager() {
        val archiveFlagsRequested = mutableListOf<Long>()

        override fun getPackageArchiveInfo(archiveFilePath: String, flags: PackageInfoFlags): PackageInfo? =
            buildArchiveInfo(flags.value)

        override fun getPackageArchiveInfo(archiveFilePath: String, flags: Int): PackageInfo? =
            buildArchiveInfo(flags.toLong())

        private fun buildArchiveInfo(flags: Long): PackageInfo {
            archiveFlagsRequested.add(flags)
            return PackageInfo().apply {
                packageName = BuildConfig.APPLICATION_ID
                longVersionCode = BuildConfig.VERSION_CODE.toLong() + 1L
                signingInfo = null
                if ((flags and GET_SIGNATURES.toLong()) != 0L) {
                    signatures = arrayOf(archiveSignature)
                }
            }
        }

        override fun getPackageInfo(packageName: String, flags: PackageInfoFlags): PackageInfo =
            buildInstalledInfo(packageName, flags.value)

        override fun getPackageInfo(packageName: String, flags: Int): PackageInfo =
            buildInstalledInfo(packageName, flags.toLong())

        private fun buildInstalledInfo(packageName: String, flags: Long): PackageInfo {
            if (packageName != BuildConfig.APPLICATION_ID) {
                throw NameNotFoundException(packageName)
            }
            return PackageInfo().apply {
                this.packageName = packageName
                longVersionCode = BuildConfig.VERSION_CODE.toLong()
                if ((flags and GET_SIGNING_CERTIFICATES.toLong()) != 0L) {
                    signingInfo = SigningInfo().also {
                        (Shadows.shadowOf(it) as ShadowSigningInfo).setSignatures(arrayOf(installedSignature))
                    }
                }
                if ((flags and GET_SIGNATURES.toLong()) != 0L) {
                    signatures = arrayOf(installedSignature)
                }
            }
        }

        override fun canRequestPackageInstalls(): Boolean = canInstall

        override fun getPackageInfo(versionedPackage: VersionedPackage, flags: Int): PackageInfo =
            delegate.getPackageInfo(versionedPackage, flags)

        override fun getPackageUid(packageName: String, flags: Int): Int = delegate.getPackageUid(packageName, flags)
        override fun getPackageGids(packageName: String): IntArray = delegate.getPackageGids(packageName)
        override fun getPackageGids(packageName: String, flags: Int): IntArray = delegate.getPackageGids(packageName, flags)
        override fun currentToCanonicalPackageNames(packageNames: Array<out String>): Array<String> = delegate.currentToCanonicalPackageNames(packageNames)
        override fun canonicalToCurrentPackageNames(packageNames: Array<out String>): Array<String> = delegate.canonicalToCurrentPackageNames(packageNames)
        override fun getLaunchIntentForPackage(packageName: String): Intent? = delegate.getLaunchIntentForPackage(packageName)
        override fun getLeanbackLaunchIntentForPackage(packageName: String): Intent? = delegate.getLeanbackLaunchIntentForPackage(packageName)
        override fun getPermissionInfo(permName: String, flags: Int): PermissionInfo = delegate.getPermissionInfo(permName, flags)
        override fun queryPermissionsByGroup(permissionGroup: String?, flags: Int): MutableList<PermissionInfo> = delegate.queryPermissionsByGroup(permissionGroup, flags)
        override fun getPermissionGroupInfo(groupName: String, flags: Int): PermissionGroupInfo = delegate.getPermissionGroupInfo(groupName, flags)
        override fun getAllPermissionGroups(flags: Int): MutableList<PermissionGroupInfo> = delegate.getAllPermissionGroups(flags)
        override fun getApplicationInfo(packageName: String, flags: Int): ApplicationInfo = delegate.getApplicationInfo(packageName, flags)
        override fun getActivityInfo(component: ComponentName, flags: Int): ActivityInfo = delegate.getActivityInfo(component, flags)
        override fun getReceiverInfo(component: ComponentName, flags: Int): ActivityInfo = delegate.getReceiverInfo(component, flags)
        override fun getServiceInfo(component: ComponentName, flags: Int): ServiceInfo = delegate.getServiceInfo(component, flags)
        override fun getProviderInfo(component: ComponentName, flags: Int): ProviderInfo = delegate.getProviderInfo(component, flags)
        override fun getInstalledPackages(flags: Int): MutableList<PackageInfo> = delegate.getInstalledPackages(flags)
        override fun getPackagesHoldingPermissions(permissions: Array<out String>, flags: Int): MutableList<PackageInfo> = delegate.getPackagesHoldingPermissions(permissions, flags)
        override fun checkPermission(permName: String, packageName: String): Int = delegate.checkPermission(permName, packageName)
        override fun isPermissionRevokedByPolicy(permName: String, packageName: String): Boolean = delegate.isPermissionRevokedByPolicy(permName, packageName)
        override fun addPermission(info: PermissionInfo): Boolean = delegate.addPermission(info)
        override fun addPermissionAsync(info: PermissionInfo): Boolean = delegate.addPermissionAsync(info)
        override fun removePermission(permName: String) = delegate.removePermission(permName)
        override fun checkSignatures(packageName1: String, packageName2: String): Int = delegate.checkSignatures(packageName1, packageName2)
        override fun checkSignatures(uid1: Int, uid2: Int): Int = delegate.checkSignatures(uid1, uid2)
        override fun getPackagesForUid(uid: Int): Array<String>? = delegate.getPackagesForUid(uid)
        override fun getNameForUid(uid: Int): String? = delegate.getNameForUid(uid)
        override fun getInstalledApplications(flags: Int): MutableList<ApplicationInfo> = delegate.getInstalledApplications(flags)
        override fun isInstantApp(): Boolean = delegate.isInstantApp()
        override fun isInstantApp(packageName: String): Boolean = delegate.isInstantApp(packageName)
        override fun getInstantAppCookieMaxBytes(): Int = delegate.getInstantAppCookieMaxBytes()
        override fun getInstantAppCookie(): ByteArray = delegate.getInstantAppCookie()
        override fun clearInstantAppCookie() = delegate.clearInstantAppCookie()
        override fun updateInstantAppCookie(cookie: ByteArray?) = delegate.updateInstantAppCookie(cookie)
        override fun getSystemSharedLibraryNames(): Array<String>? = delegate.getSystemSharedLibraryNames()
        override fun getSharedLibraries(flags: Int): MutableList<SharedLibraryInfo> = delegate.getSharedLibraries(flags)
        override fun getChangedPackages(sequenceNumber: Int): ChangedPackages? = delegate.getChangedPackages(sequenceNumber)
        override fun getSystemAvailableFeatures(): Array<FeatureInfo> = delegate.getSystemAvailableFeatures()
        override fun hasSystemFeature(featureName: String): Boolean = delegate.hasSystemFeature(featureName)
        override fun hasSystemFeature(featureName: String, version: Int): Boolean = delegate.hasSystemFeature(featureName, version)
        override fun resolveActivity(intent: Intent, flags: Int): ResolveInfo? = delegate.resolveActivity(intent, flags)
        override fun queryIntentActivities(intent: Intent, flags: Int): MutableList<ResolveInfo> = delegate.queryIntentActivities(intent, flags)
        override fun queryIntentActivityOptions(caller: ComponentName?, specifics: Array<out Intent>?, intent: Intent, flags: Int): MutableList<ResolveInfo> = delegate.queryIntentActivityOptions(caller, specifics, intent, flags)
        override fun queryBroadcastReceivers(intent: Intent, flags: Int): MutableList<ResolveInfo> = delegate.queryBroadcastReceivers(intent, flags)
        override fun resolveService(intent: Intent, flags: Int): ResolveInfo? = delegate.resolveService(intent, flags)
        override fun queryIntentServices(intent: Intent, flags: Int): MutableList<ResolveInfo> = delegate.queryIntentServices(intent, flags)
        override fun queryIntentContentProviders(intent: Intent, flags: Int): MutableList<ResolveInfo> = delegate.queryIntentContentProviders(intent, flags)
        override fun resolveContentProvider(authority: String, flags: Int): ProviderInfo? = delegate.resolveContentProvider(authority, flags)
        override fun queryContentProviders(processName: String?, uid: Int, flags: Int): MutableList<ProviderInfo> = delegate.queryContentProviders(processName, uid, flags)
        override fun getInstrumentationInfo(className: ComponentName, flags: Int): InstrumentationInfo = delegate.getInstrumentationInfo(className, flags)
        override fun queryInstrumentation(targetPackage: String, flags: Int): MutableList<InstrumentationInfo> = delegate.queryInstrumentation(targetPackage, flags)
        override fun getDrawable(packageName: String, resid: Int, appInfo: ApplicationInfo?): Drawable? = delegate.getDrawable(packageName, resid, appInfo)
        override fun getActivityIcon(activityName: ComponentName): Drawable = delegate.getActivityIcon(activityName)
        override fun getActivityIcon(intent: Intent): Drawable = delegate.getActivityIcon(intent)
        override fun getActivityBanner(activityName: ComponentName): Drawable? = delegate.getActivityBanner(activityName)
        override fun getActivityBanner(intent: Intent): Drawable? = delegate.getActivityBanner(intent)
        override fun getDefaultActivityIcon(): Drawable = delegate.getDefaultActivityIcon()
        override fun getApplicationIcon(info: ApplicationInfo): Drawable = delegate.getApplicationIcon(info)
        override fun getApplicationIcon(packageName: String): Drawable = delegate.getApplicationIcon(packageName)
        override fun getApplicationBanner(info: ApplicationInfo): Drawable? = delegate.getApplicationBanner(info)
        override fun getApplicationBanner(packageName: String): Drawable? = delegate.getApplicationBanner(packageName)
        override fun getActivityLogo(activityName: ComponentName): Drawable? = delegate.getActivityLogo(activityName)
        override fun getActivityLogo(intent: Intent): Drawable? = delegate.getActivityLogo(intent)
        override fun getApplicationLogo(info: ApplicationInfo): Drawable? = delegate.getApplicationLogo(info)
        override fun getApplicationLogo(packageName: String): Drawable? = delegate.getApplicationLogo(packageName)
        override fun getUserBadgedIcon(drawable: Drawable, user: UserHandle): Drawable = delegate.getUserBadgedIcon(drawable, user)
        override fun getUserBadgedDrawableForDensity(drawable: Drawable, user: UserHandle, badgeLocation: Rect?, badgeDensity: Int): Drawable = delegate.getUserBadgedDrawableForDensity(drawable, user, badgeLocation, badgeDensity)
        override fun getUserBadgedLabel(label: CharSequence, user: UserHandle): CharSequence = delegate.getUserBadgedLabel(label, user)
        override fun getText(packageName: String, resid: Int, appInfo: ApplicationInfo?): CharSequence? = delegate.getText(packageName, resid, appInfo)
        override fun getXml(packageName: String, resid: Int, appInfo: ApplicationInfo?): XmlResourceParser? = delegate.getXml(packageName, resid, appInfo)
        override fun getApplicationLabel(info: ApplicationInfo): CharSequence = delegate.getApplicationLabel(info)
        override fun getResourcesForActivity(activityName: ComponentName): Resources = delegate.getResourcesForActivity(activityName)
        override fun getResourcesForApplication(app: ApplicationInfo): Resources = delegate.getResourcesForApplication(app)
        override fun getResourcesForApplication(packageName: String): Resources = delegate.getResourcesForApplication(packageName)
        override fun verifyPendingInstall(id: Int, verificationCode: Int) = delegate.verifyPendingInstall(id, verificationCode)
        override fun extendVerificationTimeout(id: Int, verificationCodeAtTimeout: Int, millisecondsAfterTimeout: Long) = delegate.extendVerificationTimeout(id, verificationCodeAtTimeout, millisecondsAfterTimeout)
        override fun setInstallerPackageName(targetPackage: String, installerPackageName: String?) = delegate.setInstallerPackageName(targetPackage, installerPackageName)
        override fun getInstallerPackageName(packageName: String): String? = delegate.getInstallerPackageName(packageName)
        override fun addPackageToPreferred(packageName: String) = delegate.addPackageToPreferred(packageName)
        override fun removePackageFromPreferred(packageName: String) = delegate.removePackageFromPreferred(packageName)
        override fun getPreferredPackages(flags: Int): MutableList<PackageInfo> = delegate.getPreferredPackages(flags)
        override fun addPreferredActivity(filter: IntentFilter, match: Int, set: Array<out ComponentName>?, activity: ComponentName) = delegate.addPreferredActivity(filter, match, set, activity)
        override fun clearPackagePreferredActivities(packageName: String) = delegate.clearPackagePreferredActivities(packageName)
        override fun getPreferredActivities(outFilters: MutableList<IntentFilter>, outActivities: MutableList<ComponentName>, packageName: String?): Int = delegate.getPreferredActivities(outFilters, outActivities, packageName)
        override fun setComponentEnabledSetting(componentName: ComponentName, newState: Int, flags: Int) = delegate.setComponentEnabledSetting(componentName, newState, flags)
        override fun getComponentEnabledSetting(componentName: ComponentName): Int = delegate.getComponentEnabledSetting(componentName)
        override fun setApplicationEnabledSetting(packageName: String, newState: Int, flags: Int) = delegate.setApplicationEnabledSetting(packageName, newState, flags)
        override fun getApplicationEnabledSetting(packageName: String): Int = delegate.getApplicationEnabledSetting(packageName)
        override fun isSafeMode(): Boolean = delegate.isSafeMode()
        override fun setApplicationCategoryHint(packageName: String, categoryHint: Int) = delegate.setApplicationCategoryHint(packageName, categoryHint)
        override fun getPackageInstaller(): PackageInstaller = delegate.getPackageInstaller()
    }
}
