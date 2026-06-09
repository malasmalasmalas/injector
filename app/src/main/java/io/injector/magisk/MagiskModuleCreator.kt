package io.injector.magisk

import android.content.Context
import com.topjohnwu.superuser.Shell
import io.injector.BuildConfig
import io.injector.common.Constants
import io.injector.common.SpoofProfile
import java.io.File

/**
 * Creates/replaces a Magisk/KSU module on-device that applies device props via resetprop.
 *
 * Module path: /data/adb/modules/injector_spoof/
 * Files written:
 *   - module.prop          — module metadata
 *   - system.prop          — Magisk applies these props automatically (key=value)
 *   - post-fs-data.sh      — resetprop force-overrides (early boot)
 *   - service.sh           — late-boot SSAID + device name spoof
 *   - spoof_profile.json   — profile snapshot for reference
 */
class MagiskModuleCreator(private val context: Context) {

    companion object {
        private const val TAG = "MagiskModuleCreator"
        private val MODULE_DIR = Constants.MAGISK_MODULE_DIR
        private val MODULE_ID = Constants.MAGISK_MODULE_ID
    }

    /** Create or replace the module with the given profile. Returns true if successful. */
    fun createOrUpdate(
        profile: SpoofProfile,
        targetPackages: List<String> = emptyList(),
        onLog: (String) -> Unit = {}
    ): Boolean {
        if (!isRoot()) {
            onLog("  · root check FAILED — aborting module write")
            android.util.Log.w(TAG, "Root not available")
            return false
        }
        return try {
            onLog("  · mkdir -p $MODULE_DIR")
            Shell.cmd("mkdir -p $MODULE_DIR").exec()

            onLog("  · write module.prop (${BuildConfig.VERSION_NAME})")
            writeFile("$MODULE_DIR/module.prop", buildModuleProp(profile))

            val propLines = buildResetProps(profile).count { it.second.isNotEmpty() }
            onLog("  · write system.prop ($propLines props across all partitions)")
            writeFile("$MODULE_DIR/system.prop", buildSystemProp(profile))

            onLog("  · write post-fs-data.sh (resetprop + lineage_/aosp_ strip + init.svc hide)")
            writeFile("$MODULE_DIR/post-fs-data.sh", buildPostFsData(profile))
            Shell.cmd("chmod 0755 $MODULE_DIR/post-fs-data.sh").exec()

            onLog("  · write service.sh (post-boot SSAID rotate + device name + APK auto-install)")
            writeFile("$MODULE_DIR/service.sh", buildServiceSh(profile, targetPackages))
            Shell.cmd("chmod 0755 $MODULE_DIR/service.sh").exec()

            onLog("  · write spoof_profile.json (snapshot for reference)")
            writeFile("$MODULE_DIR/${Constants.SPOOF_PROFILE_FILE}", profile.toString())
            Shell.cmd("chmod 0700 $MODULE_DIR/${Constants.SPOOF_PROFILE_FILE}").exec()

            val verify = Shell.cmd("[ -f $MODULE_DIR/system.prop ] && echo OK").exec()
            val ok = verify.out.any { it.contains("OK") }
            onLog(if (ok) "  · verify: system.prop exists ✓" else "  · verify FAILED: system.prop missing")
            ok
        } catch (e: Throwable) {
            onLog("  · EXCEPTION: ${e.message ?: e.javaClass.simpleName}")
            android.util.Log.e(TAG, "createOrUpdate failed", e)
            false
        }
    }

    fun remove(): Boolean = isRoot() &&
        Shell.cmd("rm -rf $MODULE_DIR").exec().isSuccess &&
        // Best-effort cleanup of the legacy world-readable mirror left behind by
        // older versions of this app (when Xposed was still in the loop).
        Shell.cmd("rm -rf /data/misc/injector_spoof").exec().isSuccess
    fun disable(): Boolean = isRoot() && Shell.cmd("touch $MODULE_DIR/disable").exec().isSuccess
    fun enable(): Boolean = isRoot() && Shell.cmd("rm -f $MODULE_DIR/disable").exec().isSuccess

    fun isInstalled(): Boolean =
        isRoot() && Shell.cmd("[ -d $MODULE_DIR ]").exec().isSuccess

    fun isEnabled(): Boolean = isRoot() &&
        Shell.cmd("[ -d $MODULE_DIR ] && [ ! -f $MODULE_DIR/disable ]").exec().isSuccess

    fun getModulePath(): String = MODULE_DIR

    /**
     * Add Shopee + GMS + GSF + Play Store processes to Magisk denylist so
     * the Zygisk hide / MagiskHide stops the apps from seeing root + module.
     *
     * Critical: Shopee SHPSSDK calls Play Integrity API via the GMS "unstable"
     * sandbox process. Without `com.google.android.gms.unstable` in the
     * denylist, Play Integrity returns INTEGRITY_FAILED and Shopee blocks
     * login / payment. We add every known process — Magisk silently ignores
     * unknown ones, so it's safe to be exhaustive.
     *
     * Returns true ONLY when:
     *   - Magisk binary is present
     *   - Zygisk denylist is enabled (or successfully turned on here)
     *   - At least one entry verified present in `magisk --denylist ls` after add
     *
     * On KernelSU / APatch (no `magisk` binary) returns false silently — caller
     * should treat denylist as "user-managed" on those roots and not block on it.
     */
    fun applyDenylist(
        targetPackages: List<String> = emptyList(),
        onLog: (String) -> Unit = {}
    ): Boolean {
        if (!isRoot()) {
            onLog("  · denylist: root not available")
            return false
        }

        val hasMagisk = Shell.cmd("command -v magisk >/dev/null 2>&1 && echo OK").exec()
            .out.any { it.contains("OK") }
        if (!hasMagisk) {
            onLog("  · denylist: magisk binary not found (KSU/APatch?) — skipping, manage via root manager")
            return false
        }

        val enableRes = Shell.cmd("magisk --denylist enable 2>&1").exec()
        if (!enableRes.isSuccess) {
            val err = (enableRes.out + enableRes.err).joinToString(" ").trim()
            onLog("  · denylist: enable FAILED — Zygisk may be off in Magisk settings ($err)")
            return false
        }

        val entries = denylistEntries(targetPackages)

        var added = 0
        var failed = 0
        for ((pkg, proc) in entries) {
            val r = Shell.cmd("magisk --denylist add '$pkg' '$proc' 2>&1").exec()
            if (r.isSuccess) added++ else failed++
        }

        val ls = Shell.cmd("magisk --denylist ls 2>/dev/null").exec().out.joinToString("\n")
        val targetInList = targetPackages.filter { ls.contains(it) }
        val hasGmsUnstable = ls.contains("com.google.android.gms.unstable")

        onLog("  · denylist: added=$added failed=$failed | targets_in_list=${targetInList.size}/${targetPackages.size} | gms.unstable=$hasGmsUnstable")

        return targetPackages.all { pkg -> ls.contains(pkg) } && hasGmsUnstable
    }

    /**
     * Generate denylist entries dynamically from target packages.
     * Each target package gets standard process entries.
     * GMS/GSF/Vending entries are always added as they're device-wide.
     */
    private fun denylistEntries(targetPackages: List<String>): List<Pair<String, String>> {
        val entries = mutableListOf<Pair<String, String>>()

        // Dynamic entries for user-selected target packages
        for (pkg in targetPackages) {
            entries.add(pkg to pkg)
            entries.add(pkg to "$pkg:ads")
            entries.add(pkg to "$pkg:dynamic")
            entries.add(pkg to "$pkg:push")
            entries.add(pkg to "$pkg:remote")
            entries.add(pkg to "$pkg:service")
            entries.add("isolated" to "${pkg}_zygote")
        }

        // GMS
        entries.add("com.google.android.gms" to "com.google.android.gms")
        entries.add("com.google.android.gms" to "com.google.android.gms.unstable")
        entries.add("com.google.android.gms" to "com.google.android.gms.persistent")
        entries.add("com.google.android.gms" to "com.google.android.gms.ui")
        entries.add("com.google.android.gms" to "com.google.android.gms.feedback")
        entries.add("com.google.android.gms" to "com.google.android.gms.learning")
        entries.add("com.google.android.gms" to "com.google.android.gms.remapping1")
        entries.add("com.google.android.gms" to "com.google.android.gms.room")
        entries.add("com.google.android.gms" to "com.google.android.gms:car")
        entries.add("com.google.android.gms" to "com.google.android.gms:snet")
        entries.add("com.google.android.gms" to "com.google.android.gms:identitycredentials")
        entries.add("com.google.android.gms" to "com.google.android.play.games.ui")
        entries.add("isolated" to "com.google.android.gms:com.google.android.gms.chimera.IsolatedBoundBrokerService")
        // GSF
        entries.add("com.google.android.gsf" to "com.google.process.gapps")
        entries.add("com.google.android.gsf" to "com.google.process.gservices")
        // Play Store
        entries.add("com.android.vending" to "com.android.vending")
        entries.add("com.android.vending" to "com.android.vending:background")
        entries.add("com.android.vending" to "com.android.vending:download_service")
        entries.add("com.android.vending" to "com.android.vending:instant_app_installer")
        entries.add("com.android.vending" to "com.android.vending:quick_launch")
        entries.add("com.android.vending" to "com.android.vending:recovery_mode")
        entries.add("isolated" to "com.android.vending:com.google.android.finsky.verifier.apkanalysis.service.ApkContentsScanService")

        return entries
    }

    private fun isRoot(): Boolean = try {
        val r = Shell.cmd("id").exec()
        r.isSuccess && r.out.any { it.contains("uid=0") }
    } catch (_: Throwable) {
        false
    }

    /** Atomic write via cache file + cp. Avoids shell escaping issues. */
    private fun writeFile(path: String, content: String) {
        try {
            val tmp = File(context.cacheDir, "module_tmp_${System.nanoTime()}")
            tmp.writeText(content)
            val r = Shell.cmd("cp '${tmp.absolutePath}' '$path' && chmod 0644 '$path'").exec()
            tmp.delete()
            if (!r.isSuccess) android.util.Log.e(TAG, "Failed to copy to $path: ${r.err}")
        } catch (e: Throwable) {
            android.util.Log.e(TAG, "writeFile failed for $path", e)
        }
    }

    // ─── Builders ─────────────────────────────────────────────

    private fun buildModuleProp(profile: SpoofProfile): String = """
        |id=$MODULE_ID
        |name=Injector Device Spoof
        |version=v${BuildConfig.VERSION_NAME}
        |versionCode=${BuildConfig.VERSION_CODE}
        |author=Injector
        |description=Device spoof: ${profile.brand} ${profile.model} (${profile.device}) — Auto-generated by Injector
    """.trimMargin()

    private fun buildSystemProp(profile: SpoofProfile): String {
        // Mirror HMA-OSS exactly: only safe props that have proven not to bootloop.
        // We DO NOT touch ro.hardware, ro.board.platform, ro.bootloader (random hex),
        // ro.boot.bootloader, gsm.version.baseband, ro.soc.* — those are read by
        // vendor HAL during early boot and any mismatch triggers boot failure.
        val sb = StringBuilder()
        sb.appendLine("# Injector Device Spoof — system.prop")
        sb.appendLine("# Auto-generated. Do not edit manually.")
        sb.appendLine("# Profile: ${profile.brand} ${profile.model} (${profile.device})")
        sb.appendLine()
        for ((k, v) in buildResetProps(profile)) {
            if (v.isNotEmpty()) sb.appendLine("$k=$v")
        }
        return sb.toString()
    }

    private fun buildPostFsData(profile: SpoofProfile): String {
        // XKatrina-style post-fs-data.sh: uses check_resetprop helper that verifies
        // the prop exists before replacing — avoids races with vendor init loading
        // those props later. Also strips lineage_/aosp_/userdebug/test-keys.
        val sb = StringBuilder()
        sb.appendLine("#!/system/bin/sh")
        sb.appendLine("# Injector Device Spoof Module — post-fs-data.sh")
        sb.appendLine("# Profile: ${profile.brand} ${profile.model}")
        sb.appendLine()
        sb.appendLine("MODDIR=\${0%/*}")
        sb.appendLine()
        sb.appendLine("# Best-effort cleanup of legacy world-readable mirror left by older")
        sb.appendLine("# versions of this module (Xposed era). Harmless if already absent.")
        sb.appendLine("rm -rf /data/misc/injector_spoof 2>/dev/null")
        sb.appendLine()
        sb.appendLine("# Helper: only set prop if it currently has a value (avoid vendor races)")
        sb.appendLine("check_resetprop() {")
        sb.appendLine("    local key=\"\$1\"")
        sb.appendLine("    shift")
        sb.appendLine("    local val=\"\$*\"")
        sb.appendLine("    [ -n \"\$val\" ] && resetprop -n \"\$key\" \"\$val\"")
        sb.appendLine("}")
        sb.appendLine()
        sb.appendLine("# Helper: replace a substring in a prop value (e.g. lineage_ → empty)")
        sb.appendLine("replace_value_resetprop() {")
        sb.appendLine("    local key=\"\$1\"")
        sb.appendLine("    local from=\"\$2\"")
        sb.appendLine("    local to=\"\$3\"")
        sb.appendLine("    local cur")
        sb.appendLine("    cur=\$(getprop \"\$key\")")
        sb.appendLine("    [ -n \"\$cur\" ] && resetprop -n \"\$key\" \"\$(echo \"\$cur\" | sed \"s|\$from|\$to|g\")\"")
        sb.appendLine("}")
        sb.appendLine()
        sb.appendLine("# 1. Apply baseline props (also written to system.prop, this is redundant safety)")
        for ((k, v) in buildResetProps(profile)) {
            if (v.isNotEmpty()) sb.appendLine("check_resetprop \"$k\" \"$v\"")
            else sb.appendLine("check_resetprop \"$k\" \"\"")
        }
        sb.appendLine()
        sb.appendLine("# 2. Apply XKatrina-style extra props (only via resetprop, NOT in system.prop")
        sb.appendLine("#    — these can race with vendor init if set too early)")
        for ((k, v) in buildPostFsExtraProps(profile)) {
            if (v.isNotEmpty()) sb.appendLine("check_resetprop \"$k\" \"$v\"")
        }
        sb.appendLine()
        sb.appendLine("# 3. Strip lineage_ / aosp_ / userdebug / test-keys signatures")
        sb.appendLine("for prefix in system vendor system_ext product oem odm vendor_dlkm odm_dlkm bootimage; do")
        sb.appendLine("    check_resetprop \"ro.\${prefix}.build.tags\" release-keys")
        sb.appendLine("    check_resetprop \"ro.\${prefix}.build.type\" user")
        sb.appendLine("    replace_value_resetprop \"ro.\${prefix}.build.description\" test-keys release-keys")
        sb.appendLine("    replace_value_resetprop \"ro.\${prefix}.build.description\" userdebug user")
        sb.appendLine("    replace_value_resetprop \"ro.\${prefix}.build.fingerprint\" test-keys release-keys")
        sb.appendLine("    replace_value_resetprop \"ro.\${prefix}.build.fingerprint\" userdebug user")
        sb.appendLine("    replace_value_resetprop \"ro.\${prefix}.build.description\" \"aosp_\" \"\"")
        sb.appendLine("    replace_value_resetprop \"ro.\${prefix}.build.fingerprint\" \"aosp_\" \"\"")
        sb.appendLine("    replace_value_resetprop \"ro.product.\${prefix}.name\" \"aosp_\" \"\"")
        sb.appendLine("    replace_value_resetprop \"ro.\${prefix}.build.description\" \"lineage_\" \"\"")
        sb.appendLine("    replace_value_resetprop \"ro.\${prefix}.build.fingerprint\" \"lineage_\" \"\"")
        sb.appendLine("    replace_value_resetprop \"ro.product.\${prefix}.name\" \"lineage_\" \"\"")
        sb.appendLine("done")
        sb.appendLine()
        sb.appendLine("# 4. Hide Magisk init services from getprop scan.")
        sb.appendLine("#    SHPSSDK regex /^\\[init\\.svc\\.(?=.*[A-Z])[A-Za-z0-9]+\\]: \\[stopped\\]\$/")
        sb.appendLine("#    fingerprints any init.svc.* with stopped value AND a capital letter.")
        sb.appendLine("#    SAFETY: only delete known-Magisk props. Catch-all regex would match")
        sb.appendLine("#    OEM services (Samsung SecLaunch, Xiaomi MiSounds, OPPO OplusBoot, etc)")
        sb.appendLine("#    which OEM init/HAL relies on for restart logic — breaking those.")
        sb.appendLine("#    For mount-namespace + /proc/maps hiding use Zygisk Next 1.3.0+ with")
        sb.appendLine("#    enforce-denylist=enabled (or just_umount) — that handles the harder")
        sb.appendLine("#    detection vectors that resetprop alone cannot.")
        sb.appendLine("for svc in MagiskService magiskd magisk magisk_post_fs_data zygisk_lp64 zygisk_lp32; do")
        sb.appendLine("    cur=\$(getprop \"init.svc.\$svc\" 2>/dev/null)")
        sb.appendLine("    [ -n \"\$cur\" ] && resetprop --delete \"init.svc.\$svc\" 2>/dev/null")
        sb.appendLine("done")
        return sb.toString()
    }

    /**
     * Extra props applied via post-fs-data resetprop.
     *
     * Keep MINIMAL — only props that are definitely safe to override post-init.
     * Galaxy A11 (Samsung Exynos) is sensitive to baseband/soc/hardware overrides
     * even at post-fs-data time, so we leave those alone.
     *
     * Empty list means: post-fs-data only does baseline buildResetProps + SELinux
     * relabel + lineage_/aosp_ strip.
     */
    private fun buildPostFsExtraProps(profile: SpoofProfile): List<Pair<String, String>> {
        // Per-device safety analysis showed that even post-init resetprop of
        // these can break SIM registration on Samsung Exynos:
        //   - gsm.version.baseband / ro.baseband → RIL caches at boot, override breaks SIM
        //   - ro.soc.model / ro.soc.manufacturer → camera HAL stale ref
        //   - ro.hardware / ro.product.board → display HAL stale ref
        // Those fields are not spoofed at all — the trade-off is leaking the
        // real SoC / hardware vs. risking a non-bootable device.
        //
        // SAFE additions: USB-mode hardening. persist.sys.usb.config records
        // the last USB mode the user picked. If user ever enabled ADB this
        // value sticks as `adb` or `mtp,adb` even after disabling — a clear
        // forensic signal that developer mode was active. Force back to mtp.
        return listOf(
            "persist.sys.usb.config" to "mtp",
            "sys.usb.config" to "mtp",
            "sys.usb.state" to "mtp",
            "persist.sys.usb.reboot.func" to "mtp",
        )
    }

    /**
     * Safe prop set — mirrors HMA-OSS proven-not-bootloop list.
     *
     * INCLUDES (safe to override):
     * - Build identity per partition: fingerprint/model/brand/manufacturer/device/name/buildId/incremental
     * - ro.build.PDA, ro.bootloader (set to incremental string, NOT random hex)
     * - ro.serialno, ro.boot.serialno
     * - ro.build.version.release / release_or_codename
     * - ro.build.description / display.id / flavor
     * - Security flags: ro.build.tags/type, ro.debuggable=0, ro.secure=1, verifiedbootstate=green
     * - security_patch
     *
     * EXCLUDES (cause bootloop):
     * - ro.hardware, ro.boot.hardware  → vendor HAL load fails
     * - ro.product.board, ro.board.platform → sensor/audio HAL fails
     * - ro.boot.bootloader (random hex)  → kernel mismatch
     * - gsm.version.baseband → RIL fails
     * - ro.soc.model, ro.soc.manufacturer  → SoC HAL mismatch
     * - ro.build.version.base_os → some OEM init fails
     * - ro.build.host, ro.build.user → unnecessary, may trigger SafetyNet
     * - ro.boot.bootreason → kernel init misinterprets
     * - ro.build.version.sdk → app loader fails (NEVER spoof)
     */
    private fun buildResetProps(profile: SpoofProfile): List<Pair<String, String>> {
        val props = mutableListOf<Pair<String, String>>()

        // Fingerprint (all partitions)
        if (profile.fingerprint.isNotEmpty()) {
            for (p in listOf(
                "ro.build.fingerprint", "ro.bootimage.build.fingerprint",
                "ro.system.build.fingerprint", "ro.vendor.build.fingerprint",
                "ro.product.build.fingerprint", "ro.odm.build.fingerprint",
                "ro.system_ext.build.fingerprint"
            )) props.add(p to profile.fingerprint)
        }
        // Model
        if (profile.model.isNotEmpty()) {
            for (p in listOf(
                "ro.product.model", "ro.product.system.model", "ro.product.vendor.model",
                "ro.product.product.model", "ro.product.odm.model", "ro.product.system_ext.model"
            )) props.add(p to profile.model)
        }
        // Brand
        if (profile.brand.isNotEmpty()) {
            for (p in listOf(
                "ro.product.brand", "ro.product.system.brand", "ro.product.vendor.brand",
                "ro.product.product.brand", "ro.product.odm.brand", "ro.product.system_ext.brand"
            )) props.add(p to profile.brand)
        }
        // Manufacturer
        if (profile.manufacturer.isNotEmpty()) {
            for (p in listOf(
                "ro.product.manufacturer", "ro.product.system.manufacturer",
                "ro.product.vendor.manufacturer", "ro.product.product.manufacturer",
                "ro.product.odm.manufacturer", "ro.product.system_ext.manufacturer"
            )) props.add(p to profile.manufacturer)
        }
        // Device codename
        if (profile.device.isNotEmpty()) {
            for (p in listOf(
                "ro.product.device", "ro.product.system.device",
                "ro.product.vendor.device", "ro.product.product.device"
            )) props.add(p to profile.device)
            props.add("ro.build.product" to profile.device)
        }
        // Product name / model code
        if (profile.modelCode.isNotEmpty()) {
            for (p in listOf(
                "ro.product.name", "ro.product.system.name", "ro.product.vendor.name",
                "ro.product.product.name", "ro.product.odm.name", "ro.product.system_ext.name"
            )) props.add(p to profile.modelCode)
        }
        // Build ID
        if (profile.buildId.isNotEmpty()) {
            for (p in listOf(
                "ro.build.id", "ro.vendor.build.id", "ro.system.build.id",
                "ro.system_ext.build.id", "ro.product.build.id", "ro.odm.build.id"
            )) props.add(p to profile.buildId)
        }
        // Incremental
        if (profile.incremental.isNotEmpty()) {
            for (p in listOf(
                "ro.build.version.incremental", "ro.vendor.build.version.incremental",
                "ro.system.build.version.incremental", "ro.system_ext.build.version.incremental",
                "ro.product.build.version.incremental", "ro.odm.build.version.incremental"
            )) props.add(p to profile.incremental)
            props.add("ro.build.PDA" to profile.incremental)
            // ro.bootloader — defaults to incremental string (HMA-OSS / OEM
            // convention) but BrandProfileFactory may override per brand:
            // Realme export ROM uses literal "unknown", Samsung uses PDA, etc.
            // Random hex would break vendor verification.
            props.add("ro.bootloader" to profile.bootloader.ifEmpty { profile.incremental })
        }
        // Serial
        if (profile.serial.isNotEmpty()) {
            props.add("ro.serialno" to profile.serial)
            props.add("ro.boot.serialno" to profile.serial)
        }
        // Android version (release only — never sdk)
        if (profile.androidVersion > 0) {
            props.add("ro.build.version.release" to profile.androidVersion.toString())
            props.add("ro.build.version.release_or_codename" to profile.androidVersion.toString())
        }
        // Description / display.
        // ro.build.description — AOSP-format technical string.
        // ro.build.display.id  — user-facing version, OEM-customized
        //   (Realme export: "RMX5313export_15_A.71", Samsung: "{model}.{incr}",
        //   etc.). BrandProfileFactory fills profile.displayId per brand
        //   convention; fall back to AOSP format only if unset.
        if (profile.modelCode.isNotEmpty() && profile.incremental.isNotEmpty()) {
            val desc =
                "${profile.modelCode}-user ${profile.androidVersion} ${profile.buildId} ${profile.incremental} release-keys"
            props.add("ro.build.description" to desc)
            props.add("ro.build.display.id" to profile.displayId.ifEmpty { desc })
            props.add("ro.build.flavor" to "${profile.modelCode}-user")
        }
        // Security flags
        props.add("ro.build.tags" to profile.buildTags.ifEmpty { "release-keys" })
        props.add("ro.build.type" to profile.buildType.ifEmpty { "user" })
        props.add("ro.debuggable" to "0")
        props.add("ro.secure" to "1")
        props.add("ro.build.selinux" to "1")
        props.add("ro.boot.verifiedbootstate" to "green")
        props.add("ro.boot.veritymode" to "enforcing")
        props.add("vendor.boot.vbmeta.device_state" to "locked")
        props.add("security.perf_harden" to "1")
        props.add("ro.allow.mock.location" to "0")
        props.add("ro.binary.type" to "user")
        props.add("ro.product_ship" to "true")
        props.add("ro.build.official.release" to "true")
        props.add("ro.build.official.developer" to "false")
        props.add("ro.build.2ndbrand" to "false")
        props.add("ro.build.characteristics" to "phone")
        props.add("ro.build.changelist" to "25957887")
        props.add("ro.config.rm_preload_enabled" to "1")
        // Anti-tamper bootloader/kernel props — Shopee SHPSSDK native code calls
        // __system_property_get on these at startup. Default values on a stock,
        // unrooted, locked-bootloader device:
        props.add("ro.boot.flash.locked" to "1")
        props.add("ro.boot.warranty_bit" to "0")           // Samsung-specific
        props.add("ro.warranty_bit" to "0")
        props.add("ro.adb.secure" to "1")                  // ADB requires auth
        props.add("ro.boot.realme.lockstate" to "1")        // Realme-specific
        props.add("ro.is_ever_orange" to "0")               // OnePlus — was bootloader ever unlocked
        props.add("vendor.boot.verifiedbootstate" to "green")
        props.add("ro.kernel.qemu" to "0")                  // emulator marker
        props.add("ro.kernel.qemu.gles" to "0")
        // CPU ABI — INTENTIONALLY NOT SPOOFED.
        // Some OEM kernels (Mediatek, Exynos) lock ro.product.cpu.abi at zygote
        // init and a mismatch from the running kernel's actual arch causes
        // app_process to crash with SIGSEGV during dlopen of native libs.
        // Leave the real ABI exposed; the trade-off is harmless since every
        // modern Indonesian-market device is arm64-v8a anyway.
        // Security patch
        val patch = profile.securityPatch.ifEmpty { currentSecurityPatch() }
        props.add("ro.vendor.build.security_patch" to patch)
        props.add("ro.build.version.security_patch" to patch)

        // ── Consistency block: full prop set so getprop returns spoofed values ──
        // XKatrina + HMA-OSS prove these are safe to override at post-fs-data time
        // (vendor HAL has already loaded its libs from /vendor/build.prop directly,
        // so userspace API readers see the spoofed values).
        // Hardware / Board — INTENTIONALLY NOT in system.prop.
        // ro.hardware is read by vendor HAL early-boot to load partition libs;
        // overriding causes camera/sensor/audio crash on some devices.
        // ro.product.board can interfere with display HAL on Samsung.
        // Both are left as the real values — accepting the leak vs. bootloop risk.

        if (profile.host.isNotEmpty()) {
            props.add("ro.build.host" to profile.host)
            props.add("ro.bootimage.build.host" to profile.host)
            props.add("ro.system.build.host" to profile.host)
            props.add("ro.vendor.build.host" to profile.host)
            props.add("ro.product.build.host" to profile.host)
            props.add("ro.odm.build.host" to profile.host)
            props.add("ro.system_ext.build.host" to profile.host)
        }
        if (profile.buildUser.isNotEmpty()) {
            props.add("ro.build.user" to profile.buildUser)
            props.add("ro.bootimage.build.user" to profile.buildUser)
            props.add("ro.system.build.user" to profile.buildUser)
            props.add("ro.vendor.build.user" to profile.buildUser)
            props.add("ro.product.build.user" to profile.buildUser)
            props.add("ro.odm.build.user" to profile.buildUser)
            props.add("ro.system_ext.build.user" to profile.buildUser)
        }
        // ─────────────────────────────────────────────────────────
        // INTENTIONALLY NOT WRITTEN TO system.prop:
        //   ro.soc.model / ro.soc.manufacturer  → Samsung Camera HAL conflict
        //   gsm.version.baseband / ro.baseband  → RIL refuses SIM register
        //   ro.hardware / ro.boot.hardware      → vendor HAL crash
        //   ro.board.platform                   → sensor HAL crash
        //   ro.boot.bootloader                  → kernel mismatch
        //   ro.boot.bootreason                  → init misinterpret
        //   ro.build.version.base_os            → some OEM init fails
        //   ro.kernel.version                   → uname() not hookable, would mismatch
        //
        // For spoofs that can't be applied at BOTH layers consistently, the
        // safer choice is to not spoof the field at all so the cross-layer
        // hash check stays consistent.
        //
        // Build dates — applied PROP-only across all partitions.
        // AOSP reads ro.build.date.utc at zygote init for Build.TIME, so the
        // prop alone is enough.
        if (profile.buildDate.isNotEmpty()) {
            for (k in listOf(
                "ro.build.date", "ro.bootimage.build.date", "ro.odm.build.date",
                "ro.product.build.date", "ro.system.build.date",
                "ro.system_ext.build.date", "ro.vendor.build.date"
            )) props.add(k to profile.buildDate)
        }
        if (profile.buildDateUtc.isNotEmpty()) {
            for (k in listOf(
                "ro.build.date.utc", "ro.bootimage.build.date.utc",
                "ro.odm.build.date.utc", "ro.product.build.date.utc",
                "ro.system.build.date.utc", "ro.system_ext.build.date.utc",
                "ro.vendor.build.date.utc"
            )) props.add(k to profile.buildDateUtc)
        }

        // ro.product.board + ro.hardware — XKatrina-style random uppercase
        // strings. Vendor HAL uses ro.boot.hardware (not modified) for
        // partition selection so safe to override the user-facing value.
        if (profile.board.isNotEmpty()) props.add("ro.product.board" to profile.board)
        if (profile.hardware.isNotEmpty()) props.add("ro.hardware" to profile.hardware)

        return props
    }

    /**
     * Physical build.prop overlay — destro-style.
     *
     * For each partition (system, system_ext, vendor, product, odm):
     *   1. Copy original build.prop → $MODULE_DIR/system/{partition}/build.prop
     *   2. sed replace target props with spoofed values
     *   3. Copy modified build.prop back to live partition + Magisk mirror
     *
     * Magisk Magic Mount will overlay these at next boot.
     * Combined with resetprop (post-fs-data.sh) and system.prop this gives
     * triple-layer coverage: physical file + resetprop + getprop.
     */
    fun applyPhysicalBuildPropOverlay(profile: SpoofProfile) {
        // Partition paths and their corresponding module overlay paths
        data class Partition(
            val name: String,
            val sourcePaths: List<String>,         // where to read original build.prop
            val overlayPath: String,               // module overlay path
            val livePaths: List<String>,            // live paths to copy back to
        )

        val dirmount = Shell.cmd("magisk --path").exec().out.firstOrNull()?.trim() ?: "/suf"

        val partitions = listOf(
            Partition(
                name = "system",
                sourcePaths = listOf("/system/build.prop"),
                overlayPath = "$MODULE_DIR/system/build.prop",
                livePaths = listOf(
                    "/system/build.prop",
                    "$dirmount/.magisk/mirror/system/build.prop"
                )
            ),
            Partition(
                name = "system_ext",
                sourcePaths = listOf("/system_ext/build.prop", "/system/system_ext/build.prop"),
                overlayPath = "$MODULE_DIR/system/system_ext/build.prop",
                livePaths = listOf(
                    "/system/system_ext/build.prop",
                    "/system_ext/build.prop",
                    "$dirmount/.magisk/mirror/system/system_ext/build.prop",
                    "$dirmount/.magisk/mirror/system_ext/build.prop"
                )
            ),
            Partition(
                name = "vendor",
                sourcePaths = listOf("/vendor/build.prop"),
                overlayPath = "$MODULE_DIR/system/vendor/build.prop",
                livePaths = listOf(
                    "/vendor/build.prop",
                    "$dirmount/.magisk/mirror/vendor/build.prop"
                )
            ),
            Partition(
                name = "product",
                sourcePaths = listOf("/product/build.prop"),
                overlayPath = "$MODULE_DIR/system/product/build.prop",
                livePaths = listOf(
                    "/product/build.prop",
                    "$dirmount/.magisk/mirror/product/build.prop"
                )
            ),
            Partition(
                name = "odm",
                sourcePaths = listOf("/odm/etc/build.prop", "/odm/build.prop"),
                overlayPath = "$MODULE_DIR/system/odm/etc/build.prop",
                livePaths = listOf(
                    "/odm/etc/build.prop",
                    "$dirmount/.magisk/mirror/odm/etc/build.prop"
                )
            ),
        )

        // Props to sed-replace per partition — map of prop key prefix to value
        val propMap = buildPhysicalPropMap(profile)

        for (part in partitions) {
            // 1. Find which source exists
            val srcPath = part.sourcePaths.firstOrNull { path ->
                Shell.cmd("[ -f '$path' ]").exec().isSuccess
            } ?: continue

            // 2. Create overlay dir and copy original
            val overlayDir = part.overlayPath.substringBeforeLast("/")
            Shell.cmd("mkdir -p '$overlayDir'").exec()
            Shell.cmd("cp -f '$srcPath' '${part.overlayPath}'").exec()
            Shell.cmd("chmod 0644 '${part.overlayPath}'").exec()

            // 3. sed replace each prop in the overlay file
            for ((key, value) in propMap) {
                // Only replace props relevant to this partition
                val partPrefix = when (part.name) {
                    "system" -> listOf("ro.build.", "ro.product.system.", "ro.system.build.", "ro.product.model", "ro.product.brand", "ro.product.device", "ro.product.name", "ro.product.manufacturer")
                    "system_ext" -> listOf("ro.system_ext.build.", "ro.product.system_ext.")
                    "vendor" -> listOf("ro.vendor.build.", "ro.product.vendor.")
                    "product" -> listOf("ro.product.build.", "ro.product.product.")
                    "odm" -> listOf("ro.odm.build.", "ro.product.odm.")
                    else -> listOf()
                }
                // Check if this key belongs to this partition
                val belongsHere = partPrefix.any { key.startsWith(it) }
                if (!belongsHere) continue

                // sed -i: replace line starting with key= to key=newvalue
                // Escape special chars in value for sed
                val escapedValue = value.replace("|", "\\|").replace("/", "\\/")
                Shell.cmd("sed -i 's|^${key}=.*|${key}=${escapedValue}|' '${part.overlayPath}'").exec()
            }

            // 4. Copy modified build.prop to live paths + mirror
            for (livePath in part.livePaths) {
                val liveDir = livePath.substringBeforeLast("/")
                Shell.cmd("mkdir -p '$liveDir' 2>/dev/null").exec()
                Shell.cmd("cp -f '${part.overlayPath}' '$livePath' 2>/dev/null").exec()
            }

            // Handle system_root if exists
            if (part.name == "system_ext") {
                val sysRoot = "$dirmount/.magisk/mirror/system_root/system_ext/build.prop"
                Shell.cmd("[ -d '$dirmount/.magisk/mirror/system_root' ] && cp -f '${part.overlayPath}' '$sysRoot' 2>/dev/null").exec()
            }
        }
    }

    /**
     * Build the map of all props to physically overlay in build.prop files.
     * Same keys as buildResetProps but organized as a flat map.
     */
    private fun buildPhysicalPropMap(profile: SpoofProfile): Map<String, String> {
        val map = mutableMapOf<String, String>()

        // Fingerprint
        if (profile.fingerprint.isNotEmpty()) {
            for (k in listOf(
                "ro.build.fingerprint", "ro.bootimage.build.fingerprint",
                "ro.system.build.fingerprint", "ro.vendor.build.fingerprint",
                "ro.product.build.fingerprint", "ro.odm.build.fingerprint",
                "ro.system_ext.build.fingerprint"
            )) map[k] = profile.fingerprint
        }
        // Model
        if (profile.model.isNotEmpty()) {
            for (k in listOf(
                "ro.product.model", "ro.product.system.model", "ro.product.vendor.model",
                "ro.product.product.model", "ro.product.odm.model", "ro.product.system_ext.model"
            )) map[k] = profile.model
        }
        // Brand
        if (profile.brand.isNotEmpty()) {
            for (k in listOf(
                "ro.product.brand", "ro.product.system.brand", "ro.product.vendor.brand",
                "ro.product.product.brand", "ro.product.odm.brand", "ro.product.system_ext.brand"
            )) map[k] = profile.brand
        }
        // Manufacturer
        if (profile.manufacturer.isNotEmpty()) {
            for (k in listOf(
                "ro.product.manufacturer", "ro.product.system.manufacturer",
                "ro.product.vendor.manufacturer", "ro.product.product.manufacturer",
                "ro.product.odm.manufacturer", "ro.product.system_ext.manufacturer"
            )) map[k] = profile.manufacturer
        }
        // Device
        if (profile.device.isNotEmpty()) {
            for (k in listOf(
                "ro.product.device", "ro.product.system.device",
                "ro.product.vendor.device", "ro.product.product.device"
            )) map[k] = profile.device
            map["ro.build.product"] = profile.device
        }
        // Product name / model code
        if (profile.modelCode.isNotEmpty()) {
            for (k in listOf(
                "ro.product.name", "ro.product.system.name", "ro.product.vendor.name",
                "ro.product.product.name", "ro.product.odm.name", "ro.product.system_ext.name"
            )) map[k] = profile.modelCode
        }
        // Build ID
        if (profile.buildId.isNotEmpty()) {
            for (k in listOf(
                "ro.build.id", "ro.vendor.build.id", "ro.system.build.id",
                "ro.system_ext.build.id", "ro.product.build.id", "ro.odm.build.id"
            )) map[k] = profile.buildId
        }
        // Incremental
        if (profile.incremental.isNotEmpty()) {
            for (k in listOf(
                "ro.build.version.incremental", "ro.vendor.build.version.incremental",
                "ro.system.build.version.incremental", "ro.system_ext.build.version.incremental",
                "ro.product.build.version.incremental", "ro.odm.build.version.incremental"
            )) map[k] = profile.incremental
        }
        // Android version
        if (profile.androidVersion > 0) {
            val ver = profile.androidVersion.toString()
            map["ro.build.version.release"] = ver
            map["ro.build.version.release_or_codename"] = ver
            map["ro.vendor.build.version.release"] = ver
            map["ro.vendor.build.version.release_or_codename"] = ver
            map["ro.system.build.version.release"] = ver
            map["ro.system_ext.build.version.release"] = ver
            map["ro.system_ext.build.version.release_or_codename"] = ver
            map["ro.product.build.version.release"] = ver
            map["ro.odm.build.version.release"] = ver
        }
        // Build type + tags
        map["ro.build.type"] = profile.buildType.ifEmpty { "user" }
        map["ro.build.tags"] = profile.buildTags.ifEmpty { "release-keys" }
        for (prefix in listOf("ro.system.build", "ro.vendor.build", "ro.system_ext.build", "ro.product.build", "ro.odm.build")) {
            map["$prefix.type"] = profile.buildType.ifEmpty { "user" }
            map["$prefix.tags"] = profile.buildTags.ifEmpty { "release-keys" }
        }
        // Description / display
        if (profile.modelCode.isNotEmpty() && profile.incremental.isNotEmpty()) {
            val desc = "${profile.modelCode}-user ${profile.androidVersion} ${profile.buildId} ${profile.incremental} release-keys"
            map["ro.build.description"] = desc
            map["ro.build.display.id"] = profile.displayId.ifEmpty { desc }
        }
        // Security patch
        val patch = profile.securityPatch.ifEmpty { currentSecurityPatch() }
        map["ro.build.version.security_patch"] = patch
        map["ro.vendor.build.security_patch"] = patch
        // Build date
        if (profile.buildDate.isNotEmpty()) {
            for (k in listOf(
                "ro.build.date", "ro.bootimage.build.date", "ro.odm.build.date",
                "ro.product.build.date", "ro.system.build.date",
                "ro.system_ext.build.date", "ro.vendor.build.date"
            )) map[k] = profile.buildDate
        }
        if (profile.buildDateUtc.isNotEmpty()) {
            for (k in listOf(
                "ro.build.date.utc", "ro.bootimage.build.date.utc",
                "ro.odm.build.date.utc", "ro.product.build.date.utc",
                "ro.system.build.date.utc", "ro.system_ext.build.date.utc",
                "ro.vendor.build.date.utc"
            )) map[k] = profile.buildDateUtc
        }
        // Host + user
        if (profile.host.isNotEmpty()) {
            for (k in listOf(
                "ro.build.host", "ro.bootimage.build.host", "ro.system.build.host",
                "ro.vendor.build.host", "ro.product.build.host",
                "ro.odm.build.host", "ro.system_ext.build.host"
            )) map[k] = profile.host
        }
        if (profile.buildUser.isNotEmpty()) {
            for (k in listOf(
                "ro.build.user", "ro.bootimage.build.user", "ro.system.build.user",
                "ro.vendor.build.user", "ro.product.build.user",
                "ro.odm.build.user", "ro.system_ext.build.user"
            )) map[k] = profile.buildUser
        }
        return map
    }

    private fun buildServiceSh(profile: SpoofProfile, targetPackages: List<String>): String {
        val sb = StringBuilder()
        sb.appendLine("#!/system/bin/sh")
        sb.appendLine("# Injector Device Spoof Module — service.sh")
        sb.appendLine("# Late-boot: auto-install APKs, SSAID rotation, device name, ad ID cleanup")
        sb.appendLine()
        sb.appendLine("MODDIR=\${0%/*}")
        sb.appendLine("LOG=\"\$MODDIR/service.log\"")
        sb.appendLine()
        sb.appendLine("log() { echo \"\$(date '+%H:%M:%S') \$1\" >> \"\$LOG\"; }")
        sb.appendLine()
        sb.appendLine("# Wait for boot")
        sb.appendLine("while [ \"\$(getprop sys.boot_completed)\" != \"1\" ]; do sleep 1; done")
        sb.appendLine("sleep 5")
        sb.appendLine("log \"Boot completed, starting service.sh\"")
        sb.appendLine()

        // ── Re-apply denylist (self-healing) ──
        sb.appendLine("# ── Re-apply Magisk denylist (idempotent, self-heal post-install) ──")
        sb.appendLine("if command -v magisk >/dev/null 2>&1; then")
        sb.appendLine("    magisk --denylist enable >/dev/null 2>&1")
        for ((pkg, proc) in denylistEntries(targetPackages)) {
            sb.appendLine("    magisk --denylist add '$pkg' '$proc' >/dev/null 2>&1")
        }
        sb.appendLine("    log \"denylist re-applied\"")
        sb.appendLine("fi")
        sb.appendLine()

        // ── Keep system clock rewound ──
        sb.appendLine("# ── Keep auto-time off (some OEMs re-enable on boot) ──")
        sb.appendLine("settings put global auto_time 0 2>/dev/null")
        sb.appendLine("settings put global auto_time_zone 0 2>/dev/null")
        sb.appendLine()

        // ── Launch auto-install UI if backup exists ──
        sb.appendLine("# ── Launch auto-install UI if APK backup exists ──")
        sb.appendLine("BACKUP_DIR=\"/data/app-lib/Sepr\"")
        sb.appendLine("if [ -d \"\$BACKUP_DIR\" ] && [ \"\$(ls -d \"\$BACKUP_DIR\"/*/ 2>/dev/null | wc -l)\" -gt 0 ]; then")
        sb.appendLine("    log \"APK backup found, launching auto-install UI\"")
        sb.appendLine("    am start -n \"io.injector/.ui.PostBootInstallerActivity\" \\")
        sb.appendLine("        --ez \"from_service_sh\" true \\")
        sb.appendLine("        -f 0x10000000 2>/dev/null")
        sb.appendLine("    log \"PostBootInstallerActivity launched\"")
        sb.appendLine("fi")
        sb.appendLine()

        // ── SSAID rotation ──
        val pkgList = targetPackages.joinToString(" ") { "\"$it\"" }
        sb.appendLine("# ── SSAID rotation ──")
        sb.appendLine("SSAID_FILE=\"/data/system/users/0/settings_ssaid.xml\"")
        sb.appendLine("ANDROID_ID=\"${profile.androidId}\"")
        sb.appendLine()
        sb.appendLine("# Smart failover: if SSAID file missing, try launching a target app to trigger generation")
        sb.appendLine("if [ ! -f \"\$SSAID_FILE\" ]; then")
        sb.appendLine("    log \"SSAID file missing — attempting lazy generation via app launch\"")
        for (pkg in targetPackages.take(3)) {
            val activity = when {
                pkg.contains("shopee") -> "$pkg/com.shopee.app.SplashActivity"
                pkg.contains("lazada") -> "$pkg/com.lazada.android.activities.EnterActivity"
                pkg.contains("tokopedia") -> "$pkg/com.tokopedia.tkpd.SplashActivity"
                pkg.contains("trill") || pkg.contains("musically") || pkg.contains("tiktok") ->
                    "$pkg/com.ss.android.ugc.aweme.splash.SplashActivity"
                else -> null
            }
            if (activity != null) {
                sb.appendLine("    if pm list packages 2>/dev/null | grep -q $pkg; then")
                sb.appendLine("        am start -n \"$activity\" >/dev/null 2>&1")
                sb.appendLine("        log \"Launched $pkg to trigger SSAID generation\"")
                sb.appendLine("        sleep 5")
                sb.appendLine("        am force-stop $pkg >/dev/null 2>&1")
                sb.appendLine("        break")
                sb.appendLine("    fi")
            }
        }
        sb.appendLine("    # Fallback: create minimal SSAID seed if still missing")
        sb.appendLine("    if [ ! -f \"\$SSAID_FILE\" ]; then")
        sb.appendLine("        mkdir -p /data/system/users/0 2>/dev/null")
        sb.appendLine("        HEX1=\$(head -3 /dev/urandom | tr -dc 'a-f0-9' | head -c 16)")
        sb.appendLine("        HEX2=\$(head -3 /dev/urandom | tr -dc 'a-f0-9' | head -c 16)")
        sb.appendLine("        cat > \"\$SSAID_FILE\" <<SEEDEOF")
        sb.appendLine("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>")
        sb.appendLine("<map>")
        sb.appendLine("  <string name=\"userkey\" defaultValue=\"a-f0-9\" />")
        sb.appendLine("  <string name=\"com.google.android.gms\" value=\"\$HEX1\" defaultValue=\"\$HEX1\" />")
        sb.appendLine("  <string name=\"com.android.vending\" value=\"\$HEX2\" defaultValue=\"\$HEX2\" />")
        sb.appendLine("</map>")
        sb.appendLine("SEEDEOF")
        sb.appendLine("        chmod 600 \"\$SSAID_FILE\" 2>/dev/null")
        sb.appendLine("        chown 1000:1000 \"\$SSAID_FILE\" 2>/dev/null || chown system:system \"\$SSAID_FILE\" 2>/dev/null")
        sb.appendLine("        log \"SSAID file seeded from scratch\"")
        sb.appendLine("    fi")
        sb.appendLine("fi")
        sb.appendLine()
        sb.appendLine("if [ -n \"\$ANDROID_ID\" ] && [ -f \"\$SSAID_FILE\" ]; then")
        sb.appendLine("    for pkg in $pkgList; do")
        sb.appendLine("        if grep -q \"\$pkg\" \"\$SSAID_FILE\"; then")
        sb.appendLine("            sed -i \"/\$pkg/s/value=\\\"[^\\\"]*\\\"/value=\\\"\$ANDROID_ID\\\"/g\" \"\$SSAID_FILE\"")
        sb.appendLine("            sed -i \"/\$pkg/s/defaultValue=\\\"[^\\\"]*\\\"/defaultValue=\\\"\$ANDROID_ID\\\"/g\" \"\$SSAID_FILE\"")
        sb.appendLine("            log \"SSAID rotated for \$pkg\"")
        sb.appendLine("        else")
        sb.appendLine("            sed -i \"s#</map>#  <string name=\\\"\$pkg\\\" value=\\\"\$ANDROID_ID\\\" defaultValue=\\\"\$ANDROID_ID\\\" />\\n</map>#\" \"\$SSAID_FILE\"")
        sb.appendLine("            log \"SSAID entry added for \$pkg\"")
        sb.appendLine("        fi")
        sb.appendLine("    done")
        sb.appendLine("fi")
        sb.appendLine()

        // ── Device name + BT ──
        sb.appendLine("# ── Device name ──")
        sb.appendLine("DEVICE_NAME=\"${profile.brand} ${profile.model}\"")
        sb.appendLine("settings put global device_name \"\$DEVICE_NAME\" 2>/dev/null")
        sb.appendLine("settings put secure bluetooth_name \"\$DEVICE_NAME\" 2>/dev/null")
        sb.appendLine("BT_CONF=\"/data/misc/bluedroid/bt_config.conf\"")
        sb.appendLine("[ -f \"\$BT_CONF\" ] && sed -i \"s|Name = .*|Name = \$DEVICE_NAME|g\" \"\$BT_CONF\"")
        sb.appendLine()
        sb.appendLine("# ── .fallback settings XML patching (AOSP restores from these if main is missing) ──")
        sb.appendLine("GLOBAL_XML=\"/data/system/users/0/settings_global.xml\"")
        sb.appendLine("GLOBAL_FB=\"/data/system/users/0/settings_global.xml.fallback\"")
        sb.appendLine("SECURE_XML=\"/data/system/users/0/settings_secure.xml\"")
        sb.appendLine("SECURE_FB=\"/data/system/users/0/settings_secure.xml.fallback\"")
        sb.appendLine("[ -f \"\$GLOBAL_XML\" ] && cp \"\$GLOBAL_XML\" \"\$GLOBAL_FB\" 2>/dev/null")
        sb.appendLine("[ -f \"\$SECURE_XML\" ] && cp \"\$SECURE_XML\" \"\$SECURE_FB\" 2>/dev/null")
        sb.appendLine("if [ -f \"\$GLOBAL_FB\" ]; then")
        sb.appendLine("    OLD_DEV=\$(grep 'name=\"device_name\"' \"\$GLOBAL_FB\" 2>/dev/null | grep -o 'value=\"[^\"]*\"' | cut -d'\"' -f2)")
        sb.appendLine("    [ -n \"\$OLD_DEV\" ] && sed -i \"s/value=\\\"\$OLD_DEV\\\"/value=\\\"\$DEVICE_NAME\\\"/\" \"\$GLOBAL_FB\"")
        sb.appendLine("fi")
        sb.appendLine("if [ -f \"\$SECURE_FB\" ]; then")
        sb.appendLine("    OLD_BT=\$(grep 'name=\"bluetooth_name\"' \"\$SECURE_FB\" 2>/dev/null | grep -o 'value=\"[^\"]*\"' | cut -d'\"' -f2)")
        sb.appendLine("    [ -n \"\$OLD_BT\" ] && sed -i \"s/value=\\\"\$OLD_BT\\\"/value=\\\"\$DEVICE_NAME\\\"/\" \"\$SECURE_FB\"")
        sb.appendLine("fi")
        sb.appendLine()
        sb.appendLine("# ── WiFi MAC + SoftAP config patch ──")
        sb.appendLine("WIFI_MAC=\"\$(printf '%02X:%02X:%02X:%02X:%02X:%02X' \$((RANDOM%256)) \$((RANDOM%128*2)) \$((RANDOM%256)) \$((RANDOM%256)) \$((RANDOM%256)) \$((RANDOM%256)))\"")
        sb.appendLine("if [ -f /data/misc/wifi/wificonfig.xml ]; then")
        sb.appendLine("    cp /data/misc/wifi/wificonfig.xml /data/misc/wifi/wificonfig.xml.bak 2>/dev/null")
        sb.appendLine("    sed -i \"s|<string name=\\\"RandomizedMacAddress\\\">[^<]*</string>|<string name=\\\"RandomizedMacAddress\\\">\$WIFI_MAC</string>|\" /data/misc/wifi/wificonfig.xml")
        sb.appendLine("    log \"WiFi MAC patched: \$WIFI_MAC\"")
        sb.appendLine("fi")
        sb.appendLine("AP_SSID=\"AndroidAP_\$(head -2 /dev/urandom | tr -dc '0-9' | head -c 4)\"")
        sb.appendLine("AP_PASS=\"\$(head -3 /dev/urandom | tr -dc 'A-Za-z0-9' | head -c 12)\"")
        sb.appendLine("cat > /data/misc/wifi/softap.json <<APEOF")
        sb.appendLine("{")
        sb.appendLine("  \"SSID\": \"\$AP_SSID\",")
        sb.appendLine("  \"Password\": \"\$AP_PASS\",")
        sb.appendLine("  \"SecurityType\": \"SAE\",")
        sb.appendLine("  \"Band\": 2,")
        sb.appendLine("  \"Channel\": 6,")
        sb.appendLine("  \"MaxClient\": 8,")
        sb.appendLine("  \"MACAddress\": \"\$WIFI_MAC\"")
        sb.appendLine("}")
        sb.appendLine("APEOF")
        sb.appendLine("log \"SoftAP config patched\"")
        sb.appendLine()

        // ── Ad ID + force stop target packages ──
        sb.appendLine("# ── Fresh ad ID + force stop ──")
        sb.appendLine("settings delete secure advertising_id 2>/dev/null")
        if (targetPackages.isNotEmpty()) {
            for (pkg in targetPackages) {
                sb.appendLine("am force-stop \"$pkg\" 2>/dev/null")
            }
        }
        sb.appendLine("log \"service.sh complete\"")
        return sb.toString()
    }

    private fun currentSecurityPatch(): String = try {
        val cal = java.util.Calendar.getInstance()
        String.format(
            "%04d-%02d-01",
            cal.get(java.util.Calendar.YEAR),
            cal.get(java.util.Calendar.MONTH) + 1
        )
    } catch (_: Throwable) {
        "2025-01-01"
    }
}
