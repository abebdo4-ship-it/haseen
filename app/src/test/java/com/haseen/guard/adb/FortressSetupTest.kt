package com.haseen.guard.adb

import com.haseen.guard.monitor.TamperPenalty
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.cert.X509Certificate

class FortressSetupTest {
    @Test fun pairingDialogIsReadInEnglishAndArabic() {
        val english = WirelessScreen.parse(listOf("Pair with device", "Wi-Fi pairing code", "482913", "IP address & Port", "192.168.1.23:37159", "Cancel"))
        assertEquals(WirelessScreen.Pairing("482913", WirelessScreen.Endpoint("192.168.1.23", 37159)), english.pairing)
        val arabic = WirelessScreen.parse(listOf("الإقران بالجهاز", "رمز الإقران عبر Wi-Fi", "٤٨٢٩١٣", "عنوان IP والمنفذ", "‏192.168.1.23:37159", "إلغاء"))
        assertEquals("482913", arabic.pairing?.code)
        assertEquals(37159, arabic.pairing?.endpoint?.port)
        val spaced = WirelessScreen.parse(listOf("482 913", "10.0.0.5:40000"))
        assertEquals("482913", spaced.pairing?.code)
    }

    @Test fun mainWirelessScreenGivesTheConnectAddressOnly() {
        val main = WirelessScreen.parse(listOf("Wireless debugging", "Use wireless debugging", "Device name", "IP address & Port", "192.168.1.23:41235"))
        assertNull(main.pairing)
        assertEquals(WirelessScreen.Endpoint("192.168.1.23", 41235), main.connect)
        assertNull(WirelessScreen.parse(listOf("Version 14", "Build 123456")).pairing)
    }

    @Test fun dpmOutputIsUnderstood() {
        assertEquals(SetupOutput.Verdict.OWNER_SET,
            SetupOutput.verdict("Success: Device owner set to package ComponentInfo{com.haseen.guard/com.haseen.guard.admin.GuardAdminReceiver}"))
        assertEquals(SetupOutput.Verdict.ACCOUNTS,
            SetupOutput.verdict("java.lang.IllegalStateException: Not allowed to set the device owner because there are already some accounts on the device"))
        assertEquals(SetupOutput.Verdict.USERS,
            SetupOutput.verdict("java.lang.IllegalStateException: Not allowed to set the device owner because there are already several users on the device"))
        assertEquals(SetupOutput.Verdict.FAILED, SetupOutput.verdict("Security exception: Neither user 2000 nor current process has MANAGE_DEVICE_ADMINS"))
        assertTrue(SetupOutput.needsPermissionMonitoringOff(
            "Exception occurred while executing 'grant': java.lang.SecurityException: grantRuntimePermission: Neither user 2000 nor current process has android.permission.GRANT_RUNTIME_PERMISSIONS."))
        assertFalse(SetupOutput.grantFailed(""))
    }

    @Test fun accountsAndUsersAreListedForTheUser() {
        val dumpsys = """
            User UserInfo{0:Owner:c13}:
              Accounts: 3
                Account {name=someone@gmail.com, type=com.google}
                Account {name=WhatsApp, type=com.whatsapp}
                Account {name=someone@gmail.com, type=com.google}
        """.trimIndent()
        assertEquals(listOf("حساب جوجل: someone@gmail.com", "واتساب: WhatsApp"), SetupOutput.accounts(dumpsys))
        assertEquals(listOf("مستخدم 999: App clone"), SetupOutput.users("Users:\n\tUserInfo{0:Owner:c13} running\n\tUserInfo{999:App clone:4001010} running"))
    }

    @Test fun selfSignedCertificateIsValid() {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val cert = HaseenAdb.selfSigned(pair.public.encoded, pair.private) as X509Certificate
        cert.verify(pair.public)
        cert.checkValidity()
        assertEquals(pair.public, cert.publicKey)
        assertNotNull(cert.subjectX500Principal.name)
    }

    @Test fun lockoutsGrowWithEachAttempt() {
        val lengths = (1..5).map(TamperPenalty::durationFor)
        assertEquals(lengths.sorted(), lengths)
        assertEquals(2 * 60_000L, lengths.first())
        assertEquals(2 * 60 * 60_000L, lengths.last())
    }
}
