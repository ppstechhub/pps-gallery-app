package com.auragallery.app.ui.state

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.auragallery.app.data.local.AlbumPrefEntity
import com.auragallery.app.data.local.FavoriteEntity
import com.auragallery.app.data.local.FavoritesDatabase
import com.auragallery.app.data.model.*
import com.auragallery.app.data.repository.MediaRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class GalleryViewModel(application: Application) : AndroidViewModel(application) {
    val repository = MediaRepository(application)
    private val dao = FavoritesDatabase.getInstance(application).favoriteDao()

    private val _allMedia = MutableStateFlow<List<MediaItem>>(emptyList())
    val allMedia: StateFlow<List<MediaItem>> = _allMedia.asStateFlow()

    val favoriteIds: StateFlow<Set<Long>> = dao.observeFavoriteIds()
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val albumPrefs: StateFlow<Map<String, AlbumPrefEntity>> = dao.observeAlbumPrefs()
        .map { list -> list.associateBy { it.bucketId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedIds: StateFlow<Set<Long>> = _selectedIds.asStateFlow()

    private val _activeFilter = MutableStateFlow(MediaFilter.ALL)
    val activeFilter: StateFlow<MediaFilter> = _activeFilter.asStateFlow()

    private val _selectedBucketId = MutableStateFlow<String?>(null)
    val selectedBucketId: StateFlow<String?> = _selectedBucketId.asStateFlow()

    private val _activeSmartAlbum = MutableStateFlow<SmartAlbumType?>(null)
    val activeSmartAlbum: StateFlow<SmartAlbumType?> = _activeSmartAlbum.asStateFlow()

    private val _photosViewMode = MutableStateFlow(PhotosViewMode.BY_DATE)
    val photosViewMode: StateFlow<PhotosViewMode> = _photosViewMode.asStateFlow()

    private val _sortOrder = MutableStateFlow(SortOrder.NEWEST)
    val sortOrder: StateFlow<SortOrder> = _sortOrder.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _gridColumns = MutableStateFlow(3)
    val gridColumns: StateFlow<Int> = _gridColumns.asStateFlow()

    private val _themeMode = MutableStateFlow(AppThemeMode.SYSTEM)
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    val smartAlbums: StateFlow<List<SmartAlbum>> = combine(_allMedia, favoriteIds) { media, favs ->
        val nowSec = System.currentTimeMillis() / 1000
        val recent = media.filter { nowSec - it.dateAddedSec <= 7 * 86400 }
        val videos = media.filter { it.isVideo }
        val motion = media.filter { it.isMotionPhoto }
        val shots = media.filter { it.isScreenshot }
        val favItems = media.filter { it.id in favs }

        listOf(
            SmartAlbum(SmartAlbumType.FAVORITES, "Favorites", favItems.firstOrNull()?.uri, favItems.size),
            SmartAlbum(SmartAlbumType.RECENT, "Recent", recent.firstOrNull()?.uri, recent.size),
            SmartAlbum(SmartAlbumType.VIDEOS, "Videos", videos.firstOrNull()?.uri, videos.size),
            SmartAlbum(SmartAlbumType.MOTION_PHOTOS, "Motion Photos", motion.firstOrNull()?.uri, motion.size),
            SmartAlbum(SmartAlbumType.SCREENSHOTS, "Screenshots", shots.firstOrNull()?.uri, shots.size)
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val albums: StateFlow<List<Album>> = combine(_allMedia, albumPrefs) { items, prefs ->
        val raw = items.groupBy { it.bucketId }.map { (bucketId, list) ->
            val latest = list.maxByOrNull { it.dateModifiedSec } ?: list.first()
            val pref = prefs[bucketId]
            Album(
                bucketId = bucketId,
                name = latest.bucketName,
                coverUri = latest.uri,
                count = list.size,
                latestDateModifiedSec = latest.dateModifiedSec,
                isManualPinned = pref?.isPinned == true,
                usageCount = pref?.usageCount ?: 0
            )
        }

        // Max 10 pinned albums: manual pins always take preference, remaining slots filled by most-used
        val manualIds = raw.filter { it.isManualPinned }
            .sortedByDescending { it.usageCount }
            .take(10)
            .map { it.bucketId }
            .toSet()

        val remainingSlots = (10 - manualIds.size).coerceAtLeast(0)
        val autoIds = raw.filter { it.bucketId !in manualIds && it.usageCount > 0 }
            .sortedByDescending { it.usageCount }
            .take(remainingSlots)
            .map { it.bucketId }
            .toSet()

        raw.map { album ->
            album.copy(
                isManualPinned = album.bucketId in manualIds,
                isAutoPinned = album.bucketId in autoIds
            )
        }.sortedWith(
            compareByDescending<Album> { it.isManualPinned || it.isAutoPinned }
                .thenByDescending { it.isManualPinned }
                .thenByDescending { it.usageCount }
                .thenByDescending { it.latestDateModifiedSec }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private data class FilterInputs(
        val media: List<MediaItem>,
        val favs: Set<Long>,
        val filter: MediaFilter,
        val bucketId: String?,
        val smart: SmartAlbumType?,
        val sort: SortOrder,
        val query: String
    )

    private val filterInputsFlow: Flow<FilterInputs> = combine(
        combine(_allMedia, favoriteIds, _activeFilter, _selectedBucketId) { media, favs, filter, bucketId ->
            Triple(media, favs, filter to bucketId)
        },
        combine(_activeSmartAlbum, _sortOrder, _searchQuery) { smart, sort, query ->
            Triple(smart, sort, query)
        }
    ) { left, right ->
        FilterInputs(
            media = left.first,
            favs = left.second,
            filter = left.third.first,
            bucketId = left.third.second,
            smart = right.first,
            sort = right.second,
            query = right.third
        )
    }

    val filteredMedia: StateFlow<List<MediaItem>> = filterInputsFlow
    .map { inputs ->
        val nowSec = System.currentTimeMillis() / 1000
        inputs.media.filter { item ->
            val matchesAlbum = inputs.bucketId == null || item.bucketId == inputs.bucketId
            val matchesSmart = when (inputs.smart) {
                null -> true
                SmartAlbumType.FAVORITES -> item.id in inputs.favs
                SmartAlbumType.RECENT -> nowSec - item.dateAddedSec <= 7 * 86400
                SmartAlbumType.VIDEOS -> item.isVideo
                SmartAlbumType.MOTION_PHOTOS -> item.isMotionPhoto
                SmartAlbumType.SCREENSHOTS -> item.isScreenshot
            }
            val matchesFilter = when (inputs.filter) {
                MediaFilter.ALL -> true
                MediaFilter.PHOTOS -> !item.isVideo
                MediaFilter.VIDEOS -> item.isVideo
                MediaFilter.SCREENSHOTS -> item.isScreenshot
                MediaFilter.MOTION_PHOTOS -> item.isMotionPhoto
                MediaFilter.FAVORITES -> item.id in inputs.favs
            }
            val matchesQuery = inputs.query.isBlank() ||
                    item.displayName.contains(inputs.query, ignoreCase = true) ||
                    item.bucketName.contains(inputs.query, ignoreCase = true)
            matchesAlbum && matchesSmart && matchesFilter && matchesQuery
        }.let { list ->
            when (inputs.sort) {
                SortOrder.NEWEST -> list.sortedByDescending { it.dateAddedSec }
                SortOrder.OLDEST -> list.sortedBy { it.dateAddedSec }
                SortOrder.NAME -> list.sortedBy { it.displayName.lowercase() }
                SortOrder.SIZE -> list.sortedByDescending { it.sizeBytes }
                SortOrder.DATE_MODIFIED -> list.sortedByDescending { it.dateModifiedSec }
            }
        }
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            repository.observeMediaChanges().collect { refresh() }
        }
    }

    fun refresh() {
        viewModelScope.launch { _allMedia.value = repository.loadAllMedia() }
    }

    fun consumeStatus() { _statusMessage.value = null }
    fun setFilter(filter: MediaFilter) { _activeFilter.value = filter }
    fun setPhotosViewMode(mode: PhotosViewMode) { _photosViewMode.value = mode }
    fun setSortOrder(order: SortOrder) { _sortOrder.value = order }
    fun setSearchQuery(q: String) { _searchQuery.value = q }
    fun setGridColumns(cols: Int) { _gridColumns.value = cols.coerceIn(2, 5) }
    fun setThemeMode(mode: AppThemeMode) { _themeMode.value = mode }

    fun selectAlbum(bucketId: String?) {
        _activeSmartAlbum.value = null
        _selectedBucketId.value = bucketId
        if (bucketId != null) {
            viewModelScope.launch {
                val cur = dao.getAlbumPref(bucketId) ?: AlbumPrefEntity(bucketId)
                dao.upsertAlbumPref(cur.copy(usageCount = cur.usageCount + 1))
            }
        }
    }

    fun selectSmartAlbum(type: SmartAlbumType?) {
        _selectedBucketId.value = null
        _activeSmartAlbum.value = type
    }

    fun toggleAlbumPin(bucketId: String) {
        viewModelScope.launch {
            val cur = dao.getAlbumPref(bucketId) ?: AlbumPrefEntity(bucketId)
            val nextPinned = !cur.isPinned
            val currentManualCount = albumPrefs.value.values.count { it.isPinned && it.bucketId != bucketId }
            if (nextPinned && currentManualCount >= 10) {
                _statusMessage.value = "Up to 10 albums can be pinned. Unpin one first."
                return@launch
            }
            dao.upsertAlbumPref(cur.copy(isPinned = nextPinned))
        }
    }

    fun createAlbum(name: String) {
        viewModelScope.launch {
            val res = repository.createAlbumFolder(name)
            _statusMessage.value = if (res.isSuccess) "Album \"${res.getOrNull()}\" created" else res.exceptionOrNull()?.message
            refresh()
        }
    }

    fun toggleSelection(id: Long) {
        _selectedIds.update { if (id in it) it - id else it + id }
    }
    fun selectAll(ids: List<Long>) { _selectedIds.value = ids.toSet() }
    fun clearSelection() { _selectedIds.value = emptySet() }

    fun toggleFavorite(id: Long) {
        viewModelScope.launch {
            if (id in favoriteIds.value) dao.removeFavorite(id)
            else dao.addFavorite(FavoriteEntity(id))
        }
    }

    fun shareSelected(context: Context, items: List<MediaItem>) {
        if (items.isEmpty()) return
        val intent = if (items.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = items.first().mimeType
                putExtra(Intent.EXTRA_STREAM, items.first().uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val mixed = items.any { it.isVideo } && items.any { !it.isVideo }
            val mime = when {
                mixed -> "*/*"
                items.all { it.isVideo } -> "video/*"
                else -> "image/*"
            }
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mime
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(items.map { it.uri }))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        context.startActivity(Intent.createChooser(intent, "Share via"))
    }
}