package com.faceoff.extras

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import java.io.File

/** Hands something to Android's own share sheet. Nothing is sent until the person picks where it goes. */
object Share {
    private fun folder(context: Context) = File(context.cacheDir, "shared").apply { mkdirs() }
    fun clear(context: Context) { folder(context).listFiles()?.forEach { it.delete() } }

    /** Saves a picture where other apps can be allowed to read it. Call it off the main thread. */
    fun picture(context: Context, name: String, bitmap: Bitmap): File = File(folder(context), name).also { f -> f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    fun send(context: Context, file: File, type: String, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        open(context, Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri(title, uri) }, title)
    }
    fun send(context: Context, text: String, title: String) = open(context, Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), title)

    private fun open(context: Context, what: Intent, title: String) { runCatching { context.startActivity(Intent.createChooser(what, title)) } }
}
