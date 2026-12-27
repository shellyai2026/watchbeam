package com.joe.watchbeam.adb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PmInstallParserTest {

    @Test
    fun parsesSuccessOutput() {
        val res = PmInstallParser.parseInstallOutput("Performing Streamed Install\nSuccess\n")
        assertTrue(res is PmInstallParser.InstallResult.Success)
    }

    @Test
    fun parsesKnownFailureCodesWithFriendlyAdvice() {
        val olderSdk = PmInstallParser.parseInstallOutput(
            "Failure [INSTALL_FAILED_OLDER_SDK: Failed parse during installPackageLI]"
        ) as PmInstallParser.InstallResult.Failure
        assertTrue(olderSdk.friendlyMessage.contains("newer Wear OS version"))
        assertFalse(olderSdk.canUninstallAndRetry)

        val sigMismatch = PmInstallParser.parseInstallOutput(
            "Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE: Signatures do not match]"
        ) as PmInstallParser.InstallResult.Failure
        assertTrue(sigMismatch.friendlyMessage.contains("different signature"))
        assertTrue(sigMismatch.canUninstallAndRetry)

        val downgrade = PmInstallParser.parseInstallOutput(
            "Failure [INSTALL_FAILED_VERSION_DOWNGRADE]"
        ) as PmInstallParser.InstallResult.Failure
        assertTrue(downgrade.friendlyMessage.contains("Uninstall Old & Reinstall"))
        assertTrue(downgrade.canUninstallAndRetry)

        val noSpace = PmInstallParser.parseInstallOutput(
            "Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]"
        ) as PmInstallParser.InstallResult.Failure
        assertFalse(noSpace.canUninstallAndRetry)

        val unsigned = PmInstallParser.parseInstallOutput(
            "Failure [INSTALL_PARSE_FAILED_NO_CERTIFICATES: No certs]"
        ) as PmInstallParser.InstallResult.Failure
        assertTrue(unsigned.friendlyMessage.contains("unsigned"))
        assertFalse(unsigned.canUninstallAndRetry)
    }

    @Test
    fun parsesCombinedHostAndPortInputs() {
        assertEquals("192.168.1.42" to 38411, PmInstallParser.parseHostPort("192.168.1.42:38411", 5555))
        assertEquals("192.168.1.42" to 5555, PmInstallParser.parseHostPort("192.168.1.42", 5555))
        assertEquals("192.168.1.42" to null, PmInstallParser.parseHostPort("192.168.1.42", null))
        assertNull(PmInstallParser.parseHostPort("192.168.1.42:99999", null).second)
    }
}
