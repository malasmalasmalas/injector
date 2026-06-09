package io.injector.common

object Constants {
    const val MAGISK_MODULE_ID = "injector_spoof"
    const val MAGISK_MODULE_DIR = "/data/adb/modules/$MAGISK_MODULE_ID"
    const val SPOOF_PROFILE_FILE = "spoof_profile.json"

    const val APK_BACKUP_DIR = "/data/app-lib/Sepr"

    val ALL_BRANDS = listOf("samsung", "vivo", "xiaomi", "oppo", "realme", "nubia")
}
