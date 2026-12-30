package com.jisrstudio.edgearc

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BankAppsTest {
    @Test fun knownPackagesWorkEvenBeforeTheLauncherCatalogIsReady() {
        listOf(
            "mobi.foo.benefit", "com.bbkonline.bbkdigital", "com.nbb.mbbanking.sepa.master",
            "com.veripark.bisbmobile", "com.bankabc.ilabank", "com.alsalambahrain.digitalbanking",
            "com.commencis.bfs", "com.snb.alahlimobile", "com.alrajhiretailapp", "com.dib.app",
            "com.vipera.ts.starter.QNB", "com.nbo.mobs", "com.kfh.kfhonline",
            "com.infonow.bofa", "com.chase.sig.android", "co.uk.getmondo", "de.number26.android"
        ).forEach { assertTrue(it, BankApps.matches(it)) }
        assertTrue(BankApps.matches("mobi.foo.benefit", "Renamed shortcut"))
    }

    @Test fun recognizesBankingWordsInPackagesAndLocalizedLabels() {
        assertTrue(BankApps.matches("com.example.mobilebanking", "ABC"))
        assertTrue(BankApps.matches("uk.co.hsbc.hsbcukmobilebanking"))
        listOf(
            "MyBank", "Digital BANKING", "Federal Credit Union", "البَنْك الأهلي", "بنك البحرين",
            "مصرف الخليج", "الخدمات المصرفية", "Banque en ligne", "Banca móvil", "Banco Digital",
            "Meine Sparkasse", "मोबाइल बैंकिंग", "中国银行", "東京銀行", "우리은행"
        ).forEach { assertTrue(it, BankApps.matches("org.example.retail", it)) }
    }

    @Test fun avoidsOrdinaryUtilitiesGamesAndUnrelatedBrandFragments() {
        listOf(
            "Calculator", "Files", "Blood Bank", "Food Bank", "PowerBank", "Question Bank",
            "Bank Holidays", "Bank Heist", "Bankruptcy Guide", "Banksy", "بنك الدم", "Maps"
        ).forEach { assertFalse(it, BankApps.matches("org.example.app", it)) }
        assertFalse(BankApps.matches("com.example.powerbank"))
        assertFalse(BankApps.matches("mobi.foo.benefitguide"))
        assertFalse(BankApps.matches("com.example.shell", ""))
    }
}
