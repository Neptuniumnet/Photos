package com.neptunium.photos

import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.MediaController
import android.widget.VideoView
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class Destination { PHOTOS, ALBUMS, STACK, SETTINGS }
private enum class GalleryFilter(val label: String) { ALL("All"), PHOTOS("Photos"), VIDEOS("Videos"), FAVORITES("Favorites"), SCREENSHOTS("Screenshots"), RECENT("Recent"), TRASH("Trash") }
private data class AlbumTarget(val id: String, val name: String, val custom: Boolean, val uris: Set<String> = emptySet())

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { PhotosApp() }
    }

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
    @Composable
    private fun PhotosApp() {
        val context = LocalContext.current
        val store = remember(context) { PhotosStore(context) }
        val snackbarHost = remember { SnackbarHostState() }
        var settings by remember { mutableStateOf(store.settings()) }
        val colors = colorsFor(settings, androidx.compose.foundation.isSystemInDarkTheme())
        SideEffect {
            (context as? ComponentActivity)?.window?.let { window ->
                val lightBars = colors.background.luminance() > .55f
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = lightBars
                    isAppearanceLightNavigationBars = lightBars
                }
                if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
            }
        }
        var destination by remember { mutableStateOf(Destination.PHOTOS) }
        var items by remember { mutableStateOf(emptyList<MediaItem>()) }
        var pickerItems by remember { mutableStateOf(emptyList<MediaItem>()) }
        var loading by remember { mutableStateOf(false) }
        var hasAccess by remember { mutableStateOf(hasMediaAccess(context)) }
        var refreshToken by remember { mutableIntStateOf(0) }
        var filter by remember { mutableStateOf(GalleryFilter.ALL) }
        var searchOpen by remember { mutableStateOf(false) }
        var searchQuery by remember { mutableStateOf("") }
        var selectedUris by remember { mutableStateOf(emptySet<String>()) }
        var viewer by remember { mutableStateOf<MediaItem?>(null) }
        var viewerActionsVisible by remember { mutableStateOf(true) }
        var albumTarget by remember { mutableStateOf<AlbumTarget?>(null) }
        var showCreateAlbum by remember { mutableStateOf(false) }
        var renameAlbum by remember { mutableStateOf<UserAlbum?>(null) }
        var deleteAlbum by remember { mutableStateOf<UserAlbum?>(null) }
        var confirmPermanentDelete by remember { mutableStateOf(false) }
        var toast by remember { mutableStateOf<String?>(null) }

        fun updateSettings(next: AppSettings) {
            settings = next
            store.saveSettings(next)
        }

        LaunchedEffect(refreshToken, hasAccess) {
            if (hasAccess) {
                loading = true
                items = withContext(Dispatchers.IO) { queryMedia(context, includeTrash = true) }
                loading = false
            }
        }
        LaunchedEffect(Unit) {
            val restored = withContext(Dispatchers.IO) {
                store.pickedUris().mapNotNull { raw -> runCatching { readExternalMedia(context, Uri.parse(raw)) }.getOrNull() }
            }
            if (restored.isNotEmpty()) {
                pickerItems = restored
                hasAccess = true
            }
        }
        LaunchedEffect(destination, settings.rememberAlbum) {
            if (destination == Destination.ALBUMS && settings.rememberAlbum && albumTarget == null) {
                val saved = store.lastAlbum()
                val custom = saved?.let { key -> store.albums().firstOrNull { it.id == key } }
                albumTarget = when {
                    custom != null -> AlbumTarget(custom.id, custom.name, true, custom.uris)
                    saved == "all" -> AlbumTarget("all", "All Photos", false)
                    saved == "favorites" -> AlbumTarget("favorites", "Favorites", false)
                    saved == "videos" -> AlbumTarget("videos", "Videos", false)
                    saved == "screenshots" -> AlbumTarget("screenshots", "Screenshots", false)
                    saved?.startsWith("folder:") == true -> AlbumTarget(saved, saved.removePrefix("folder:"), false)
                    else -> null
                }
            }
        }
        LaunchedEffect(albumTarget?.id, albumTarget?.uris) {
            val target = albumTarget
            if (target?.custom == true) {
                val externalItems = withContext(Dispatchers.IO) {
                    target.uris.mapNotNull { raw -> runCatching { readExternalMedia(context, Uri.parse(raw)) }.getOrNull() }
                }
                pickerItems = (pickerItems + externalItems).distinctBy { it.uri }
            }
        }
        val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            hasAccess = hasMediaAccess(context)
            if (hasAccess) refreshToken++
        }
        val pickerSingle = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            uri?.let { selected ->
                val persistent = runCatching { context.contentResolver.takePersistableUriPermission(selected, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess
                if (persistent) store.rememberPicked(listOf(selected))
                hasAccess = true
                pickerItems = (pickerItems + listOf(MediaItem(selected, selected.lastPathSegment.orEmpty(),
                    context.contentResolver.getType(selected).orEmpty(), System.currentTimeMillis() / 1000,
                    0, 0, 0, 0, 0, ""))).distinctBy { it.uri }
                refreshToken++
                toast = "Added 1 item"
            }
        }
        val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            val target = albumTarget ?: return@rememberLauncherForActivityResult
            val accepted = uris.filter { uri ->
                runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess
            }.map { it.toString() }
            store.rememberPicked(uris.filter { it.toString() in accepted })
            pickerItems = (pickerItems + uris.map { uri ->
                MediaItem(uri, uri.lastPathSegment.orEmpty(), context.contentResolver.getType(uri).orEmpty(), System.currentTimeMillis() / 1000,
                    0, 0, 0, 0, 0, "")
            }).distinctBy { it.uri }
            store.setAlbumItems(target.id, target.uris + accepted)
            albumTarget = target.copy(uris = target.uris + accepted)
            refreshToken++
        }

        val requestMediaAction = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode == android.app.Activity.RESULT_OK) {
                toast = "Library updated"
                selectedUris = emptySet()
                viewer = null
                refreshToken++
            }
        }
        fun mediaRequest(uris: List<Uri>, trash: Boolean) {
            if (Build.VERSION.SDK_INT < 30) {
                toast = "Move or remove items from your device’s gallery"
                return
            }
            val mediaUris = uris.filter { it.authority == MediaStore.AUTHORITY }
            if (mediaUris.isEmpty()) { toast = "Use the device gallery to manage these selected items"; return }
            runCatching {
                val request = MediaStore.createTrashRequest(context.contentResolver, mediaUris, trash)
                requestMediaAction.launch(IntentSenderRequest.Builder(request.intentSender).build())
            }.onFailure { toast = "Couldn’t update these items" }
        }
        fun deleteForever(uris: List<Uri>) {
            if (Build.VERSION.SDK_INT < 30) { toast = "Use your device gallery to remove items"; return }
            val mediaUris = uris.filter { it.authority == MediaStore.AUTHORITY }
            if (mediaUris.isEmpty()) { toast = "Use the device gallery to manage these selected items"; return }
            runCatching {
                val request = MediaStore.createDeleteRequest(context.contentResolver, mediaUris)
                requestMediaAction.launch(IntentSenderRequest.Builder(request.intentSender).build())
            }.onFailure { toast = "Couldn’t remove these items" }
        }
        val allMedia = remember(items, pickerItems) { (items + pickerItems).distinctBy { it.uri } }

        fun shareMedia(uris: List<Uri>) {
            if (uris.isEmpty()) return
            val types = uris.map { uri -> allMedia.firstOrNull { it.uri == uri }?.mimeType.orEmpty() }
            val mime = when {
                types.all { it.startsWith("video/") } -> "video/*"
                types.all { it.startsWith("image/") } -> "image/*"
                else -> "*/*"
            }
            val intent = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
                type = mime
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (uris.size == 1) putExtra(Intent.EXTRA_STREAM, uris.first()) else putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
            runCatching { context.startActivity(Intent.createChooser(intent, "Share media")) }
        }

        val currentItems = remember(allMedia, filter, searchQuery, settings, albumTarget, destination, store.favorites()) {
            val favorites = store.favorites()
            val recentCutoff = System.currentTimeMillis() / 1000 - 30L * 24 * 60 * 60
            val sorted = if (settings.sortNewestFirst) allMedia.sortedByDescending { it.date } else allMedia.sortedBy { it.date }
            sorted.filter { item ->
                val inAlbum = albumTarget == null || when (albumTarget!!.id) {
                    "favorites" -> item.uri.toString() in favorites
                    "videos" -> item.isVideo
                    "screenshots" -> item.isScreenshot
                    "trash" -> item.trashed
                    "all" -> true
                    else -> if (albumTarget!!.custom) item.uri.toString() in albumTarget!!.uris else item.folder == albumTarget!!.name
                }
                val visibleByFilter = if (albumTarget != null) {
                    albumTarget!!.id == "trash" && item.trashed || albumTarget!!.id != "trash" && !item.trashed
                } else when (filter) {
                    GalleryFilter.ALL -> !item.trashed
                    GalleryFilter.PHOTOS -> !item.trashed && !item.isVideo
                    GalleryFilter.VIDEOS -> !item.trashed && item.isVideo
                    GalleryFilter.FAVORITES -> !item.trashed && item.uri.toString() in favorites
                    GalleryFilter.SCREENSHOTS -> !item.trashed && item.isScreenshot
                    GalleryFilter.RECENT -> !item.trashed && item.dateAdded >= recentCutoff
                    GalleryFilter.TRASH -> item.trashed
                }
                inAlbum && visibleByFilter && (settings.showScreenshots || !item.isScreenshot || filter == GalleryFilter.SCREENSHOTS) &&
                    (searchQuery.isBlank() || item.name.contains(searchQuery, true) || item.folder.contains(searchQuery, true))
            }
        }
        val selectedItems = currentItems.filter { it.uri.toString() in selectedUris }
        val back = {
            when {
                viewer != null -> viewer = null
                albumTarget != null -> albumTarget = null
                searchOpen -> { searchOpen = false; searchQuery = "" }
                selectedUris.isNotEmpty() -> selectedUris = emptySet()
                else -> destination = Destination.PHOTOS
            }
        }
        BackHandler(enabled = viewer != null || albumTarget != null || searchOpen || selectedUris.isNotEmpty() || destination != Destination.PHOTOS, onBack = back)

        MaterialTheme(colorScheme = colors.material()) {
            Column(Modifier.fillMaxSize().background(colors.background)) {
                // Top bar (always visible, glass)
                if (viewer == null) {
                    NothingAppBar(
                        title = when (destination) {
                            Destination.PHOTOS -> "Photos"
                            Destination.ALBUMS -> "Albums"
                            Destination.STACK -> "Stack"
                            Destination.SETTINGS -> "Settings"
                        },
                        colors = colors,
                        dotDisplay = settings.dotDisplay,
                        searchOpen = searchOpen,
                        query = searchQuery,
                        onSearch = { searchOpen = !searchOpen; if (searchOpen) searchQuery = "" },
                        onQuery = { searchQuery = it },
                        onSettings = { destination = Destination.SETTINGS },
                        actions = {
                            if (destination == Destination.ALBUMS) {
                                NothingIconButton(onClick = { showCreateAlbum = true }, colors = colors, size = 40.dp) {
                                    Icon(Icons.Outlined.Add, "Create album", tint = colors.foreground, modifier = Modifier.size(20.dp))
                                }
                            }
                        },
                    )
                    if (searchOpen) {
                        NothingSearchBar(colors, query = searchQuery, onQuery = { searchQuery = it }, onClose = { searchOpen = false; searchQuery = "" })
                    }
                }

                AnimatedContent(
                    targetState = destination to (albumTarget != null),
                    transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(100)) },
                    label = "destination-transition",
                ) { (activeDestination, showingAlbum) ->
                    if (showingAlbum && albumTarget != null) {
                        SubpageHeader(albumTarget!!.name, colors, settings.dotDisplay, onBack = back, actions = {
                            if (albumTarget!!.custom) {
                                NothingIconButton(onClick = { documentPicker.launch(arrayOf("image/*", "video/*")) }, colors = colors, size = 40.dp) {
                                    Icon(Icons.Outlined.Add, "Add media", tint = colors.foreground, modifier = Modifier.size(20.dp))
                                }
                                NothingIconButton(onClick = { renameAlbum = store.albums().firstOrNull { it.id == albumTarget!!.id } }, colors = colors, size = 40.dp) {
                                    Icon(Icons.Outlined.Edit, "Rename album", tint = colors.foreground, modifier = Modifier.size(20.dp))
                                }
                            }
                        })
                        if (selectedUris.isNotEmpty()) {
                            NothingSelectionBar(
                                items = selectedItems,
                                colors = colors,
                                allItems = currentItems,
                                selectedCount = selectedItems.size,
                                onFavorite = { selectedItems.forEach { store.toggleFavorite(it.uri) }; refreshToken++; selectedUris = emptySet() },
                                onShare = { shareMedia(selectedItems.map { it.uri }) },
                                onRemove = {
                                    if (albumTarget!!.custom) {
                                        val keep = albumTarget!!.uris - selectedUris
                                        store.setAlbumItems(albumTarget!!.id, keep)
                                        albumTarget = albumTarget!!.copy(uris = keep)
                                    } else mediaRequest(selectedItems.map { it.uri }, true)
                                    selectedUris = emptySet()
                                },
                                removeLabel = if (albumTarget!!.custom) "REMOVE FROM ALBUM" else "MOVE TO TRASH",
                                onSetCover = if (albumTarget!!.custom) ({ selectedItems.firstOrNull()?.let { store.setAlbumCover(albumTarget!!.id, it.uri) }; selectedUris = emptySet() }) else null,
                                onSelectAll = {
                                    selectedUris = if (selectedItems.size == currentItems.size && currentItems.isNotEmpty()) emptySet() else currentItems.map { it.uri.toString() }.toSet()
                                    refreshToken++
                                },
                                allSelected = selectedItems.size == currentItems.size && currentItems.isNotEmpty(),
                            )
                        }
                        if (!hasAccess && !albumTarget!!.custom) {
                            NothingPermissionCard(colors,
                                onRequest = { permissionLauncher.launch(readPermissions()) },
                                onPick = { pickerSingle.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) })
                        } else {
                            NothingMediaGrid(currentItems, settings, colors, loading, store.favorites(), selectedUris,
                                showDates = settings.showDates, onClick = { item ->
                                    if (selectedUris.isNotEmpty()) selectedUris = if (item.uri.toString() in selectedUris) selectedUris - item.uri.toString() else selectedUris + item.uri.toString()
                                    else viewer = item
                                }, onLongClick = { item -> selectedUris = selectedUris + item.uri.toString() })
                            if (currentItems.isEmpty() && !loading) {
                                if (albumTarget!!.custom) NothingEmptyAlbum(colors) { documentPicker.launch(arrayOf("image/*", "video/*")) }
                                else NothingEmptyGallery(GalleryFilter.ALL, colors) {
                                    pickerSingle.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                                }
                            }
                        }
                    } else when (activeDestination) {
                        Destination.PHOTOS -> {
                            if (!hasAccess) {
                                NothingPermissionCard(colors,
                                    onRequest = { permissionLauncher.launch(readPermissions()) },
                                    onPick = { pickerSingle.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) })
                            } else {
                                NothingFilterRow(filter, colors) { filter = it }
                                if (selectedUris.isNotEmpty()) {
                                    NothingSelectionBar(
                                        items = selectedItems,
                                        colors = colors,
                                        allItems = currentItems,
                                        selectedCount = selectedItems.size,
                                        onFavorite = { selectedItems.forEach { store.toggleFavorite(it.uri) }; refreshToken++; selectedUris = emptySet() },
                                        onShare = { shareMedia(selectedItems.map { it.uri }) },
                                        onRemove = { if (filter == GalleryFilter.TRASH) mediaRequest(selectedItems.map { it.uri }, false) else mediaRequest(selectedItems.map { it.uri }, true) },
                                        removeLabel = if (filter == GalleryFilter.TRASH) "RESTORE" else "MOVE TO TRASH",
                                        onPermanentDelete = if (filter == GalleryFilter.TRASH) ({ confirmPermanentDelete = true }) else null,
                                        onSelectAll = {
                                            selectedUris = if (selectedItems.size == currentItems.size && currentItems.isNotEmpty()) emptySet() else currentItems.map { it.uri.toString() }.toSet()
                                            refreshToken++
                                        },
                                        allSelected = selectedItems.size == currentItems.size && currentItems.isNotEmpty(),
                                    )
                                }
                                NothingMediaGrid(currentItems, settings, colors, loading, store.favorites(), selectedUris, settings.showDates,
                                    onClick = { item ->
                                        if (selectedUris.isNotEmpty()) selectedUris = if (item.uri.toString() in selectedUris) selectedUris - item.uri.toString() else selectedUris + item.uri.toString()
                                        else viewer = item
                                    }, onLongClick = { item -> selectedUris = selectedUris + item.uri.toString() })
                                if (currentItems.isEmpty() && !loading) {
                                    NothingEmptyGallery(filter, colors, onAdd = {
                                        pickerSingle.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                                    })
                                }
                            }
                        }
                        Destination.ALBUMS -> {
                            if (!hasAccess) {
                                NothingPermissionCard(colors,
                                    onRequest = { permissionLauncher.launch(readPermissions()) },
                                    onPick = { pickerSingle.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) })
                            } else {
                                NothingAlbumsContent(allMedia.filterNot { it.trashed }, store, colors, settings,
                                    onOpen = { target ->
                                        albumTarget = target
                                        filter = GalleryFilter.ALL
                                        if (settings.rememberAlbum) store.setLastAlbum(target.id)
                                    }, onCreate = { showCreateAlbum = true }, onRename = { renameAlbum = it }, onDelete = { deleteAlbum = it })
                            }
                        }
                        Destination.STACK -> {
                            NothingStackContent(allMedia.filterNot { it.trashed }, settings, colors,
                                onOpen = { item -> viewer = item },
                                onDismiss = { /* removed from stack view handled by viewer */ })
                        }
                        Destination.SETTINGS -> NothingSettingsContent(settings, colors, onUpdate = ::updateSettings, onRepo = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/neptuniumnet/photos"))) }
                        })
                    }
                }

                // Bottom nav (Nothing glass pill)
                if (viewer == null && albumTarget == null && selectedUris.isEmpty()) {
                    NothingBottomNavigation(destination, colors) { destination = it }
                }
            }

            SnackbarHost(hostState = snackbarHost)

            if (showCreateAlbum) NameAlbumDialog("New album", "Create", colors, onDismiss = { showCreateAlbum = false }, onSave = { name ->
                store.createAlbum(name); showCreateAlbum = false; refreshToken++
            })
            renameAlbum?.let { album -> NameAlbumDialog("Rename album", "Save", colors, album.name, onDismiss = { renameAlbum = null }, onSave = { name ->
                store.renameAlbum(album.id, name); albumTarget = albumTarget?.copy(name = name); renameAlbum = null; refreshToken++
            }) }
            deleteAlbum?.let { album -> ConfirmDialog("Delete ‘${album.name}’?", "This removes the album and its organization only. Your original media stays on this device.", "DELETE ALBUM", colors,
                onDismiss = { deleteAlbum = null }, onConfirm = { store.deleteAlbum(album.id); if (albumTarget?.id == album.id) albumTarget = null; deleteAlbum = null; refreshToken++ }) }
            if (confirmPermanentDelete) ConfirmDialog("Delete permanently?", "These items will be removed from this device. This cannot be undone.", "DELETE", colors,
                onDismiss = { confirmPermanentDelete = false }, onConfirm = {
                    deleteForever(selectedItems.map { it.uri })
                    confirmPermanentDelete = false
                })
            viewer?.let { item ->
                NothingViewer(item, allMedia.filter { it.trashed == item.trashed }, store.isFavorite(item.uri), settings, colors,
                    actionsVisible = viewerActionsVisible,
                    onToggleChrome = { viewerActionsVisible = !viewerActionsVisible },
                    onFavorite = { store.toggleFavorite(item.uri); refreshToken++ },
                    onShare = { shareMedia(listOf(item.uri)) },
                    onTrash = { mediaRequest(listOf(item.uri), !item.trashed) },
                    onClose = { viewer = null },
                    onNext = { direction ->
                        val visible = allMedia.filter { it.trashed == item.trashed }
                        val index = visible.indexOfFirst { it.uri == item.uri }
                        val next = (index + direction).coerceIn(0, visible.lastIndex)
                        if (next in visible.indices) viewer = visible[next]
                    })
            }
        }

        LaunchedEffect(toast) { toast?.let { snackbarHost.showSnackbar(it); toast = null } }
    }

    // ── Nothing top app bar ──
    @Composable
    private fun NothingAppBar(
        title: String, colors: PhotosColors, dotDisplay: Boolean,
        searchOpen: Boolean, query: String,
        onSearch: () -> Unit, onQuery: (String) -> Unit, onSettings: () -> Unit,
        actions: @Composable RowScope.() -> Unit = {},
    ) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
                .clip(RoundedCornerShape(PhotosSpacing.Radius)),
            colors = colors,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (searchOpen) {
                    BasicTextField(query, onQuery, Modifier.weight(1f).padding(vertical = 8.dp), singleLine = true,
                        textStyle = TextStyle(fontFamily = NothingTypography.Ntype82Mono, fontSize = 16.sp, color = colors.foreground),
                        decorationBox = { inner -> Box { if (query.isEmpty()) MonoText("Search photos", color = colors.muted, style = NothingTypography.BodySmall); inner() } })
                    NothingIconButton(onClick = onSearch, colors = colors, size = 40.dp) {
                        Icon(Icons.Outlined.Close, "Close search", tint = colors.foreground, modifier = Modifier.size(20.dp))
                    }
                } else {
                    if (dotDisplay) DotMatrixTitle(title, colors.foreground, Modifier.weight(1f), dotSize = 2.4.dp)
                    else NDotText(title, Modifier.weight(1f), color = colors.foreground, fontSize = 26.dp, letterSpacing = (-1.0).dp)
                    Row(modifier = Modifier.width(8.dp))
                    Row(content = actions)
                    NothingIconButton(onClick = onSearch, colors = colors, size = 40.dp) {
                        Icon(Icons.Outlined.Search, "Search", tint = colors.foreground, modifier = Modifier.size(20.dp))
                    }
                    NothingIconButton(onClick = onSettings, colors = colors, size = 40.dp) {
                        Icon(Icons.Outlined.MoreVert, "Settings", tint = colors.foreground, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }

    @Composable
    private fun NothingSearchBar(colors: PhotosColors, query: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(PhotosSpacing.Radius)),
            colors = colors,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NothingIconButton(onClick = onClose, colors = colors, size = 40.dp) {
                    Icon(Icons.Outlined.Close, "Close", tint = colors.foreground, modifier = Modifier.size(20.dp))
                }
                BasicTextField(query, onQuery, Modifier.weight(1f).padding(vertical = 8.dp), singleLine = true,
                    textStyle = TextStyle(fontFamily = NothingTypography.Ntype82Mono, fontSize = 16.sp, color = colors.foreground),
                    decorationBox = { inner -> Box { if (query.isEmpty()) MonoText("Search photos", color = colors.muted, style = NothingTypography.BodySmall); inner() } })
            }
        }
    }

    // ── Nothing filter row ──
    @Composable
    private fun NothingFilterRow(selected: GalleryFilter, colors: PhotosColors, onSelect: (GalleryFilter) -> Unit) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GalleryFilter.entries.filter { it != GalleryFilter.TRASH || Build.VERSION.SDK_INT >= 30 }.forEach { filter ->
                val active = filter == selected
                NothingPill(
                    onClick = { onSelect(filter) },
                    colors = colors,
                    selected = active,
                    enabled = !(filter == GalleryFilter.TRASH && Build.VERSION.SDK_INT < 30),
                ) {
                    if (active) Icon(Icons.Outlined.Check, null, tint = Color(0xFF000000), modifier = Modifier.size(16.dp))
                    MonoText(filter.label, color = if (active) Color(0xFF000000) else colors.secondary, style = NothingTypography.Button)
                }
            }
        }
    }

    // ── Nothing bottom navigation ──
    @Composable
    private fun NothingBottomNavigation(destination: Destination, colors: PhotosColors, onSelect: (Destination) -> Unit) {
        val navItems = listOf(
            Destination.PHOTOS to ("Photos" to Icons.Outlined.Image),
            Destination.ALBUMS to ("Albums" to Icons.Outlined.Collections),
            Destination.STACK to ("Stack" to Icons.Outlined.Layers),
            Destination.SETTINGS to ("Settings" to Icons.Outlined.Settings),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(PhotosSpacing.Pill))
                .background(colors.surface.copy(alpha = 0.5f))
                .border(1.dp, colors.border, RoundedCornerShape(PhotosSpacing.Pill))
                .padding(horizontal = 4.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            navItems.forEach { (id, item) ->
                val active = id == destination
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (active) colors.accent else Color.Transparent)
                        .clickable { onSelect(id) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(item.second, item.first, tint = if (active) Color(0xFF000000) else colors.muted, modifier = Modifier.size(20.dp))
                    MonoText(item.first, color = if (active) Color(0xFF000000) else colors.muted, style = NothingTypography.Caption)
                }
            }
        }
    }

    // ── Nothing permission card ──
    @Composable
    private fun NothingPermissionCard(colors: PhotosColors, onRequest: () -> Unit, onPick: () -> Unit) {
        GlassCard(modifier = Modifier.fillMaxSize().padding(32.dp), colors = colors) {
            Column(verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.PhotoLibrary, null, tint = colors.secondary, modifier = Modifier.size(44.dp))
                Spacer(Modifier.height(16.dp))
                MonoText("YOUR PHOTOS STAY HERE", color = colors.foreground, style = NothingTypography.SectionLabel)
                Spacer(Modifier.height(8.dp))
                MonoText("Allow access to show your local photos and videos. Photos does not upload your library.",
                    color = colors.secondary, style = NothingTypography.BodySmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
                Spacer(Modifier.height(16.dp))
                NothingPill(onClick = onRequest, colors = colors) { MonoText("CHOOSE ACCESS", color = Color(0xFF000000)) }
                Spacer(Modifier.height(8.dp))
                NothingPill(onClick = onPick, colors = colors, selected = false) { MonoText("PICK PHOTOS INSTEAD", color = colors.accent) }
            }
        }
    }

    // ── Nothing empty gallery ──
    @Composable
    private fun NothingEmptyGallery(filter: GalleryFilter, colors: PhotosColors, onAdd: () -> Unit) {
        GlassCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp), colors = colors) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                MonoText(if (filter == GalleryFilter.TRASH) "TRASH IS EMPTY" else "A LITTLE SPACE TO FILL",
                    color = colors.foreground, style = NothingTypography.SectionLabel)
                Spacer(Modifier.height(7.dp))
                MonoText(if (filter == GalleryFilter.TRASH) "Items moved here can be restored or permanently deleted."
                    else "Your camera roll is quiet. Pick a photo to bring it in.",
                    color = colors.secondary, style = NothingTypography.BodySmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
                if (filter != GalleryFilter.TRASH) {
                    Spacer(Modifier.height(14.dp))
                    NothingPill(onClick = onAdd, colors = colors, selected = true) { MonoText("CHOOSE PHOTOS", color = Color(0xFF000000)) }
                }
            }
        }
    }

    @Composable
    private fun NothingEmptyAlbum(colors: PhotosColors, onAdd: () -> Unit) {
        GlassCard(modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp), colors = colors) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                MonoText("THIS ALBUM IS EMPTY", color = colors.foreground, style = NothingTypography.SectionLabel)
                Spacer(Modifier.height(8.dp))
                MonoText("Add photos or videos from the device picker. Your originals stay where they are.",
                    color = colors.secondary, style = NothingTypography.BodySmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
                Spacer(Modifier.height(15.dp))
                NothingPill(onClick = onAdd, colors = colors, selected = true) { MonoText("ADD MEDIA", color = Color(0xFF000000)) }
            }
        }
    }

    // ── Nothing media grid ──
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun NothingMediaGrid(
        media: List<MediaItem>, settings: AppSettings, colors: PhotosColors, loading: Boolean,
        favorites: Set<String>, selected: Set<String>, showDates: Boolean,
        onClick: (MediaItem) -> Unit, onLongClick: (MediaItem) -> Unit,
    ) {
        if (loading && media.isEmpty()) {
            GlassCard(modifier = Modifier.fillMaxSize(), colors = colors) {
                CircularProgressIndicator(color = colors.accent, modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            }
            return
        }
        val groups = if (showDates) media.groupBy { dateHeading(it.date) } else linkedMapOf("" to media)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = if (maxWidth >= 600.dp) (settings.columns + 2).coerceAtMost(6) else settings.columns
            LazyVerticalGrid(columns = GridCells.Fixed(columns), contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(settings.spacing.dp), verticalArrangement = Arrangement.spacedBy(settings.spacing.dp)) {
                groups.forEach { (date, group) ->
                    if (date.isNotBlank()) item(span = { GridItemSpan(maxLineSpan) }) {
                        MonoText(date, Modifier.fillMaxWidth().padding(start = 8.dp, top = 12.dp, bottom = 4.dp),
                            color = colors.foreground, style = NothingTypography.SectionLabel)
                    }
                    items(group, key = { it.uri.toString() }) { mediaItem ->
                        NothingMediaTile(mediaItem, settings, colors, mediaItem.uri.toString() in favorites, mediaItem.uri.toString() in selected,
                            onClick = { onClick(mediaItem) }, onLongClick = { onLongClick(mediaItem) })
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun NothingMediaTile(item: MediaItem, settings: AppSettings, colors: PhotosColors, favorite: Boolean, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
        val radius = if (settings.rounded) 14.dp else 2.dp
        GlassCard(
            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(radius)),
            colors = colors,
        ) {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(radius)).background(Color.Transparent)) {
                AsyncImage(model = item.uri, contentDescription = item.name.ifBlank { if (item.isVideo) "Video" else "Photo" },
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
                if (item.isVideo && settings.showVideoDuration) {
                    Text(formatDuration(item.duration), Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(6.dp))
                        .background(Color(0xAA000000)).padding(horizontal = 6.dp, vertical = 3.dp),
                        color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium, fontFamily = NothingTypography.Ntype82Mono)
                    Icon(Icons.Outlined.PlayArrow, "Video", tint = Color.White, modifier = Modifier.align(Alignment.BottomStart).padding(8.dp).size(18.dp))
                }
                if (favorite) Icon(Icons.Outlined.Favorite, "Favorite", tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(16.dp))
                if (selected) Box(Modifier.fillMaxSize().background(colors.accent.copy(alpha = 0.35f)))
                if (selected) Icon(Icons.Outlined.CheckCircle, "Selected", tint = colors.accent, modifier = Modifier.align(Alignment.TopEnd).padding(9.dp).size(24.dp))
            }
        }
    }

    // ── Nothing selection bar ──
    @Composable
    private fun NothingSelectionBar(
        items: List<MediaItem>, colors: PhotosColors, allItems: List<MediaItem>, selectedCount: Int,
        onFavorite: () -> Unit, onShare: () -> Unit, onRemove: () -> Unit, removeLabel: String,
        onPermanentDelete: (() -> Unit)? = null, onSetCover: (() -> Unit)? = null,
        onSelectAll: () -> Unit = {}, allSelected: Boolean = false,
    ) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(PhotosSpacing.Pill))
                .padding(horizontal = 6.dp, vertical = 3.dp),
            colors = colors,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                MonoText("$selectedCount SELECTED", color = colors.secondary, style = NothingTypography.Caption)
                if (allItems.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    NothingPill(onClick = onSelectAll, colors = colors, selected = allSelected) {
                        MonoText(if (allSelected) "DESELECT ALL" else "SELECT ALL", color = if (allSelected) Color(0xFF000000) else colors.accent)
                    }
                }
                NothingPill(onClick = onFavorite, colors = colors) {
                    Icon(Icons.Outlined.FavoriteBorder, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    MonoText("FAV", color = colors.accent, style = NothingTypography.Caption)
                }
                NothingPill(onClick = onShare, colors = colors) {
                    Icon(Icons.Outlined.Share, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    MonoText("SHARE", color = colors.accent, style = NothingTypography.Caption)
                }
                if (onSetCover != null) NothingPill(onClick = onSetCover, colors = colors) {
                    Icon(Icons.Outlined.Image, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    MonoText("COVER", color = colors.accent, style = NothingTypography.Caption)
                }
                NothingPill(onClick = onRemove, colors = colors) {
                    val restore = removeLabel == "RESTORE"
                    Icon(if (restore) Icons.Outlined.Restore else Icons.Outlined.DeleteOutline, null, modifier = Modifier.size(18.dp),
                        tint = if (restore) colors.foreground else Color(0xFFFF453A))
                    Spacer(Modifier.width(4.dp))
                    MonoText(removeLabel, color = if (restore) colors.foreground else Color(0xFFFF453A), style = NothingTypography.Caption)
                }
                if (onPermanentDelete != null) NothingPill(onClick = onPermanentDelete, colors = colors) {
                    Icon(Icons.Outlined.DeleteForever, "Delete permanently", modifier = Modifier.size(18.dp), tint = Color(0xFFFF453A))
                }
            }
        }
    }

    // ── Nothing subpage header ──
    @Composable
    private fun SubpageHeader(title: String, colors: PhotosColors, dotDisplay: Boolean, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 10.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            NothingIconButton(onClick = onBack, colors = colors, size = 40.dp) {
                Icon(Icons.Outlined.ArrowBack, "Back", tint = colors.foreground, modifier = Modifier.size(20.dp))
            }
            if (dotDisplay) DotMatrixTitle(title, colors.foreground, Modifier.weight(1f), dotSize = 2.2.dp)
            else NDotText(title, Modifier.weight(1f), color = colors.foreground, fontSize = 24.dp, letterSpacing = (-0.8).dp)
            Row(content = actions)
        }
    }

    // ── Nothing albums ──
    @Composable
    private fun NothingAlbumsContent(
        media: List<MediaItem>, store: PhotosStore, colors: PhotosColors, settings: AppSettings,
        onOpen: (AlbumTarget) -> Unit, onCreate: () -> Unit,
        onRename: (UserAlbum) -> Unit, onDelete: (UserAlbum) -> Unit,
    ) {
        val favorites = store.favorites()
        val folders = media.filter { it.folder.isNotBlank() }.groupBy { it.folder }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
        val customAlbums = store.albums()
        LazyColumn(contentPadding = PaddingValues(horizontal = PhotosSpacing.Screen, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    MonoText("DEVICE LIBRARY", color = colors.secondary, style = NothingTypography.SectionLabel)
                    Spacer(Modifier.width(8.dp))
                    MonoText("${media.size} ITEMS", color = colors.muted, style = NothingTypography.BodySmall)
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val photos = media.filterNot { it.isVideo }
                        NothingAlbumCard("All Photos", photos.size, photos.firstOrNull(), Icons.Outlined.Image, colors, Modifier.weight(1f), shape = AlbumShape.shapeFor(settings.albumShape)) {
                            onOpen(AlbumTarget("all", "All Photos", false))
                        }
                        val favItems = media.filter { it.uri.toString() in favorites }
                        NothingAlbumCard("Favorites", favItems.size, favItems.firstOrNull(), Icons.Outlined.FavoriteBorder, colors, Modifier.weight(1f), shape = AlbumShape.shapeFor(settings.albumShape)) {
                            onOpen(AlbumTarget("favorites", "Favorites", false))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val videos = media.filter { it.isVideo }
                        NothingAlbumCard("Videos", videos.size, videos.firstOrNull(), Icons.Outlined.PlayArrow, colors, Modifier.weight(1f), shape = AlbumShape.shapeFor(settings.albumShape)) {
                            onOpen(AlbumTarget("videos", "Videos", false))
                        }
                        val shots = media.filter { it.isScreenshot }
                        NothingAlbumCard("Screenshots", shots.size, shots.firstOrNull(), Icons.Outlined.PhotoCamera, colors, Modifier.weight(1f), shape = AlbumShape.shapeFor(settings.albumShape)) {
                            onOpen(AlbumTarget("screenshots", "Screenshots", false))
                        }
                    }
                }
            }
            if (folders.isNotEmpty()) {
                item { SectionHeading("DEVICE FOLDERS", colors) }
                folders.toList().chunked(2).forEach { row ->
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { (name, entries) ->
                                NothingAlbumCard(name, entries.size, entries.firstOrNull(), Icons.Outlined.Folder, colors, Modifier.weight(1f), shape = AlbumShape.shapeFor(settings.albumShape)) {
                                    onOpen(AlbumTarget("folder:$name", name, false))
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    MonoText("MY ALBUMS", color = colors.secondary, style = NothingTypography.SectionLabel)
                    Spacer(Modifier.width(8.dp))
                    NothingPill(onClick = onCreate, colors = colors, selected = false) {
                        Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        MonoText("NEW ALBUM", color = colors.accent, style = NothingTypography.Caption)
                    }
                }
            }
            if (customAlbums.isEmpty()) {
                item { MonoText("Your own collections live here. Create one to group items without moving the originals.",
                    color = colors.muted, style = NothingTypography.BodySmall, maxLines = 2, modifier = Modifier.padding(bottom = 20.dp)) }
            } else customAlbums.chunked(2).forEach { row ->
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { album ->
                            val entries = media.filter { it.uri.toString() in album.uris }
                            val selectedCover = store.albumCover(album.id)?.let { uri -> entries.firstOrNull { it.uri.toString() == uri } }
                            NothingAlbumCard(album.name, album.uris.size, selectedCover ?: entries.firstOrNull(), Icons.Outlined.Collections, colors, Modifier.weight(1f), custom = true,
                                onClick = { onOpen(AlbumTarget(album.id, album.name, true, album.uris)) },
                                onLongClick = { onRename(album) }, onRename = { onRename(album) }, onDelete = { onDelete(album) })
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun NothingAlbumCard(
        title: String, count: Int, cover: MediaItem?, icon: androidx.compose.ui.graphics.vector.ImageVector,
        colors: PhotosColors, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(PhotosSpacing.Radius),
        custom: Boolean = false,
        onLongClick: () -> Unit = {}, onRename: () -> Unit = {}, onDelete: () -> Unit = {}, onClick: () -> Unit,
    ) {
        var showMenu by remember { mutableStateOf(false) }
        GlassCard(modifier = modifier.padding(10.dp).combinedClickable(onClick = onClick, onLongClick = onLongClick),
            colors = colors,
        ) {
            Box(Modifier.fillMaxWidth().aspectRatio(1.38f).clip(shape).background(colors.raised), contentAlignment = Alignment.Center) {
                if (cover != null) AsyncImage(cover.uri, "Cover for $title", Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                else Icon(icon, null, Modifier.size(32.dp), tint = colors.secondary)
                if (custom) NothingIconButton(onClick = { showMenu = true }, colors = colors, size = 38.dp) {
                    Icon(Icons.Outlined.MoreVert, "Album options", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(text = { MonoText("Rename", color = colors.foreground) }, leadingIcon = { Icon(Icons.Outlined.Edit, null) }, onClick = { showMenu = false; onRename() })
                    DropdownMenuItem(text = { MonoText("Delete album", color = Color(0xFFFF453A)) }, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = Color(0xFFFF453A)) }, onClick = { showMenu = false; onDelete() })
                }
            }
            Spacer(Modifier.height(10.dp))
            MonoText(title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = colors.foreground, style = NothingTypography.Body)
            Spacer(Modifier.height(2.dp))
            MonoText("$count ${if (count == 1) "item" else "items"}", color = colors.secondary, style = NothingTypography.BodySmall)
        }
    }

    // ── Nothing explore ──
    @Composable
    private fun NothingStackContent(
        media: List<MediaItem>, settings: AppSettings, colors: PhotosColors,
        onOpen: (MediaItem) -> Unit, onDismiss: (MediaItem) -> Unit,
    ) {
        val stack = media.take(8)
        LazyColumn(contentPadding = PaddingValues(horizontal = PhotosSpacing.Screen, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    MonoText("STACK", color = colors.secondary, style = NothingTypography.SectionLabel)
                    Spacer(Modifier.width(8.dp))
                    MonoText("${stack.size} RECENT", color = colors.muted, style = NothingTypography.BodySmall)
                }
            }
            item {
                Box(Modifier.fillMaxWidth().height(340.dp)) {
                    stack.withIndex().forEach { (index, item) ->
                        val fromTop = stack.size - index - 1
                        val offsetY = (fromTop * 14).dp
                        val scale = 1f - (fromTop * 0.04f)
                        val rotate = (fromTop * 1.0f)
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .offset(y = offsetY)
                                .graphicsLayer(scaleX = scale, scaleY = scale, rotationZ = rotate, transformOrigin = TransformOrigin.Center)
                                .width(220.dp)
                                .height(300.dp)
                                .clickable { onOpen(item) }
                        ) {
                            GlassCard(modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)), colors = colors) {
                                AsyncImage(item.uri, item.name, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                                if (item.isVideo) Icon(Icons.Outlined.PlayArrow, "Video", tint = Color.White, modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp).size(24.dp))
                                MonoText(item.name.take(14), Modifier.align(Alignment.BottomCenter).padding(10.dp), color = Color.White, style = NothingTypography.BodySmall, maxLines = 1)
                            }
                        }
                    }
                }
            }
            item {
                MonoText("Flick through the heap — tap any photo to open it.", color = colors.muted, style = NothingTypography.BodySmall)
            }
        }
    }

    // ── Nothing settings ──
    @Composable
    private fun NothingSettingsContent(settings: AppSettings, colors: PhotosColors, onUpdate: (AppSettings) -> Unit, onRepo: () -> Unit) {
        val context = LocalContext.current
        LazyColumn(contentPadding = PaddingValues(horizontal = PhotosSpacing.Screen, top = 10.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(PhotosSpacing.Control)) {
            item {
                if (settings.dotDisplay) DotMatrixTitle("Settings", colors.foreground, Modifier.padding(start = 4.dp, bottom = 6.dp), dotSize = 2.0.dp)
                else NDotText("Settings", Modifier.padding(start = 4.dp, bottom = 6.dp), color = colors.foreground, fontSize = 22.dp)
            }
            item {
                GlassCard(Modifier.fillMaxWidth(), colors) {
                    Row(Modifier.fillMaxWidth().clickable(onClick = onRepo), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp).clip(CircleShape).background(colors.raised), contentAlignment = Alignment.Center) {
                            MonoText("N", color = colors.foreground, fontSize = 24.sp, fontWeight = FontWeight.Light)
                        }
                        Spacer(Modifier.width(14.dp))
                        MonoText("Maintained and owned by Neptunium", Modifier.weight(1f), color = colors.foreground, style = NothingTypography.Body)
                        Icon(Icons.Outlined.ChevronRight, "Open repository", tint = colors.secondary)
                    }
                }
            }
            item { SectionHeading("APPEARANCE", colors) }
            item {
                GlassCard(Modifier.fillMaxWidth(), colors) {
                    Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
                        MonoText("Theme", color = colors.foreground, style = NothingTypography.Body)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            AppTheme.entries.forEach { theme ->
                                val selected = settings.theme == theme
                                NothingPill(
                                    onClick = { onUpdate(settings.copy(theme = theme)) },
                                    colors = colors,
                                    selected = selected,
                                ) {
                                    MonoText(theme.name.lowercase().replaceFirstChar { it.uppercase() },
                                        color = if (selected) colors.background else colors.secondary, style = NothingTypography.Button)
                                }
                            }
                        }
                        MonoText("Accent colour", color = colors.foreground, style = NothingTypography.Body)
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            listOf(0xFFFFFFFF to "White", 0xFFFF453A to "Red", 0xFF7C83FF to "Periwinkle", 0xFF7BCFA5 to "Mint", 0xFFFFC857 to "Amber").forEach { (accent, accentName) ->
                                val active = settings.accent == accent
                                Box(Modifier.size(40.dp).clip(CircleShape).background(Color(accent)).clickable { onUpdate(settings.copy(accent = accent)) }
                                    .semantics { role = Role.RadioButton; this.selected = active; contentDescription = "Accent colour $accentName" }
                                    .padding(if (active) 3.dp else 0.dp).clip(CircleShape).background(Color(accent)), contentAlignment = Alignment.Center) {
                                    if (active) Icon(Icons.Outlined.Check, "Selected accent", tint = if (accent == 0xFFFFFFFF) Color.Black else Color.White, modifier = Modifier.size(17.dp))
                                }
                            }
                        }
                        HorizontalDivider(color = colors.border)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                MonoText("Grid columns", color = colors.foreground, style = NothingTypography.Body)
                                MonoText("${settings.columns} columns", color = colors.secondary, style = NothingTypography.BodySmall)
                            }
                            NothingIconButton(onClick = { onUpdate(settings.copy(columns = (settings.columns - 1).coerceAtLeast(2))) }, enabled = settings.columns > 2, colors = colors, size = 40.dp) {
                                Icon(Icons.Outlined.Remove, "Fewer columns", tint = colors.foreground, modifier = Modifier.size(18.dp))
                            }
                            MonoText("${settings.columns}", color = colors.foreground, modifier = Modifier.width(22.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = NothingTypography.Body)
                            NothingIconButton(onClick = { onUpdate(settings.copy(columns = (settings.columns + 1).coerceAtMost(5))) }, enabled = settings.columns < 5, colors = colors, size = 40.dp) {
                                Icon(Icons.Outlined.Add, "More columns", tint = colors.foreground, modifier = Modifier.size(18.dp))
                            }
                        }
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                MonoText("Thumbnail spacing", Modifier.weight(1f), color = colors.foreground, style = NothingTypography.Body)
                                MonoText("${settings.spacing} dp", color = colors.secondary, style = NothingTypography.BodySmall)
                            }
                            Slider(value = settings.spacing.toFloat(), onValueChange = { onUpdate(settings.copy(spacing = it.roundToInt())) }, valueRange = 0f..12f, steps = 11)
                        }
                        PreferenceSwitch("Rounded thumbnails", "Use soft corners in the media grid", settings.rounded, colors) { onUpdate(settings.copy(rounded = it)) }
                        PreferenceSwitch("Dot matrix headings", "Use the display style in page titles", settings.dotDisplay, colors) { onUpdate(settings.copy(dotDisplay = it)) }
                        MonoText("Album shape", color = colors.foreground, style = NothingTypography.Body)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            AlbumShape.all.forEach { (key, label) ->
                                val active = settings.albumShape == key
                                NothingPill(
                                    onClick = { onUpdate(settings.copy(albumShape = key)) },
                                    colors = colors,
                                    selected = active,
                                ) {
                                    MonoText(label, color = if (active) Color(0xFF000000) else colors.accent, style = NothingTypography.Button)
                                }
                            }
                        }
                    }
                }
            }
            item { SectionHeading("GALLERY PREFERENCES", colors) }
            item {
                GlassCard(Modifier.fillMaxWidth(), colors) {
                    Column {
                        PreferenceSwitch("Newest first", "Sort the timeline by capture date", settings.sortNewestFirst, colors) { onUpdate(settings.copy(sortNewestFirst = it)) }
                        PreferenceSwitch("Show screenshots", "Include screenshots in All Photos", settings.showScreenshots, colors) { onUpdate(settings.copy(showScreenshots = it)) }
                        PreferenceSwitch("Show date headings", "Group media into day sections", settings.showDates, colors) { onUpdate(settings.copy(showDates = it)) }
                        PreferenceSwitch("Video duration", "Show length on video thumbnails", settings.showVideoDuration, colors) { onUpdate(settings.copy(showVideoDuration = it)) }
                        PreferenceSwitch("Auto-play videos", "Start videos when they open", settings.autoPlayVideos, colors) { onUpdate(settings.copy(autoPlayVideos = it)) }
                        PreferenceSwitch("Remember last album", "Reopen the last album from Albums", settings.rememberAlbum, colors) { onUpdate(settings.copy(rememberAlbum = it)) }
                    }
                }
            }
            item { SectionHeading("PRIVACY", colors) }
            item {
                GlassCard(Modifier.fillMaxWidth(), colors) {
                    Column {
                        MonoText("LOCAL BY DESIGN", color = colors.foreground, style = NothingTypography.SectionLabel)
                        Spacer(Modifier.height(6.dp))
                        MonoText("Photos reads media on this device for your library. It does not upload your photos or use analytics. Android controls the media access you grant.",
                            color = colors.secondary, style = NothingTypography.BodySmall, lineHeight = 19.sp)
                    }
                }
            }
            item { SectionHeading("ABOUT", colors) }
            item {
                GlassCard(Modifier.fillMaxWidth(), colors) {
                    Column {
                        AboutLine("Application", "Photos", colors)
                        AboutLine("Version", BuildConfig.VERSION_NAME, colors)
                        AboutLine("License", "GPL-3.0", colors)
                        Row(Modifier.fillMaxWidth().clickable(onClick = onRepo).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            MonoText("Repository", Modifier.weight(1f), color = colors.foreground)
                            MonoText("github.com/neptuniumnet/photos", color = colors.secondary, style = NothingTypography.BodySmall)
                            Spacer(Modifier.width(5.dp))
                            Icon(Icons.Outlined.OpenInNew, "Open GitHub repository", tint = colors.secondary, modifier = Modifier.size(16.dp))
                        }
                        Row(Modifier.fillMaxWidth().clickable {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/neptuniumnet/photos/issues/new"))) }
                        }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            MonoText("Report an issue", Modifier.weight(1f), color = colors.foreground)
                            MonoText("GitHub Issues", color = colors.secondary, style = NothingTypography.BodySmall)
                            Spacer(Modifier.width(5.dp))
                            Icon(Icons.Outlined.OpenInNew, "Open GitHub issues", tint = colors.secondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun PreferenceSwitch(title: String, description: String, checked: Boolean, colors: PhotosColors, onChange: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp, horizontal = 1.dp)) {
                MonoText(title, color = colors.foreground, style = NothingTypography.Body)
                MonoText(description, color = colors.secondary, style = NothingTypography.BodySmall)
            }
            Spacer(Modifier.width(8.dp))
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }

    @Composable
    private fun AboutLine(title: String, value: String, colors: PhotosColors) {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            MonoText(title, Modifier.weight(1f), color = colors.foreground)
            MonoText(value, color = colors.secondary, style = NothingTypography.BodySmall)
        }
    }

    @Composable
    private fun NameAlbumDialog(title: String, action: String, colors: PhotosColors, initialName: String = "", onDismiss: () -> Unit, onSave: (String) -> Unit) {
        var name by remember(title, initialName) { mutableStateOf(initialName) }
        AlertDialog(onDismissRequest = onDismiss, containerColor = colors.surface,
            title = { MonoText(title, color = colors.foreground) },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it.take(48) }, label = { MonoText("Album name") }, singleLine = true,
                    shape = RoundedCornerShape(14.dp), colors = OutlinedTextFieldDefaults.colors(focusedTextColor = colors.foreground, unfocusedTextColor = colors.foreground,
                        focusedBorderColor = colors.accent, unfocusedBorderColor = colors.border, focusedLabelColor = colors.accent, unfocusedLabelColor = colors.secondary))
            },
            confirmButton = { TextButton(onClick = { onSave(name.trim()) }, enabled = name.isNotBlank()) { MonoText(action) } },
            dismissButton = { TextButton(onClick = onDismiss) { MonoText("CANCEL") } })
    }

    @Composable
    private fun ConfirmDialog(title: String, message: String, action: String, colors: PhotosColors, onDismiss: () -> Unit, onConfirm: () -> Unit) {
        AlertDialog(onDismissRequest = onDismiss, containerColor = colors.surface,
            title = { MonoText(title, color = colors.foreground) },
            text = { MonoText(message, color = colors.secondary, lineHeight = 19.sp) },
            confirmButton = { TextButton(onClick = onConfirm) { MonoText(action, color = Color(0xFFFF453A)) } },
            dismissButton = { TextButton(onClick = onDismiss) { MonoText("CANCEL") } })
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun NothingViewer(
        item: MediaItem, media: List<MediaItem>, favorite: Boolean, settings: AppSettings, colors: PhotosColors,
        actionsVisible: Boolean, onToggleChrome: () -> Unit, onFavorite: () -> Unit,
        onShare: () -> Unit, onTrash: () -> Unit, onClose: () -> Unit, onNext: (Int) -> Unit,
    ) {
        val density = LocalDensity.current
        var scale by remember(item.uri) { mutableFloatStateOf(1f) }
        var offset by remember(item.uri) { mutableStateOf(Offset.Zero) }
        var detailsVisible by remember(item.uri) { mutableStateOf(false) }
        val transformState = rememberTransformableState { zoomChange, panChange, _ ->
            val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
            scale = nextScale
            if (nextScale <= 1f) offset = Offset.Zero else offset += panChange
        }
        val index = media.indexOfFirst { it.uri == item.uri }.coerceAtLeast(0)
        Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                if (item.isVideo) {
                    AndroidView(factory = { viewContext: android.content.Context ->
                        VideoView(viewContext).apply {
                            val controller = MediaController(viewContext)
                            controller.setAnchorView(this)
                            setMediaController(controller)
                            setVideoURI(item.uri)
                            setOnPreparedListener { player ->
                                player.isLooping = false
                                if (settings.autoPlayVideos) start()
                            }
                        }
                    }, modifier = Modifier.fillMaxSize(), key = item.uri,
                    onRelease = { view: android.view.View -> view.stopPlayback() })
                } else {
                    AsyncImage(item.uri, item.name, Modifier.fillMaxSize()
                        .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y, transformOrigin = TransformOrigin.Center)
                        .transformable(transformState)
                        .pointerInput(item.uri) {
                            detectTapGestures(onTap = { onToggleChrome() }, onDoubleTap = {
                                scale = if (scale > 1f) 1f else 2.5f
                                if (scale == 1f) offset = Offset.Zero
                            })
                        }, contentScale = androidx.compose.ui.layout.ContentScale.Fit)
                }
                if (!item.isVideo) {
                    Box(Modifier.fillMaxSize().pointerInput(item.uri) {
                        var horizontal = 0f
                        detectHorizontalDragGestures(onHorizontalDrag = { _, delta -> horizontal += delta }, onDragEnd = {
                            if (horizontal > with(density) { 58.dp.toPx() }) onNext(-1)
                            if (horizontal < -with(density) { 58.dp.toPx() }) onNext(1)
                            horizontal = 0f
                        })
                    })
                }
                if (actionsVisible) {
                    Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color(0xB8000000)).padding(start = 8.dp, end = 8.dp, top = 7.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        NothingIconButton(onClick = onClose, colors = colors, size = 44.dp) {
                            Icon(Icons.Outlined.Close, "Close viewer", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                            MonoText(item.name.ifBlank { if (item.isVideo) "Video" else "Photo" }, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = NothingTypography.Ntype82Mono)
                            MonoText(dateHeading(item.date), color = Color(0xFFBBBBBB), fontSize = 11.sp, fontFamily = NothingTypography.Ntype82Mono)
                        }
                        NothingIconButton(onClick = onFavorite, colors = colors, size = 44.dp) {
                            Icon(if (favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, if (favorite) "Remove from favorites" else "Add to favorites", tint = if (favorite) colors.accent else Color.White, modifier = Modifier.size(20.dp))
                        }
                        NothingIconButton(onClick = onShare, colors = colors, size = 44.dp) {
                            Icon(Icons.Outlined.Share, "Share", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        if (Build.VERSION.SDK_INT >= 30) NothingIconButton(onClick = onTrash, colors = colors, size = 44.dp) {
                            Icon(if (item.trashed) Icons.Outlined.Restore else Icons.Outlined.DeleteOutline,
                                if (item.trashed) "Restore from trash" else "Move to trash", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                    Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xB8000000)).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        MonoText("${(index + 1).coerceAtLeast(1)} / ${media.size}", Modifier.weight(1f).padding(start = 7.dp), color = Color.White, fontSize = 12.sp, fontFamily = NothingTypography.Ntype82Mono)
                        NothingIconButton(onClick = { detailsVisible = true }, colors = colors, size = 44.dp) {
                            Icon(Icons.Outlined.Info, "Media details", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
            if (detailsVisible) ModalBottomSheet(onDismissRequest = { detailsVisible = false }, containerColor = colors.surface) {
                GlassCard(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 28.dp), colors = colors) {
                    Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
                        MonoText("MEDIA DETAILS", color = colors.foreground, style = NothingTypography.SectionLabel)
                        DetailRow("Name", item.name, colors)
                        DetailRow("Date", SimpleDateFormat("EEE, MMM d, yyyy · h:mm a", Locale.getDefault()).format(Date(item.date)), colors)
                        DetailRow("Dimensions", if (item.width > 0) "${item.width} × ${item.height}" else "Not available", colors)
                        DetailRow("Size", if (item.size > 0) formatBytes(item.size) else "Not available", colors)
                        DetailRow("Type", item.mimeType.ifBlank { "Unknown" }, colors)
                        DetailRow("Folder", item.folder.ifBlank { "Device library" }, colors)
                    }
                }
            }
        }
    }

    @Composable
    private fun DetailRow(label: String, value: String, colors: PhotosColors) {
        Row(verticalAlignment = Alignment.Top) {
            MonoText(label, Modifier.width(95.dp), color = colors.secondary, style = NothingTypography.BodySmall)
            MonoText(value, Modifier.weight(1f), color = colors.foreground, style = NothingTypography.BodySmall)
        }
    }

    private fun dateHeading(timestamp: Long): String = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(timestamp))
    private fun formatDuration(milliseconds: Long): String = "%d:%02d".format(Locale.getDefault(), milliseconds / 60000, (milliseconds / 1000) % 60)
    private fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024L * 1024 -> "%.1f KB".format(Locale.getDefault(), bytes / 1024f)
        bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(Locale.getDefault(), bytes / (1024f * 1024))
        else -> "%.2f GB".format(Locale.getDefault(), bytes / (1024f * 1024 * 1024))
    }

    private fun readExternalMedia(context: android.content.Context, uri: Uri): MediaItem {
        var name = uri.lastPathSegment.orEmpty()
        var size = 0L
        runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameColumn = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    val sizeColumn = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                    if (nameColumn >= 0) name = cursor.getString(nameColumn) ?: name
                    if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) size = cursor.getLong(sizeColumn)
                }
            }
        }
        return MediaItem(uri, name, context.contentResolver.getType(uri).orEmpty(), System.currentTimeMillis() / 1000,
            0, size, 0, 0, 0, "Imported")
    }
}
