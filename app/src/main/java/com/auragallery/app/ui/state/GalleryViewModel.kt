package com.auragallery.app.ui.state

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.auragallery.app.data.local.FavoriteEntity
import com.auragallery.app.data.local.FavoritesDatabase
import com.auragallery.app.data.model.*
import com.auragallery.app.data.repository.MediaRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class GalleryViewModel(application: Application) : AndroidViewModel(application) {
    val repository = MediaRepository(application)
    private val favoriteDao = FavoritesDatabase.getInstance(application).favoriteDao()

    private val _allMedia = MutableStateFlow<List<MediaItem>>(emptyList())
    val allMedia: StateFlow<List<MediaItem>> = _allMedia.asStateFlow()

    val favoriteIds: StateFlow<Set<Long>> = favoriteDao.observeFavoriteIds()
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedIds: StateFlow<Set<Long>> = _selectedIds.asStateFlow()

    private val _activeFilter = MutableStateFlow(MediaFilter.ALL)
    val activeFilter: StateFlow<MediaFilter> = _activeFilter.asStateFlow()

    private val _sortOrder = MutableStateFlow(SortOrder.NEWEST)
    val sortOrder: StateFlow<SortOrder> = _sortOrder.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _gridColumns = MutableStateFlow(3)
    val gridColumns: StateFlow<Int> = _gridColumns.asStateFlow()

    private val _themeMode = MutableStateFlow(AppThemeMode.SYSTEM)
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    val albums: StateFlow<List<Album>> = _allMedia.map { items ->
        items.groupBy { it.bucketId }.map { (bucketId, list) ->
            val latest = list.maxByOrNull { it.dateModifiedSec } ?: list.first()
            Album(
                bucketId = bucketId,
                name = latest.bucketName,
                coverUri = latest.uri,
                count = list.size,
                latestDateModifiedSec = latest.dateModifiedSec
            )
        }.sortedByDescending { it.latestDateModifiedSec }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val filteredMedia: StateFlow<List<MediaItem>> = combine(
        _allMedia, favoriteIds, _activeFilter, _sortOrder, _searchQuery
    ) { media, favs, filter, sort, query ->
        media.filter { item ->
            val matchesFilter = when (filter) {
                MediaFilter.ALL -> true
                MediaFilter.PHOTOS -> !item.isVideo
                MediaFilter.VIDEOS -> item.isVideo
                MediaFilter.SCREENSHOTS -> item.isScreenshot
                MediaFilter.FAVORITES -> item.id in favs
            }
            val matchesQuery = query.isBlank() ||
                    item.displayName.contains(query, ignoreCase = true) ||
                    item.bucketName.contains(query, ignoreCase = true)
            matchesFilter && matchesQuery
        }.let { list ->
            when (sort) {
                SortOrder.NEWEST -> list.sortedByDescending { it.dateAddedSec }
                SortOrder.OLDEST -> list.sortedBy { it.dateAddedSec }
                SortOrder.NAME -> list.sortedBy { it.displayName.lowercase() }
                SortOrder.SIZE -> list.sortedByDescending { it.sizeBytes }
                SortOrder.DATE_MODIFIED -> list.sortedByDescending { it.dateModifiedSec }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            repository.observeMediaChanges().collect { refresh() }
        }
    }

    fun refresh() {
        viewModelScope.launch { _allMedia.value = repository.loadAllMedia() }
    }

    fun setFilter(filter: MediaFilter) { _activeFilter.value = filter }
    fun setSortOrder(order: SortOrder) { _sortOrder.value = order }
    fun setSearchQuery(q: String) { _searchQuery.value = q }
    fun setGridColumns(cols: Int) { _gridColumns.value = cols.coerceIn(2, 5) }
    fun setThemeMode(mode: AppThemeMode) { _themeMode.value = mode }

    fun toggleSelection(id: Long) {
        _selectedIds.update { if (id in it) it - id else it + id }
    }
    fun selectAll(ids: List<Long>) { _selectedIds.value = ids.toSet() }
    fun clearSelection() { _selectedIds.value = emptySet() }

    fun toggleFavorite(id: Long) {
        viewModelScope.launch {
            if (id in favoriteIds.value) favoriteDao.removeFavorite(id)
            else favoriteDao.addFavorite(FavoriteEntity(id))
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
