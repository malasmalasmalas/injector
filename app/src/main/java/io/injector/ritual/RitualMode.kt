package io.injector.ritual

enum class RitualMode {
    WIPE_ONLY,
    BRAND_SAMSUNG,
    BRAND_VIVO,
    BRAND_OPPO,
    BRAND_XIAOMI,
    BRAND_REALME,
    BRAND_NUBIA;

    val title: String
        get() = when (this) {
            WIPE_ONLY -> "Wipe Only"
            BRAND_SAMSUNG -> "Samsung"
            BRAND_VIVO -> "Vivo"
            BRAND_OPPO -> "OPPO"
            BRAND_XIAOMI -> "Xiaomi"
            BRAND_REALME -> "Realme"
            BRAND_NUBIA -> "Nubia"
        }

    val subtitle: String
        get() = when (this) {
            WIPE_ONLY -> "Wipe target apps traces + reboot"
            else -> "Random $title device + spoof + props + wipe + reboot"
        }

    val fixedBrand: String?
        get() = when (this) {
            BRAND_SAMSUNG -> "samsung"
            BRAND_VIVO -> "vivo"
            BRAND_OPPO -> "oppo"
            BRAND_XIAOMI -> "xiaomi"
            BRAND_REALME -> "realme"
            BRAND_NUBIA -> "nubia"
            else -> null
        }

    val isBrandMode get() = fixedBrand != null

    val rewriteProp get() = isBrandMode

    val fullWipe get() = isBrandMode || this == WIPE_ONLY

    val backupAndUninstall get() = isBrandMode

    val reboot get() = true

    companion object {
        const val EXTRA_MODE = "io.injector.RITUAL_MODE"
        fun fromName(name: String?): RitualMode =
            values().firstOrNull { it.name == name } ?: WIPE_ONLY
    }
}
