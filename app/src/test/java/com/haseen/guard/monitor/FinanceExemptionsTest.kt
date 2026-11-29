package com.haseen.guard.monitor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FinanceExemptionsTest {
    private fun exempt(pkg: String, installer: String? = null, label: String? = null, browser: Boolean = false) =
        SecureScreenExemptions.isExempt(pkg, isSystemApp = false, isBrowser = browser, installer = installer, label = label)

    @Test fun egyptianBanksAndWalletsAreNeverBlocked() {
        assertTrue(exempt("com.egyptianbanks.instapay"))
        assertTrue(exempt("com.fawry.myfawry"))
        assertTrue("found by name even if sideloaded", exempt("eg.some.bank.mobile"))
        assertTrue(exempt("com.example.app", label = "محفظة اتصالات"))
        assertTrue(exempt("com.example.app", label = "البنك الأهلي المصري"))
        assertTrue(exempt("com.example.wepay"))
    }

    @Test fun storeAppsAreTrustedButSideloadedOnesAreNot() {
        assertTrue(exempt("com.netflix.mediaclient", installer = "com.android.vending"))
        assertTrue(exempt("com.some.app", installer = "com.sec.android.app.samsungapps"))
        assertFalse(exempt("com.unknown.videos", installer = null))
        assertFalse(exempt("com.unknown.videos", installer = "com.android.chrome"))
    }

    @Test fun browsersAreNeverExempt() {
        assertFalse(exempt("com.android.chrome", installer = "com.android.vending", browser = true))
        assertFalse(SecureScreenExemptions.isExempt("org.mozilla.firefox", false, true, setOf("org.mozilla.firefox")))
    }

    @Test fun shortWordsOnlyMatchWholeParts() {
        assertFalse(exempt("com.video.display.player"))
        assertFalse(exempt("com.replay.games"))
    }

    @Test fun moneyAppsAreRecognisedButSocialAppsAreNot() {
        assertTrue(SecureScreenExemptions.isMoneyApp("com.egyptianbanks.instapay", "InstaPay"))
        assertTrue(SecureScreenExemptions.isMoneyApp("eg.unknown.app", "إنستاباي"))
        assertTrue(SecureScreenExemptions.isMoneyApp("com.example", "CIB Egypt Mobile Banking"))
        assertFalse(SecureScreenExemptions.isMoneyApp("com.instagram.android", "Instagram"))
        assertFalse(SecureScreenExemptions.isMoneyApp("com.android.chrome", "Chrome"))
    }
}
