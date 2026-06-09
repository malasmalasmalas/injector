package io.injector.common

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import io.injector.common.AccountInfo

/**
 * Device spoof profile — Magisk/KSU native-only.
 *
 * All remaining fields are applied via the Magisk module:
 *   - Build identity / partitions       → system.prop
 *   - ro.serialno / ro.boot.serialno    → system.prop
 *   - SSAID for Shopee + ShopeePay      → service.sh sed on settings_ssaid.xml
 *
 * Fields that previously required Xposed runtime hooks (IMEI, MAC, SIM serial,
 * DRM ID, Ad ID, operator MCC/MNC, screen metrics, timezone, locale) have been
 * removed — there is no system.prop equivalent for those, so spoofing them
 * post-Xposed would only be theatre.
 */
@Serializable
data class SpoofProfile(
    var enabled: Boolean = false,

    // Build identity (Magisk system.prop, all partitions)
    var model: String = "",
    var brand: String = "",
    var manufacturer: String = "",
    var modelCode: String = "",
    var device: String = "",
    var deviceGlobal: String = "",
    var incremental: String = "",
    var fingerprint: String = "",
    var buildId: String = "",
    var androidVersion: Int = 0,
    var buildType: String = "user",
    var buildTags: String = "release-keys",
    var securityPatch: String = "",

    // Build extras (Magisk system.prop)
    var hardware: String = "",
    var board: String = "",
    var bootloader: String = "",
    var host: String = "",
    var buildUser: String = "",
    var displayId: String = "",

    // Build dates — system.prop only.
    // ro.build.date.utc is read by AOSP at zygote init for Build.TIME, so the
    // prop alone covers the static field for every app process forked after boot.
    var buildDate: String = "",
    var buildDateUtc: String = "",

    // Identifiers persisted via Magisk
    //   serial    → ro.serialno / ro.boot.serialno (system.prop)
    //   androidId → service.sh sed on /data/system/users/0/settings_ssaid.xml
    var serial: String = "",
    var androidId: String = "",

    // Target packages to wipe + spoof during ritual.
    // Empty by default — user picks via home-screen "Targets" modal.
    var targetPackages: List<String> = emptyList(),

    // Packages to backup → uninstall → auto-reinstall during a brand ritual.
    // Empty by default — the user picks via the home-screen "Select" modal.
    var reinstallPackages: List<String> = emptyList(),

    // Per-app account info, keyed by package name.
    var accounts: List<AccountInfo> = emptyList(),

    // Override Android version for generated profiles. 0 = random.
    var overrideAndroidVersion: Int = 0,

    // Random toggles (only for fields that are actually applied)
    var randomModel: Boolean = false,
    var randomBrand: Boolean = false,
    var randomSerial: Boolean = true,
    var randomAndroidId: Boolean = true,
) {
    companion object {
        val encoder = Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
            prettyPrint = true
        }

        fun parse(json: String): SpoofProfile = encoder.decodeFromString(json)
    }

    override fun toString(): String = encoder.encodeToString(serializer(), this)
}
