package com.haseen.guard.adb

import android.content.Context
import android.util.Log
import com.haseen.guard.admin.Fortress
import com.haseen.guard.text.ArabicText
import io.github.muntashirakon.adb.android.AdbMdns
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Fortress mode without a computer. On Android 11+ the phone's own adbd can be reached over "Wireless
 * debugging"; Haseen pairs with it like a computer would, then runs the same two commands the setup guide
 * gives for a computer:
 *
 *     pm grant com.haseen.guard android.permission.WRITE_SECURE_SETTINGS
 *     dpm set-device-owner com.haseen.guard/.admin.GuardAdminReceiver
 *
 * The pairing code doesn't have to be typed: while setup is running the guard service reads it, with the
 * address and port, straight off Android's "Pair device with pairing code" dialog ([WirelessScreen]).
 * It can also be typed into the banner the guard shows. Wireless debugging is switched off at the end.
 */
object FortressSetup {
    enum class Phase { IDLE, WAITING_FOR_CODE, PAIRING, CONNECTING, RUNNING, NEEDS_ACCOUNTS_REMOVED, NEEDS_USERS_REMOVED, DONE, FAILED }

    data class Status(val phase: Phase, val message: String, val items: List<String> = emptyList(), val detail: String = "")

    private const val TAG = "FortressSetup"
    private val _status = MutableStateFlow(Status(Phase.IDLE, ""))
    val status: StateFlow<Status> = _status.asStateFlow()

    /** True while the guard should look for the pairing dialog and show its banner. */
    @Volatile
    var watching = false
        private set

    @Volatile
    private var busy = false

    /** True while pairing or running the setup commands. */
    val isBusy get() = busy
    @Volatile
    private var lastCode: String? = null
    /** "IP address & Port" from the Wireless debugging screen, used if network discovery finds nothing. */
    @Volatile
    private var connectHint: WirelessScreen.Endpoint? = null

    private val worker = Executors.newSingleThreadExecutor()

    private fun set(phase: Phase, message: String, items: List<String> = emptyList(), detail: String = "") {
        _status.value = Status(phase, message, items, detail)
    }

    fun start() {
        watching = true
        lastCode = null
        set(Phase.WAITING_FOR_CODE, "افتح «تصحيح الأخطاء اللاسلكي» ← «إقران الجهاز باستخدام رمز الإقران». سيقرأ حَصين الرمز بنفسه.")
    }

    fun stop() {
        watching = false
        if (!busy) set(Phase.IDLE, "")
    }

    /** What the screens of Settings show, from the guard service, one list of texts per window. */
    fun onScreen(context: Context, windows: List<List<String>>) {
        if (!watching || busy) return
        for (texts in windows) {
            val parsed = WirelessScreen.parse(texts)
            parsed.connect?.let { connectHint = it }
            val pairing = parsed.pairing ?: continue
            if (pairing.code == lastCode) return
            lastCode = pairing.code
            pairAndSetUp(context.applicationContext, pairing.code) { pairing.endpoint }
            return
        }
    }

    /** A code typed into the banner: the pairing port is found by network discovery instead. */
    fun pairWithTypedCode(context: Context, typed: String) {
        val code = ArabicText.normalize(typed).filter { it.isDigit() }
        if (code.length != 6) return set(Phase.WAITING_FOR_CODE, "الرمز ٦ أرقام. اكتبه كما يظهر في نافذة الإقران.")
        if (busy) return
        lastCode = code
        pairAndSetUp(context.applicationContext, code) { discoverPairingPort(context.applicationContext) }
    }

    /** Runs the commands again over the existing pairing, after accounts or extra users were removed. */
    fun retry(context: Context) {
        if (busy) return
        watching = true
        busy = true
        worker.execute {
            try {
                connectAndRun(context.applicationContext)
            } catch (e: Throwable) {
                Log.w(TAG, "retry failed", e)
                set(Phase.WAITING_FOR_CODE, "تعذّر الاتصال. تأكد أن «تصحيح الأخطاء اللاسلكي» مفعّل، أو أعد الإقران.", detail = describe(e))
                lastCode = null
            } finally {
                busy = false
            }
        }
    }

    private fun pairAndSetUp(context: Context, code: String, endpoint: () -> WirelessScreen.Endpoint?) {
        busy = true
        worker.execute {
            try {
                set(Phase.PAIRING, "جارٍ الإقران…")
                val target = endpoint() ?: throw IllegalStateException("لم يُعثر على منفذ الإقران. أبقِ نافذة الإقران مفتوحة.")
                HaseenAdb.reset()
                HaseenAdb.get(context).pair(target.host, target.port, code)
                connectAndRun(context)
            } catch (e: Throwable) {
                Log.w(TAG, "pairing failed", e)
                lastCode = null
                set(Phase.WAITING_FOR_CODE, "تعذّر الإقران. افتح نافذة «إقران الجهاز» من جديد وسيُعاد المحاولة.", detail = describe(e))
            } finally {
                busy = false
            }
        }
    }

    private fun connectAndRun(context: Context) {
        set(Phase.CONNECTING, "تم الإقران. جارٍ الاتصال…")
        val adb = HaseenAdb.get(context)
        if (!adb.isConnected) {
            val discovered = runCatching { adb.connectTls(context, 12_000) }
            if (!adb.isConnected) {
                // Network discovery found nothing (or failed): use the address shown on the Wireless debugging screen.
                val hint = connectHint ?: throw (discovered.exceptionOrNull()
                    ?: IllegalStateException("لم يُعثر على منفذ الاتصال. افتح صفحة «تصحيح الأخطاء اللاسلكي» ثم حاول مرة أخرى."))
                adb.connect(hint.host, hint.port)
            }
        }
        set(Phase.RUNNING, "جارٍ تفعيل وضع الحصن…")
        val pkg = context.packageName
        val grant = shell(adb, "pm grant $pkg android.permission.WRITE_SECURE_SETTINGS")
        shell(adb, "appops set $pkg ACCESS_RESTRICTED_SETTINGS allow")
        val owner = if (Fortress.isActive(context)) "" else shell(adb, "dpm set-device-owner $pkg/.admin.GuardAdminReceiver")
        // Android itself is asked whether Haseen is now the device owner; dpm's text only explains failures.
        val verdict = if (Fortress.isActive(context)) SetupOutput.Verdict.OWNER_SET else SetupOutput.verdict(owner).let {
            if (it == SetupOutput.Verdict.OWNER_SET || it == SetupOutput.Verdict.ALREADY_OWNER) SetupOutput.Verdict.FAILED else it
        }
        // The self-repair grant runs first and doesn't need accounts removed, so it may have worked even when
        // fortress mode didn't: say so, since it already lets Haseen lock Private DNS and developer options.
        val repairOn = com.haseen.guard.web.PrivateDns.hasSecureSettings(context)
        val repairNote = if (repairOn) "تم تفعيل الإصلاح التلقائي: حَصين يقفل DNS ويطفئ خيارات المطوّر بنفسه الآن. " else ""
        when (verdict) {
            SetupOutput.Verdict.OWNER_SET, SetupOutput.Verdict.ALREADY_OWNER -> {
                // Developer options off as well: banking apps like InstaPay won't open while they're on. Wireless
                // debugging last, since switching it off ends this very connection.
                runCatching {
                    shell(adb, "settings put global development_settings_enabled 0; settings put global adb_enabled 0; " +
                        "settings put global adb_wifi_enabled 0")
                }
                watching = false
                val repair = if (SetupOutput.grantFailed(grant)) {
                    "\nلكن الإصلاح التلقائي لم يُفعَّل" + if (SetupOutput.needsPermissionMonitoringOff(grant)) {
                        ": فعّل «تعطيل مراقبة الأذونات» في خيارات المطوّر وأعد المحاولة."
                    } else "."
                } else ""
                set(Phase.DONE, "تم بحمد الله: وضع الحصن مفعّل. أُطفئت خيارات المطوّر وتصحيح الأخطاء اللاسلكي.$repair", detail = grant.trim())
            }
            SetupOutput.Verdict.ACCOUNTS -> {
                val accounts = SetupOutput.accounts(shell(adb, "dumpsys account"))
                set(Phase.NEEDS_ACCOUNTS_REMOVED,
                    (if (repairOn) repairNote + "ولوضع الحصن الكامل: " else "") + "أندرويد يرفض وضع الحصن ما دام على الهاتف حسابات. احذف هذه الحسابات مؤقتًا من الإعدادات ← الحسابات " +
                        "(لا تُحذف بياناتك، وتعيد إضافتها بعد دقيقة)، ثم اضغط «حاول مرة أخرى».",
                    items = accounts.ifEmpty { listOf("كل الحسابات في الإعدادات ← المستخدمون والحسابات") }, detail = owner.trim())
            }
            SetupOutput.Verdict.USERS -> {
                val users = SetupOutput.users(shell(adb, "pm list users"))
                set(Phase.NEEDS_USERS_REMOVED,
                    repairNote + "يوجد على الهاتف أكثر من مستخدم (غالبًا «استنساخ التطبيقات» أو «المساحة الخاصة» أو «المجلد الآمن»). " +
                        "أوقف استنساخ كل التطبيقات واحذف المستخدمين الإضافيين، ثم اضغط «حاول مرة أخرى».",
                    items = users, detail = owner.trim())
            }
            SetupOutput.Verdict.FAILED -> {
                val tip = if (SetupOutput.needsPermissionMonitoringOff(owner) || SetupOutput.needsPermissionMonitoringOff(grant)) {
                    "في هواتف أوبو وريلمي ووان بلس: فعّل «تعطيل مراقبة الأذونات» في خيارات المطوّر، ثم «حاول مرة أخرى»."
                } else "رفض أندرويد الأمر. الرسالة بالأسفل."
                set(Phase.FAILED, repairNote + tip, detail = owner.trim())
            }
        }
    }

    private fun shell(adb: HaseenAdb, command: String): String =
        adb.openStream("shell:$command").use { stream ->
            stream.openInputStream().use { it.readBytes().toString(Charsets.UTF_8) }
        }

    private fun discoverPairingPort(context: Context): WirelessScreen.Endpoint? {
        val found = AtomicReference<WirelessScreen.Endpoint?>(null)
        val latch = CountDownLatch(1)
        val mdns = AdbMdns(context, AdbMdns.SERVICE_TYPE_TLS_PAIRING) { host: InetAddress?, port: Int ->
            if (host != null && port > 0) {
                found.set(WirelessScreen.Endpoint(host.hostAddress ?: return@AdbMdns, port))
                latch.countDown()
            }
        }
        mdns.start()
        try {
            latch.await(10, TimeUnit.SECONDS)
        } finally {
            mdns.stop()
        }
        return found.get()
    }

    private fun describe(e: Throwable): String = generateSequence(e) { it.cause }.take(3)
        .joinToString(" ← ") { "${it.javaClass.simpleName}: ${it.message.orEmpty()}" }
}

/** Reads the pairing code, address and port off Android's Wireless debugging screens. Pure, so it is tested. */
object WirelessScreen {
    data class Endpoint(val host: String, val port: Int)
    data class Pairing(val code: String, val endpoint: Endpoint)
    data class Parsed(val pairing: Pairing?, val connect: Endpoint?)

    private val IP_PORT = Regex("""(\d{1,3}(?:\.\d{1,3}){3})\s*:\s*(\d{2,5})""")
    private val CODE = Regex("""^\s*(\d{3})\s?(\d{3})\s*$""")

    /** [texts] are the visible texts of one window. Arabic-Indic digits are read too. */
    fun parse(texts: List<String>): Parsed {
        val norm = texts.map { ArabicText.normalize(it) }
        val endpoints = norm.flatMap { t ->
            IP_PORT.findAll(t).mapNotNull { m ->
                val port = m.groupValues[2].toIntOrNull() ?: return@mapNotNull null
                if (port in 1..65535) Endpoint(m.groupValues[1], port) else null
            }
        }
        val code = norm.firstNotNullOfOrNull { t -> CODE.find(t)?.let { it.groupValues[1] + it.groupValues[2] } }
        if (code != null && endpoints.isNotEmpty()) return Parsed(Pairing(code, endpoints.first()), null)
        return Parsed(null, endpoints.firstOrNull())
    }
}

/** Makes sense of what `dpm` and `pm` print. Pure, so it is tested. */
object SetupOutput {
    enum class Verdict { OWNER_SET, ALREADY_OWNER, ACCOUNTS, USERS, FAILED }

    fun verdict(out: String): Verdict {
        val o = out.lowercase()
        return when {
            "success" in o && "owner" in o -> Verdict.OWNER_SET
            "already set" in o || "already has a device owner" in o || "device owner is already" in o -> Verdict.ALREADY_OWNER
            "account" in o -> Verdict.ACCOUNTS
            "several users" in o || "multiple users" in o || "more than one user" in o -> Verdict.USERS
            else -> Verdict.FAILED
        }
    }

    /** `pm grant` prints nothing when it works. */
    fun grantFailed(out: String) = out.isNotBlank() && ("exception" in out.lowercase() || "error" in out.lowercase())

    /** ColorOS / OxygenOS refuse adb grants until "Disable permission monitoring" is switched on. */
    fun needsPermissionMonitoringOff(out: String): Boolean {
        val o = out.lowercase()
        return "grant_runtime_permissions" in o || "permission monitor" in o || ("securityexception" in o && "grant" in o)
    }

    private val ACCOUNT = Regex("""Account \{name=([^,}]*), type=([^}]*)\}""")

    /** Accounts from `dumpsys account`, as "type: name", without repeats. */
    fun accounts(dumpsys: String): List<String> = ACCOUNT.findAll(dumpsys)
        .map { "${friendly(it.groupValues[2].trim())}: ${it.groupValues[1].trim()}" }
        .distinct().toList()

    private val USER = Regex("""UserInfo\{(\d+):([^:}]*)""")

    /** Users other than the main one (0), from `pm list users`. */
    fun users(list: String): List<String> = USER.findAll(list)
        .filter { it.groupValues[1] != "0" }
        .map { "مستخدم ${it.groupValues[1]}: ${it.groupValues[2]}" }
        .toList()

    fun friendly(type: String): String = when {
        type == "com.google" -> "حساب جوجل"
        type.startsWith("com.whatsapp") -> "واتساب"
        type.startsWith("org.telegram") -> "تيليجرام"
        type.startsWith("com.facebook") -> "فيسبوك"
        type.startsWith("com.instagram") -> "إنستجرام"
        type.contains("heytap") || type.contains("oppo") || type.contains("oplus") || type.contains("coloros") -> "حساب OPPO / HeyTap"
        type.contains("samsung") || type.contains("osp") -> "حساب سامسونج"
        type.contains("xiaomi") -> "حساب شاومي"
        type.contains("huawei") || type.contains("hihonor") -> "حساب هواوي / هونر"
        type.contains("microsoft") || type.contains("outlook") -> "حساب مايكروسوفت"
        else -> type
    }
}
