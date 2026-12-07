package io.xenobox.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Persists the last uncaught exception so a crash that happens on a device
 * (with no logcat access) can still be reported: the next launch shows the
 * stack trace in a dialog the user can screenshot or copy.
 */
object CrashCapture {
    private const val FILE = "last-crash.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                app.openFileOutput(FILE, Context.MODE_PRIVATE).use {
                    it.write(Log.getStackTraceString(error).toByteArray())
                }
            } catch (_: Throwable) {
                // Never let reporting mask the original crash.
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): String? = try {
        val file = context.applicationContext.getFileStreamPath(FILE)
        if (file != null && file.exists()) file.readText().take(12_000) else null
    } catch (_: Throwable) {
        null
    }

    fun clear(context: Context) {
        try {
            context.applicationContext.deleteFile(FILE)
        } catch (_: Throwable) {
        }
    }
}

@Composable
fun CrashReportDialog() {
    val context = LocalContext.current
    var trace by remember { mutableStateOf(CrashCapture.read(context)) }
    val text = trace ?: return
    AlertDialog(
        onDismissRequest = { CrashCapture.clear(context); trace = null },
        title = { Text("上次崩溃记录") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(text, fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("XenoBox crash", text))
            }) { Text("复制") }
        },
        dismissButton = {
            TextButton(onClick = { CrashCapture.clear(context); trace = null }) { Text("关闭") }
        },
    )
}
