package com.auragallery.app.data.model

import android.net.Uri

enum class MediaFilter { ALL, PHOTOS, VIDEOS, SCREENSHOTS, FAVORITES }
enum class SortOrder { NEWEST, OLDEST, NAME, SIZE, DATE_MODIFIED }
enum class AppThemeMode { SYSTEM, LIGHT, DARK }

data class MediaItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val isVideo: Boolean,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val bucketId: String,
    val bucketName: String,
    val relativePath: String
) {
    val isScreenshot: Boolean
        get() = bucketName.contains("screenshot", ignoreCase = true) ||
                relativePath.contains("screenshot", ignoreCase = true)
}

data class Album(
    val bucketId: String,
    val name: String,
    val coverUri: Uri,
    val count: Int,
    val latestDateModifiedSec: Long
)
