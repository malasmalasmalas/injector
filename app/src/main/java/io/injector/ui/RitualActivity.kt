package io.injector.ui

import android.content.Intent
import android.os.Bundle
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
import androidx.compose.material3.Text
import com.topjohnwu.superuser.Shell
import io.injector.InjectorApp
import io.injector.ritual.RitualMode
import io.injector.ritual.RitualRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val MATRIX_GREEN = Color(0xFF00FF41)
private val TIME_FMT = SimpleDateFormat("HH:mm:ss", Locale.US)

class RitualActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mode = RitualMode.fromName(intent.getStringExtra(RitualMode.EXTRA_MODE))
        setContent { RitualScreen(mode) }
    }
}

@Composable
private fun RitualScreen(mode: RitualMode) {
    val logs = remember { mutableStateListOf<String>() }
    val listState = rememberLazyListState()

    fun log(msg: String) {
        val ts = TIME_FMT.format(Date())
        logs.add("[$ts] $msg")
    }

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) listState.animateScrollToItem(logs.size - 1)
    }

    LaunchedEffect(mode) {
        runRitual(mode, ::log)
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
                "║   INJECTOR RITUAL — ${mode.title.padEnd(18)}║\n" +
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
                Text(
                    line,
                    style = TextStyle(
                        color = MATRIX_GREEN,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                )
            }
        }
    }
}

private suspend fun runRitual(mode: RitualMode, log: (String) -> Unit) {
    val app = InjectorApp.instance
    try {
        log("> Mode: ${mode.title}")
        log("> ${mode.subtitle}")
        log("")

        log("> Checking root access...")
        val rootOk = withContext(Dispatchers.IO) {
            val r = Shell.cmd("id").exec()
            r.isSuccess && r.out.any { it.contains("uid=0") }
        }
        if (!rootOk) {
            log("[FATAL] Root not granted. Aborting.")
            return
        }
        log("[OK] Root confirmed (uid=0)")
        log("")

        val runner = RitualRunner(app)
        withContext(Dispatchers.IO) {
            runner.run(mode) { label, ok ->
                val tag = if (ok) "[OK]" else "[ERR]"
                log("$tag $label")
            }
        }
    } catch (e: Throwable) {
        log("[FATAL] ${e.message ?: e.javaClass.simpleName}")
    }
}
