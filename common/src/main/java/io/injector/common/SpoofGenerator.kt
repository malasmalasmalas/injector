package io.injector.common

import android.content.Context
import java.util.Random

/**
 * Generates random device profiles. Pure-function — no config side effects.
 * Caller saves to storage.
 *
 * All brands are synthesized programmatically by [BrandProfileFactory]; there
 * is no on-disk JSON asset DB. Removing the JSON path also removes the asset
 * loader, JSON parser, and the legacy `generateFromAssets()` entry point.
 *
 * Only fields applied via Magisk system.prop / service.sh remain. Everything
 * that previously required an Xposed runtime hook (IMEI, MAC, SIM, DRM, AdId,
 * operator, screen metrics, locale) is gone.
 */
object SpoofGenerator {

    private val rng = Random()

    /**
     * Generate a fresh SpoofProfile from the given brand.
     * If brand is null, picks a random brand from ALL_BRANDS.
     * @param overrideVersion if > 0, use this Android version instead of random.
     */
    fun generate(context: Context, brand: String? = null, overrideVersion: Int = 0): SpoofProfile {
        rng.setSeed(System.nanoTime() xor System.identityHashCode(context).toLong())

        val allBrands = Constants.ALL_BRANDS
        val selectedBrand = brand ?: allBrands[rng.nextInt(allBrands.size)]

        val profile = BrandProfileFactory.generateForBrand(selectedBrand)
        if (overrideVersion > 0) {
            profile.androidVersion = overrideVersion
        }
        return profile
    }

    /**
     * Apply random-toggle policy: regenerate fields whose toggle is ON,
     * keep existing values for fields whose toggle is OFF.
     */
    fun applyTogglePolicy(fresh: SpoofProfile, existing: SpoofProfile): SpoofProfile {
        // Preserve toggle settings from existing
        fresh.randomModel = existing.randomModel
        fresh.randomBrand = existing.randomBrand
        fresh.randomSerial = existing.randomSerial
        fresh.randomAndroidId = existing.randomAndroidId

        // Preserve user's reinstall-app checklist — this is a UI preference,
        // not part of the spoof identity, so a re-randomize must not reset it.
        if (existing.reinstallPackages.isNotEmpty()) {
            fresh.reinstallPackages = existing.reinstallPackages
        }

        // Preserve target packages and android version override
        if (existing.targetPackages.isNotEmpty()) {
            fresh.targetPackages = existing.targetPackages
        }
        if (existing.overrideAndroidVersion > 0) {
            fresh.androidVersion = existing.overrideAndroidVersion
            fresh.overrideAndroidVersion = existing.overrideAndroidVersion
        }

        // Toggle OFF → keep existing value
        if (!fresh.randomSerial && existing.serial.isNotEmpty()) fresh.serial = existing.serial
        if (!fresh.randomAndroidId && existing.androidId.isNotEmpty()) fresh.androidId = existing.androidId

        // randomModel/randomBrand override DB pick with synthetic mixed-case alphanumeric
        // strings (e.g. "Bk3xQ8nF"). This propagates to fingerprint and displayId
        // so every server-visible identifier reflects the randomized brand/model.
        val brandChanged = fresh.randomBrand
        val modelChanged = fresh.randomModel
        if (modelChanged) {
            fresh.model = randomMixedString(8)
            fresh.modelCode = randomMixedString(6)
            fresh.device = fresh.modelCode.lowercase()
            fresh.deviceGlobal = fresh.device
        }
        if (brandChanged) {
            fresh.brand = randomMixedString(7)
            fresh.manufacturer = fresh.brand.lowercase()
        }

        // Propagate brand/model changes into derived strings.
        // Fingerprint format: brand/modelCode/device:android/buildId/incremental:user/release-keys
        if (brandChanged || modelChanged) {
            val v = if (fresh.androidVersion > 0) fresh.androidVersion.toString() else "13"
            fresh.fingerprint =
                "${fresh.brand}/${fresh.modelCode}/${fresh.deviceGlobal.ifEmpty { fresh.device }}:" +
                "$v/${fresh.buildId}/${fresh.incremental}:user/release-keys"
            fresh.displayId = "${fresh.modelCode}-user $v ${fresh.buildId} ${fresh.incremental} release-keys"
        }

        fresh.enabled = true
        return fresh
    }

    // ── Random value generators (public for UI animation) ─────

    fun randomSerial(): String {
        // Real Android ro.serialno is lowercase hex on most OEMs
        // (Xiaomi/Redmi/POCO, OPPO/Realme, Vivo, Nubia). Samsung uppercase
        // is the outlier; mirroring the dominant lowercase format avoids
        // a uniform fingerprint across regenerated profiles.
        val chars = "0123456789abcdef"
        return (1..8).map { chars[rng.nextInt(chars.length)] }.joinToString("")
    }

    fun randomAndroidId(): String {
        val chars = "0123456789abcdef"
        return (1..16).map { chars[rng.nextInt(chars.length)] }.joinToString("")
    }

    /** Mixed-case alphanumeric random — for randomized brand/model values. */
    fun randomMixedString(len: Int): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        return (1..len).map { chars[rng.nextInt(chars.length)] }.joinToString("")
    }
}
