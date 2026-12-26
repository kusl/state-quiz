package io.github.kusl.statequiz.ui.components

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import io.github.kusl.statequiz.logging.Logger

private val log = Logger("Intents")

fun Context.shareFile(uri: Uri, mimeType: String, title: String): Boolean {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return tryToOpen(Intent.createChooser(send, title))
}

fun Context.tryToOpen(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (e: ActivityNotFoundException) {
    log.w("Nothing can open ${intent.action}", e)
    false
}
