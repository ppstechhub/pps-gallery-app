package com.auragallery.app.data.repository

import android.app.PendingIntent
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.auragallery.app.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext

class MediaRepository(private val context: Context) {

    private val resolver: ContentResolver = context.contentResolver

    fun observeMediaChanges(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        resolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
        resolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
        trySend(Unit)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }

    suspend fun loadAllMedia(): List<MediaItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<MediaItem>()
        items.addAll(queryCollection(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, isVideo = false))
        items.addAll(queryCollection(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, isVideo = true))
        items.sortByDescending { it.dateAddedSec }
        items
    }

    private fun queryCollection(collection: Uri, isVideo: Boolean): List<MediaItem> {
        val results = mutableListOf<MediaItem>()
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.BUCKET_ID,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            if (isVideo) MediaStore.Video.VideoColumns.DURATION else MediaStore.MediaColumns._ID
        )
        val sortOrder = "${MediaStore.MediaColumns.DATE_ADDED} DESC"

        resolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val addedCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val modCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val wCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
            val hCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
            val bIdCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
            val bNameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val relCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            val durCol = if (isVideo) cursor.getColumnIndex(MediaStore.Video.VideoColumns.DURATION) else -1

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                results.add(
                    MediaItem(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id),
                        displayName = cursor.getString(nameCol) ?: "Untitled",
                        mimeType = cursor.getString(mimeCol) ?: if (isVideo) "video/*" else "image/*",
                        isVideo = isVideo,
                        dateAddedSec = cursor.getLong(addedCol),
                        dateModifiedSec = cursor.getLong(modCol),
                        sizeBytes = cursor.getLong(sizeCol),
                        width = cursor.getInt(wCol),
                        height = cursor.getInt(hCol),
                        durationMs = if (durCol >= 0) cursor.getLong(durCol) else 0L,
                        bucketId = cursor.getString(bIdCol) ?: "unknown",
                        bucketName = cursor.getString(bNameCol) ?: "Internal",
                        relativePath = cursor.getString(relCol) ?: ""
                    )
                )
            }
        }
        return results
    }

    /** Safely copies items into Pictures/<targetFolder> or Movies/<targetFolder> */
    suspend fun copyMediaToFolder(
        items: List<MediaItem>,
        targetFolderName: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var copied = 0
            items.forEach { item ->
                val baseDir = if (item.isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
                val destRelPath = "$baseDir/${targetFolderName.trim()}/"
                val collection = if (item.isVideo) {
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                }

                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, uniqueDisplayName(item.displayName))
                    put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, destRelPath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }

                val destUri = resolver.insert(collection, values)
                    ?: error("Could not create destination entry for ${item.displayName}")

                try {
                    resolver.openInputStream(item.uri)?.use { input ->
                        resolver.openOutputStream(destUri)?.use { output ->
                            input.copyTo(output, bufferSize = 64 * 1024)
                        } ?: error("Failed to open output stream")
                    } ?: error("Failed to open source stream")

                    val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                    resolver.update(destUri, done, null, null)
                    copied++
                } catch (e: Exception) {
                    resolver.delete(destUri, null, null)
                    throw e
                }
            }
            copied
        }
    }

    /** Creates an album folder in Pictures/<folderName> via MediaStore */
    suspend fun createAlbumFolder(folderName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = folderName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
            require(clean.isNotEmpty()) { "Folder name cannot be empty" }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, ".nomedia_placeholder_${System.currentTimeMillis()}.jpg")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$clean/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(collection, values) ?: error("Unable to create folder")
            resolver.delete(uri, null, null)
            clean
        }
    }

    private fun uniqueDisplayName(original: String): String {
        val dot = original.lastIndexOf('.')
        return if (dot > 0) {
            "${original.substring(0, dot)}_copy_${System.currentTimeMillis() % 10000}${original.substring(dot)}"
        } else {
            "${original}_copy_${System.currentTimeMillis() % 10000}"
        }
    }

    fun createDeleteRequest(uris: List<Uri>): PendingIntent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            MediaStore.createDeleteRequest(resolver, uris)
        } else {
            null
        }
    }
}
