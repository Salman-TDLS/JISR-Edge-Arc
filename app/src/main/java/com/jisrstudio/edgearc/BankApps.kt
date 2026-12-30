package com.jisrstudio.edgearc

/**
 * Best-effort local classification. Android's public app categories have no banking
 * category. A match is a reason to hide the overlay, never a claim of authenticity.
 */
internal object BankApps {
    // Google Play listings: https://play.google.com/store/apps/details?id=<package>
    // Exact IDs matter when the launcher label is just a brand, or isn't available.
    private val known = setOf(
        // Bahrain, including local payment and card apps.
        "mobi.foo.benefit", "mobi.foo.benefitmerchant",              // BenefitPay
        "com.nbb.mbbanking.sepa.master", "com.nbb.corpaccess",       // NBB
        "com.bbkonline.bbkdigital", "com.bbkonline.corponboarding",  // BBK
        "com.bankabc.ilabank",                                       // ila
        "com.alsalambahrain.digitalbanking", "com.alsalambank.hummingbird",
        "com.veripark.bisbmobile", "com.bisb.bisbcorporate",
        "com.khbretail", "com.khbhafeez", "com.avanza.ambitwizz",    // Khaleeji
        "com.gib.meembah", "com.aub.mobilebanking.bh",               // meem, KFH
        "com.ubanquity.albaraka", "bh.tijara.online.mb",             // Al Baraka, BDB
        "com.sc.mobilebanking.bh", "com.arabbank.arabimobilev2",
        "com.avanza.credimaxapp.prod", "mobi.foo.credimax",
        "com.commencis.bfs", "com.vivacash.sadad",                   // Beyon Money, stc pay
        "com.bfccirrus.bfcpayments.mobile", "com.cbt.bcfc",          // BFC Pay, Sahel
        // Saudi Arabia
        "com.alrajhiretailapp", "com.snb.alahlimobile", "com.sabb.mobilebanking",
        "com.riyadbank.digitalmobile", "com.alinma.retail.mobile.v4", "com.alinma.pay.consumer",
        "com.bankalbilad.NewRMB", "com.baj.retailapp", "com.anb.mobile.prod",
        "com.bsf.retail.production", "com.bsffm", "com.saib.mobile.retail",
        "silicon.android.app", "com.veripark.GIB", "sa.com.stcbank", "com.urpay.consumer",
        // UAE
        "com.emiratesnbd.android", "com.adcb.nexgen", "com.fab.personalbanking",
        "com.vipera.ts.starter.MashreqAE", "com.dib.app", "ae.dib.smartapp",
        "com.adib.mobile", "com.emiratesislamic.android", "io.wio.retail",
        // Qatar, Kuwait and Oman
        "com.vipera.ts.starter.QNB", "com.pozitron.qib", "com.cbq.CBMobile",
        "com.db.mobilebanking", "com.Barwa", "com.rayan.retail",
        "eu.eleader.mobilebanking.nbk", "com.nbk.IBGmobile", "com.kfh.kfhonline",
        "com.boubyanapp.boubyan.bank", "eu.eleader.mobilebanking.abk", "com.ofss.gbkprodret",
        "com.safat.warbaib", "com.warbabank.wallet",
        "com.ducont.muscatbank", "com.nbo.mobs", "com.BankSoharMB", "com.dhofar.bdrevamp",
        // International banking and payments
        "com.chase.sig.android", "com.citi.citimobile", "com.infonow.bofa",
        "com.wf.wellsfargomobile", "com.konylabs.capitalone", "com.pnc.ecommerce.mobile",
        "com.americanexpress.android.acctsvcs.us", "com.onedebit.chime", "com.td",
        "com.rbc.mobile.android", "com.nu.production", "com.grppl.android.shell.CMBlloydsTSB73",
        "com.grppl.android.shell.halifax", "com.rbs.mobile.android.natwest", "co.uk.getmondo",
        "com.revolut.revolut", "de.number26.android", "com.db.pwcc.dbmobile",
        "com.bbva.bbvacontigo", "es.lacaixa.mobile.android.newwapicon", "com.ing.mobile",
        "com.sbi.lotusintouch", "com.axis.mobile", "com.dbs.sg.dbsmbanking",
        "com.anz.android.gomoney", "com.scb.pk.bmw", "air.app.scb.breeze.android.main.in.prod",
        "com.paypal.android.p2pmobile", "com.transferwise.android", "com.eg.android.AlipayGphone"
    )

    // Word or package-segment boundaries keep e.g. "bankrupt" and "Banksy" out.
    private val terms = Regex(
        """(?:^|[^\p{L}\p{M}\p{N}])(?:[a-z]*bank(?:ing)?(?:app|mobile|online)?|""" +
            """banco|banca|banque|banqueenligne|sparkasse|credit[ ._-]+union|hsbc|""" +
            """barclays|santander|standard[ ._-]+chartered|benefitpay|""" +
            """(?:ال)?(?:بنك|بنكي|بنكية|بنكيه|مصرف|مصرفي|مصرفية|مصرفيه)|""" +
            """बैंक|बैंकिंग|банк|банкинг)(?:$|[^\p{L}\p{M}\p{N}])|银行|銀行|은행"""
    )
    private val nonFinancial = Regex(
        """(?:blood|food|power|question|word|sound|photo|river|memory|seed|exam|piggy)[ ._-]*bank|""" +
            """bank[ ._-]*(?:holiday|robber|heist|exam|job)|بنك (?:الدم|الأسئلة)"""
    )
    private val arabicMarks = Regex("[\u0640\u064B-\u065F\u0670]")

    fun matches(packageName: String, label: String? = null): Boolean {
        if (packageName in known) return true
        if (looksFinancial(packageName.lowercase())) return true
        return !label.isNullOrBlank() && looksFinancial(arabicMarks.replace(label.lowercase(), ""))
    }

    private fun looksFinancial(text: String) =
        terms.containsMatchIn(text) && !nonFinancial.containsMatchIn(text)
}
