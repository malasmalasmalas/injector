package io.injector.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.RemoteViews
import io.injector.R
import io.injector.common.SpoofProfile
import io.injector.ritual.RitualMode
import io.injector.storage.ProfileStore
import io.injector.ui.MainActivity
import io.injector.ui.RitualActivity

class RitualWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        renderAll(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return super.onReceive(context, intent)
        Log.i(TAG, "onReceive action=$action")
        when {
            action == ACTION_RUN_RITUAL || action.startsWith("$ACTION_RUN_RITUAL.") -> {
                val modeName = intent.getStringExtra(EXTRA_MODE_NAME)
                    ?: action.removePrefix("$ACTION_RUN_RITUAL.")
                val mode = RitualMode.fromName(modeName)
                Log.i(TAG, "RUN_RITUAL mode=${mode.name}")
                state(context).edit()
                    .putString(KEY_RUNNING_MODE, mode.name)
                    .putLong(KEY_RUNNING_SINCE, System.currentTimeMillis())
                    .apply()
                refreshAll(context)
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    try {
                        val act = Intent(context, RitualActivity::class.java).apply {
                            putExtra(RitualMode.EXTRA_MODE, mode.name)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(act)
                    } catch (t: Throwable) {
                        Log.e(TAG, "startActivity ritual failed", t)
                    }
                }, 350L)
                return
            }
            action == ACTION_REFRESH -> {
                Log.i(TAG, "REFRESH — clearing running marker")
                state(context).edit()
                    .putString(KEY_RUNNING_MODE, REFRESH_PSEUDO_MODE)
                    .putLong(KEY_RUNNING_SINCE, System.currentTimeMillis())
                    .apply()
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, RitualWidget::class.java))
                renderAll(context, mgr, ids)
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    state(context).edit()
                        .remove(KEY_RUNNING_MODE)
                        .remove(KEY_RUNNING_SINCE)
                        .apply()
                    val mgr2 = AppWidgetManager.getInstance(context)
                    val ids2 = mgr2.getAppWidgetIds(ComponentName(context, RitualWidget::class.java))
                    renderAll(context, mgr2, ids2)
                }, 600L)
                return
            }
        }
        super.onReceive(context, intent)
    }

    private fun renderAll(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val profile = loadProfileSafely(context)
        val runningMode = readRunningModeOrExpire(context)
        appWidgetIds.forEach { id ->
            try {
                val views = buildViews(context, profile, runningMode)
                appWidgetManager.updateAppWidget(id, views)
            } catch (t: Throwable) {
                Log.e(TAG, "updateAppWidget($id) failed", t)
            }
        }
    }

    private fun readRunningModeOrExpire(context: Context): String? {
        val sp = state(context)
        val mode = sp.getString(KEY_RUNNING_MODE, null) ?: return null
        val since = sp.getLong(KEY_RUNNING_SINCE, 0L)
        val age = System.currentTimeMillis() - since
        if (since == 0L || age > RUNNING_TIMEOUT_MS) {
            sp.edit().remove(KEY_RUNNING_MODE).remove(KEY_RUNNING_SINCE).apply()
            return null
        }
        return mode
    }

    private fun loadProfileSafely(context: Context): SpoofProfile = try {
        ProfileStore(context).load()
    } catch (t: Throwable) {
        Log.w(TAG, "ProfileStore load failed; using empty profile", t)
        SpoofProfile()
    }

    private fun buildViews(
        context: Context,
        profile: SpoofProfile,
        runningMode: String?
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_ritual)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        views.setOnClickPendingIntent(
            R.id.header_root,
            PendingIntent.getActivity(
                context, 0, openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        if (runningMode == REFRESH_PSEUDO_MODE) {
            views.setTextViewText(R.id.header_status, "↻ REFRESHING…")
            views.setTextColor(R.id.header_status, ORANGE)
        } else if (runningMode != null) {
            views.setTextViewText(R.id.header_status, "▶ ${RitualMode.fromName(runningMode).title}")
            views.setTextColor(R.id.header_status, ORANGE)
        } else if (profile.enabled) {
            views.setTextViewText(R.id.header_status, "● ON")
            views.setTextColor(R.id.header_status, GREEN)
        } else {
            views.setTextViewText(R.id.header_status, "○ OFF")
            views.setTextColor(R.id.header_status, GRAY)
        }

        views.setTextViewText(R.id.info_brand, shortOrDash(profile.brand, 10))
        views.setTextViewText(R.id.info_model, shortOrDash(profile.model, 10))
        views.setTextViewText(
            R.id.info_android,
            if (profile.androidVersion > 0) "Android ${profile.androidVersion}" else "—"
        )

        views.setTextViewText(R.id.info_serial, shortOrDash(profile.serial, 10))
        views.setTextViewText(R.id.info_ssaid, shortOrDash(profile.androidId, 8))
        views.setTextViewText(R.id.info_patch, shortOrDash(profile.securityPatch, 10))

        bindButton(context, views, R.id.btn_wipe, RitualMode.WIPE_ONLY, "WIPE", runningMode)
        bindButton(context, views, R.id.btn_brand_samsung, RitualMode.BRAND_SAMSUNG, "SAMSUNG", runningMode, BLUE)
        bindButton(context, views, R.id.btn_brand_vivo, RitualMode.BRAND_VIVO, "VIVO", runningMode, BLUE)
        bindButton(context, views, R.id.btn_brand_oppo, RitualMode.BRAND_OPPO, "OPPO", runningMode, BLUE)
        bindButton(context, views, R.id.btn_brand_xiaomi, RitualMode.BRAND_XIAOMI, "XIAOMI", runningMode, BLUE)
        bindButton(context, views, R.id.btn_brand_realme, RitualMode.BRAND_REALME, "REALME", runningMode, BLUE)
        bindButton(context, views, R.id.btn_brand_nubia, RitualMode.BRAND_NUBIA, "NUBIA", runningMode, BLUE)

        if (runningMode == REFRESH_PSEUDO_MODE) {
            views.setTextViewText(R.id.btn_refresh, "↻↻↻")
            views.setTextColor(R.id.btn_refresh, ORANGE)
        } else {
            views.setTextViewText(R.id.btn_refresh, "↻")
            views.setTextColor(R.id.btn_refresh, GREEN)
        }
        val refreshIntent = Intent(context, RitualWidget::class.java).apply { action = ACTION_REFRESH }
        views.setOnClickPendingIntent(
            R.id.btn_refresh,
            PendingIntent.getBroadcast(
                context, REFRESH_RC, refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        return views
    }

    private fun bindButton(
        context: Context,
        views: RemoteViews,
        viewId: Int,
        mode: RitualMode,
        defaultLabel: String,
        runningMode: String?,
        defaultColor: Int = GREEN
    ) {
        val isRunning = runningMode == mode.name && runningMode != REFRESH_PSEUDO_MODE
        if (isRunning) {
            views.setTextViewText(viewId, "RUNNING…")
            views.setTextColor(viewId, ORANGE)
        } else {
            views.setTextViewText(viewId, defaultLabel)
            views.setTextColor(viewId, defaultColor)
        }

        val intent = Intent("$ACTION_RUN_RITUAL.${mode.name}").apply {
            setClass(context, RitualWidget::class.java)
            putExtra(EXTRA_MODE_NAME, mode.name)
        }
        views.setOnClickPendingIntent(
            viewId,
            PendingIntent.getBroadcast(
                context, mode.ordinal + 1000, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
    }

    private fun shortOrDash(s: String?, max: Int): String =
        if (s.isNullOrEmpty()) "—" else if (s.length > max) s.substring(0, max) else s

    private fun state(context: Context) =
        context.getSharedPreferences("injector_widget_state", Context.MODE_PRIVATE)

    companion object {
        private const val TAG = "RitualWidget"
        const val ACTION_REFRESH = "io.injector.widget.REFRESH"
        const val ACTION_RUN_RITUAL = "io.injector.widget.RUN_RITUAL"
        const val EXTRA_MODE_NAME = "mode_name"
        private const val KEY_RUNNING_MODE = "running_mode"
        private const val KEY_RUNNING_SINCE = "running_since"
        private const val REFRESH_PSEUDO_MODE = "__REFRESH__"
        private const val RUNNING_TIMEOUT_MS = 3 * 60 * 1000L
        private const val REFRESH_RC = 100
        private val GREEN: Int = 0xFF00FF41.toInt()
        private val BLUE: Int = 0xFF41A0FF.toInt()
        private val GRAY: Int = 0xFF808080.toInt()
        private val ORANGE: Int = 0xFFFFA500.toInt()

        fun refreshAll(context: Context) {
            try {
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, RitualWidget::class.java))
                if (ids.isEmpty()) return
                val intent = Intent(context, RitualWidget::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                context.sendBroadcast(intent)
            } catch (t: Throwable) {
                Log.e(TAG, "refreshAll failed", t)
            }
        }
    }
}
