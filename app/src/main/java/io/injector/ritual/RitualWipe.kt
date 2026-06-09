package io.injector.ritual

import com.topjohnwu.superuser.Shell

/**
 * RitualWipe — wipe target apps data and device traces before spoofing identity.
 *
 * Fully generic: works for ANY target app, not just Shopee/ShopeePay.
 * System-level resets (SSAID, GMS, MediaDRM, BT, keystore, forensics) always run.
 */
object RitualWipe {

    private val internalPathTemplates = listOf(
        "/data/data/PKG",
        "/data/user/0/PKG",
        "/data/user_de/0/PKG",
    )

    private val externalAppPathTemplates = listOf(
        "/storage/emulated/0/Android/data/PKG",
        "/storage/emulated/0/Android/obb/PKG",
        "/storage/emulated/0/Android/media/PKG",
    )

    /**
     * Wipe everything for the given packages + system-level resets.
     *
     * @param packages list of pkg names to wipe per-app data for.
     *                 Empty list skips per-app steps but still does system-level wipe.
     * @param onLog optional callback for each substep.
     */
    fun fullWipe(
        packages: List<String>,
        onLog: (String) -> Unit = {}
    ): Boolean {
        if (!isRoot()) {
            onLog("  · root check FAILED — aborting wipe")
            return false
        }
        val pkgs = packages.distinct()

        try {
            // ── Per-app wipe ──
            if (pkgs.isNotEmpty()) {
                onLog("  · [1/6] force-stop + am kill: ${pkgs.joinToString(", ")}")
                for (pkg in pkgs) {
                    Shell.cmd("am force-stop $pkg").exec()
                    Shell.cmd("am kill $pkg").exec()
                }
                Thread.sleep(500)

                onLog("  · [2/6] pm clear (wipe /data/data/<pkg> completely)")
                for (pkg in pkgs) Shell.cmd("pm clear $pkg").exec()
                Thread.sleep(500)
                for (pkg in pkgs) Shell.cmd("am force-stop $pkg").exec()

                onLog("  · [3/6] rm -rf cache/code_cache/files/databases/shared_prefs (defense-in-depth)")
                for (pkg in pkgs) {
                    for (template in internalPathTemplates) {
                        val path = template.replace("PKG", pkg)
                        Shell.cmd("rm -rf '$path'/cache").exec()
                        Shell.cmd("rm -rf '$path'/code_cache").exec()
                        Shell.cmd("rm -rf '$path'/no_backup").exec()
                        Shell.cmd("rm -rf '$path'/files").exec()
                        Shell.cmd("rm -rf '$path'/databases").exec()
                        Shell.cmd("rm -rf '$path'/shared_prefs").exec()
                        Shell.cmd("rm -rf '$path'/app_*").exec()
                        Shell.cmd("rm -rf '$path'/lib").exec()
                    }
                }

                onLog("  · [4/6] external storage Android/data + obb + media")
                for (pkg in pkgs) {
                    for (template in externalAppPathTemplates) {
                        val path = template.replace("PKG", pkg)
                        Shell.cmd("rm -rf '$path'").exec()
                    }
                }
            } else {
                onLog("  · [1-4/6] no packages selected — skipping per-app wipe")
            }

            // ── System-level reset ──
            onLog("  · [5/6] system-level wipe (GMS, SSAID, MediaDRM, BT, keystore, forensics)")

            // GMS/Play full clear — fresh Ad ID, App Set ID, Firebase IID
            for (pkg in listOf("com.android.vending", "com.google.android.gms", "com.google.android.gsf")) {
                Shell.cmd("am force-stop $pkg").exec()
                Shell.cmd("pm clear $pkg").exec()
            }
            Thread.sleep(500)
            Shell.cmd("rm -f /data/data/com.android.vending/databases/install_referrer.db*").exec()
            Shell.cmd("rm -f /data/data/com.android.vending/databases/library.db*").exec()
            Shell.cmd("rm -f /data/data/com.android.vending/databases/finsky.db*").exec()

            // Reset advertising / android ID
            onLog("  · reset advertising_id + android_id system-wide")
            Shell.cmd("settings delete secure advertising_id").exec()
            Shell.cmd("settings delete secure android_id").exec()
            Shell.cmd("settings put secure limit_ad_tracking 1").exec()

            // SSAID full reset
            onLog("  · SSAID full reset (delete settings_ssaid.xml)")
            Shell.cmd("rm -f /data/system/users/0/settings_ssaid.xml").exec()
            Shell.cmd("rm -f /data/system/users/0/settings_ssaid.xml.fallback").exec()

            // MediaDRM / Widevine cert wipe
            onLog("  · MediaDRM/Widevine cert wipe (force re-provision)")
            Shell.cmd("find /data/vendor/mediadrm/ -mindepth 1 -delete 2>/dev/null").exec()
            Shell.cmd("find /data/mediadrm/ -mindepth 1 -delete 2>/dev/null").exec()

            // Bluetooth MAC randomization
            val btMac = (1..6).joinToString(":") {
                val byte = (0..255).random()
                String.format("%02X", byte)
            }
            onLog("  · Bluetooth MAC → $btMac + wipe LinkKey history")
            val btConf = "/data/misc/bluedroid/bt_config.conf"
            Shell.cmd("[ -f $btConf ] && sed -i 's|^Address = .*|Address = $btMac|' $btConf").exec()
            Shell.cmd("[ -f $btConf ] && sed -i '/^LinkKey =/d' $btConf").exec()
            Shell.cmd("[ -f $btConf ] && sed -i '/^LinkKeyType =/d' $btConf").exec()

            // WiFi MAC randomization (wificonfig.xml)
            onLog("  · WiFi MAC randomization + SoftAP config patch")
            val wifiMac = (1..6).joinToString(":") {
                val byte = (0..255).random()
                String.format("%02X", byte)
            }
            val wificonf = "/data/misc/wifi/wificonfig.xml"
            Shell.cmd("[ -f $wificonf ] && cp $wificonf ${wificonf}.bak 2>/dev/null").exec()
            Shell.cmd(
                "[ -f $wificonf ] && sed -i 's|<string name=\"RandomizedMacAddress\">[^<]*</string>|<string name=\"RandomizedMacAddress\">$wifiMac</string>|' $wificonf"
            ).exec()
            // SoftAP config
            val softapFile = "/data/misc/wifi/softap.json"
            val apSsid = "AndroidAP_${(1..4).map { "0123456789".random() }.joinToString("")}"
            val apPass = (1..12).map { "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789".random() }.joinToString("")
            Shell.cmd(
                "cat > \"$softapFile\" <<'EOF'\n" +
                "{\n" +
                "  \"SSID\": \"$apSsid\",\n" +
                "  \"Password\": \"$apPass\",\n" +
                "  \"SecurityType\": \"SAE\",\n" +
                "  \"Band\": 2,\n" +
                "  \"Channel\": 6,\n" +
                "  \"MaxClient\": 8,\n" +
                "  \"MACAddress\": \"$wifiMac\"\n" +
                "}\n" +
                "EOF"
            ).exec()

            // Targeted keystore wipe
            onLog("  · keystore targeted wipe (selected pkg UIDs + GMS)")
            for (pkg in (pkgs + "com.google.android.gms").distinct()) {
                val uidResult = Shell.cmd("stat -c '%u' /data/data/$pkg 2>/dev/null").exec()
                val uid = uidResult.out.firstOrNull()?.trim()
                if (!uid.isNullOrEmpty() && uid != "0") {
                    Shell.cmd("find /data/misc/keystore -name '${uid}_*' -delete 2>/dev/null").exec()
                    Shell.cmd("find /data/misc/keystore/user_0 -name '${uid}_*' -delete 2>/dev/null").exec()
                }
            }

            // boot_count reset
            onLog("  · boot_count → 1")
            Shell.cmd("settings put global boot_count 1").exec()
            Shell.cmd("settings delete global device_provisioned 2>/dev/null").exec()
            Shell.cmd("settings put global device_provisioned 1").exec()

            // SPSAssessRisk flags neutralize
            onLog("  · security flags neutralize (ADB/dev mode/mock loc/accessibility = 0)")
            Shell.cmd("settings put global adb_enabled 0").exec()
            Shell.cmd("settings put global adb_wifi_enabled 0").exec()
            Shell.cmd("settings put global development_settings_enabled 0").exec()
            Shell.cmd("settings put secure mock_location 0").exec()
            Shell.cmd("settings put secure allow_mock_location 0").exec()
            Shell.cmd("settings put secure enabled_accessibility_services ''").exec()
            Shell.cmd("settings put secure accessibility_enabled 0").exec()
            Shell.cmd("settings put secure touch_exploration_enabled 0").exec()
            Shell.cmd("settings put global auto_time 0").exec()
            Shell.cmd("settings put global auto_time_zone 0").exec()

            // Magisk/KSU/APatch traces
            onLog("  · Magisk/KSU/APatch external traces wipe")
            for (mgrPkg in listOf(
                "com.topjohnwu.magisk",
                "io.github.huskydg.magisk",
                "io.github.vvb2060.magisk",
                "me.weishu.kernelsu",
                "com.rifsxd.ksunext",
            )) {
                Shell.cmd("rm -rf /storage/emulated/0/Android/data/$mgrPkg 2>/dev/null").exec()
                Shell.cmd("rm -rf /storage/emulated/0/Android/obb/$mgrPkg 2>/dev/null").exec()
                Shell.cmd("rm -rf /storage/emulated/0/Download/Magisk* 2>/dev/null").exec()
            }
            Shell.cmd("rm -rf /storage/emulated/0/MagiskManager 2>/dev/null").exec()

            // Forensic logs
            onLog("  · forensic logs (anr, tombstones, dropbox, logd, pstore)")
            Shell.cmd("rm -rf /data/anr/* 2>/dev/null").exec()
            Shell.cmd("rm -rf /data/tombstones/* 2>/dev/null").exec()
            Shell.cmd("rm -rf /data/system/dropbox/* 2>/dev/null").exec()
            Shell.cmd("rm -rf /data/log/* 2>/dev/null").exec()
            Shell.cmd("rm -rf /data/misc/recovery/* 2>/dev/null").exec()
            Shell.cmd("rm -rf /data/misc/logd 2>/dev/null").exec()
            Shell.cmd("rm -f /sys/fs/pstore/console-ramoops* 2>/dev/null").exec()

            // Frida/objection/lspatch traces
            onLog("  · Frida/objection/lspatch traces wipe")
            Shell.cmd("rm -f /data/local/tmp/.frida* 2>/dev/null").exec()
            Shell.cmd("rm -f /data/local/tmp/frida-* 2>/dev/null").exec()
            Shell.cmd("rm -f /data/local/tmp/re.frida.* 2>/dev/null").exec()
            Shell.cmd("rm -f /data/local/tmp/lspatch* 2>/dev/null").exec()
            Shell.cmd("rm -f /data/local/tmp/objection* 2>/dev/null").exec()
            for (name in listOf("fs", "fserver", "frida-server", "frida-agent", "gum-js-loop")) {
                Shell.cmd("rm -f /data/local/tmp/$name 2>/dev/null").exec()
            }
            Shell.cmd("rm -f /data/data/com.termux/files/home/frida* 2>/dev/null").exec()
            Shell.cmd("rm -f /data/data/com.termux/files/home/.frida* 2>/dev/null").exec()

            // TWRP/OrangeFox recovery logs
            onLog("  · TWRP/OrangeFox recovery logs wipe")
            Shell.cmd("rm -rf /cache/recovery/last_log 2>/dev/null").exec()
            Shell.cmd("rm -rf /cache/recovery/last_install 2>/dev/null").exec()
            Shell.cmd("rm -rf /cache/recovery/openrecoveryscript 2>/dev/null").exec()
            Shell.cmd("rm -rf /cache/magisk* 2>/dev/null").exec()
            Shell.cmd("rm -rf /cache/recovery/log 2>/dev/null").exec()
            Shell.cmd("rm -rf /data/cache/recovery/* 2>/dev/null").exec()
            Shell.cmd("rm -f /storage/emulated/0/Download/magisk_patched* 2>/dev/null").exec()
            Shell.cmd("rm -f /storage/emulated/0/Download/Magisk* 2>/dev/null").exec()

            // Empty folder cleanup
            Shell.cmd("find /storage/emulated/0/Android/data -maxdepth 2 -type d -empty -delete 2>/dev/null").exec()
            Shell.cmd("find /storage/emulated/0/Android/obb -maxdepth 2 -type d -empty -delete 2>/dev/null").exec()
            Shell.cmd("find /storage/emulated/0/Android/media -maxdepth 2 -type d -empty -delete 2>/dev/null").exec()

            onLog("  · [6/6] wipe complete")
            return true
        } catch (e: Throwable) {
            android.util.Log.e("RitualWipe", "fullWipe failed", e)
            return false
        }
    }

    fun backupAndUninstall(
        packages: List<String>,
        onLog: (String) -> Unit = {}
    ): Boolean {
        if (!isRoot()) return false
        if (packages.isEmpty()) {
            onLog("  · reinstall checklist empty — skipping backup+uninstall")
            return true
        }
        try {
            val backupDir = io.injector.common.Constants.APK_BACKUP_DIR
            onLog("  · prepare backup dir: $backupDir")
            Shell.cmd("rm -rf '$backupDir'").exec()
            Shell.cmd("mkdir -p '$backupDir'").exec()
            Shell.cmd("chmod 0700 '$backupDir'").exec()

            for (pkg in packages) {
                val pathResult = Shell.cmd("pm path $pkg").exec()
                if (!pathResult.isSuccess || pathResult.out.isEmpty()) continue

                val apkPaths = pathResult.out
                    .filter { it.startsWith("package:") }
                    .map { it.removePrefix("package:") }

                if (apkPaths.isEmpty()) continue

                onLog("  · backup ${apkPaths.size} APK(s) → uninstall: $pkg")
                val pkgDir = "$backupDir/$pkg"
                Shell.cmd("mkdir -p '$pkgDir'").exec()

                for ((i, apkPath) in apkPaths.withIndex()) {
                    Shell.cmd("cp -f '$apkPath' '$pkgDir/$i.apk'").exec()
                }

                Shell.cmd("pm uninstall $pkg").exec()
                Thread.sleep(500)
            }

            return true
        } catch (e: Throwable) {
            android.util.Log.e("RitualWipe", "backupAndUninstall failed", e)
            return false
        }
    }

    fun reboot() {
        Shell.cmd("sync && reboot").exec()
    }

    fun cacheWipe(packages: List<String>, onLog: (String) -> Unit = {}): Boolean {
        if (!isRoot()) {
            onLog("  · root check FAILED — aborting cache wipe")
            return false
        }
        if (packages.isEmpty()) {
            onLog("  · cache wipe: package list empty — nothing to do")
            return true
        }
        var anyFail = false
        for (pkg in packages) {
            val pathRes = Shell.cmd("pm path $pkg").exec()
            if (!pathRes.isSuccess || pathRes.out.none { it.startsWith("package:") }) {
                onLog("  · skip $pkg (not installed)")
                continue
            }
            onLog("  · clearing $pkg")
            Shell.cmd("am force-stop $pkg").exec()
            Shell.cmd("am kill $pkg").exec()
            val clear = Shell.cmd("pm clear $pkg").exec()
            if (!clear.isSuccess) {
                onLog("  · pm clear FAILED for $pkg: ${clear.err.joinToString(" ")}")
                anyFail = true
            }
            Shell.cmd("rm -rf /storage/emulated/0/Android/data/$pkg/cache").exec()
            Shell.cmd("rm -rf /storage/emulated/0/Android/data/$pkg/files/cache").exec()
        }
        return !anyFail
    }

    fun rewindSystemDate(daysBack: Int = 30, onLog: (String) -> Unit = {}): Boolean {
        if (!isRoot()) {
            onLog("  · root check FAILED — skip date rewind")
            return false
        }
        return try {
            val nowSec = System.currentTimeMillis() / 1000L
            val targetSec = nowSec - (daysBack.toLong() * 86_400L)

            Shell.cmd("settings put global auto_time 0").exec()
            Shell.cmd("settings put global auto_time_zone 0").exec()

            val r1 = Shell.cmd("date -s @$targetSec").exec()
            if (r1.isSuccess) {
                val verify = Shell.cmd("date +%s").exec().out.firstOrNull()?.trim()?.toLongOrNull()
                if (verify != null && verify < nowSec - (daysBack * 86_400L / 2)) {
                    onLog("  · system date rewound −${daysBack}d → epoch=$targetSec (verified)")
                    return true
                }
            }

            val cal = java.util.Calendar.getInstance().apply {
                timeInMillis = targetSec * 1000L
            }
            val mmddhhmm = String.format(
                "%02d%02d%02d%02d%04d.%02d",
                cal.get(java.util.Calendar.MONTH) + 1,
                cal.get(java.util.Calendar.DAY_OF_MONTH),
                cal.get(java.util.Calendar.HOUR_OF_DAY),
                cal.get(java.util.Calendar.MINUTE),
                cal.get(java.util.Calendar.YEAR),
                cal.get(java.util.Calendar.SECOND),
            )
            val r2 = Shell.cmd("date $mmddhhmm").exec()
            val ok = r2.isSuccess
            onLog(if (ok) "  · system date rewound −${daysBack}d (POSIX fallback)"
                  else "  · date rewind FAILED: ${r1.err.joinToString(" ")} | ${r2.err.joinToString(" ")}")
            ok
        } catch (e: Throwable) {
            onLog("  · date rewind EXCEPTION: ${e.message}")
            android.util.Log.e("RitualWipe", "rewindSystemDate failed", e)
            false
        }
    }

    private fun isRoot(): Boolean = try {
        val r = Shell.cmd("id").exec()
        r.isSuccess && r.out.any { it.contains("uid=0") }
    } catch (_: Throwable) {
        false
    }
}
