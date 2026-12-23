package com.auragallery.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.auragallery.app.data.model.MediaFilter
import com.auragallery.app.ui.state.GalleryViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreScreen(vm: GalleryViewModel, onSelectFilter: (MediaFilter) -> Unit) {
    val media by vm.allMedia.collectAsState()
    val favs by vm.favoriteIds.collectAsState()

    val categories = listOf(
        Triple("Videos", Icons.Default.Videocam, media.count { it.isVideo } to MediaFilter.VIDEOS),
        Triple("Favorites", Icons.Default.Favorite, favs.size to MediaFilter.FAVORITES),
        Triple("Screenshots", Icons.Default.Screenshot, media.count { it.isScreenshot } to MediaFilter.SCREENSHOTS),
        Triple("Photos", Icons.Default.Photo, media.count { !it.isVideo } to MediaFilter.PHOTOS)
    )

    Scaffold(topBar = { TopAppBar(title = { Text("Explore") }) }) { padding ->
        Column(Modifier.padding(padding).padding(12.dp)) {
            categories.forEach { (title, icon, data) ->
                ListItem(
                    headlineContent = { Text(title) },
                    supportingContent = { Text("${data.first} items") },
                    leadingContent = { Icon(icon, title) },
                    modifier = Modifier.clickable { onSelectFilter(data.second) }
                )
                HorizontalDivider()
            }
        }
    }
}
