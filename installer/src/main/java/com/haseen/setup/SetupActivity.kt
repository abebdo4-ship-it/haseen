package com.haseen.setup

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import java.io.File
import kotlin.concurrent.thread

/**
 * Installs Haseen (embedded as assets/haseen.apk) through a PackageInstaller session, the way an app store
 * does, so Android doesn't treat it as "installed from a file". Android 13+ blocks switching on an
 * Accessibility service only for apps installed from a file, and some phones (ColorOS among them) hide the
 * menu that would allow it. Installed this way, Haseen's guard can be switched on normally.
 *
 * The restriction is decided at the first install and survives updates, so a copy that was installed from a
 * file has to be removed first. That is allowed in setup mode, before protection starts.
 */
class SetupActivity : Activity() {
    private val target = "com.haseen.guard"

    private lateinit var step: TextView
    private lateinit var body: TextView
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var primary: Button
    private lateinit var secondary: Button

    private var installing = false
    private var error: String? = null

    private val results = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)?.let { confirm ->
                        runCatching { startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            .onFailure { fail(getString0(it)) }
                    }
                }
                PackageInstaller.STATUS_SUCCESS -> {
                    installing = false
                    error = null
                    render()
                }
                else -> fail(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "تعذّر التثبيت")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        readEmbeddedVersion()
        ContextCompat.registerReceiver(this, results, IntentFilter(ACTION_RESULT), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(results) }
        super.onDestroy()
    }

    // --- What to show ---

    private enum class State { REMOVE_OLD, ALLOW_INSTALLS, READY, INSTALLING, DONE }

    private fun installedVersion(): Long? = runCatching {
        val info = packageManager.getPackageInfo(target, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    }.getOrNull()

    /**
     * Whether the installed Haseen was installed from a file, the one case Android 13+ restricts. Read from
     * Android's own record of the install source; if a phone doesn't share it, anything not installed by this
     * installer counts as from a file. (Once this installer is removed Android forgets who installed Haseen,
     * so an unknown installer alone doesn't count.)
     */
    private fun installedFromFile(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val info = runCatching { packageManager.getInstallSourceInfo(target) }.getOrNull() ?: return false
        return when (info.packageSource) {
            PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE, PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE -> true
            PackageInstaller.PACKAGE_SOURCE_STORE, PackageInstaller.PACKAGE_SOURCE_OTHER -> false
            else -> info.installingPackageName != null && info.installingPackageName != packageName
        }
    }

    /** Who installed Haseen: this installer, or something else (a file manager, a browser). */
    private fun installedByUs(): Boolean = runCatching {
        val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            packageManager.getInstallSourceInfo(target).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            packageManager.getInstallerPackageName(target)
        }
        installer == packageName
    }.getOrDefault(false)

    /** Version of the Haseen carried inside this installer; read in the background, null until known. */
    @Volatile
    private var embeddedVersion: Long? = null

    private fun readEmbeddedVersion() = thread(name = "haseen-version") {
        val version = runCatching {
            val file = File(cacheDir, "haseen-check.apk")
            assets.open(APK).use { input -> file.outputStream().use { input.copyTo(it) } }
            val info = packageManager.getPackageArchiveInfo(file.path, 0)
            file.delete()
            info?.let { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong() }
        }.getOrNull()
        embeddedVersion = version
        runOnUiThread { if (!isDestroyed) render() }
    }

    private fun state(): State {
        if (installing) return State.INSTALLING
        val installed = installedVersion()
        val restrictionsExist = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        if (installed != null) {
            val newer = embeddedVersion?.let { it > installed } == true
            // A copy installed from a file stays restricted even after updates, so it has to go first.
            if (restrictionsExist && installedFromFile()) return State.REMOVE_OLD
            if (!newer) return State.DONE
        }
        if (!packageManager.canRequestPackageInstalls()) return State.ALLOW_INSTALLS
        return State.READY
    }

    private fun render() {
        val s = state()
        val installed = installedVersion() != null
        progress.visibility = if (s == State.INSTALLING) View.VISIBLE else View.GONE
        secondary.visibility = View.GONE
        status.text = error?.let { "حدث خطأ: $it" } ?: ""
        status.visibility = if (error != null) View.VISIBLE else View.GONE
        when (s) {
            State.REMOVE_OLD -> {
                step.text = "الخطوة ١ من ٣: احذف النسخة الحالية"
                body.text = "حَصين الموجود على هاتفك مثبّت من ملف، ولهذا يمنع أندرويد تشغيل خدمة الحماية فيه. " +
                    "هذا القيد لا يزول بالتحديث، فاحذف النسخة الحالية أولًا (مسموح الآن لأن الحماية لم تبدأ بعد)، " +
                    "ثم ارجع هنا ليثبّته المُثبِّت بالطريقة الصحيحة. ستعيد خطوات الإعداد من البداية."
                primary.text = "احذف النسخة الحالية"
                primary.setOnClickListener { uninstall(target) }
            }
            State.ALLOW_INSTALLS -> {
                step.text = "الخطوة ٢ من ٣: اسمح للمُثبِّت بالتثبيت"
                body.text = "اضغط الزر، ثم فعّل «السماح من هذا المصدر» لـ«مُثبِّت حَصين»، وارجع هنا."
                primary.text = "اسمح بالتثبيت"
                primary.setOnClickListener {
                    runCatching {
                        startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                    }
                }
            }
            State.READY -> {
                step.text = if (installed) "تحديث حَصين" else "الخطوة ٣ من ٣: ثبّت حَصين"
                body.text = if (installed) {
                    "هذا المُثبِّت يحمل نسخة أحدث من حَصين. التحديث يحافظ على كل إعداداتك، ويبقى حَصين غير مقيّد. " +
                        "حدّث حَصين دائمًا من هنا، وليس من ملف، حتى لا يعيد أندرويد القيد."
                } else {
                    "اضغط الزر ثم «تثبيت» في الرسالة التي تظهر. سيُثبَّت حَصين بطريقة المتاجر الرسمية، " +
                        "فيمكنك تشغيل خدمة الحماية فيه بشكل عادي، بدون أي تطبيق آخر وبدون كمبيوتر."
                }
                primary.text = if (installed) "حدّث حَصين" else "ثبّت حَصين"
                primary.setOnClickListener { install() }
            }
            State.INSTALLING -> {
                step.text = "جارٍ التثبيت…"
                body.text = "إن ظهرت رسالة تأكيد، اضغط «تثبيت»."
                primary.text = "انتظر…"
                primary.setOnClickListener(null)
            }
            State.DONE -> {
                step.text = "تم بحمد الله ✓"
                body.text = "حَصين مثبّت بالطريقة الصحيحة. افتحه وأكمل الإعداد: خطوة «شغّل خدمة الحماية» ستعمل الآن مباشرة. " +
                    "بعدها احذف المُثبِّت، فلم تعد تحتاجه."
                primary.text = "افتح حَصين"
                primary.setOnClickListener {
                    packageManager.getLaunchIntentForPackage(target)?.let { runCatching { startActivity(it) } }
                }
                secondary.visibility = View.VISIBLE
                secondary.text = "احذف المُثبِّت"
                secondary.setOnClickListener { uninstall(packageName) }
            }
        }
        primary.isEnabled = s != State.INSTALLING
    }

    // --- Actions ---

    private fun uninstall(pkg: String) {
        runCatching { startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))) }
            .onFailure { fail(getString0(it)) }
    }

    private fun install() {
        installing = true
        error = null
        render()
        thread(name = "haseen-install") {
            runCatching {
                val installer = packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(target)
                    setInstallReason(PackageManager.INSTALL_REASON_USER)
                    // The whole point: not LOCAL_FILE / DOWNLOADED_FILE, the only sources Android restricts.
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setPackageSource(PackageInstaller.PACKAGE_SOURCE_STORE)
                    // Updating a Haseen this installer put there needs no extra prompt (Android 12+).
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && installedByUs()) {
                        setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                    }
                }
                val id = installer.createSession(params)
                installer.openSession(id).use { session ->
                    assets.open(APK).use { input ->
                        session.openWrite(APK, 0, -1).use { out ->
                            input.copyTo(out, 1 shl 16)
                            session.fsync(out)
                        }
                    }
                    val callback = Intent(ACTION_RESULT).setPackage(packageName)
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                    session.commit(PendingIntent.getBroadcast(this, id, callback, flags).intentSender)
                }
            }.onFailure { runOnUiThread { fail(getString0(it)) } }
        }
    }

    private fun fail(message: String) {
        installing = false
        error = message
        render()
    }

    private fun getString0(t: Throwable) = t.message ?: t.javaClass.simpleName

    // --- Plain views: tiny, and drawn right-to-left whatever the phone's language ---

    private fun buildUi(): View {
        val d = resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        val gold = getColor(R.color.gold)

        fun text(size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            textDirection = View.TEXT_DIRECTION_RTL
            gravity = Gravity.START
            setLineSpacing(0f, 1.25f)
        }
        fun button(filled: Boolean) = Button(this).apply {
            isAllCaps = false
            textSize = 17f
            setTextColor(if (filled) getColor(R.color.on_gold) else gold)
            background = GradientDrawable().apply {
                cornerRadius = px(28).toFloat()
                if (filled) setColor(gold) else setStroke(px(1), gold)
            }
            setPadding(px(24), px(14), px(24), px(14))
        }

        val title = text(28f, getColor(R.color.text), bold = true).apply { text = "مُثبِّت حَصين" }
        val intro = text(15f, getColor(R.color.muted)).apply {
            text = "أندرويد يقيّد أي تطبيق مثبّت من ملف، فيمنع تشغيل خدمة الحماية. هذا المُثبِّت جزء من حَصين، " +
                "يثبّته بالطريقة الرسمية فيزول القيد تمامًا، بدون إضعاف أي حماية."
        }
        step = text(20f, gold, bold = true)
        body = text(16f, getColor(R.color.text))
        status = text(14f, getColor(R.color.error))
        progress = ProgressBar(this).apply { isIndeterminate = true }
        primary = button(filled = true)
        secondary = button(filled = false)

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), px(20), px(20), px(20))
            background = GradientDrawable().apply { cornerRadius = px(22).toFloat(); setColor(getColor(R.color.card)) }
            addView(step)
            addView(body, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
            addView(status, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
            addView(progress, LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(12); gravity = Gravity.CENTER_HORIZONTAL })
            addView(primary, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(18) })
            addView(secondary, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(px(24), px(48), px(24), px(32))
            addView(title)
            addView(intro, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
            addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(24) })
        }
        return ScrollView(this).apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            isFillViewport = true
            addView(column)
        }
    }

    private companion object {
        const val APK = "haseen.apk"
        const val ACTION_RESULT = "com.haseen.setup.INSTALL_RESULT"
    }
}
