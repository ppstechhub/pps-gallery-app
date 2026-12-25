package com.auragallery.app.data.trash

import android.app.Activity
import android.content.ContentResolver
import android.content.IntentSender
import android.os.Build
import android.provider.MediaStore
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.auragallery.app.data.model.MediaItem

object TrashManager {

    /**
     * Moves media to Android 11+ MediaStore Trash (Recently Deleted).
     * Returns true if a system IntentSender confirmation was launched.
     */
    fun launchTrashRequest(
        activity: Activity,
        items: List<MediaItem>,
        trash: Boolean,
        launcher: ActivityResultLauncher<IntentSenderRequest>
    ): Boolean {
        if (items.isEmpty()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val uris = items.map { it.uri }
            val pendingIntent = MediaStore.createTrashRequest(activity.contentResolver, uris, trash)
            val request = IntentSenderRequest.Builder(pendingIntent.intentSender).build()
            launcher.launch(request)
            return true
        }
        return false
    }

    /**
     * Queries trashed items on Android 11+ so the Recently Deleted album stays live.
     */
    fun queryTrashedMedia(contentResolver: ContentResolver): List<MediaItem> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val result = mutableListOf<MediaItem>()
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.WIDTH,
            MediaStore.Files.FileColumns.HEIGHT,
            MediaStore.MediaColumns.DURATION,
            MediaStore.MediaColumns.BUCKET_ID,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH
        )
        val selection = "${MediaStore.MediaColumns.IS_TRASHED} = 1"
        val args = androidx.core.os.bundleOf(
            ContentResolver.QUERY_ARG_SQL_SELECTION to selection,
            ContentResolver.QUERY_ARG_SQL_SORT_ORDER to "${MediaStore.MediaColumns.DATE_ADDED} DESC",
            MediaStore.QUERY_ARG_MATCH_PENDING_QUEUED_AUDIO to 0,
            MediaStore.MediaColumns.IS_TRASHED to 1
        )
        val cursor = runCatching {
            contentResolver.query(collection, projection, args, null)
        }.getOrNull() ?: return emptyList()

        cursor.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
            val mimeCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
            val sizeCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
            val dateCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_ADDED)
            val wCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.WIDTH)
            val hCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.HEIGHT)
            val durCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
            val bucketIdCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
            val bucketNameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val relPathCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)

            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val mime = c.getString(mimeCol) ?: ""
                val isVideo = mime.startsWith("video/")
                val baseUri = if (isVideo) {
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                } else {
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                }
                val uri = android.content.ContentUris.withAppendedId(baseUri, id)
                result.add(
                    MediaItem(
                        id = id,
                        uri = uri,
                        displayName = c.getString(nameCol) ?: "Media",
                        mimeType = mime,
                        sizeBytes = c.getLong(sizeCol),
                        dateAddedSec = c.getLong(dateCol),
                        width = c.getInt(wCol),
                        height = c.getInt(hCol),
                        durationMs = c.getLong(durCol),
                        bucketId = c.getLong(bucketIdCol),
                        bucketName = c.getString(bucketNameCol) ?: "Recently Deleted",
                        relativePath = c.getString(relPathCol) ?: "",
                        isVideo = isVideo
                    )
                )
            }
        }
        return result
    }

    fun deletePermanentlyIntentSender(
        activity: Activity,
        items: List<MediaItem>,
        launcher: ActivityResultLauncher<IntentSenderRequest>
    ): Boolean {
        if (items.isEmpty()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val uris = items.map { it.uri }
            val pi = MediaStore.createDeleteRequest(activity.contentResolver, uris)
            launcher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
            return true
        }
        return false
    }
}