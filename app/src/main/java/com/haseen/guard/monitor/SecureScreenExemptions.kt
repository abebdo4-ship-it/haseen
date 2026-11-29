package com.haseen.guard.monitor

import com.haseen.guard.text.ArabicText

/**
 * Apps that legitimately use Android's FLAG_SECURE (anti-screenshot) for security, not to hide content:
 * banks, e-wallets, payments, password managers, authenticators. Their secure screens are never treated
 * as private browsing.
 *
 * Browsers are never exempt: a secure screen in a browser is a private tab. For every other app the rule
 * is: an app installed from an official store (Play Store, Galaxy Store, AppGallery…) is trusted, since
 * those stores don't allow porn apps; so are banking and wallet apps recognised by name, system apps and
 * messaging apps. Only an unknown, sideloaded app that hides its screen is blocked.
 */
object SecureScreenExemptions {
    /** Banks, wallets, payments, password managers and authenticators: never blocked, scanned or checked. */
    val MONEY_PACKAGES = setOf(
        // Egypt: banks, InstaPay, wallets, payments
        "com.egyptianbanks.instapay",          // InstaPay
        "com.emeint.android.myservices",       // Ana Vodafone (Vodafone Cash)
        "com.vodafone.vodafonecash",
        "com.fawry.myfawry",                   // myfawry
        "com.orange.mobinilandme",             // My Orange (Orange Cash)
        "com.etisalat.flous", "com.etisalat.etisalatcash",
        "com.te.wepay", "com.telecomegypt.mywe",
        "com.cib.mobilebanking", "com.cibeg.mobile",
        "com.ofss.digx.mobile.android.allied.nbe", "com.nbe.ahlynet", "com.nbe.alahlymobile",
        "com.banquemisr.mobilebanking", "com.bm.bmonline", "com.banquemisr.wallet",
        "com.qnb.alahli", "com.qnb.egypt.mobile",
        "com.aaib.mobile", "com.alexbank.mobile", "com.adib.egypt", "com.hsbc.hsbcegypt",
        "com.banquecaire.mobile", "com.faisalbank.mobile", "com.albaraka.egypt",
        "com.valu.app", "com.telda.app", "com.khazna.app", "com.sympl.app", "com.paymob.wallet",
        // Gulf and wider Arab world
        "com.alrajhiretailapp", "com.snb.alahlimobile", "com.riyadbank.mobile", "com.stcpay", "sa.com.stcpay",
        "com.emiratesnbd.android", "com.adcb.bank", "com.mashreq.mobilebanking", "ae.payby.android.saladin",
        "com.kfh.mobile", "com.nbk.mobile", "com.qib.mobile",
        // International banks and wallets
        "com.usbank.mobilebanking", "com.chase.sigbank", "com.wellsfargo.wfmobile", "com.citibank.mobile",
        "com.bankofamerica.mobilebanking", "com.pnc.mobilebanking", "com.discover.mobile",
        "com.venmo", "com.paypal.android.p2pmobile", "com.google.android.apps.walletnfcrel",
        "com.transferwise.android", "com.revolut.revolut", "com.binance.dev",
        // Password managers
        "com.x8bit.bitwarden", "com.1password.1password", "com.agilebits.onepassword", "com.lastpass.lpandroid",
        "com.dashlane.dashlane", "proton.android.pass",
        // Authenticators / 2FA
        "proton.android.authenticator", "com.google.android.apps.authenticator2", "com.azure.authenticator",
        "com.duosecurity.duomobile", "com.beemdevelopment.aegis", "com.authy.authy", "com.twofasapp",
        "com.x8bit.bitwarden.authenticator", "com.bitwarden.authenticator",
    )

    val PACKAGES = MONEY_PACKAGES + setOf(
        // VPN key screens, secure storage, encrypted mail
        "com.wireguard.android", "com.zaneschepke.wireguardautotunnel",
        "com.samsung.knox.securefolder", "ch.protonmail.android", "ch.protonvpn.android",
        // Social apps whose encrypted DMs block screenshots. Their feeds aren't secure screens, so they stay scanned.
        "com.instagram.android", "com.facebook.katana", "com.instagram.barcelona",
    )

    /** Stores that don't allow porn apps; an app they installed is trusted to use secure screens. */
    val TRUSTED_STORES = setOf(
        "com.android.vending",               // Google Play
        "com.sec.android.app.samsungapps",   // Galaxy Store
        "com.huawei.appmarket",              // Huawei AppGallery
        "com.xiaomi.mipicks", "com.xiaomi.market", // Xiaomi GetApps
        "com.heytap.market", "com.oppo.market", // OPPO / realme App Market
        "com.bbk.appstore",                  // vivo App Store
        "com.transsion.appstore", "net.bat.store", // Infinix / Tecno / itel (AHA Games / Palm Store)
        "com.hihonor.appmarket",             // Honor
        "com.amazon.venezia",                // Amazon Appstore
    )

    /** Words in a package name or app label that mark a bank, wallet or payment app. */
    private val FINANCE_WORDS = listOf(
        "bank", "banque", "banca", "wallet", "fawry", "instapay", "finance", "fintech", "money", "cash",
        "payment", "paypal", "invest", "broker", "trading", "insurance", "credit", "loan", "remit",
        "بنك", "مصرف", "محفظه", "محفظة", "كاش", "فوري", "انستاباي", "إنستاباي", "دفع", "تمويل", "بطاقه", "بطاقة",
        "تحويل", "قسط", "اقساط", "تامين", "تأمين", "البريد المصري", "استثمار", "بورصه", "بورصة",
    ).map { ArabicText.normalize(it) }

    /** Short words that only count as a whole part of the package name ("pay" in "com.x.pay", not "display"). */
    private val FINANCE_SEGMENTS = setOf("pay", "wepay", "cib", "nbe", "qnb", "aaib", "adib", "valu", "telda", "meeza", "atm")

    fun looksFinancial(pkg: String, label: String?): Boolean {
        val p = pkg.lowercase()
        if (FINANCE_WORDS.any { it.all { c -> c.code < 128 } && it in p }) return true
        if (p.split('.', '_', '-').any { it in FINANCE_SEGMENTS || it.endsWith("pay") || it.startsWith("pay") }) return true
        val l = label?.let(ArabicText::normalize) ?: return false
        return FINANCE_WORDS.any { it in l } || l.split(' ').any { it in FINANCE_SEGMENTS }
    }

    /**
     * A bank, wallet, payment or password app, by its package or its name. Haseen stays out of these entirely:
     * they are never treated as a browser, never scanned and never blocked (unless the person blocked one by hand).
     */
    fun isMoneyApp(pkg: String, label: String?) = pkg in MONEY_PACKAGES || looksFinancial(pkg, label)

    /**
     * Whether [pkg]'s secure screens are allowed. [installer] is the app that installed it (null when
     * unknown or sideloaded from a file).
     */
    fun isExempt(
        pkg: String,
        isSystemApp: Boolean,
        isBrowser: Boolean,
        userAllowed: Set<String> = emptySet(),
        installer: String? = null,
        label: String? = null,
    ): Boolean {
        if (isBrowser) return false
        return pkg in PACKAGES || CommApps.isCommApp(pkg) || pkg in userAllowed || isSystemApp ||
            installer in TRUSTED_STORES || looksFinancial(pkg, label)
    }
}
