package com.auragallery.app

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.auragallery.app.data.model.MediaFilter
import com.auragallery.app.data.model.MediaItem
import com.auragallery.app.data.trash.TrashManager
import com.auragallery.app.ui.components.PermissionsGate
import com.auragallery.app.ui.screens.*
import com.auragallery.app.ui.state.GalleryViewModel
import com.auragallery.app.ui.theme.AuraGalleryTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: GalleryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val themeMode by vm.themeMode.collectAsState()
            val allItems by vm.filteredMedia.collectAsState()
            val selectedIds by vm.selectedIds.collectAsState()
            val selectedBucketId by vm.selectedBucketId.collectAsState()
            val activeSmartAlbum by vm.activeSmartAlbum.collectAsState()

            var tab by remember { mutableIntStateOf(0) }
            var viewingIndex by remember { mutableStateOf<Int?>(null) }
            var showSettings by remember { mutableStateOf(false) }
            var showRecentlyDeleted by remember { mutableStateOf(false) }
            var trashedItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
            var copyMoveDialog by remember { mutableStateOf<Pair<List<MediaItem>, Boolean>?>(null) }
            var targetFolderName by remember { mutableStateOf("PpsCopies") }

            fun refreshTrashed() {
                trashedItems = TrashManager.queryTrashedMedia(contentResolver)
            }

            LaunchedEffect(Unit) {
                refreshTrashed()
            }

            val trashLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartIntentSenderForResult()
            ) { result ->
                if (result.resultCode == Activity.RESULT_OK) {
                    vm.clearSelection()
                    vm.refresh()
                    refreshTrashed()
                }
            }

            val deleteForeverLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartIntentSenderForResult()
            ) { result ->
                if (result.resultCode == Activity.RESULT_OK) {
                    vm.clearSelection()
                    vm.refresh()
                    refreshTrashed()
                }
            }

            fun requestTrashDelete(targets: List<MediaItem>) {
                if (targets.isEmpty()) return
                val launched = TrashManager.launchTrashRequest(
                    activity = this@MainActivity,
                    items = targets,
                    trash = true,
                    launcher = trashLauncher
                )
                if (!launched) {
                    val pending = vm.repository.createDeleteRequest(targets.map { it.uri })
                    if (pending != null) {
                        deleteForeverLauncher.launch(
                            IntentSenderRequest.Builder(pending.intentSender).build()
                        )
                    }
                }
            }

            fun requestDeleteForever(targets: List<MediaItem>) {
                if (targets.isEmpty()) return
                val launched = TrashManager.deletePermanentlyIntentSender(
                    activity = this@MainActivity,
                    items = targets,
                    launcher = deleteForeverLauncher
                )
                if (!launched) {
                    val pending = vm.repository.createDeleteRequest(targets.map { it.uri })
                    if (pending != null) {
                        deleteForeverLauncher.launch(
                            IntentSenderRequest.Builder(pending.intentSender).build()
                        )
                    }
                }
            }

            // Step back through dialogs, trash view, selection, settings, album view, and tabs before exiting
            BackHandler(
                enabled = copyMoveDialog != null ||
                        showRecentlyDeleted ||
                        selectedIds.isNotEmpty() ||
                        showSettings ||
                        selectedBucketId != null ||
                        tab != 0
            ) {
                when {
                    copyMoveDialog != null -> copyMoveDialog = null
                    showRecentlyDeleted -> showRecentlyDeleted = false
                    selectedIds.isNotEmpty() -> vm.clearSelection()
                    showSettings -> showSettings = false
                    selectedBucketId != null -> {
                        vm.selectAlbum(null)
                        tab = 1 // Return to Albums tab
                    }
                    tab != 0 -> tab = 0
                }
            }

            AuraGalleryTheme(mode = themeMode) {
                PermissionsGate(
                    onGranted = {
                        vm.refresh()
                        refreshTrashed()
                    }
                ) {
                    when {
                        showSettings -> SettingsScreen(vm, onBack = { showSettings = false })
                        showRecentlyDeleted -> RecentlyDeletedScreen(
                            items = trashedItems,
                            onBack = { showRecentlyDeleted = false },
                            onRestore = { list ->
                                val launched = TrashManager.launchTrashRequest(
                                    activity = this@MainActivity,
                                    items = list,
                                    trash = false,
                                    launcher = trashLauncher
                                )
                                if (!launched) {
                                    refreshTrashed()
                                }
                            },
                            onDeleteForever = { list -> requestDeleteForever(list) }
                        )
                        viewingIndex != null -> MediaViewerScreen(
                            vm = vm,
                            items = allItems,
                            initialIndex = viewingIndex!!,
                            onBack = { viewingIndex = null },
                            onDelete = {
                                requestTrashDelete(listOf(it))
                                viewingIndex = null
                            }
                        )
                        else -> Scaffold(
                            bottomBar = {
                                NavigationBar {
                                    NavigationBarItem(
                                        selected = tab == 0 && selectedBucketId == null,
                                        onClick = { vm.selectAlbum(null); tab = 0 },
                                        icon = { Icon(Icons.Default.PhotoLibrary, "Photos") },
                                        label = { Text("Photos") }
                                    )
                                    NavigationBarItem(
                                        selected = tab == 1 || selectedBucketId != null,
                                        onClick = { vm.selectAlbum(null); tab = 1 },
                                        icon = { Icon(Icons.Default.Folder, "Albums") },
                                        label = { Text("Albums") }
                                    )
                                    NavigationBarItem(
                                        selected = tab == 2,
                                        onClick = { vm.selectAlbum(null); tab = 2 },
                                        icon = { Icon(Icons.Default.Explore, "Explore") },
                                        label = { Text("Explore") }
                                    )
                                }
                            }
                        ) { padding ->
                            Surface(Modifier.padding(padding)) {
                                when (tab) {
                                    0 -> PhotosScreen(
                                        vm = vm,
                                        onOpenMedia = { item ->
                                            viewingIndex = allItems.indexOfFirst { it.id == item.id }
                                                .takeIf { it >= 0 }
                                        },
                                        onOpenSettings = { showSettings = true },
                                        onDeleteItems = { requestTrashDelete(it) },
                                        onCopyOrMove = { items, isMove -> copyMoveDialog = items to isMove },
                                        onExitAlbum = if (selectedBucketId != null || activeSmartAlbum != null) {
                                            {
                                                vm.selectAlbum(null)
                                                vm.selectSmartAlbum(null)
                                                tab = 1
                                            }
                                        } else null
                                    )
                                    1 -> AlbumsScreen(
                                        vm = vm,
                                        trashedCount = trashedItems.size,
                                        onOpenAlbum = { bucketId ->
                                            vm.setFilter(MediaFilter.ALL)
                                            vm.selectAlbum(bucketId)
                                            tab = 0
                                        },
                                        onOpenFavorites = {
                                            vm.setFilter(MediaFilter.FAVORITES)
                                            tab = 0
                                        },
                                        onOpenVideos = {
                                            vm.setFilter(MediaFilter.VIDEOS)
                                            tab = 0
                                        },
                                        onOpenRecentlyDeleted = {
                                            refreshTrashed()
                                            showRecentlyDeleted = true
                                        }
                                    )
                                    2 -> ExploreScreen(
                                        vm = vm,
                                        onSelectFilter = { f ->
                                            vm.selectAlbum(null)
                                            vm.setFilter(f)
                                            tab = 0
                                        }
                                    )
                                }
                            }
                        }
                    }

                    copyMoveDialog?.let { (items, isMove) ->
                        AlertDialog(
                            onDismissRequest = { copyMoveDialog = null },
                            title = {
                                Text(if (isMove) "Move ${items.size} item(s)" else "Copy ${items.size} item(s)")
                            },
                            text = {
                                OutlinedTextField(
                                    value = targetFolderName,
                                    onValueChange = { targetFolderName = it },
                                    label = { Text("Destination folder name") },
                                    singleLine = true
                                )
                            },
                            confirmButton = {
                                Button(onClick = {
                                    copyMoveDialog = null
                                    lifecycleScope.launch {
                                        val res = vm.repository.copyMediaToFolder(items, targetFolderName)
                                        if (res.isSuccess) {
                                            vm.refresh()
                                            if (isMove) requestDeleteForever(items) else vm.clearSelection()
                                        }
                                    }
                                }) { Text(if (isMove) "Move" else "Copy") }
                            },
                            dismissButton = {
                                TextButton(onClick = { copyMoveDialog = null }) { Text("Cancel") }
                            }
                        )
                    }
                }
            }
        }
    }
}