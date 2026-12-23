package com.auragallery.app.data.model

import android.net.Uri

enum class MediaFilter { ALL, PHOTOS, VIDEOS, SCREENSHOTS, MOTION_PHOTOS, FAVORITES }
enum class SortOrder { NEWEST, OLDEST, NAME, SIZE, DATE_MODIFIED }
enum class AppThemeMode { SYSTEM, LIGHT, DARK }
enum class PhotosViewMode { BY_DATE, IMMERSIVE }
enum class SmartAlbumType { FAVORITES, RECENT, VIDEOS, MOTION_PHOTOS, SCREENSHOTS }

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

    val isMotionPhoto: Boolean
        get() = !isVideo && (
                displayName.contains("mv", ignoreCase = true) ||
                        displayName.contains("motion", ignoreCase = true) ||
                        relativePath.contains("motion", ignoreCase = true)
                )
}

data class Album(
    val bucketId: String,
    val name: String,
    val coverUri: Uri,
    val count: Int,
    val latestDateModifiedSec: Long,
    val isManualPinned: Boolean = false,
    val isAutoPinned: Boolean = false,
    val usageCount: Int = 0
)

data class SmartAlbum(
    val type: SmartAlbumType,
    val title: String,
    val coverUri: Uri?,
    val count: Int
)