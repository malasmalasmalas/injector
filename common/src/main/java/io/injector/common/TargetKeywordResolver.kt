package io.injector.common

object TargetKeywordMap {
    val KEYWORD_TO_PACKAGES: Map<String, List<String>> = mapOf(
        "tokopedia" to listOf("com.tokopedia.tkpd"),
        "tiktok" to listOf("com.ss.android.ugc.trill", "com.zhiliaoapp.musically", "com.tiktok.android"),
        "trill" to listOf("com.ss.android.ugc.trill"),
        "musically" to listOf("com.zhiliaoapp.musically"),
        "lazada" to listOf("com.lazada.android"),
        "shopee" to listOf("com.shopee.id"),
        "shopeepay" to listOf("com.shopeepay.id"),
        "dana" to listOf("id.dana"),
        "qpon" to listOf("com.qpon.platform"),
        "facebook" to listOf("com.facebook.katana", "com.facebook.lite", "com.facebook.orca"),
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "line" to listOf("jp.naver.line.android"),
        "gmail" to listOf("com.google.android.gm"),
        "youtube" to listOf("com.google.android.youtube"),
        "chrome" to listOf("com.android.chrome"),
        "maps" to listOf("com.google.android.apps.maps"),
        "playstore" to listOf("com.android.vending"),
        "gms" to listOf("com.google.android.gms"),
        "gsf" to listOf("com.google.android.gsf"),
    )

    fun resolveStatic(keyword: String): List<String> {
        val lower = keyword.lowercase().trim().takeIf { it.isNotEmpty() } ?: return emptyList()
        return KEYWORD_TO_PACKAGES[lower].orEmpty()
    }
}
