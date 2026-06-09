package io.injector.ui

import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import com.topjohnwu.superuser.Shell
import io.injector.common.Constants
import io.injector.storage.ProfileStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val MATRIX_GREEN = Color(0xFF00FF41)
private val MATRIX_YELLOW = Color(0xFFFFD700)
private val MATRIX_RED = Color(0xFFFF4444)
private val MATRIX_CYAN = Color(0xFF00BFFF)
private val TIME_FMT = SimpleDateFormat("HH:mm:ss", Locale.US)

class PostBootInstallerActivity : ComponentActivity() {

    companion object {
        const val CHANNEL_ID = "injector_post_boot"
        const val NOTIFICATION_ID = 9901
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        createNotificationChannel()
        setContent { InstallerScreen(::showNotification, ::cancelNotification) }
    }

    override fun onDestroy() {
        super.onDestroy()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Post-Boot Installer",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows APK auto-install progress after reboot"
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun showNotification(text: String) {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("Injector — Auto Install")
                .setContentText(text)
                .setOngoing(true)
                .setSilent(true)
                .build()
            nm.notify(NOTIFICATION_ID, notification)
        } catch (_: Throwable) {}
    }

    private fun cancelNotification() {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.cancel(NOTIFICATION_ID)
        } catch (_: Throwable) {}
    }
}

@Composable
private fun InstallerScreen(
    showNotification: (String) -> Unit,
    cancelNotification: () -> Unit
) {
    val logs = remember { mutableStateListOf<String>() }
    val listState = rememberLazyListState()

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) listState.animateScrollToItem(logs.size - 1)
    }

    LaunchedEffect(Unit) {
        runAutoInstall(
            log = { msg, level ->
                val ts = TIME_FMT.format(Date())
                withContext(Dispatchers.Main) {
                    logs.add("[$ts][$level] $msg")
                }
            },
            showNotification = showNotification,
            cancelNotification = cancelNotification
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "╔════════════════════════════════════════╗\n" +
                "║   INJECTOR — POST-BOOT AUTO INSTALL   ║\n" +
                "╚════════════════════════════════════════╝",
            style = TextStyle(
                color = MATRIX_GREEN,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(logs) { line ->
                val color = when {
                    "[ERR]" in line -> MATRIX_RED
                    "[WARN]" in line -> MATRIX_YELLOW
                    "[OK]" in line -> MATRIX_GREEN
                    "[DONE]" in line -> MATRIX_CYAN
                    else -> MATRIX_GREEN
                }
                Text(
                    line,
                    style = TextStyle(
                        color = color,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                )
            }
        }
    }
}

private suspend fun runAutoInstall(
    log: suspend (String, String) -> Unit,
    showNotification: (String) -> Unit,
    cancelNotification: () -> Unit
) {
    val backupDir = Constants.APK_BACKUP_DIR

    log("Starting post-boot auto-install...", "INFO")
    log("Backup dir: $backupDir", "INFO")
    log("", "INFO")

    log("Checking root access...", "INFO")
    val rootOk = withContext(Dispatchers.IO) {
        val r = Shell.cmd("id").exec()
        r.isSuccess && r.out.any { it.contains("uid=0") }
    }
    if (!rootOk) {
        log("Root not available. Cannot auto-install.", "ERR")
        log("Please ensure Magisk/KSU is active.", "ERR")
        return
    }
    log("Root confirmed (uid=0)", "OK")
    log("", "INFO")

    log("Checking for APK backups...", "INFO")
    val hasBackup = withContext(Dispatchers.IO) {
        Shell.cmd("[ -d '$backupDir' ] && echo YES").exec()
            .out.any { it.contains("YES") }
    }
    if (!hasBackup) {
        log("No APK backup found — nothing to install.", "WARN")
        log("Auto-install complete.", "DONE")
        cancelNotification()
        return
    }

    val pkgDirs = withContext(Dispatchers.IO) {
        Shell.cmd("ls -d '$backupDir'/*/").exec().out
            .filter { it.isNotBlank() }
            .map { it.trimEnd('/') }
    }

    if (pkgDirs.isEmpty()) {
        log("Backup directory is empty.", "WARN")
        log("Auto-install complete.", "DONE")
        cancelNotification()
        return
    }

    log("Found ${pkgDirs.size} package(s) to install:", "INFO")
    for (dir in pkgDirs) {
        log("  ► ${dir.substringAfterLast("/")}", "INFO")
    }
    log("", "INFO")
    showNotification("Installing ${pkgDirs.size} app(s)...")

    var installed = 0
    var failed = 0

    for ((idx, dir) in pkgDirs.withIndex()) {
        val pkgName = dir.substringAfterLast("/")
        val progress = "${idx + 1}/${pkgDirs.size}"
        showNotification("[$progress] Installing $pkgName...")

        log("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", "INFO")
        log("[$progress] Installing: $pkgName", "INFO")

        val apkFiles = withContext(Dispatchers.IO) {
            Shell.cmd("ls '$dir'/*.apk 2>/dev/null").exec().out
                .filter { it.isNotBlank() && it.endsWith(".apk") }
        }

        if (apkFiles.isEmpty()) {
            log("No APK files found for $pkgName — skipping", "ERR")
            failed++
            continue
        }

        log("APK file(s): ${apkFiles.size}", "INFO")
        for (f in apkFiles) {
            val sizeStr = withContext(Dispatchers.IO) {
                Shell.cmd("stat -c%s '$f' 2>/dev/null").exec().out.firstOrNull()?.trim() ?: "?"
            }
            log("  ${f.substringAfterLast("/")} ($sizeStr bytes)", "INFO")
        }

        var success = false
        for (attempt in 1..2) {
            if (attempt > 1) {
                log("Retry attempt $attempt...", "WARN")
                delay(1000)
            }

            success = withContext(Dispatchers.IO) {
                installPackage(pkgName, apkFiles, log)
            }

            if (success) break
        }

        if (success) {
            val verified = withContext(Dispatchers.IO) {
                Shell.cmd("pm path $pkgName").exec().let {
                    it.isSuccess && it.out.any { line -> line.startsWith("package:") }
                }
            }
            if (verified) {
                log("$pkgName installed & verified ✓", "OK")
                installed++
                log("$pkgName installed successfully (fresh install)", "INFO")
            } else {
                log("$pkgName install returned OK but pm path failed ✗", "ERR")
                failed++
            }
        } else {
            log("$pkgName install FAILED after retries ✗", "ERR")
            failed++
        }

        delay(500)
    }

    log("", "INFO")
    log("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", "INFO")
    log("", "INFO")
    if (failed == 0) {
        log("ALL APPS INSTALLED SUCCESSFULLY", "DONE")
    } else {
        log("RESULT: $installed OK, $failed FAILED (${pkgDirs.size} total)", "DONE")
    }
    log("  Installed: $installed", "INFO")
    log("  Failed:    $failed", "INFO")
    log("  Total:     ${pkgDirs.size}", "INFO")
    log("", "INFO")

    log("Applying Magisk denylist...", "INFO")
    showNotification("Applying Magisk denylist...")
    val denyLog = mutableListOf<String>()
    val denyOk = withContext(Dispatchers.IO) {
        val profile = ProfileStore(io.injector.InjectorApp.instance).load()
        io.injector.magisk.MagiskModuleCreator(io.injector.InjectorApp.instance)
            .applyDenylist(profile.targetPackages) { sub -> denyLog.add(sub.trim().removePrefix("·").trim()) }
    }
    for (line in denyLog) log(line, "INFO")
    if (denyOk) {
        log("Denylist verified — ${denyLog.size} entries", "OK")
    } else {
        log("Denylist incomplete — check Zygisk enabled in Magisk settings", "WARN")
    }
    log("", "INFO")

    log("Cleaning up backup directory...", "INFO")
    withContext(Dispatchers.IO) {
        Shell.cmd("rm -rf '$backupDir'").exec()
    }
    log("Backup removed ✓", "OK")

    if (failed == 0) {
        showNotification("✓ All ${pkgDirs.size} apps installed successfully")
    } else {
        showNotification("$installed installed, $failed failed")
    }
    delay(5000)
    cancelNotification()

    log("", "INFO")
    log("You may close this screen now.", "DONE")
}

private suspend fun installPackage(
    pkgName: String,
    apkFiles: List<String>,
    log: suspend (String, String) -> Unit
): Boolean {
    return try {
        if (apkFiles.size == 1) {
            log("Mode: single APK", "INFO")
            val result = Shell.cmd(
                "pm install -i \"com.android.vending\" -r '${apkFiles[0]}'"
            ).exec()
            if (!result.isSuccess) {
                val err = result.err.joinToString(" ")
                log("pm install error: $err", "ERR")
            }
            result.isSuccess
        } else {
            log("Mode: split APK (${apkFiles.size} parts)", "INFO")
            val createResult = Shell.cmd(
                "pm install-create -i \"com.android.vending\""
            ).exec()
            val sessionId = createResult.out.firstOrNull()
                ?.replace(Regex("[^0-9]"), "")
            if (sessionId.isNullOrEmpty()) {
                log("Failed to create install session", "ERR")
                return false
            }
            log("Session created: $sessionId", "INFO")

            for ((i, apkFile) in apkFiles.withIndex()) {
                val size = Shell.cmd("stat -c%s '$apkFile'").exec()
                    .out.firstOrNull()?.trim() ?: "0"
                log("  Writing part $i (${size} bytes)...", "INFO")
                val writeResult = Shell.cmd(
                    "pm install-write -S $size $sessionId $i '$apkFile'"
                ).exec()
                if (!writeResult.isSuccess) {
                    log("  Write failed for part $i", "ERR")
                    Shell.cmd("pm install-abandon $sessionId").exec()
                    return false
                }
            }

            log("Committing session $sessionId...", "INFO")
            val commitResult = Shell.cmd("pm install-commit $sessionId").exec()
            if (!commitResult.isSuccess) {
                val err = commitResult.err.joinToString(" ")
                log("Commit error: $err", "ERR")
            }
            commitResult.isSuccess
        }
    } catch (e: Throwable) {
        log("Exception: ${e.message}", "ERR")
        false
    }
}
