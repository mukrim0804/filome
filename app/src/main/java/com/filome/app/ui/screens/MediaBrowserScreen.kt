package com.filome.app.ui.screens

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filome.app.LocalPlayerActivity
import com.filome.app.R
import com.filome.app.storage.LibraryUiSnapshot
import com.filome.app.storage.SafMediaRepository
import com.filome.app.storage.SafRootRecord
import com.filome.app.ui.components.CalBadgePill
import com.filome.app.ui.components.CalCircularIconButton
import com.filome.app.ui.components.CalHairlineDivider
import com.filome.app.ui.components.CalIcons
import com.filome.app.ui.components.CalNavPillGroup
import com.filome.app.ui.components.CalPrimaryButton
import com.filome.app.ui.components.CalSecondaryButton
import com.filome.app.ui.settings.AppLanguage
import com.filome.app.ui.settings.LocalAppStrings
import com.filome.app.ui.theme.CalMediaColors
import com.filome.app.ui.theme.CalMediaTextStyles
import com.filome.app.ui.theme.LocalCalPalette
import com.filome.server.media.MediaFolderIndexer
import com.filome.server.media.NaturalSortComparator
import com.filome.server.model.MediaItem
import com.filome.server.playback.WatchProgressRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class BrowserViewMode { LIST, GRID }
enum class BrowserHierarchy { FOLDERS, ALL }
enum class BrowserSortBy(val label: String) {
    ORDER("Custom Order / Natural"),
    TITLE("Title"),
    DATE("Date"),
    SIZE("Size"),
    DURATION("Duration"),
}
enum class BrowserSortDir { ASC, DESC }
enum class WatchStatusFilter(val label: String) {
    ALL("All"),
    NEW("New"),
    WATCHING("Watching"),
    WATCHED("Watched"),
}

data class AndroidBrowserPrefs(
    val viewMode: BrowserViewMode = BrowserViewMode.LIST,
    val hierarchy: BrowserHierarchy = BrowserHierarchy.FOLDERS,
    val sortBy: BrowserSortBy = BrowserSortBy.ORDER,
    val sortDir: BrowserSortDir = BrowserSortDir.ASC,
    val showThumbnail: Boolean = true,
    val showDuration: Boolean = true,
    val showSize: Boolean = true,
    val showFormat: Boolean = true,
)

internal const val MOVIES_BUCKET_KEY = "__filome_movies__"

private fun parentFolderPath(path: String?): String? {
    if (path == null || path == MOVIES_BUCKET_KEY) return null
    val idx = path.lastIndexOf(" / ")
    return if (idx > 0) path.substring(0, idx) else null
}

private fun leafFolderName(path: String): String =
    if (path == MOVIES_BUCKET_KEY) "Movies & Videos" else path.substringAfterLast(" / ")

internal fun filterItemsForResumeContext(
    items: List<MediaItem>,
    movies: List<MediaItem>,
    selectedFolder: String?,
): List<MediaItem> = when (selectedFolder) {
    null -> items
    MOVIES_BUCKET_KEY -> movies
    else -> {
        val cleanSelected = MediaFolderIndexer.normalizeFolderPath(selectedFolder)
        if (cleanSelected == null) {
            items
        } else {
            items.filter { item ->
                val norm = MediaFolderIndexer.normalizeFolderPath(item.seriesName)
                norm == cleanSelected || norm?.startsWith("$cleanSelected / ") == true
            }
        }
    }
}

private data class FolderEntry(
    val fullPath: String,
    val displayName: String,
    val isMoviesBucket: Boolean,
    val items: List<MediaItem>,
    val subfolderCount: Int,
    val watchedCount: Int,
    val unwatchedCount: Int,
)

private sealed interface DirectoryMoveRequest {
    data class BatchVideos(val ids: List<String>) : DirectoryMoveRequest
    data class SingleVideo(
        val item: MediaItem,
        val editedTitle: String,
        val editedOrder: Int,
    ) : DirectoryMoveRequest
    data class MoveFolder(
        val folder: FolderEntry,
        val leafName: String,
    ) : DirectoryMoveRequest
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun MediaBrowserScreen(
    library: LibraryUiSnapshot,
    mediaRepository: SafMediaRepository,
    prefs: AndroidBrowserPrefs,
    onPrefsChange: (AndroidBrowserPrefs) -> Unit,
    onPlay: (MediaItem, List<String>) -> Unit,
    onOpenHistoryTab: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val palette = LocalCalPalette.current
    val s = LocalAppStrings.current
    val isId = s.language == AppLanguage.ID
    val uiScope = rememberCoroutineScope()

    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var statusFilter by remember { mutableStateOf(WatchStatusFilter.ALL) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showSourceSheet by remember { mutableStateOf(false) }
    var showCreateFolderSheet by remember { mutableStateOf(false) }
    var pendingScanTargetFolder by remember { mutableStateOf<String?>(null) }
    var showResetHistoryConfirm by remember { mutableStateOf(false) }
    var showRecentPopover by remember { mutableStateOf(false) }
    var inspectItem by remember { mutableStateOf<MediaItem?>(null) }
    var manageFolder by remember { mutableStateOf<FolderEntry?>(null) }
    var confirmBulkDelete by remember { mutableStateOf(false) }
    var directoryMoveRequest by remember { mutableStateOf<DirectoryMoveRequest?>(null) }
    var confirmRevokeRoot by remember { mutableStateOf<SafRootRecord?>(null) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val multiSelectActive = selectedIds.isNotEmpty()

    // Intercept Android hardware/gesture Back button to navigate up folder tree instead of closing the app
    BackHandler(enabled = multiSelectActive || searchOpen || selectedFolder != null) {
        when {
            multiSelectActive -> selectedIds = emptySet()
            searchOpen -> {
                searchQuery = ""
                searchOpen = false
            }
            selectedFolder != null -> selectedFolder = parentFolderPath(selectedFolder)
        }
    }

    val openFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        val targetFolder = pendingScanTargetFolder
        pendingScanTargetFolder = null
        if (treeUri != null) {
            uiScope.launch(Dispatchers.IO) { mediaRepository.addFolderTreeUri(treeUri, targetFolder) }
        }
    }

    val openMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val targetFolder = pendingScanTargetFolder
        pendingScanTargetFolder = null
        if (uri != null) {
            uiScope.launch(Dispatchers.IO) { mediaRepository.addDocumentUri(uri, targetFolder) }
        }
    }

    val query = searchQuery.trim().lowercase()

    // Collect every folder path (media + empty virtual folders) including intermediate parent folders
    val existingFolderNames = remember(library.items, library.virtualFolders) {
        val set = LinkedHashSet<String>()
        fun addWithAncestors(raw: String?) {
            val normalized = MediaFolderIndexer.normalizeFolderPath(raw) ?: return
            val parts = normalized.split(" / ")
            for (i in 1..parts.size) {
                set.add(parts.take(i).joinToString(" / "))
            }
        }
        library.items.forEach { addWithAncestors(it.seriesName) }
        library.virtualFolders.forEach { addWithAncestors(it) }
        set.sortedWith(NaturalSortComparator)
    }

    val isFilteredFlatMode = query.isNotBlank() ||
        statusFilter != WatchStatusFilter.ALL ||
        (selectedFolder == null && prefs.hierarchy == BrowserHierarchy.ALL)

    val childFolders = remember(library.items, library.movies, library.virtualFolders, library.progressMap, selectedFolder, isFilteredFlatMode) {
        if (isFilteredFlatMode || selectedFolder == MOVIES_BUCKET_KEY) {
            emptyList()
        } else {
            val grouped = LinkedHashMap<String, MutableList<MediaItem>>()
            val subNamesMap = LinkedHashMap<String, MutableSet<String>>()
            val prefix = selectedFolder?.let { "$it / " }

            fun registerPath(rawPath: String?, item: MediaItem?) {
                val norm = MediaFolderIndexer.normalizeFolderPath(rawPath) ?: return
                val remainder = when {
                    prefix == null -> norm
                    norm.startsWith(prefix) -> norm.removePrefix(prefix)
                    else -> return
                }
                val childSeg = remainder.substringBefore(" / ")
                val childFull = if (selectedFolder == null) childSeg else "$selectedFolder / $childSeg"
                val bucket = grouped.getOrPut(childFull) { mutableListOf() }
                if (item != null) bucket.add(item)
                val deeper = remainder.substringAfter(" / ", "")
                if (deeper.isNotEmpty()) {
                    subNamesMap.getOrPut(childFull) { LinkedHashSet() }.add(deeper.substringBefore(" / "))
                }
            }

            library.items.forEach { registerPath(it.seriesName, it) }
            library.virtualFolders.forEach { registerPath(it, null) }

            val list = grouped.entries
                .sortedWith { a, b -> NaturalSortComparator.compare(leafFolderName(a.key), leafFolderName(b.key)) }
                .map { (fullPath, items) ->
                    FolderEntry(
                        fullPath = fullPath,
                        displayName = leafFolderName(fullPath),
                        isMoviesBucket = false,
                        items = items,
                        subfolderCount = subNamesMap[fullPath]?.size ?: 0,
                        watchedCount = items.count { library.progressMap[it.id]?.completed == true },
                        unwatchedCount = items.count { !library.progressMap.containsKey(it.id) },
                    )
                }
                .toMutableList()

            if (selectedFolder == null && library.movies.isNotEmpty()) {
                list.add(
                    FolderEntry(
                        fullPath = MOVIES_BUCKET_KEY,
                        displayName = "Movies & Videos",
                        isMoviesBucket = true,
                        items = library.movies,
                        subfolderCount = 0,
                        watchedCount = library.movies.count { library.progressMap[it.id]?.completed == true },
                        unwatchedCount = library.movies.count { !library.progressMap.containsKey(it.id) },
                    ),
                )
            }
            list
        }
    }

    val activeFolderEntry = remember(selectedFolder, library.items, library.movies, existingFolderNames, library.progressMap, childFolders) {
        val cur = selectedFolder ?: return@remember null
        if (cur == MOVIES_BUCKET_KEY) {
            if (library.movies.isEmpty()) null
            else FolderEntry(
                fullPath = MOVIES_BUCKET_KEY,
                displayName = "Movies & Videos",
                isMoviesBucket = true,
                items = library.movies,
                subfolderCount = 0,
                watchedCount = library.movies.count { library.progressMap[it.id]?.completed == true },
                unwatchedCount = library.movies.count { !library.progressMap.containsKey(it.id) },
            )
        } else {
            val scoped = library.items.filter { item ->
                val norm = MediaFolderIndexer.normalizeFolderPath(item.seriesName)
                norm == cur || norm?.startsWith("$cur / ") == true
            }
            if (scoped.isEmpty() && cur !in existingFolderNames) null
            else FolderEntry(
                fullPath = cur,
                displayName = leafFolderName(cur),
                isMoviesBucket = false,
                items = scoped,
                subfolderCount = childFolders.size,
                watchedCount = scoped.count { library.progressMap[it.id]?.completed == true },
                unwatchedCount = scoped.count { !library.progressMap.containsKey(it.id) },
            )
        }
    }

    val visibleVideos = remember(library.items, library.movies, selectedFolder, query, statusFilter, prefs, library.progressMap, isFilteredFlatMode) {
        val base = when {
            selectedFolder == MOVIES_BUCKET_KEY -> library.movies
            selectedFolder == null && !isFilteredFlatMode -> emptyList()
            selectedFolder == null -> library.items
            isFilteredFlatMode -> library.items.filter { item ->
                val norm = MediaFolderIndexer.normalizeFolderPath(item.seriesName)
                norm == selectedFolder || norm?.startsWith("$selectedFolder / ") == true
            }
            else -> library.items.filter { item ->
                MediaFolderIndexer.normalizeFolderPath(item.seriesName) == selectedFolder
            }
        }
        val searchScoped = if (query.isBlank()) {
            base
        } else {
            base.filter {
                it.title.lowercase().contains(query) ||
                    (it.seriesName?.lowercase()?.contains(query) == true)
            }
        }
        val statusScoped = searchScoped.filter { item ->
            val p = library.progressMap[item.id]
            when (statusFilter) {
                WatchStatusFilter.ALL -> true
                WatchStatusFilter.NEW -> p == null
                WatchStatusFilter.WATCHING -> p != null && p.positionMs > 0L && !p.completed
                WatchStatusFilter.WATCHED -> p?.completed == true
            }
        }
        val comparator = when (prefs.sortBy) {
            BrowserSortBy.ORDER -> Comparator<MediaItem> { a, b ->
                val ord = a.sortOrder.compareTo(b.sortOrder)
                if (ord != 0) ord else NaturalSortComparator.compare(a.title, b.title)
            }
            BrowserSortBy.DATE -> compareBy<MediaItem> { it.lastModifiedMs }
            BrowserSortBy.SIZE -> compareBy { it.fileSize }
            BrowserSortBy.DURATION -> compareBy {
                library.progressMap[it.id]?.durationMs?.takeIf { d -> d > 0L } ?: it.durationMs
            }
            BrowserSortBy.TITLE -> Comparator { a, b -> NaturalSortComparator.compare(a.title, b.title) }
        }
        if (prefs.sortDir == BrowserSortDir.ASC) statusScoped.sortedWith(comparator)
        else statusScoped.sortedWith(comparator.reversed())
    }

    val recentVideos = remember(library.items, library.movies, library.progressMap, selectedFolder) {
        val scopedItems = filterItemsForResumeContext(
            items = library.items,
            movies = library.movies,
            selectedFolder = selectedFolder,
        )
        val byId = scopedItems.associateBy { it.id }
        library.progressMap.values
            .asSequence()
            .filter { it.positionMs > 0L && byId.containsKey(it.mediaId) }
            .sortedByDescending { it.updatedAt }
            .take(5)
            .map { byId[it.mediaId]!! to it }
            .toList()
    }
    val resumeCandidate = remember(recentVideos) {
        recentVideos.firstOrNull { !it.second.completed } ?: recentVideos.firstOrNull()
    }
    LaunchedEffect(selectedFolder) {
        showRecentPopover = false
    }

    Box(modifier = Modifier.fillMaxSize().background(palette.canvas)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top App Bar (56dp) OR Multi-Select Dark Inversion Bar (#101010)
            if (multiSelectActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .background(CalMediaColors.DarkCanvas)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CalCircularIconButton(
                            onClick = { selectedIds = emptySet() },
                            size = 34.dp,
                            containerColor = CalMediaColors.DarkSurfaceCard,
                            borderColor = CalMediaColors.PlayerHairline,
                        ) {
                            Icon(CalIcons.Close, contentDescription = "Clear selection", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                        Text(
                            text = "${selectedIds.size}",
                            style = CalMediaTextStyles.TitleSm,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Surface(
                            onClick = {
                                selectedIds = if (selectedIds.size == visibleVideos.size) emptySet()
                                else visibleVideos.map { it.id }.toSet()
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = Color.Transparent,
                            modifier = Modifier.height(34.dp),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (selectedIds.size == visibleVideos.size) s.clearSelection else s.selectAll,
                                    color = Color(0xFFD4D4D8),
                                    style = CalMediaTextStyles.Caption,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            onClick = {
                                directoryMoveRequest = DirectoryMoveRequest.BatchVideos(selectedIds.toList())
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = CalMediaColors.DarkSurfaceCard,
                            border = BorderStroke(1.dp, Color(0x33FFFFFF)),
                            modifier = Modifier.height(34.dp),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = s.move,
                                    style = CalMediaTextStyles.Caption,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        Surface(
                            onClick = { confirmBulkDelete = true },
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0x2EEF4444),
                            border = BorderStroke(1.dp, Color(0x77EF4444)),
                            modifier = Modifier.height(34.dp),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = s.remove,
                                    style = CalMediaTextStyles.Caption,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFFCA5A5),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        Surface(
                            onClick = {
                                val queue = visibleVideos.filter { it.id in selectedIds }
                                selectedIds = emptySet()
                                if (queue.isNotEmpty()) {
                                    onPlay(queue.first(), queue.map { it.id })
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = Color.White,
                            modifier = Modifier.height(34.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(CalIcons.Play, contentDescription = null, tint = Color(0xFF111111), modifier = Modifier.size(13.dp))
                                Text(
                                    text = s.play,
                                    style = CalMediaTextStyles.Caption,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF111111),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .background(palette.canvas)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (selectedFolder != null) {
                        CalCircularIconButton(onClick = { selectedFolder = parentFolderPath(selectedFolder) }) {
                            Icon(CalIcons.Back, contentDescription = "Back", tint = palette.ink, modifier = Modifier.size(18.dp))
                        }
                    }

                    if (searchOpen) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.surfaceCard)
                                .border(1.dp, palette.hairline, RoundedCornerShape(8.dp))
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(CalIcons.Search, contentDescription = null, tint = palette.muted, modifier = Modifier.size(16.dp))
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = CalMediaTextStyles.BodyMd.copy(color = palette.ink),
                                cursorBrush = SolidColor(palette.ink),
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner ->
                                    if (searchQuery.isEmpty()) {
                                        Text(s.searchPlaceholder, style = CalMediaTextStyles.BodySm, color = palette.mutedSoft)
                                    }
                                    inner()
                                },
                            )
                        }
                        CalCircularIconButton(
                            onClick = {
                                searchQuery = ""
                                searchOpen = false
                            },
                        ) {
                            Icon(CalIcons.Close, contentDescription = "Close search", tint = palette.ink, modifier = Modifier.size(16.dp))
                        }
                    } else {
                        Column(modifier = Modifier.weight(1f)) {
                            if (selectedFolder == null) {
                                Image(
                                    painter = painterResource(
                                        id = if (palette.isDark) {
                                            R.drawable.ic_filome_lockup_dark
                                        } else {
                                            R.drawable.ic_filome_lockup_light
                                        },
                                    ),
                                    contentDescription = "FILOME",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.height(36.dp),
                                )
                            } else {
                                Text(
                                    text = leafFolderName(selectedFolder!!),
                                    style = CalMediaTextStyles.TitleLg,
                                    color = palette.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val ancestorPath = parentFolderPath(selectedFolder)
                                if (ancestorPath != null) {
                                    Text(
                                        text = ancestorPath,
                                        style = CalMediaTextStyles.Micro,
                                        color = palette.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        CalCircularIconButton(onClick = { searchOpen = true }) {
                            Icon(CalIcons.Search, contentDescription = "Search", tint = palette.ink, modifier = Modifier.size(17.dp))
                        }
                        CalCircularIconButton(onClick = { showSourceSheet = true }) {
                            Icon(CalIcons.Plus, contentDescription = "Add folder or file", tint = palette.ink, modifier = Modifier.size(17.dp))
                        }
                        // Top-Right Overflow Menu (⋮) per PRD Section 3
                        Box {
                            CalCircularIconButton(onClick = { showOverflowMenu = true }) {
                                Icon(CalIcons.MoreVert, contentDescription = "More options", tint = palette.ink, modifier = Modifier.size(17.dp))
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false },
                                containerColor = palette.surfaceElevated,
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (selectedFolder != null && selectedFolder != MOVIES_BUCKET_KEY) {
                                                s.createEmptySubfolder
                                            } else {
                                                s.createEmptyFolder
                                            },
                                            style = CalMediaTextStyles.BodySm,
                                            color = palette.ink,
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        showCreateFolderSheet = true
                                    },
                                )
                                if (activeFolderEntry != null) {
                                    DropdownMenuItem(
                                        text = { Text(s.renameOrRemoveFolder, style = CalMediaTextStyles.BodySm, color = palette.ink) },
                                        onClick = {
                                            showOverflowMenu = false
                                            manageFolder = activeFolderEntry
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(s.viewSortOptions, style = CalMediaTextStyles.BodySm, color = palette.ink) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showSortSheet = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(s.manageSources, style = CalMediaTextStyles.BodySm, color = palette.ink) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showSourceSheet = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(s.rescanLibrary, style = CalMediaTextStyles.BodySm, color = palette.ink) },
                                    enabled = !library.isScanning && library.rootCount > 0,
                                    onClick = {
                                        showOverflowMenu = false
                                        uiScope.launch(Dispatchers.IO) { mediaRepository.rescanAllRoots() }
                                    },
                                )
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(CalIcons.Settings, contentDescription = null, tint = palette.ink, modifier = Modifier.size(16.dp))
                                    },
                                    text = { Text(s.settings, style = CalMediaTextStyles.BodySm, fontWeight = FontWeight.Medium, color = palette.ink) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenSettings()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(s.resetWatchHistory, style = CalMediaTextStyles.BodySm, color = CalMediaColors.Error) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showResetHistoryConfirm = true
                                    },
                                )
                            }
                        }
                    }
                }
            }

            CalHairlineDivider(soft = true)

            // Sub-Header Utility Strip — Folders|All + List|Grid
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selectedFolder == null) {
                    CalNavPillGroup(
                        options = listOf(
                            BrowserHierarchy.FOLDERS to s.folders,
                            BrowserHierarchy.ALL to s.allVideos,
                        ),
                        selected = prefs.hierarchy,
                        onSelect = { onPrefsChange(prefs.copy(hierarchy = it)) },
                    )
                } else {
                    Text(
                        text = buildString {
                            if (childFolders.isNotEmpty()) append("${childFolders.size} ${if (isId) "folder" else "folders"}")
                            if (childFolders.isNotEmpty() && visibleVideos.isNotEmpty()) append(" · ")
                            if (visibleVideos.isNotEmpty() || childFolders.isEmpty()) append("${visibleVideos.size} ${if (isId) "video" else "videos"}")
                        },
                        style = CalMediaTextStyles.MonoTime,
                        color = palette.muted,
                    )
                }

                CalNavPillGroup(
                    options = listOf(
                        BrowserViewMode.LIST to s.list,
                        BrowserViewMode.GRID to s.grid,
                    ),
                    selected = prefs.viewMode,
                    onSelect = { onPrefsChange(prefs.copy(viewMode = it)) },
                )
            }

            // Watch Status Filter Strip (All | New | Watching | Watched)
            if (library.totalMedia > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CalNavPillGroup(
                        options = listOf(
                            WatchStatusFilter.ALL to s.filterAll,
                            WatchStatusFilter.NEW to s.filterNew,
                            WatchStatusFilter.WATCHING to s.filterWatching,
                            WatchStatusFilter.WATCHED to s.filterWatched,
                        ),
                        selected = statusFilter,
                        onSelect = { statusFilter = it },
                    )
                }
            }

            CalHairlineDivider(soft = true)

            // Main Content Area
            if (library.totalMedia == 0 && library.virtualFolders.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.surfaceSoft,
                        border = BorderStroke(1.dp, palette.hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.surfaceCard)
                                    .border(1.dp, palette.hairline, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(CalIcons.Folder, contentDescription = null, tint = palette.ink, modifier = Modifier.size(24.dp))
                            }
                            Text(s.emptyLibraryTitle, style = CalMediaTextStyles.TitleMd, color = palette.ink)
                            Text(
                                text = s.emptyLibraryDesc,
                                style = CalMediaTextStyles.BodySm,
                                color = palette.muted,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CalPrimaryButton(
                                    text = if (isId) "+ Pindai Folder" else "+ Scan Folder",
                                    onClick = {
                                        pendingScanTargetFolder = null
                                        openFolderLauncher.launch(null)
                                    },
                                )
                                CalSecondaryButton(
                                    text = "+ File",
                                    onClick = {
                                        pendingScanTargetFolder = null
                                        openMediaLauncher.launch(arrayOf("video/*", "audio/*"))
                                    },
                                )
                            }
                            CalSecondaryButton(
                                text = s.createEmptyFolder,
                                onClick = { showCreateFolderSheet = true },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            } else if (childFolders.isEmpty() && visibleVideos.isEmpty()) {
                val activeTarget = selectedFolder?.takeIf { it != MOVIES_BUCKET_KEY }
                if (activeTarget != null && !isFilteredFlatMode) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.surfaceSoft,
                            border = BorderStroke(1.dp, palette.hairline),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(palette.surfaceCard)
                                        .border(1.dp, palette.hairline, RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(CalIcons.Folder, contentDescription = null, tint = palette.ink, modifier = Modifier.size(22.dp))
                                }
                                Text(s.emptyFolderTitle, style = CalMediaTextStyles.TitleMd, color = palette.ink)
                                CalBadgePill(text = activeTarget, mono = true)
                                Text(
                                    text = s.emptyFolderDesc,
                                    style = CalMediaTextStyles.BodySm,
                                    color = palette.muted,
                                    textAlign = TextAlign.Center,
                                )
                                CalPrimaryButton(
                                    text = s.scanFolderHere,
                                    enabled = !library.isScanning,
                                    onClick = {
                                        pendingScanTargetFolder = activeTarget
                                        openFolderLauncher.launch(null)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CalSecondaryButton(
                                        text = if (isId) "+ Subfolder" else "+ Subfolder",
                                        onClick = { showCreateFolderSheet = true },
                                        modifier = Modifier.weight(1f),
                                    )
                                    CalSecondaryButton(
                                        text = s.addFileHere,
                                        enabled = !library.isScanning,
                                        onClick = {
                                            pendingScanTargetFolder = activeTarget
                                            openMediaLauncher.launch(arrayOf("video/*", "audio/*"))
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(s.noMatchingVideos, style = CalMediaTextStyles.BodyMd, color = palette.muted)
                    }
                }
            } else if (prefs.viewMode == BrowserViewMode.LIST) {
                val queueIds = remember(visibleVideos) { visibleVideos.map { it.id } }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 88.dp),
                ) {
                    items(childFolders, key = { "folder:${it.fullPath}" }) { folder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = { selectedFolder = folder.fullPath },
                                    onLongClick = { manageFolder = folder },
                                )
                                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(modifier = Modifier.size(48.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(palette.surfaceCard)
                                        .border(1.dp, palette.hairline, RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(CalIcons.Folder, contentDescription = null, tint = palette.ink, modifier = Modifier.size(22.dp))
                                }
                                if (folder.unwatchedCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .align(Alignment.TopEnd)
                                            .clip(CircleShape)
                                            .background(CalMediaColors.Error),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = folder.displayName,
                                        style = CalMediaTextStyles.TitleSm,
                                        color = palette.ink,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (folder.unwatchedCount > 0) {
                                        CalBadgePill(
                                            text = "${folder.unwatchedCount} NEW",
                                            containerColor = Color(0x1FEF4444),
                                            contentColor = CalMediaColors.Error,
                                        )
                                    }
                                }
                                Text(
                                    text = buildString {
                                        if (folder.subfolderCount > 0) append("${folder.subfolderCount} folders · ")
                                        append("${folder.items.size} videos · ${folder.watchedCount} watched")
                                    },
                                    style = CalMediaTextStyles.BodySm,
                                    color = palette.muted,
                                )
                            }
                            CalCircularIconButton(
                                onClick = { manageFolder = folder },
                                containerColor = Color.Transparent,
                                borderColor = Color.Transparent,
                            ) {
                                Icon(CalIcons.MoreVert, contentDescription = "Manage folder", tint = palette.muted, modifier = Modifier.size(18.dp))
                            }
                        }
                        CalHairlineDivider(soft = true)
                    }

                    items(visibleVideos, key = { it.id }) { item ->
                        val prog = library.progressMap[item.id]
                        val isSelected = item.id in selectedIds
                        VideoListRow(
                            item = item,
                            progress = prog,
                            mediaRepository = mediaRepository,
                            prefs = prefs,
                            multiSelectActive = multiSelectActive,
                            selected = isSelected,
                            onClick = {
                                if (multiSelectActive) {
                                    selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                } else {
                                    onPlay(item, queueIds)
                                }
                            },
                            onLongClick = {
                                selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                            },
                            onMoreClick = { inspectItem = item },
                        )
                        CalHairlineDivider(soft = true)
                    }
                }
            } else {
                val queueIds = remember(visibleVideos) { visibleVideos.map { it.id } }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 88.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(childFolders, key = { "folder:${it.fullPath}" }) { folder ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.surfaceCard,
                            border = BorderStroke(1.dp, palette.hairline),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .combinedClickable(
                                    onClick = { selectedFolder = folder.fullPath },
                                    onLongClick = { manageFolder = folder },
                                ),
                        ) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .clickable { manageFolder = folder },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(CalIcons.MoreVert, contentDescription = "Manage folder", tint = palette.muted, modifier = Modifier.size(16.dp))
                                }
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(modifier = Modifier.size(56.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(palette.canvas)
                                                .border(1.dp, palette.hairline, RoundedCornerShape(12.dp)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(CalIcons.Folder, contentDescription = null, tint = palette.ink, modifier = Modifier.size(26.dp))
                                        }
                                        if (folder.unwatchedCount > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .size(9.dp)
                                                    .align(Alignment.TopEnd)
                                                    .clip(CircleShape)
                                                    .background(CalMediaColors.Error),
                                            )
                                        }
                                    }
                                    Text(
                                        text = folder.displayName,
                                        style = CalMediaTextStyles.TitleSm,
                                        color = palette.ink,
                                        maxLines = 2,
                                        minLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        text = if (folder.subfolderCount > 0) {
                                            "${folder.subfolderCount} folders · ${folder.items.size} videos"
                                        } else {
                                            "${folder.items.size} videos"
                                        },
                                        style = CalMediaTextStyles.MonoTime,
                                        color = palette.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    items(visibleVideos, key = { it.id }) { item ->
                        val prog = library.progressMap[item.id]
                        val isSelected = item.id in selectedIds
                        VideoGridCard(
                            item = item,
                            progress = prog,
                            mediaRepository = mediaRepository,
                            prefs = prefs,
                            multiSelectActive = multiSelectActive,
                            selected = isSelected,
                            onClick = {
                                if (multiSelectActive) {
                                    selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                } else {
                                    onPlay(item, queueIds)
                                }
                            },
                            onLongClick = {
                                selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                            },
                            onMoreClick = { inspectItem = item },
                        )
                    }
                }
            }
        }

        // Quick-Resume FAB (52dp circular monochrome primary) + Long-Press Recent Popover
        if (resumeCandidate != null && !multiSelectActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp),
            ) {
                if (showRecentPopover) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(1.dp, palette.hairline),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(bottom = 64.dp)
                            .width(280.dp),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val popoverTitle = when (selectedFolder) {
                                    null -> "Recent Videos"
                                    MOVIES_BUCKET_KEY -> "Recent · Movies"
                                    else -> "Recent · ${leafFolderName(selectedFolder!!)}"
                                }
                                Text(
                                    text = popoverTitle,
                                    style = CalMediaTextStyles.Caption,
                                    color = palette.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                )
                                Text(
                                    text = "View all",
                                    style = CalMediaTextStyles.Caption,
                                    color = CalMediaColors.BrandAccent,
                                    modifier = Modifier.clickable {
                                        showRecentPopover = false
                                        onOpenHistoryTab()
                                    },
                                )
                            }
                            CalHairlineDivider(soft = true)
                            recentVideos.forEach { (item, prog) ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            showRecentPopover = false
                                            val siblings = item.seriesName?.let { sn ->
                                                val norm = MediaFolderIndexer.normalizeFolderPath(sn)
                                                library.series.firstOrNull {
                                                    MediaFolderIndexer.normalizeFolderPath(it.name) == norm
                                                }?.episodes?.map { it.id }
                                            } ?: listOf(item.id)
                                            onPlay(item, siblings)
                                        }
                                        .padding(horizontal = 6.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(CalIcons.Play, contentDescription = null, tint = palette.ink, modifier = Modifier.size(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.title, style = CalMediaTextStyles.Caption, color = palette.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            text = if (prog.completed) "Watched" else "Resume ${LocalPlayerActivity.formatDuration(prog.positionMs)}",
                                            style = CalMediaTextStyles.MonoTime,
                                            color = palette.muted,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .align(Alignment.BottomEnd)
                        .clip(CircleShape)
                        .background(palette.primary)
                        .combinedClickable(
                            onClick = {
                                showRecentPopover = false
                                val target = resumeCandidate.first
                                val siblings = target.seriesName?.let { sn ->
                                    val norm = MediaFolderIndexer.normalizeFolderPath(sn)
                                    library.series.firstOrNull {
                                        MediaFolderIndexer.normalizeFolderPath(it.name) == norm
                                    }?.episodes?.map { it.id }
                                } ?: listOf(target.id)
                                onPlay(target, siblings)
                            },
                            onLongClick = { showRecentPopover = !showRecentPopover },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(CalIcons.Play, contentDescription = "Resume last video", tint = palette.onPrimary, modifier = Modifier.size(22.dp))
                }
            }
        }
    }

    // Reset All Watch History Confirmation Dialog
    if (showResetHistoryConfirm) {
        AlertDialog(
            onDismissRequest = { showResetHistoryConfirm = false },
            containerColor = palette.surfaceElevated,
            title = { Text(s.resetHistoryTitle, style = CalMediaTextStyles.TitleMd, color = palette.ink) },
            text = {
                Text(
                    text = s.resetHistoryBody,
                    style = CalMediaTextStyles.BodySm,
                    color = palette.body,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetHistoryConfirm = false
                        uiScope.launch(Dispatchers.IO) { mediaRepository.resetAllWatchHistory() }
                    },
                ) {
                    Text(s.resetAllAction, color = CalMediaColors.Error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetHistoryConfirm = false }) {
                    Text(s.cancel, color = palette.ink)
                }
            },
        )
    }

    // View & Sort Options Sheet
    if (showSortSheet) {
        var draft by remember(prefs) { mutableStateOf(prefs) }
        val sortSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSortSheet = false },
            sheetState = sortSheetState,
            containerColor = palette.surfaceElevated,
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("View & Sort Options", style = CalMediaTextStyles.TitleLg, color = palette.ink)

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CalNavPillGroup(
                        options = listOf(BrowserViewMode.LIST to "List", BrowserViewMode.GRID to "Grid"),
                        selected = draft.viewMode,
                        onSelect = { draft = draft.copy(viewMode = it) },
                    )
                    CalNavPillGroup(
                        options = listOf(BrowserHierarchy.FOLDERS to "Folders", BrowserHierarchy.ALL to "All Files"),
                        selected = draft.hierarchy,
                        onSelect = { draft = draft.copy(hierarchy = it) },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Sort by", style = CalMediaTextStyles.Caption, color = palette.muted)
                    CalNavPillGroup(
                        options = listOf(BrowserSortDir.ASC to "Asc", BrowserSortDir.DESC to "Desc"),
                        selected = draft.sortDir,
                        onSelect = { draft = draft.copy(sortDir = it) },
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BrowserSortBy.entries.forEach { criterion ->
                        val active = draft.sortBy == criterion
                        Surface(
                            onClick = { draft = draft.copy(sortBy = criterion) },
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) palette.surfaceCard else palette.canvas,
                            border = BorderStroke(1.dp, if (active) palette.primary else palette.hairline),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = criterion.label,
                                    style = CalMediaTextStyles.BodyMd,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    color = palette.ink,
                                )
                                if (active) {
                                    Icon(CalIcons.Check, contentDescription = null, tint = palette.ink, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }

                Text("Metadata fields", style = CalMediaTextStyles.Caption, color = palette.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Triple("Thumbnail", draft.showThumbnail) { draft = draft.copy(showThumbnail = !draft.showThumbnail) },
                        Triple("Duration", draft.showDuration) { draft = draft.copy(showDuration = !draft.showDuration) },
                        Triple("Size", draft.showSize) { draft = draft.copy(showSize = !draft.showSize) },
                        Triple("Format", draft.showFormat) { draft = draft.copy(showFormat = !draft.showFormat) },
                    ).forEach { (label, active, toggle) ->
                        Surface(
                            onClick = toggle,
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) palette.primary else palette.surfaceCard,
                            border = BorderStroke(1.dp, if (active) palette.primary else palette.hairline),
                        ) {
                            Text(
                                text = label,
                                style = CalMediaTextStyles.Caption,
                                color = if (active) palette.onPrimary else palette.ink,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            )
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CalSecondaryButton(
                        text = "Cancel",
                        onClick = { showSortSheet = false },
                        modifier = Modifier.weight(1f),
                    )
                    CalPrimaryButton(
                        text = "Apply",
                        onClick = {
                            onPrefsChange(draft)
                            showSortSheet = false
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    // Bulk Remove Selected Videos Confirmation Dialog
    if (confirmBulkDelete && selectedIds.isNotEmpty()) {
        val count = selectedIds.size
        AlertDialog(
            onDismissRequest = { confirmBulkDelete = false },
            containerColor = palette.surfaceElevated,
            title = { Text("Hapus $count Video dari FILOME?", style = CalMediaTextStyles.TitleMd, color = palette.ink) },
            text = {
                Text(
                    text = "Video yang dipilih hanya dihapus dari daftar & akses FILOME. File asli di penyimpanan HP tetap aman dan tidak dihapus.",
                    style = CalMediaTextStyles.BodySm,
                    color = palette.body,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val ids = selectedIds.toList()
                        confirmBulkDelete = false
                        selectedIds = emptySet()
                        uiScope.launch(Dispatchers.IO) { mediaRepository.deleteMediaBatch(ids) }
                    },
                ) {
                    Text("Hapus dari FILOME", color = CalMediaColors.Error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmBulkDelete = false }) {
                    Text("Cancel", color = palette.ink)
                }
            },
        )
    }

    // Revoke SAF Root Access Confirmation Dialog
    confirmRevokeRoot?.let { root ->
        AlertDialog(
            onDismissRequest = { confirmRevokeRoot = null },
            containerColor = palette.surfaceElevated,
            title = { Text("Cabut Akses dari FILOME?", style = CalMediaTextStyles.TitleMd, color = palette.ink) },
            text = {
                Text(
                    text = "Hapus \"${root.displayName}\" dari daftar & cabut izin baca FILOME? Folder dan file asli di penyimpanan HP tetap aman.",
                    style = CalMediaTextStyles.BodySm,
                    color = palette.body,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val targetUri = root.uri
                        confirmRevokeRoot = null
                        selectedFolder = null
                        uiScope.launch(Dispatchers.IO) { mediaRepository.removeSafRoot(targetUri) }
                    },
                ) {
                    Text("Cabut Akses", color = CalMediaColors.Error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRevokeRoot = null }) {
                    Text("Cancel", color = palette.ink)
                }
            },
        )
    }

    // SAF Library Source Sheet (+ Create Empty Folder / + Scan Into Current or Root / + File / Rescan / Manage SAF Roots)
    if (showSourceSheet) {
        val currentTarget = selectedFolder?.takeIf { it != MOVIES_BUCKET_KEY }
        val sourceSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSourceSheet = false },
            sheetState = sourceSheetState,
            containerColor = palette.surfaceElevated,
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Tambah Folder & Media", style = CalMediaTextStyles.TitleLg, color = palette.ink)
                    Text(
                        text = "${library.rootCount} sumber SAF · ${library.totalMedia} video terindeks.",
                        style = CalMediaTextStyles.BodySm,
                        color = palette.muted,
                    )
                    if (currentTarget != null) {
                        CalBadgePill(text = "Lokasi aktif: $currentTarget", mono = true)
                    }
                }

                CalSheetSectionCard(
                    title = "FOLDER VIRTUAL FILOME",
                    subtitle = "Buat folder kosong bertingkat (mis. Seri → Season 1) tanpa mengubah penyimpanan HP.",
                ) {
                    CalSecondaryButton(
                        text = if (currentTarget != null) {
                            "+ Buat Subfolder Kosong di Sini"
                        } else {
                            "+ Buat Folder Kosong di FILOME"
                        },
                        onClick = {
                            showSourceSheet = false
                            showCreateFolderSheet = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                CalSheetSectionCard(
                    title = if (currentTarget != null) "SCAN LANGSUNG MASUK KE FOLDER INI" else "SCAN DARI PENYIMPANAN HP (SAF)",
                ) {
                    CalPrimaryButton(
                        text = if (currentTarget != null) {
                            "+ Scan Folder HP Masuk ke Sini"
                        } else {
                            "+ Scan Folder HP (Movies / Series)"
                        },
                        enabled = !library.isScanning,
                        onClick = {
                            showSourceSheet = false
                            pendingScanTargetFolder = currentTarget
                            openFolderLauncher.launch(null)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    CalSecondaryButton(
                        text = if (currentTarget != null) {
                            "+ Tambah File Video ke Sini"
                        } else {
                            "+ Tambah File Video Tunggal"
                        },
                        enabled = !library.isScanning,
                        onClick = {
                            showSourceSheet = false
                            pendingScanTargetFolder = currentTarget
                            openMediaLauncher.launch(arrayOf("video/*", "audio/*"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    CalSecondaryButton(
                        text = if (library.isScanning) "Scanning..." else "Rescan Indexed Folders",
                        enabled = !library.isScanning && library.rootCount > 0,
                        onClick = {
                            showSourceSheet = false
                            uiScope.launch(Dispatchers.IO) { mediaRepository.rescanAllRoots() }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (library.roots.isNotEmpty()) {
                    CalHairlineDivider(soft = true)
                    Text("Akses Folder / File di FILOME", style = CalMediaTextStyles.Caption, color = palette.muted)
                    Text(
                        text = "Menghapus di sini hanya mencabut akses FILOME. File asli di HP tetap aman.",
                        style = CalMediaTextStyles.BodySm,
                        color = palette.muted,
                    )
                    library.roots.forEach { root ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.surfaceCard,
                            border = BorderStroke(1.dp, palette.hairline),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(CalIcons.Folder, contentDescription = null, tint = palette.ink, modifier = Modifier.size(18.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = root.displayName,
                                        style = CalMediaTextStyles.TitleSm,
                                        color = palette.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (root.kind == "tree") "Folder SAF" else "Single File SAF",
                                        style = CalMediaTextStyles.Caption,
                                        color = palette.muted,
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        showSourceSheet = false
                                        confirmRevokeRoot = root
                                    },
                                ) {
                                    Text("Cabut", color = CalMediaColors.Error, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Create Empty Virtual Folder Sheet (Supports Root & Nested Subfolders)
    if (showCreateFolderSheet) {
        val defaultParent = selectedFolder?.takeIf { it != MOVIES_BUCKET_KEY }.orEmpty()
        var newName by remember(showCreateFolderSheet) { mutableStateOf("") }
        var parentPath by remember(showCreateFolderSheet) { mutableStateOf(defaultParent) }

        val previewPath = remember(newName, parentPath) {
            val cleanLeaf = MediaFolderIndexer.normalizeFolderPath(newName).orEmpty()
            val cleanParent = MediaFolderIndexer.normalizeFolderPath(parentPath).orEmpty()
            when {
                cleanLeaf.isEmpty() -> ""
                cleanParent.isEmpty() -> cleanLeaf
                else -> MediaFolderIndexer.normalizeFolderPath("$cleanParent / $cleanLeaf").orEmpty()
            }
        }

        val createFolderSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCreateFolderSheet = false },
            sheetState = createFolderSheetState,
            containerColor = palette.surfaceElevated,
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Buat Folder Kosong", style = CalMediaTextStyles.TitleLg, color = palette.ink)
                    Text(
                        text = "Folder hanya dibuat di FILOME. Anda bisa membuat subfolder lagi di dalamnya lalu langsung scan video masuk ke sana.",
                        style = CalMediaTextStyles.Caption,
                        color = palette.muted,
                    )
                }

                CalSheetSectionCard(title = "NAMA FOLDER BARU") {
                    CalSheetTextField(
                        value = newName,
                        onValueChange = { newName = it.take(100) },
                        placeholder = if (parentPath.isNotEmpty()) "Misal: Season 1" else "Misal: Documentary Series",
                    )
                }

                CalSheetSectionCard(
                    title = "LOKASI INDUK",
                    subtitle = "Pilih Utama (Root) atau masukkan ke dalam folder yang sudah ada.",
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CalFolderChoiceChip(
                            label = "Utama (Root)",
                            selected = parentPath.trim().isEmpty(),
                            onClick = { parentPath = "" },
                        )
                        existingFolderNames.forEach { fname ->
                            CalFolderChoiceChip(
                                label = fname,
                                selected = MediaFolderIndexer.normalizeFolderPath(parentPath) == fname,
                                onClick = { parentPath = fname },
                            )
                        }
                    }
                    if (previewPath.isNotEmpty()) {
                        CalBadgePill(text = "Lokasi: $previewPath", mono = true)
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CalSecondaryButton(
                        text = "Batal",
                        onClick = { showCreateFolderSheet = false },
                        modifier = Modifier.weight(1f),
                    )
                    CalPrimaryButton(
                        text = "Buat & Buka",
                        enabled = previewPath.isNotEmpty(),
                        onClick = {
                            val target = previewPath
                            showCreateFolderSheet = false
                            selectedFolder = target
                            uiScope.launch(Dispatchers.IO) { mediaRepository.createFolder(target) }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    // Manage Folder Bottom Sheet (Virtual Rename + Interactive Directory Move + Remove from FILOME Access)
    manageFolder?.let { folder ->
        val currentParent = remember(folder.fullPath, folder.isMoviesBucket) {
            if (folder.isMoviesBucket) null else parentFolderPath(folder.fullPath)
        }
        var leafName by remember(folder.fullPath, folder.isMoviesBucket) { mutableStateOf(folder.displayName) }
        var confirmDeleteFolder by remember(folder.fullPath, folder.isMoviesBucket) { mutableStateOf(false) }

        val computedRenamePath = remember(leafName, currentParent) {
            val cleanLeaf = MediaFolderIndexer.normalizeFolderPath(leafName).orEmpty()
            when {
                cleanLeaf.isEmpty() -> ""
                currentParent == null -> cleanLeaf
                else -> MediaFolderIndexer.normalizeFolderPath("$currentParent / $cleanLeaf").orEmpty()
            }
        }
        val canSaveRename = computedRenamePath.isNotEmpty() &&
            (folder.isMoviesBucket || computedRenamePath != folder.fullPath)

        val manageFolderSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { manageFolder = null },
            sheetState = manageFolderSheetState,
            containerColor = palette.surfaceElevated,
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(s.manageFolder, style = CalMediaTextStyles.TitleLg, color = palette.ink)
                    Text(
                        text = if (isId) {
                            "${folder.items.size} video · Perubahan hanya di FILOME, folder asli di HP tetap utuh."
                        } else {
                            "${folder.items.size} videos · Changes apply only in FILOME, real phone folders stay intact."
                        },
                        style = CalMediaTextStyles.Caption,
                        color = palette.muted,
                    )
                }

                CalSheetSectionCard(title = if (isId) "NAMA FOLDER" else "FOLDER NAME") {
                    CalSheetTextField(
                        value = leafName,
                        onValueChange = { leafName = it.take(100) },
                        placeholder = if (isId) "Misal: Season 1" else "e.g., Season 1",
                    )
                    CalPrimaryButton(
                        text = s.saveFolderChanges,
                        enabled = canSaveRename,
                        onClick = {
                            val targetPath = computedRenamePath
                            val oldFull = folder.fullPath
                            val isMovies = folder.isMoviesBucket
                            manageFolder = null
                            if (selectedFolder == oldFull) {
                                selectedFolder = targetPath
                            } else if (!isMovies && selectedFolder?.startsWith("$oldFull / ") == true) {
                                selectedFolder = targetPath + selectedFolder!!.removePrefix(oldFull)
                            }
                            uiScope.launch(Dispatchers.IO) {
                                mediaRepository.renameFolder(
                                    oldName = if (isMovies) null else oldFull,
                                    newName = targetPath,
                                    isMoviesBucket = isMovies,
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                CalSheetSectionCard(
                    title = if (isId) "LOKASI DIREKTORI DI FILOME" else "DIRECTORY LOCATION IN FILOME",
                    subtitle = if (isId) {
                        "Masuk ke direktori tujuan untuk memindahkan folder ini ke dalam folder lain atau ke Utama."
                    } else {
                        "Browse into any target directory to move this folder inside another folder or back to Home."
                    },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.canvas)
                            .border(1.dp, palette.hairline, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(CalIcons.Folder, contentDescription = null, tint = palette.muted, modifier = Modifier.size(16.dp))
                        Text(
                            text = currentParent ?: "${s.rootDirectory} (Root)",
                            style = CalMediaTextStyles.BodySm,
                            fontWeight = FontWeight.Medium,
                            color = palette.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    CalSecondaryButton(
                        text = s.changeFolderLocation,
                        onClick = {
                            val cleanLeaf = MediaFolderIndexer.normalizeFolderPath(leafName).orEmpty().ifEmpty { folder.displayName }
                            manageFolder = null
                            directoryMoveRequest = DirectoryMoveRequest.MoveFolder(folder = folder, leafName = cleanLeaf)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                CalSheetSectionCard(title = if (isId) "HAPUS AKSES" else "REMOVE ACCESS") {
                    if (!confirmDeleteFolder) {
                        CalDangerOutlinedButton(
                            text = s.removeFolderFromFilome,
                            onClick = { confirmDeleteFolder = true },
                        )
                    } else {
                        Text(
                            text = if (isId) {
                                "Hapus folder \"${folder.displayName}\" (${folder.items.size} video) dari akses FILOME? File dan folder asli di penyimpanan HP tetap aman."
                            } else {
                                "Remove folder \"${folder.displayName}\" (${folder.items.size} videos) from FILOME access? Real files on your phone stay safe."
                            },
                            style = CalMediaTextStyles.BodySm,
                            color = CalMediaColors.Error,
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CalSecondaryButton(
                                text = s.cancel,
                                onClick = { confirmDeleteFolder = false },
                                modifier = Modifier.weight(1f),
                            )
                            CalPrimaryButton(
                                text = if (isId) "Hapus dari FILOME" else "Remove from FILOME",
                                danger = true,
                                onClick = {
                                    val targetFull = folder.fullPath
                                    val isMovies = folder.isMoviesBucket
                                    manageFolder = null
                                    if (selectedFolder == targetFull || (!isMovies && selectedFolder?.startsWith("$targetFull / ") == true)) {
                                        selectedFolder = parentFolderPath(targetFull)
                                    }
                                    uiScope.launch(Dispatchers.IO) {
                                        mediaRepository.deleteFolder(
                                            folderName = if (isMovies) null else targetFull,
                                            isMoviesBucket = isMovies,
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }

    // Interactive Navigable Directory Move Picker ("Pindahkan ke Sini" / "Move Here")
    directoryMoveRequest?.let { req ->
        val initialPath = remember(req) {
            when (req) {
                is DirectoryMoveRequest.BatchVideos -> selectedFolder?.takeIf { it != MOVIES_BUCKET_KEY }
                is DirectoryMoveRequest.SingleVideo -> MediaFolderIndexer.normalizeFolderPath(req.item.seriesName)
                is DirectoryMoveRequest.MoveFolder -> if (req.folder.isMoviesBucket) null else parentFolderPath(req.folder.fullPath)
            }
        }
        CalDirectoryMoveSheet(
            request = req,
            library = library,
            initialBrowsePath = initialPath,
            onCreateFolder = { newFolderPath ->
                uiScope.launch(Dispatchers.IO) { mediaRepository.createFolder(newFolderPath) }
            },
            onConfirmMove = { destinationPath ->
                directoryMoveRequest = null
                when (req) {
                    is DirectoryMoveRequest.BatchVideos -> {
                        selectedIds = emptySet()
                        uiScope.launch(Dispatchers.IO) {
                            mediaRepository.moveMediaBatch(
                                ids = req.ids,
                                targetFolder = destinationPath,
                                moveToMovies = destinationPath == null,
                            )
                        }
                    }
                    is DirectoryMoveRequest.SingleVideo -> {
                        uiScope.launch(Dispatchers.IO) {
                            mediaRepository.updateMedia(
                                id = req.item.id,
                                title = req.editedTitle,
                                seriesName = destinationPath,
                                clearSeries = destinationPath == null,
                                sortOrder = req.editedOrder,
                            )
                        }
                    }
                    is DirectoryMoveRequest.MoveFolder -> {
                        val oldFull = req.folder.fullPath
                        val isMovies = req.folder.isMoviesBucket
                        val targetPath = if (destinationPath == null) {
                            req.leafName
                        } else {
                            MediaFolderIndexer.normalizeFolderPath("$destinationPath / ${req.leafName}") ?: req.leafName
                        }
                        if (selectedFolder == oldFull) {
                            selectedFolder = targetPath
                        } else if (!isMovies && selectedFolder?.startsWith("$oldFull / ") == true) {
                            selectedFolder = targetPath + selectedFolder!!.removePrefix(oldFull)
                        }
                        uiScope.launch(Dispatchers.IO) {
                            mediaRepository.renameFolder(
                                oldName = if (isMovies) null else oldFull,
                                newName = targetPath,
                                isMoviesBucket = isMovies,
                            )
                        }
                    }
                }
            },
            onDismiss = { directoryMoveRequest = null },
        )
    }

    // Manage / CRUD Video Sheet — Structured Cards with Directory Move Picker
    inspectItem?.let { item ->
        val prog = library.progressMap[item.id]
        var editTitle by remember(item.id) { mutableStateOf(item.title) }
        var editOrder by remember(item.id) { mutableIntStateOf(item.sortOrder) }
        var confirmDelete by remember(item.id) { mutableStateOf(false) }
        val currentFolderPath = MediaFolderIndexer.normalizeFolderPath(item.seriesName)

        val inspectSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { inspectItem = null },
            sheetState = inspectSheetState,
            containerColor = palette.surfaceElevated,
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header + Quick Play CTA
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(s.manageVideo, style = CalMediaTextStyles.TitleLg, color = palette.ink)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            CalBadgePill(text = extensionLabel(item.fileName, item.mimeType), mono = true)
                            CalBadgePill(text = formatSize(item.fileSize), mono = true)
                            if (prog != null && prog.positionMs > 0L) {
                                CalBadgePill(
                                    text = if (prog.completed) s.filterWatched else "Resume ${LocalPlayerActivity.formatDuration(prog.positionMs)}",
                                    mono = true,
                                )
                            }
                        }
                    }
                    CalSecondaryButton(
                        text = "▶ ${s.play}",
                        onClick = {
                            val target = item
                            inspectItem = null
                            onPlay(target, listOf(target.id))
                        },
                    )
                }

                // Section 1: Title Input
                CalSheetSectionCard(title = if (isId) "JUDUL VIDEO" else "VIDEO TITLE") {
                    CalSheetTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it.take(200) },
                        placeholder = if (isId) "Masukkan judul tampilan video..." else "Enter display title...",
                    )
                    Text(
                        text = "${if (isId) "File asli" else "Original file"}: ${item.fileName}",
                        style = CalMediaTextStyles.MonoTime,
                        color = palette.muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Section 2: Current FILOME Folder + Interactive Directory Picker
                CalSheetSectionCard(
                    title = if (isId) "FOLDER DI FILOME" else "FILOME FOLDER",
                    subtitle = if (isId) {
                        "Masuk ke direktori tujuan untuk memindahkan video ini (file asli di HP tidak dipindah)."
                    } else {
                        "Browse into any target folder to move this video (real file on phone stays untouched)."
                    },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.canvas)
                            .border(1.dp, palette.hairline, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(CalIcons.Folder, contentDescription = null, tint = palette.muted, modifier = Modifier.size(16.dp))
                        Text(
                            text = currentFolderPath ?: s.moviesBucketLabel,
                            style = CalMediaTextStyles.BodySm,
                            fontWeight = FontWeight.Medium,
                            color = palette.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    CalSecondaryButton(
                        text = s.changeFolderLocation,
                        onClick = {
                            val pendingTitle = editTitle.trim().ifEmpty { item.title }
                            val pendingOrder = editOrder
                            inspectItem = null
                            directoryMoveRequest = DirectoryMoveRequest.SingleVideo(
                                item = item,
                                editedTitle = pendingTitle,
                                editedOrder = pendingOrder,
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Section 3: Sort Order
                CalSheetSectionCard(title = if (isId) "URUTAN TAMPIL" else "SORT ORDER") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (isId) "Angka lebih kecil tampil lebih atas" else "Lower number appears first",
                            style = CalMediaTextStyles.BodySm,
                            color = palette.muted,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            CalSecondaryButton(text = "▲", onClick = { editOrder -= 1 })
                            CalBadgePill(text = editOrder.toString(), mono = true)
                            CalSecondaryButton(text = "▼", onClick = { editOrder += 1 })
                        }
                    }
                }

                // Primary Save Action + Optional Reset Progress
                CalPrimaryButton(
                    text = s.saveChanges,
                    enabled = editTitle.trim().isNotEmpty(),
                    onClick = {
                        val cleanTitle = editTitle.trim()
                        val ord = editOrder
                        inspectItem = null
                        uiScope.launch(Dispatchers.IO) {
                            mediaRepository.updateMedia(
                                id = item.id,
                                title = cleanTitle,
                                seriesName = currentFolderPath,
                                clearSeries = currentFolderPath == null,
                                sortOrder = ord,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (prog != null) {
                    CalSecondaryButton(
                        text = s.resetProgressLabel,
                        onClick = {
                            inspectItem = null
                            uiScope.launch(Dispatchers.IO) { mediaRepository.resetMediaProgress(item.id) }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Danger Zone
                if (!confirmDelete) {
                    CalDangerOutlinedButton(
                        text = s.removeVideoFromFilome,
                        onClick = { confirmDelete = true },
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0x16EF4444),
                        border = BorderStroke(1.dp, Color(0x55EF4444)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = if (isId) {
                                    "Hapus \"${item.title}\" dari akses FILOME? File asli di penyimpanan HP tetap aman dan tidak dihapus."
                                } else {
                                    "Remove \"${item.title}\" from FILOME access? The original file on your phone will NOT be deleted."
                                },
                                style = CalMediaTextStyles.BodySm,
                                color = CalMediaColors.Error,
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CalSecondaryButton(
                                    text = s.cancel,
                                    onClick = { confirmDelete = false },
                                    modifier = Modifier.weight(1f),
                                )
                                CalPrimaryButton(
                                    text = if (isId) "Hapus dari FILOME" else "Remove from FILOME",
                                    danger = true,
                                    onClick = {
                                        inspectItem = null
                                        uiScope.launch(Dispatchers.IO) { mediaRepository.deleteMedia(item.id) }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class DirPickerEntry(
    val fullPath: String,
    val displayName: String,
    val videoCount: Int,
    val subfolderCount: Int,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalDirectoryMoveSheet(
    request: DirectoryMoveRequest,
    library: LibraryUiSnapshot,
    initialBrowsePath: String?,
    onCreateFolder: (String) -> Unit,
    onConfirmMove: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalCalPalette.current
    val s = LocalAppStrings.current
    val isId = s.language == AppLanguage.ID

    var browsePath by remember(request) { mutableStateOf(initialBrowsePath) }
    var showNewFolderInline by remember(request) { mutableStateOf(false) }
    var newFolderName by remember(request) { mutableStateOf("") }

    val excludedPrefix = remember(request) {
        (request as? DirectoryMoveRequest.MoveFolder)
            ?.takeIf { !it.folder.isMoviesBucket }
            ?.folder?.fullPath
    }

    val dirChildren = remember(library.items, library.virtualFolders, browsePath, excludedPrefix) {
        val videoCounts = LinkedHashMap<String, Int>()
        val subNames = LinkedHashMap<String, MutableSet<String>>()
        val prefix = browsePath?.let { "$it / " }

        fun register(rawPath: String?, hasVideo: Boolean) {
            val norm = MediaFolderIndexer.normalizeFolderPath(rawPath) ?: return
            val remainder = when {
                prefix == null -> norm
                norm.startsWith(prefix) -> norm.removePrefix(prefix)
                else -> return
            }
            val childSeg = remainder.substringBefore(" / ")
            val childFull = if (browsePath == null) childSeg else "$browsePath / $childSeg"
            if (excludedPrefix != null && (childFull == excludedPrefix || childFull.startsWith("$excludedPrefix / "))) {
                return
            }
            videoCounts[childFull] = (videoCounts[childFull] ?: 0) + if (hasVideo) 1 else 0
            val deeper = remainder.substringAfter(" / ", "")
            if (deeper.isNotEmpty()) {
                subNames.getOrPut(childFull) { LinkedHashSet() }.add(deeper.substringBefore(" / "))
            }
        }

        library.items.forEach { register(it.seriesName, hasVideo = true) }
        library.virtualFolders.forEach { register(it, hasVideo = false) }

        videoCounts.entries
            .sortedWith { a, b -> NaturalSortComparator.compare(leafFolderName(a.key), leafFolderName(b.key)) }
            .map { (fullPath, count) ->
                DirPickerEntry(
                    fullPath = fullPath,
                    displayName = leafFolderName(fullPath),
                    videoCount = count,
                    subfolderCount = subNames[fullPath]?.size ?: 0,
                )
            }
    }

    val titleText = when (request) {
        is DirectoryMoveRequest.BatchVideos -> if (isId) "Pindahkan ${request.ids.size} Video" else "Move ${request.ids.size} Videos"
        is DirectoryMoveRequest.SingleVideo -> if (isId) "Pindahkan Video" else "Move Video"
        is DirectoryMoveRequest.MoveFolder -> if (isId) "Pindahkan Folder" else "Move Folder"
    }

    val isSameParentForFolder = request is DirectoryMoveRequest.MoveFolder &&
        !request.folder.isMoviesBucket &&
        browsePath == parentFolderPath(request.folder.fullPath)

    val primaryButtonText = when {
        browsePath != null -> s.moveHere
        request is DirectoryMoveRequest.MoveFolder -> s.moveToRoot
        else -> s.moveToMovies
    }

    val destinationDisplay = when {
        browsePath != null -> browsePath!!
        request is DirectoryMoveRequest.MoveFolder -> "${s.rootDirectory} (Root)"
        else -> s.moviesBucketLabel
    }

    val breadcrumbs = remember(browsePath) {
        val parts = browsePath?.split(" / ")?.filter { it.isNotBlank() }.orEmpty()
        parts.mapIndexed { idx, seg ->
            seg to parts.take(idx + 1).joinToString(" / ")
        }
    }

    val dirMoveSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = dirMoveSheetState,
        containerColor = palette.surfaceElevated,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header row + inline "+ Folder" button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(titleText, style = CalMediaTextStyles.TitleLg, color = palette.ink)
                    Text(
                        text = if (isId) {
                            "Masuk ke folder tujuan lalu tekan \"${s.moveHere}\"."
                        } else {
                            "Browse into your target folder then tap \"${s.moveHere}\"."
                        },
                        style = CalMediaTextStyles.Caption,
                        color = palette.muted,
                    )
                }
                CalSecondaryButton(
                    text = s.newFolderShort,
                    onClick = { showNewFolderInline = !showNewFolderInline },
                )
            }

            // Up + Clickable Breadcrumb Bar
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CalCircularIconButton(
                        onClick = {
                            if (browsePath != null) browsePath = parentFolderPath(browsePath)
                        },
                        size = 32.dp,
                        containerColor = if (browsePath != null) palette.canvas else Color.Transparent,
                        borderColor = if (browsePath != null) palette.hairline else Color.Transparent,
                    ) {
                        Icon(
                            CalIcons.Back,
                            contentDescription = "Up",
                            tint = if (browsePath != null) palette.ink else palette.mutedSoft,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = s.rootDirectory,
                            style = CalMediaTextStyles.Caption,
                            fontWeight = if (browsePath == null) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (browsePath == null) palette.ink else palette.muted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { browsePath = null }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                        breadcrumbs.forEachIndexed { idx, (label, fullPrefix) ->
                            val isLast = idx == breadcrumbs.lastIndex
                            Icon(
                                CalIcons.ChevronRight,
                                contentDescription = null,
                                tint = palette.mutedSoft,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = label,
                                style = CalMediaTextStyles.Caption,
                                fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isLast) palette.ink else palette.muted,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { browsePath = fullPrefix }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            // Optional inline new-folder creator inside current browsePath
            if (showNewFolderInline) {
                val cleanLeaf = MediaFolderIndexer.normalizeFolderPath(newFolderName).orEmpty()
                val newFullPath = when {
                    cleanLeaf.isEmpty() -> ""
                    browsePath == null -> cleanLeaf
                    else -> MediaFolderIndexer.normalizeFolderPath("$browsePath / $cleanLeaf").orEmpty()
                }
                CalSheetSectionCard(
                    title = if (isId) "BUAT FOLDER BARU DI SINI" else "NEW FOLDER HERE",
                ) {
                    CalSheetTextField(
                        value = newFolderName,
                        onValueChange = { newFolderName = it.take(100) },
                        placeholder = if (isId) "Misal: Season 1" else "e.g., Season 1",
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CalSecondaryButton(
                            text = s.cancel,
                            onClick = {
                                newFolderName = ""
                                showNewFolderInline = false
                            },
                            modifier = Modifier.weight(1f),
                        )
                        CalPrimaryButton(
                            text = if (isId) "Buat & Masuk" else "Create & Open",
                            enabled = newFullPath.isNotEmpty(),
                            onClick = {
                                val target = newFullPath
                                newFolderName = ""
                                showNewFolderInline = false
                                onCreateFolder(target)
                                browsePath = target
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Navigable Directory List (tap folder to drill in)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.canvas,
                border = BorderStroke(1.dp, palette.hairline),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 300.dp),
            ) {
                if (dirChildren.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.surfaceCard)
                                    .border(1.dp, palette.hairline, RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(CalIcons.Folder, contentDescription = null, tint = palette.muted, modifier = Modifier.size(20.dp))
                            }
                            Text(
                                text = s.noSubfoldersHere,
                                style = CalMediaTextStyles.BodySm,
                                color = palette.muted,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(dirChildren, key = { it.fullPath }) { dir ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { browsePath = dir.fullPath }
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.surfaceCard)
                                        .border(1.dp, palette.hairline, RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(CalIcons.Folder, contentDescription = null, tint = palette.ink, modifier = Modifier.size(18.dp))
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = dir.displayName,
                                        style = CalMediaTextStyles.TitleSm,
                                        color = palette.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = buildString {
                                            if (dir.subfolderCount > 0) {
                                                append("${dir.subfolderCount} ${if (isId) "subfolder" else "subfolders"} · ")
                                            }
                                            append("${dir.videoCount} ${if (isId) "video" else "videos"}")
                                        },
                                        style = CalMediaTextStyles.Caption,
                                        color = palette.muted,
                                    )
                                }
                                Icon(
                                    CalIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = palette.muted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            CalHairlineDivider(soft = true)
                        }
                    }
                }
            }

            // Current Destination Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (isId) "Tujuan:" else "Destination:",
                    style = CalMediaTextStyles.Caption,
                    color = palette.muted,
                )
                CalBadgePill(text = destinationDisplay, mono = true)
            }
            if (isSameParentForFolder) {
                Text(
                    text = if (isId) "Folder ini sudah berada di direktori ini. Pilih atau masuk ke folder lain." else "Folder is already in this directory. Open another folder to move.",
                    style = CalMediaTextStyles.Caption,
                    color = palette.muted,
                )
            }

            // Sticky Action Footer
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CalSecondaryButton(
                    text = s.cancel,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                CalPrimaryButton(
                    text = primaryButtonText,
                    enabled = !isSameParentForFolder,
                    onClick = { onConfirmMove(browsePath) },
                    modifier = Modifier.weight(1.35f),
                )
            }
        }
    }
}

@Composable
private fun CalSheetSectionCard(
    title: String,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalCalPalette.current
    val cardBorder = if (palette.isDark) Color(0xFF34343A) else palette.hairline
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.surfaceCard,
        border = BorderStroke(1.dp, cardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = CalMediaTextStyles.Micro,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp,
                    color = palette.muted,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = CalMediaTextStyles.Caption,
                        color = palette.mutedSoft,
                    )
                }
            }
            content()
        }
    }
}

@Composable
private fun CalSheetTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
) {
    val palette = LocalCalPalette.current
    val unfocusedBorder = if (palette.isDark) Color(0xFF4B4B52) else Color(0xFFD1D5DB)
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = {
            Text(
                text = placeholder,
                style = CalMediaTextStyles.BodySm,
                color = palette.mutedSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        singleLine = true,
        textStyle = CalMediaTextStyles.BodyMd.copy(color = palette.ink),
        shape = RoundedCornerShape(10.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = palette.canvas,
            unfocusedContainerColor = palette.canvas,
            focusedBorderColor = palette.primary,
            unfocusedBorderColor = unfocusedBorder,
            focusedTextColor = palette.ink,
            unfocusedTextColor = palette.ink,
            cursorColor = palette.primary,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun CalFolderChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalCalPalette.current
    val borderColor = when {
        selected -> palette.primary
        palette.isDark -> Color(0xFF4B4B52)
        else -> palette.hairline
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) palette.primary else palette.canvas,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (selected) CalIcons.Check else CalIcons.Folder,
                contentDescription = null,
                tint = if (selected) palette.onPrimary else palette.muted,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = label,
                style = CalMediaTextStyles.Caption,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) palette.onPrimary else palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CalDangerOutlinedButton(
    text: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = Color(0x1AEF4444),
        border = BorderStroke(1.dp, Color(0x66EF4444)),
        modifier = Modifier.fillMaxWidth().height(42.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = text,
                style = CalMediaTextStyles.Button,
                color = CalMediaColors.Error,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun VideoListRow(
    item: MediaItem,
    progress: WatchProgressRecord?,
    mediaRepository: SafMediaRepository,
    prefs: AndroidBrowserPrefs,
    multiSelectActive: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
) {
    val palette = LocalCalPalette.current
    val dur = progress?.durationMs?.takeIf { it > 0L } ?: item.durationMs
    val fraction = if (dur > 0L && progress != null && progress.positionMs > 0L) {
        (progress.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) palette.surfaceCard else palette.canvas)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (prefs.showThumbnail) {
            MediaThumbBox(
                mediaId = item.id,
                mediaRepository = mediaRepository,
                durationMs = if (prefs.showDuration) dur else 0L,
                progressFraction = fraction,
                completed = progress?.completed == true,
                isNew = progress == null,
                selectable = multiSelectActive,
                selected = selected,
                modifier = Modifier
                    .width(112.dp)
                    .height(63.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, palette.hairline, RoundedCornerShape(8.dp)),
            )
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = item.title,
                style = CalMediaTextStyles.TitleSm,
                color = palette.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = buildString {
                    if (progress != null && progress.positionMs > 0L && !progress.completed) {
                        append("Resume ${LocalPlayerActivity.formatDuration(progress.positionMs)}")
                        item.seriesName?.let { append(" · /$it") }
                    } else {
                        append(item.seriesName?.let { "/$it" } ?: "Local Video")
                        if (progress?.completed == true) append(" · Watched")
                    }
                },
                style = CalMediaTextStyles.BodySm,
                color = palette.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (prefs.showFormat) CalBadgePill(text = extensionLabel(item.fileName, item.mimeType), mono = true)
                if (prefs.showSize) CalBadgePill(text = formatSize(item.fileSize), mono = true)
            }
        }

        CalCircularIconButton(
            onClick = onMoreClick,
            containerColor = Color.Transparent,
            borderColor = Color.Transparent,
        ) {
            Icon(CalIcons.MoreVert, contentDescription = "More", tint = palette.muted, modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VideoGridCard(
    item: MediaItem,
    progress: WatchProgressRecord?,
    mediaRepository: SafMediaRepository,
    prefs: AndroidBrowserPrefs,
    multiSelectActive: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
) {
    val palette = LocalCalPalette.current
    val dur = progress?.durationMs?.takeIf { it > 0L } ?: item.durationMs
    val fraction = if (dur > 0L && progress != null && progress.positionMs > 0L) {
        (progress.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.canvas,
        border = BorderStroke(1.dp, if (selected) palette.primary else palette.hairline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Column {
            if (prefs.showThumbnail) {
                MediaThumbBox(
                    mediaId = item.id,
                    mediaRepository = mediaRepository,
                    durationMs = if (prefs.showDuration) dur else 0L,
                    progressFraction = fraction,
                    completed = progress?.completed == true,
                    isNew = progress == null,
                    selectable = multiSelectActive,
                    selected = selected,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                )
            }
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = item.title,
                        style = CalMediaTextStyles.TitleSm,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = palette.ink,
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onMoreClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(CalIcons.MoreVert, contentDescription = "More", tint = palette.muted, modifier = Modifier.size(16.dp))
                    }
                }
                Text(
                    text = listOfNotNull(
                        if (prefs.showFormat) extensionLabel(item.fileName, item.mimeType) else null,
                        if (prefs.showSize) formatSize(item.fileSize) else null,
                    ).joinToString(" · "),
                    style = CalMediaTextStyles.MonoTime,
                    color = palette.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun MediaThumbBox(
    mediaId: String,
    mediaRepository: SafMediaRepository,
    durationMs: Long,
    progressFraction: Float,
    completed: Boolean,
    isNew: Boolean,
    selectable: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCalPalette.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = mediaId) {
        value = withContext(Dispatchers.IO) {
            val file = mediaRepository.getOrGenerateThumbnailFile(mediaId) ?: return@withContext null
            runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
        }
    }

    Box(modifier = modifier.background(Color(0xFF141416))) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(CalIcons.Play, contentDescription = null, tint = Color(0xFF71717A), modifier = Modifier.size(18.dp))
            }
        }

        if (completed) {
            Text(
                text = "WATCHED",
                style = CalMediaTextStyles.Micro,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(CalMediaColors.Success)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        } else if (isNew) {
            Text(
                text = "NEW",
                style = CalMediaTextStyles.Micro,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(CalMediaColors.Error)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }

        if (selectable) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(if (selected) palette.primary else Color(0x88101010))
                    .border(1.5.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(CalIcons.Check, contentDescription = null, tint = palette.onPrimary, modifier = Modifier.size(12.dp))
                }
            }
        }

        if (durationMs > 0L) {
            Text(
                text = LocalPlayerActivity.formatDuration(durationMs),
                style = CalMediaTextStyles.MonoTime,
                fontSize = 10.sp,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(CalMediaColors.PlayerBadgeBg)
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }

        if (progressFraction > 0f && !completed) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(Color(0x66000000)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressFraction)
                        .height(2.dp)
                        .background(Color.White),
                )
            }
        }
    }
}

fun extensionLabel(fileName: String, mimeType: String): String {
    val ext = fileName.substringAfterLast('.', "").uppercase()
    if (ext.isNotBlank() && ext.length <= 4) return ext
    return when {
        mimeType.contains("matroska") -> "MKV"
        mimeType.contains("mp4") -> "MP4"
        mimeType.contains("webm") -> "WEBM"
        else -> "VIDEO"
    }
}

fun formatSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) "%.1f GB".format(mb / 1024.0) else "%.0f MB".format(mb)
}
