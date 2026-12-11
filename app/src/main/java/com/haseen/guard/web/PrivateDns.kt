package com.haseen.guard.web

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.provider.Settings
import com.haseen.guard.admin.Fortress
import com.haseen.guard.policy.PrivateDnsProviders

/**
 * Android's built-in Private DNS (DNS-over-TLS, Android 9+), pointed at a family-filter resolver.
 * It filters every app system-wide without a VPN. Only the family filters in [PrivateDnsProviders]
 * count: any other hostname, a normal resolver like dns.google included, is treated as "off".
 */
object PrivateDns {
    /**
     * [vpn]: a VPN is carrying the traffic. DNS changer apps (and most VPNs) are VPNs that answer DNS
     * themselves, so the family filter can be skipped even while Private DNS still reads as set. A VPN
     * therefore counts as "filter off".
     */
    data class Status(val online: Boolean, val active: Boolean, val host: String?, val vpn: Boolean = false) {
        val filtering get() = active && PrivateDnsProviders.isApproved(host) && !vpn
    }

    fun status(context: Context): Status {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val net = cm.activeNetwork ?: return Status(online = false, active = false, host = null)
        val vpn = runCatching { cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
            .getOrDefault(false)
        val lp = cm.getLinkProperties(net) ?: return Status(online = true, active = false, host = null, vpn = vpn)
        return Status(online = true, active = lp.isPrivateDnsActive, host = lp.privateDnsServerName, vpn = vpn)
    }

    /**
     * Calls [onChange] whenever the DNS setup can have changed (Private DNS switched, a VPN started, a new
     * network), so a change is undone in moments instead of at the next periodic check. Returns the callback
     * to pass to [unwatch].
     */
    fun watch(context: Context, onChange: () -> Unit): ConnectivityManager.NetworkCallback? {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = onChange()
            override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) = onChange()
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = onChange()
        }
        return runCatching { cm.registerDefaultNetworkCallback(cb); cb }.getOrNull()
    }

    fun unwatch(context: Context, cb: ConnectivityManager.NetworkCallback?) {
        cb ?: return
        runCatching { context.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(cb) }
    }

    /** Offline counts as OK: with no network there is nothing to filter. */
    fun isCompliant(context: Context) = status(context).let { !it.online || it.filtering }

    /**
     * True when Haseen can set Private DNS by itself: in fortress mode (device owner), or with the one-time
     * adb grant `pm grant com.haseen.guard android.permission.WRITE_SECURE_SETTINGS`.
     */
    fun canEnforce(context: Context) = Fortress.isActive(context) || hasSecureSettings(context)

    fun hasSecureSettings(context: Context) =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** Sets Private DNS to [host] when Haseen is allowed to. Returns true if it was written. */
    fun enforce(context: Context, host: String): Boolean {
        if (!PrivateDnsProviders.isApproved(host)) return false
        if (Fortress.isActive(context) && Fortress.applyPrivateDns(context, host)) return true
        if (!hasSecureSettings(context)) return false
        val cr = context.contentResolver
        // Reading hidden keys can throw on newer Android; if so, just write.
        val modeOk = runCatching { Settings.Global.getString(cr, KEY_MODE) == MODE_HOSTNAME }.getOrDefault(false)
        val hostOk = runCatching { Settings.Global.getString(cr, KEY_SPECIFIER) == host }.getOrDefault(false)
        return runCatching {
            if (!modeOk || !hostOk) {
                Settings.Global.putString(cr, KEY_SPECIFIER, host)
                Settings.Global.putString(cr, KEY_MODE, MODE_HOSTNAME)
            }
            true
        }.getOrDefault(false)
    }

    private const val KEY_MODE = "private_dns_mode"
    private const val KEY_SPECIFIER = "private_dns_specifier"
    private const val MODE_HOSTNAME = "hostname"
}
