package com.haseen.guard.admin

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.os.UserManager
import android.util.Log
import com.haseen.guard.policy.GuardState
import com.haseen.guard.policy.PolicyEngine
import com.haseen.guard.policy.PrivateDnsProviders
import java.util.concurrent.Executors

/**
 * Fortress mode (وضع الحصن): Haseen as the phone's device owner, set once from a computer with
 * `adb shell dpm set-device-owner com.haseen.guard/.admin.GuardAdminReceiver`.
 *
 * A device owner can do what no normal app can, so while protection is on:
 *  - the app can't be uninstalled, force-stopped or have its data cleared (Android 11+),
 *  - Private DNS is locked to the family filter: the Private DNS screen is greyed out (Android 10+),
 *  - safe mode, factory reset from Settings, new users and guest mode are blocked,
 *  - optionally VPN apps and USB debugging (adb) are blocked too,
 *  - no new accessibility service can be switched on (auto-clickers and "assistant" apps that tap through
 *    Settings faster than the guard can close it),
 *  - Chrome's own "secure DNS" and incognito are switched off through its managed settings, so Chrome can't
 *    go around the family filter.
 *
 * Once protection has started these stay on. The one way out is a request that waits seven days of real time
 * (see [com.haseen.guard.policy.FortressExitRequest]) and then removes fortress mode; Haseen's other protection
 * stays on after that, as it was before fortress mode. A factory reset from
 * the phone's recovery menu (which wipes everything) always stays possible; Android doesn't let any app
 * block that.
 */
object Fortress {
    private const val TAG = "Fortress"
    private val worker = Executors.newSingleThreadExecutor()

    /** The restrictions that are always on in fortress mode. */
    private val BASE_RESTRICTIONS = buildList {
        add(UserManager.DISALLOW_SAFE_BOOT)
        add(UserManager.DISALLOW_FACTORY_RESET)
        add(UserManager.DISALLOW_ADD_USER)
        add(UserManager.DISALLOW_USER_SWITCH)
        // Work profiles (Shelter, Island…) and Android 15's private space are separate users the guard can't see into.
        add(UserManager.DISALLOW_ADD_MANAGED_PROFILE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) add(UserManager.DISALLOW_ADD_PRIVATE_PROFILE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(UserManager.DISALLOW_CONFIG_PRIVATE_DNS)
        // Android 14's app clone profile ("dual apps"): a cloned browser runs as a user the guard can't see into.
        // Hidden constant, so it's spelled out; a phone that doesn't know it just ignores it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) add("no_add_clone_profile")
        // Android 9 and 10 have no setUserControlDisabledPackages, so force stop and clear data are blocked for every
        // app there; from Android 11 that is done for Haseen alone and other apps stay manageable.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) add(UserManager.DISALLOW_APPS_CONTROL)
    }

    /** Runtime permissions Haseen needs; held as granted so they can't be switched off in Settings. */
    private val PINNED_PERMISSIONS = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun dpm(context: Context) = context.getSystemService(DevicePolicyManager::class.java)

    fun isActive(context: Context): Boolean =
        runCatching { dpm(context).isDeviceOwnerApp(context.packageName) }.getOrDefault(false)

    /** The adb command that turns fortress mode on, for the setup screen. */
    fun setupCommand(context: Context) =
        "adb shell dpm set-device-owner ${context.packageName}/.admin.GuardAdminReceiver"

    /** The adb command that lets Haseen repair Private DNS and its accessibility service by itself. */
    fun grantCommand(context: Context) =
        "adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"

    /**
     * Brings the restrictions in line with [state]: on once protection has started, off during setup.
     * Cheap to call often; Android ignores repeats.
     */
    fun sync(context: Context, state: GuardState) {
        if (!isActive(context)) return
        val locked = state.committed && !state.tamperShieldOff
        runCatching { if (locked) lock(context, state) else release(context) }
            .onFailure { Log.w(TAG, "sync failed", it) }
    }

    private fun lock(context: Context, state: GuardState) {
        val dpm = dpm(context)
        val admin = GuardAdminReceiver.component(context)
        val p = state.policy
        dpm.setUninstallBlocked(admin, context.packageName, true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            dpm.setUserControlDisabledPackages(admin, listOf(context.packageName))
        }
        val wanted = BASE_RESTRICTIONS.toMutableList()
        if (p.fortressBlockVpn) wanted += UserManager.DISALLOW_CONFIG_VPN
        if (p.fortressBlockDebugging) {
            // Android hides the developer options switch under this restriction, so developer options are
            // switched off first; if Haseen can't do that itself, the restriction waits until the person has.
            if (developerOptionsOn(context)) turnOffDeveloperOptions(context)
            if (!developerOptionsOn(context)) wanted += UserManager.DISALLOW_DEBUGGING_FEATURES
        }
        val current = dpm.getUserRestrictions(admin)
        for (r in wanted) if (!current.getBoolean(r)) runCatching { dpm.addUserRestriction(admin, r) }
        // Options that were off at the start stay off.
        if (!p.fortressBlockVpn && current.getBoolean(UserManager.DISALLOW_CONFIG_VPN)) {
            dpm.clearUserRestriction(admin, UserManager.DISALLOW_CONFIG_VPN)
        }
        if (UserManager.DISALLOW_DEBUGGING_FEATURES !in wanted && current.getBoolean(UserManager.DISALLOW_DEBUGGING_FEATURES)) {
            dpm.clearUserRestriction(admin, UserManager.DISALLOW_DEBUGGING_FEATURES)
        }
        for (perm in PINNED_PERMISSIONS) runCatching {
            if (dpm.getPermissionGrantState(admin, context.packageName, perm) != DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED) {
                dpm.setPermissionGrantState(admin, context.packageName, perm, DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED)
            }
        }
        if (p.requirePrivateDns) applyPrivateDns(context, p.privateDnsHost)
        if (p.tamperProtection) limitAccessibilityServices(context)
        if (p.requirePrivateDns) lockBrowserDns(context)
    }

    /**
     * Only Haseen (and Android's own services, which this never limits) may be switched on as an accessibility
     * service. Android refuses a list that leaves out a third-party service that is already on, so those are
     * kept rather than leaving the whole limit off; nothing new can be added either way.
     */
    private fun limitAccessibilityServices(context: Context) {
        val dpm = dpm(context)
        val admin = GuardAdminReceiver.component(context)
        val current = runCatching { dpm.getPermittedAccessibilityServices(admin) }.getOrNull()
        val own = listOf(context.packageName)
        if (current != null && current.toSet() == own.toSet()) return
        if (runCatching { dpm.setPermittedAccessibilityServices(admin, own) }.getOrDefault(false)) return
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').mapNotNull { it.substringBefore('/').takeIf(String::isNotBlank) }
        val wanted = (own + enabled).distinct()
        if (current?.toSet() != wanted.toSet()) runCatching { dpm.setPermittedAccessibilityServices(admin, wanted) }
    }

    /** Chrome builds that read Android managed settings (Chrome's own enterprise policy names). */
    private val CHROME_PACKAGES = listOf("com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary")

    /**
     * Chrome's "Use secure DNS" sends lookups to a resolver of its choosing over HTTPS, past Private DNS, and its
     * incognito tabs can't be read by the guard. Both are switched off through Chrome's managed settings.
     */
    private fun lockBrowserDns(context: Context) {
        val dpm = dpm(context)
        val admin = GuardAdminReceiver.component(context)
        for (pkg in CHROME_PACKAGES) {
            runCatching {
                val now = dpm.getApplicationRestrictions(admin, pkg)
                if (now.getString("DnsOverHttpsMode") == "off" && now.getInt("IncognitoModeAvailability", -1) == 1) return@runCatching
                dpm.setApplicationRestrictions(admin, pkg, Bundle().apply {
                    putString("DnsOverHttpsMode", "off")
                    putInt("IncognitoModeAvailability", 1)
                })
            }
        }
    }

    fun developerOptionsOn(context: Context) = runCatching {
        android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
    }.getOrDefault(false)

    /** Switches developer options and USB debugging off, when Haseen holds WRITE_SECURE_SETTINGS. */
    fun turnOffDeveloperOptions(context: Context): Boolean = runCatching {
        val cr = context.contentResolver
        android.provider.Settings.Global.putInt(cr, android.provider.Settings.Global.ADB_ENABLED, 0)
        android.provider.Settings.Global.putInt(cr, android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0)
        true
    }.getOrDefault(false)

    /** Lifts every restriction but stays device owner (setup mode only). */
    fun release(context: Context) {
        if (!isActive(context)) return
        val dpm = dpm(context)
        val admin = GuardAdminReceiver.component(context)
        runCatching { dpm.setUninstallBlocked(admin, context.packageName, false) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { dpm.setUserControlDisabledPackages(admin, emptyList()) }
        }
        runCatching { dpm.setPermittedAccessibilityServices(admin, null) }
        for (perm in PINNED_PERMISSIONS) runCatching {
            dpm.setPermissionGrantState(admin, context.packageName, perm, DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT)
        }
        for (pkg in CHROME_PACKAGES) runCatching {
            if (!dpm.getApplicationRestrictions(admin, pkg).isEmpty) dpm.setApplicationRestrictions(admin, pkg, Bundle())
        }
        val current = runCatching { dpm.getUserRestrictions(admin) }.getOrNull() ?: return
        for (r in BASE_RESTRICTIONS + UserManager.DISALLOW_CONFIG_VPN + UserManager.DISALLOW_DEBUGGING_FEATURES) {
            if (current.getBoolean(r)) runCatching { dpm.clearUserRestriction(admin, r) }
        }
    }

    /**
     * Ends fortress mode: at once during setup, and after protection has started only once an exit request has
     * waited its seven days ([PolicyEngine.fortressExitAllowed]).
     */
    fun remove(context: Context, state: GuardState): Boolean {
        if (!isActive(context)) return true
        if (!PolicyEngine.fortressExitAllowed(state)) return false
        release(context)
        @Suppress("DEPRECATION")
        return runCatching { dpm(context).clearDeviceOwnerApp(context.packageName) }.isSuccess && !isActive(context)
    }

    /**
     * Locks Private DNS to [host]. Returns true if it is already set; otherwise sets it in the background
     * (Android checks the server first, which can take a few seconds) and returns false for now.
     */
    fun applyPrivateDns(context: Context, host: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !PrivateDnsProviders.isApproved(host)) return false
        val dpm = dpm(context)
        val admin = GuardAdminReceiver.component(context)
        val already = runCatching {
            dpm.getGlobalPrivateDnsMode(admin) == DevicePolicyManager.PRIVATE_DNS_MODE_PROVIDER_HOSTNAME &&
                dpm.getGlobalPrivateDnsHost(admin) == host
        }.getOrDefault(false)
        if (already) return true
        worker.execute {
            runCatching { dpm.setGlobalPrivateDnsModeSpecifiedHost(admin, host) }
                .onSuccess { Log.i(TAG, "Private DNS set to $host: result $it") }
                .onFailure { Log.w(TAG, "Private DNS not set", it) }
        }
        return false
    }
}
