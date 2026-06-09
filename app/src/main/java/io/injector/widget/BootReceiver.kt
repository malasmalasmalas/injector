package io.injector.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Clears the widget RUNNING marker on device boot. Without this, if a ritual
 * triggered a reboot, the widget would still render "RUNNING…" after restart
 * because the SharedPreferences flag survived the reboot.
 *
 * Auto-install UI is triggered by Magisk service.sh via `am start` (root shell)
 * which bypasses Android 10+ background activity restrictions entirely.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            context.getSharedPreferences("injector_widget_state", Context.MODE_PRIVATE)
                .edit().remove("running_mode").apply()
            RitualWidget.refreshAll(context)
        } catch (_: Throwable) {}
    }
}
