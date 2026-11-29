package com.haseen.guard.admin

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.haseen.guard.HaseenApp
import com.haseen.guard.R
import com.haseen.guard.data.BlockKind

/**
 * While active, Android refuses to uninstall Haseen until this is switched off first. As device owner
 * (see [Fortress]) it can't be switched off from Settings at all.
 */
class GuardAdminReceiver : DeviceAdminReceiver() {
    /**
     * Android asks for a warning just before deactivating. While protection is locked that's a tamper
     * attempt: lock the screen at once, so fast tapping can't race the guard to the confirm button.
     */
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        val app = context.applicationContext as? HaseenApp
        val state = app?.store?.state?.value
        if (state != null && state.committed && !state.tamperShieldOff && state.policy.tamperProtection) {
            // Cover the screen before the confirmation dialog is even drawn, then lock it.
            com.haseen.guard.monitor.GuardAccessibilityService.instance?.onAdminDisableRequested()
            runCatching { context.getSystemService(DevicePolicyManager::class.java).lockNow() }
            app.blockLog.add(BlockKind.SETTINGS, context.getString(R.string.app_name),
                reason = "محاولة إلغاء حماية الحذف أثناء القفل")
        }
        return context.getString(R.string.admin_disable_warning)
    }

    override fun onDisabled(context: Context, intent: Intent) {
        val app = context.applicationContext as? HaseenApp ?: return
        val state = app.store.state.value
        if (state.committed && !state.tamperShieldOff) app.store.recordTamper("تم إلغاء حماية الحذف (مشرف الجهاز)")
    }

    companion object {
        fun component(context: Context) = ComponentName(context, GuardAdminReceiver::class.java)

        fun isActive(context: Context) =
            context.getSystemService(DevicePolicyManager::class.java).isAdminActive(component(context))

        fun activationIntent(context: Context): Intent =
            Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component(context))
                .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, context.getString(R.string.admin_description))
    }
}
