package com.example.videodownloader

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Opens the system "Share" sheet (Telegram, WhatsApp, e-mail…) for the downloaded files. */
fun shareFiles(context: Context, files: List<SavedFile>) {
    if (files.isEmpty()) return
    val uris = ArrayList<Uri>(files.map { it.uri })
    val mime = files.map { it.mime }.distinct().singleOrNull() ?: "*/*"

    val send = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    }
    send.type = mime
    // ClipData + the grant flag let the receiving app read the file
    val clip = ClipData.newRawUri(files[0].name, uris[0])
    uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
    send.clipData = clip
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    try {
        context.startActivity(Intent.createChooser(send, "Отправить через…"))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "Нет приложений, чтобы поделиться файлом", Toast.LENGTH_SHORT).show()
    }
}

/** Opens the file in the built-in VLC player. */
fun openFile(context: Context, file: SavedFile) {
    PlayerActivity.open(context, file.uri, file.mime, file.name)
}
