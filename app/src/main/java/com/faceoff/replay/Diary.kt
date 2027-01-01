package com.faceoff.replay

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * A plain text record of scores and timings, for testing. Some phones drop an app's log lines when their graphics
 * driver gets chatty, and then a whole game goes missing. It holds no pictures, no sound and no names.
 */
class Diary(context: Context) {
    private val file = context.getExternalFilesDir(null)?.let { File(it, "play.txt") }
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "diary").apply { isDaemon = true } }

    fun note(tag: String, line: String) {
        Log.i(tag, line); val f = file ?: return; val at = Date()
        writer.execute { runCatching { if (f.length() > LIMIT) f.delete(); f.appendText("${SimpleDateFormat("dd MMM HH:mm:ss", Locale.ENGLISH).format(at)} $tag: $line\n") } }
    }

    private companion object { const val LIMIT = 300_000L }
}
