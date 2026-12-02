package com.apkupdater.util

import android.content.pm.ApplicationInfo
import com.apkupdater.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UninstallPolicyTest {

    private val ownPackage = "com.apkupdater"

    @Test
    fun regularUserAppIsUninstallable() {
        assertTrue(isPackageUninstallable("com.android.gpstest.osmdroid", ownPackage, 0))
    }

    @Test
    fun ownPackageIsNotUninstallable() {
        assertFalse(isPackageUninstallable(ownPackage, ownPackage, 0))
    }

    @Test
    fun blankOrMissingPackageIsNotUninstallable() {
        assertFalse(isPackageUninstallable("", ownPackage, 0))
        assertFalse(isPackageUninstallable("   ", ownPackage, 0))
        assertFalse(isPackageUninstallable("com.example.gone", ownPackage, null))
    }

    @Test
    fun plainSystemAppIsNotUninstallable() {
        assertFalse(
            isPackageUninstallable(
                "com.android.settings",
                ownPackage,
                ApplicationInfo.FLAG_SYSTEM
            )
        )
    }

    @Test
    fun updatedSystemAppAllowsUninstallUpdates() {
        val flags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
        assertTrue(isPackageUninstallable("com.google.android.webview", ownPackage, flags))
    }

    @Test
    fun signatureMismatchErrorsMapToSignatureResource() {
        assertEquals(
            R.string.install_error_signature,
            installErrorResId("Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE: Existing package signatures do not match]")
        )
        assertEquals(
            R.string.install_error_signature,
            installErrorResId("INSTALL_FAILED_SHARED_USER_INCOMPATIBLE")
        )
        assertEquals(
            R.string.install_error_signature,
            installErrorResId("Package has inconsistent_certificates")
        )
        assertNotEquals(
            R.string.install_error_signature,
            installErrorResId("Failure [INSTALL_FAILED_VERSION_DOWNGRADE]")
        )
    }
}
