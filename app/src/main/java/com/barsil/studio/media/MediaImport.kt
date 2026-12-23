package com.barsil.studio.media

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.barsil.studio.project.Clip
import com.barsil.studio.project.MIN_CLIP_MS
import com.barsil.studio.project.Project
import java.util.UUID

fun importMedia(context: Context, uri: Uri): Project {
    val resolver = context.contentResolver
    resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    val isVideo = resolver.getType(uri)?.startsWith("video/") == true
    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: "Proyek baru"
    var w = 0
    var h = 0
    if (isVideo) {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            fun num(key: Int) = r.extractMetadata(key)?.toIntOrNull() ?: 0
            w = num(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            h = num(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            if (num(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0) w = h.also { h = w }
        } finally { r.release() }
    } else {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        w = o.outWidth; h = o.outHeight
    }
    return Project(UUID.randomUUID().toString(), name.substringBeforeLast('.'), uri.toString(),
        isVideo, w, h, System.currentTimeMillis())
}

fun videoClip(context: Context, uri: Uri): Clip {
    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    val r = MediaMetadataRetriever()
    try {
        r.setDataSource(context, uri)
        val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        require(ms >= MIN_CLIP_MS) { "Durasi video tidak terbaca" }
        return Clip(uri.toString(), ms)
    } finally { r.release() }
}
