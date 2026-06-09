package io.injector.ritual

import android.content.Context
import io.injector.common.SpoofGenerator
import io.injector.common.SpoofProfile
import io.injector.magisk.MagiskModuleCreator
import io.injector.storage.ProfileStore

class RitualRunner(private val context: Context) {

    private val store = ProfileStore(context)
    private val module = MagiskModuleCreator(context)

    fun interface Listener {
        fun onStep(label: String, ok: Boolean)
    }

    fun run(mode: RitualMode, listener: Listener? = null) {
        try {
            runInternal(mode, listener)
        } finally {
            try {
                context.getSharedPreferences("injector_widget_state", Context.MODE_PRIVATE)
                    .edit().remove("running_mode").apply()
            } catch (_: Throwable) {}
            try { io.injector.widget.RitualWidget.refreshAll(context) } catch (_: Throwable) {}
        }
    }

    private fun runInternal(mode: RitualMode, listener: Listener?) {
        listener?.onStep("Mode: ${mode.title}", true)

        val existing = store.load()

        val newProfile: SpoofProfile = when {
            mode == RitualMode.WIPE_ONLY -> existing
            mode.isBrandMode -> {
                val brand = mode.fixedBrand!!
                val fresh = SpoofGenerator.generate(context, brand)
                val merged = SpoofGenerator.applyTogglePolicy(fresh, existing)
                listener?.onStep("Pick random ${mode.title} device", true)
                merged
            }
            else -> existing
        }

        if (newProfile !== existing) {
            logDiff(existing, newProfile, listener)
        }

        if (newProfile !== existing) {
            store.save(newProfile)
        }
        listener?.onStep("Profile saved", true)

        if (mode.rewriteProp) {
            try {
                module.applyPhysicalBuildPropOverlay(newProfile)
                listener?.onStep("Physical build.prop overlay applied", true)
            } catch (e: Throwable) {
                listener?.onStep("Physical build.prop overlay failed: ${e.message}", false)
            }
        }

        if (mode.fullWipe) {
            val wipePkgs = newProfile.targetPackages.ifEmpty { newProfile.reinstallPackages }
            listener?.onStep("Wipe traces (start) — ${wipePkgs.size} pkg(s)", true)
            val wipeOk = RitualWipe.fullWipe(wipePkgs) { sub -> listener?.onStep(sub, true) }
            listener?.onStep("Wipe traces (done)", wipeOk)
        }

        if (mode.backupAndUninstall) {
            val pkgs = newProfile.reinstallPackages
            if (pkgs.isEmpty()) {
                listener?.onStep("Skip backup+uninstall — checklist empty (identity-only run)", true)
            } else {
                listener?.onStep("Backup APK + uninstall (start) — ${pkgs.size} pkg(s)", true)
                val backupOk = RitualWipe.backupAndUninstall(pkgs) { sub -> listener?.onStep(sub, true) }
                listener?.onStep("Backup APK + uninstall (done)", backupOk)
            }
        }

        if (mode.rewriteProp) {
            listener?.onStep("Magisk module install (start)", true)
            val targetPkgs = newProfile.targetPackages
            val ok = module.createOrUpdate(newProfile, targetPkgs) { sub -> listener?.onStep(sub, true) }
            listener?.onStep("Magisk module installed", ok)
        }

        if (mode.reboot) {
            val shouldRewind = mode.isBrandMode
            if (shouldRewind) {
                try {
                    listener?.onStep("Rewind system date −30 days (start)", true)
                    val dateOk = RitualWipe.rewindSystemDate(30) { sub -> listener?.onStep(sub, true) }
                    listener?.onStep("Rewind system date −30 days (done)", dateOk)
                } catch (e: Throwable) {
                    listener?.onStep("Date rewind failed: ${e.message}", false)
                }
            }

            listener?.onStep("Reboot in 2s… (auto-install after boot)", true)
            try { io.injector.widget.RitualWidget.refreshAll(context) } catch (_: Throwable) {}
            Thread.sleep(2_000L)
            RitualWipe.reboot()
        } else {
            try { io.injector.widget.RitualWidget.refreshAll(context) } catch (_: Throwable) {}
            listener?.onStep("Done — no reboot needed", true)
        }
    }

    private fun logDiff(old: SpoofProfile, new: SpoofProfile, listener: Listener?) {
        if (listener == null) return
        listener.onStep("─── DIFF ───────────────────────", true)
        diff("Brand", old.brand, new.brand, listener)
        diff("Model", old.model, new.model, listener)
        diff("Manufacturer", old.manufacturer, new.manufacturer, listener)
        diff("Device", old.device, new.device, listener)
        diff("Build ID", old.buildId, new.buildId, listener)
        diff("Incremental", old.incremental, new.incremental, listener)
        diff("Android", old.androidVersion.toString(), new.androidVersion.toString(), listener)
        diff("Sec.Patch", old.securityPatch, new.securityPatch, listener)
        diff("Fingerprint", old.fingerprint, new.fingerprint, listener)
        diff("Hardware", old.hardware, new.hardware, listener)
        diff("Board", old.board, new.board, listener)
        diff("Bootloader", old.bootloader, new.bootloader, listener)
        diff("Serial", old.serial, new.serial, listener)
        diff("Android ID", old.androidId, new.androidId, listener)
        listener.onStep("─── END DIFF ───────────────────", true)
    }

    private fun diff(label: String, old: String, new: String, listener: Listener) {
        if (old == new) return
        val o = if (old.length > 40) old.take(37) + "…" else old
        val n = if (new.length > 40) new.take(37) + "…" else new
        listener.onStep("$label: $o → $n", true)
    }


}
