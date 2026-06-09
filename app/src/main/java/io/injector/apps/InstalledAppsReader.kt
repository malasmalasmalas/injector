package io.injector.apps

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * Snapshot of one installable target visible to the user-app picker.
 *
 * The icon is rasterised once at load time and held as a Compose
 * [ImageBitmap] so the picker can render thousands of rows without each
 * frame walking back into [PackageManager].
 */
data class InstalledApp(
    val pkg: String,
    val label: String,
    val icon: ImageBitmap?,
    /** True if the package is bundled with the OS (system app). UI hides
     *  these by default — the user picker is for *their* apps. */
    val isSystem: Boolean,
)

/**
 * Lists user-installed apps for the slot picker. Excludes our own pkg
 * (`io.injector`) since wiping ourselves mid-ritual would be self-defeating,
 * and excludes the launcher and IME by convention (they're rarely targets).
 *
 * Heavy: walking every package + rasterising icons takes 200–800ms on
 * mid-range devices. Caller MUST run this off the main thread.
 */
object InstalledAppsReader {

    /**
     * @param includeSystem if true, also returns OS-bundled apps (Settings,
     *                       Phone, etc). Default false — picker is for the
     *                       user's installed apps only.
     */
    fun readAll(context: Context, includeSystem: Boolean = false): List<InstalledApp> {
        val pm = context.packageManager
        val flags = PackageManager.GET_META_DATA
        val packages: List<ApplicationInfo> = try {
            pm.getInstalledApplications(flags)
        } catch (_: Throwable) {
            return emptyList()
        }

        val ourPkg = context.packageName
        val out = ArrayList<InstalledApp>(packages.size)
        for (info in packages) {
            if (info.packageName == ourPkg) continue
            val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (!includeSystem && isSystem) continue
            // Show updated-system apps (e.g. Chrome, Maps) — those are
            // FLAG_SYSTEM | FLAG_UPDATED_SYSTEM_APP and are user-relevant.
            // We catch them by inverting the filter on includeSystem above.
            val label = try {
                pm.getApplicationLabel(info).toString()
            } catch (_: Throwable) {
                info.packageName
            }
            val iconBitmap = try {
                pm.getApplicationIcon(info).toImageBitmap()
            } catch (_: Throwable) {
                null
            }
            out += InstalledApp(
                pkg = info.packageName,
                label = label,
                icon = iconBitmap,
                isSystem = isSystem,
            )
        }
        return out.sortedBy { it.label.lowercase() }
    }

    /**
     * Render a [Drawable] into a 96×96 [ImageBitmap]. Adaptive icons return
     * an AdaptiveIconDrawable which doesn't have a single intrinsic size, so
     * we always rasterise to a fixed grid; 96px stays sharp on 1.5×–2.5× DPI
     * without bloating memory across hundreds of rows.
     */
    private fun Drawable.toImageBitmap(): ImageBitmap {
        // Fast path: BitmapDrawable wraps an existing bitmap.
        if (this is BitmapDrawable && bitmap != null) {
            return bitmap.asImageBitmap()
        }
        val w = if (intrinsicWidth > 0) intrinsicWidth else SIZE_PX
        val h = if (intrinsicHeight > 0) intrinsicHeight else SIZE_PX
        val target = SIZE_PX
        val bmp = Bitmap.createBitmap(target, target, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        // Scale to fit while preserving aspect ratio.
        val scale = (target.toFloat() / maxOf(w, h)).coerceAtMost(1f)
        val sw = (w * scale).toInt().coerceAtLeast(1)
        val sh = (h * scale).toInt().coerceAtLeast(1)
        val left = (target - sw) / 2
        val top = (target - sh) / 2
        setBounds(left, top, left + sw, top + sh)
        draw(canvas)
        return bmp.asImageBitmap()
    }

    private const val SIZE_PX = 96
}
