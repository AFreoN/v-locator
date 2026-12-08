package dev.fvlocator.spike

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Append-only text log shared by the UI, the SMS receivers and the worker (all in one process). */
object EventLog {
    private const val MAX_LINES = 500
    private lateinit var file: File
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines
    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)

    fun init(context: Context) {
        file = File(context.filesDir, "events.log")
        _lines.value = if (file.exists()) file.readLines().takeLast(MAX_LINES) else emptyList()
    }

    @Synchronized
    fun add(message: String) {
        val line = "${fmt.format(Date())}  $message"
        Log.i("FVSpike", message)
        val updated = (_lines.value + line).takeLast(MAX_LINES)
        _lines.value = updated
        file.writeText(updated.joinToString("\n", postfix = "\n"))
    }

    @Synchronized
    fun clear() {
        _lines.value = emptyList()
        file.delete()
    }
}
