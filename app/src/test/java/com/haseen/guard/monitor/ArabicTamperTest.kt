package com.haseen.guard.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Arabic phones: App info, device admin and the uninstall prompt in Arabic must be recognised. */
class ArabicTamperTest {
    private val settings = "com.android.settings"
    private val label = "حَصين"
    private fun t(s: String, checkable: Boolean = false) = NodeFacts(text = s, description = null, checkable = checkable)

    @Test fun arabicAppInfoIsBlocked() {
        val page = listOf(t("معلومات التطبيق"), t("حَصين"), t("فتح"), t("فرض الإيقاف"), t("إلغاء التثبيت"))
        assertEquals(TamperRules.Reason.ACTION_BUTTON, TamperRules.reason(page, "معلومات التطبيق", label, null, settings))
        val samsung = listOf(t("حصين"), t("إيقاف إجباري"), t("التخزين"))
        assertTrue(TamperRules.isSensitive(samsung, null, label, null, settings))
    }

    @Test fun arabicDeviceAdminListIsBlocked() {
        val list = listOf(t("تطبيقات مشرف الجهاز"), t("العثور على جهازي"), t("حَصين"))
        assertEquals(TamperRules.Reason.ADMIN_LIST, TamperRules.reason(list, "تطبيقات مشرف الجهاز", label, null, settings))
    }

    @Test fun arabicDeactivationIsNotActivation() {
        val deactivate = listOf(t("حَصين"), t("إلغاء تنشيط تطبيق مشرف الجهاز هذا"), t("إلغاء"))
        assertFalse(TamperRules.isAdminActivation(deactivate, null, null, label))
        val activate = listOf(t("حَصين"), t("سيسمح تفعيل تطبيق المشرف هذا للتطبيق حَصين بتنفيذ العمليات التالية:"), t("تفعيل"))
        assertTrue(TamperRules.isAdminActivation(activate, null, null, label))
    }

    @Test fun otherAppsWithSimilarNamesStayUsable() {
        val hisnAlMuslim = listOf(t("معلومات التطبيق"), t("حصن المسلم"), t("فرض الإيقاف"), t("إلغاء التثبيت"))
        assertNull(TamperRules.reason(hisnAlMuslim, "معلومات التطبيق", label, null, settings))
        val list = listOf(t("التطبيقات"), t("حَصين"), t("واتساب"), t("12 ميجابايت"))
        assertNull(TamperRules.reason(list, "التطبيقات", label, null, settings))
    }

    @Test fun uninstallPromptIsBlocked() {
        val prompt = listOf(t("هل تريد إلغاء تثبيت هذا التطبيق؟"), t("حَصين"), t("موافق"))
        assertEquals(TamperRules.Reason.INSTALLER, TamperRules.reason(prompt, null, label, null, "com.google.android.packageinstaller"))
    }

    @Test fun updatePromptsAreLetThroughSoSignedUpdatesWork() {
        val installer = "com.google.android.packageinstaller"
        val update = listOf(t("حَصين"), t("هل تريد تحديث هذا التطبيق؟ لن تُفقد بياناتك الحالية."), t("إلغاء"), t("تحديث"))
        assertNull(TamperRules.reason(update, null, label, null, installer))
        val english = listOf(t("حَصين"), t("Do you want to update this app? Your existing data will not be lost."), t("Cancel"), t("Update"))
        assertNull(TamperRules.reason(english, null, label, null, installer))
        val uninstall = listOf(t("حَصين"), t("Do you want to uninstall this app?"), t("Cancel"), t("OK"))
        assertEquals(TamperRules.Reason.INSTALLER, TamperRules.reason(uninstall, null, label, null, installer))
        val oppo = listOf(t("إلغاء تثبيت «حَصين»؟"), t("إلغاء التثبيت"))
        assertEquals(TamperRules.Reason.INSTALLER, TamperRules.reason(oppo, null, label, null, "com.oplus.appdetail"))
    }
}
