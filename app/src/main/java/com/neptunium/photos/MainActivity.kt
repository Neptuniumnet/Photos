package com.neptunium.photos

import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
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

private enum class Destination { PHOTOS, ALBUMS, EXPLORE, SETTINGS }
private enum class GalleryFilter(val label: String) { ALL("All"), PHOTOS("Photos"), VIDEOS("Videos"), FAVORITES("Favorites"), SCREENSHOTS("Screenshots"), RECENT("Recent"), TRASH("Trash") }
private data class AlbumTarget(val id: String, val name: String, val custom: Boolean, val uris: Set<String> = emptySet())

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { PhotosApp() }
    }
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
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { uris ->
        if (uris.isNotEmpty()) {
            val persistentUris = uris.filter { uri -> runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess }
            store.rememberPicked(persistentUris)
            hasAccess = true
            pickerItems = uris.map { uri ->
                MediaItem(uri, uri.lastPathSegment.orEmpty(), context.contentResolver.getType(uri).orEmpty(), System.currentTimeMillis() / 1000,
                    0, 0, 0, 0, 0, "")
            }
            refreshToken++
            toast = "Added ${uris.size} ${if (uris.size == 1) "item" else "items"}"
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
        Scaffold(
            containerColor = colors.background,
            bottomBar = {
                if (viewer == null && albumTarget == null && selectedUris.isEmpty()) {
                    BottomNavigation(destination, colors) { destination = it }
                }
            },
            snackbarHost = { SnackbarHost(hostState = snackbarHost) },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).background(colors.background)) {
              AnimatedContent(
                targetState = destination to (albumTarget != null),
                transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(100)) },
                label = "destination-transition",
              ) { (activeDestination, showingAlbum) ->
                if (showingAlbum && albumTarget != null) {
                    SubpageHeader(albumTarget!!.name, colors, settings.dotDisplay, onBack = back, actions = {
                        if (albumTarget!!.custom) {
                            HeaderAction(Icons.Outlined.Add, "Add media", colors) { documentPicker.launch(arrayOf("image/*", "video/*")) }
                            HeaderAction(Icons.Outlined.Edit, "Rename album", colors) { renameAlbum = store.albums().firstOrNull { it.id == albumTarget!!.id } }
                        }
                    })
                    if (selectedUris.isNotEmpty()) {
                        SelectionActions(selectedItems, colors, onFavorite = { selectedItems.forEach { store.toggleFavorite(it.uri) }; refreshToken++; selectedUris = emptySet() },
                            onShare = { shareMedia(selectedItems.map { it.uri }) }, onRemove = {
                                if (albumTarget!!.custom) {
                                    val keep = albumTarget!!.uris - selectedUris
                                    store.setAlbumItems(albumTarget!!.id, keep)
                                    albumTarget = albumTarget!!.copy(uris = keep)
                                } else mediaRequest(selectedItems.map { it.uri }, true)
                                selectedUris = emptySet()
                            }, removeLabel = if (albumTarget!!.custom) "REMOVE FROM ALBUM" else "MOVE TO TRASH",
                            onSetCover = if (albumTarget!!.custom) ({ selectedItems.firstOrNull()?.let { store.setAlbumCover(albumTarget!!.id, it.uri) }; selectedUris = emptySet() }) else null,
                            showRemove = albumTarget!!.custom || Build.VERSION.SDK_INT >= 30)
                    }
                    if (!hasAccess && !albumTarget!!.custom) {
                        PermissionCard(colors,
                            onRequest = { permissionLauncher.launch(readPermissions()) },
                            onPick = { picker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) })
                    } else {
                        MediaGrid(currentItems, settings, colors, loading, store.favorites(), selectedUris,
                            showDates = settings.showDates, onClick = { item ->
                                if (selectedUris.isNotEmpty()) selectedUris = if (item.uri.toString() in selectedUris) selectedUris - item.uri.toString() else selectedUris + item.uri.toString()
                                else viewer = item
                            }, onLongClick = { item -> selectedUris = selectedUris + item.uri.toString() })
                        if (currentItems.isEmpty() && !loading) {
                            if (albumTarget!!.custom) EmptyCustomAlbum(colors) { documentPicker.launch(arrayOf("image/*", "video/*")) }
                            else EmptyGallery(GalleryFilter.ALL, colors) {
                                picker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                            }
                        }
                    }
                } else when (activeDestination) {
                    Destination.PHOTOS -> {
                        TopHeader("Photos", colors, settings.dotDisplay, searchOpen, searchQuery, onSearch = { searchOpen = !searchOpen; if (searchOpen) searchQuery = "" }, onQuery = { searchQuery = it }, onSettings = { destination = Destination.SETTINGS })
                        if (!hasAccess) PermissionCard(colors,
                            onRequest = { permissionLauncher.launch(readPermissions()) },
                            onPick = { picker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) })
                        else {
                            FilterRow(filter, colors) { filter = it }
                            if (selectedUris.isNotEmpty()) SelectionActions(selectedItems, colors,
                                onFavorite = { selectedItems.forEach { store.toggleFavorite(it.uri) }; refreshToken++; selectedUris = emptySet() },
                                onShare = { shareMedia(selectedItems.map { it.uri }) },
                                onRemove = { if (filter == GalleryFilter.TRASH) mediaRequest(selectedItems.map { it.uri }, false) else mediaRequest(selectedItems.map { it.uri }, true) },
                                removeLabel = if (filter == GalleryFilter.TRASH) "RESTORE" else "MOVE TO TRASH",
                                onPermanentDelete = if (filter == GalleryFilter.TRASH) ({ confirmPermanentDelete = true }) else null)
                            MediaGrid(currentItems, settings, colors, loading, store.favorites(), selectedUris, settings.showDates,
                                onClick = { item ->
                                    if (selectedUris.isNotEmpty()) selectedUris = if (item.uri.toString() in selectedUris) selectedUris - item.uri.toString() else selectedUris + item.uri.toString()
                                    else viewer = item
                                }, onLongClick = { item -> selectedUris = selectedUris + item.uri.toString() })
                            if (currentItems.isEmpty() && !loading) EmptyGallery(filter, colors, onAdd = {
                                picker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                            })
                        }
                    }
                    Destination.ALBUMS -> {
                        TopHeader("Albums", colors, settings.dotDisplay, false, "", onSearch = { destination = Destination.PHOTOS; searchOpen = true }, onQuery = {}, onSettings = { destination = Destination.SETTINGS }, actions = {
                            HeaderAction(Icons.Outlined.Add, "Create album", colors) { showCreateAlbum = true }
                        })
                        if (!hasAccess) PermissionCard(colors,
                            onRequest = { permissionLauncher.launch(readPermissions()) },
                            onPick = { picker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) })
                        else AlbumsContent(allMedia.filterNot { it.trashed }, store, colors, onOpen = { target ->
                            albumTarget = target
                            filter = GalleryFilter.ALL
                            if (settings.rememberAlbum) store.setLastAlbum(target.id)
                        }, onCreate = { showCreateAlbum = true }, onRename = { renameAlbum = it }, onDelete = { deleteAlbum = it })
                    }
                    Destination.EXPLORE -> {
                        TopHeader("Explore", colors, settings.dotDisplay, false, "", onSearch = { destination = Destination.PHOTOS; searchOpen = true }, onQuery = {}, onSettings = { destination = Destination.SETTINGS })
                        ExploreContent(allMedia, store, colors, loading, hasAccess, onPermission = { permissionLauncher.launch(readPermissions()) }, onOpen = { next ->
                            filter = next
                            destination = Destination.PHOTOS
                        }, onSearch = { destination = Destination.PHOTOS; searchOpen = true })
                    }
                    Destination.SETTINGS -> SettingsContent(settings, colors, onUpdate = ::updateSettings, onRepo = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/neptuniumnet/photos"))) }
                    })
                }
              }
            }
        }
    }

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
        Viewer(item, allMedia.filter { it.trashed == item.trashed }, store.isFavorite(item.uri), settings, colors,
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
    LaunchedEffect(toast) { toast?.let { snackbarHost.showSnackbar(it); toast = null } }
}

@Composable
private fun TopHeader(title: String, colors: PhotosColors, dotDisplay: Boolean, searchOpen: Boolean, query: String, onSearch: () -> Unit, onQuery: (String) -> Unit, onSettings: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (searchOpen) {
            BasicTextField(query, onQuery, Modifier.weight(1f).padding(vertical = 9.dp), singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge.copy(color = colors.foreground),
                decorationBox = { inner -> Box { if (query.isEmpty()) Text("Search photos", color = colors.muted); inner() } })
            HeaderAction(Icons.Outlined.Close, "Close search", colors, onSearch)
        } else {
            DisplayHeading(title, dotDisplay, colors, Modifier.weight(1f))
            Row(content = actions)
            HeaderAction(Icons.Outlined.Search, "Search", colors, onSearch)
            HeaderAction(Icons.Outlined.MoreVert, "Settings", colors, onSettings)
        }
    }
}

@Composable
private fun SubpageHeader(title: String, colors: PhotosColors, dotDisplay: Boolean, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 8.dp, top = 8.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        HeaderAction(Icons.Outlined.ArrowBack, "Back", colors, onBack)
        DisplayHeading(title, dotDisplay, colors, Modifier.weight(1f))
        Row(content = actions)
    }
}

@Composable
private fun DisplayHeading(title: String, dotDisplay: Boolean, colors: PhotosColors, modifier: Modifier = Modifier) {
    if (dotDisplay) DotMatrixTitle(title, colors.foreground, modifier, dotSize = 2.3.dp)
    else Text(title, modifier, color = colors.foreground, fontSize = 29.sp, fontWeight = FontWeight.Medium, letterSpacing = (-.8).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun HeaderAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, colors: PhotosColors, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(46.dp)) {
        Icon(icon, label, tint = colors.foreground, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun FilterRow(selected: GalleryFilter, colors: PhotosColors, onSelect: (GalleryFilter) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GalleryFilter.entries.filter { it != GalleryFilter.TRASH || Build.VERSION.SDK_INT >= 30 }.forEach { filter ->
            val active = filter == selected
            Surface(onClick = { onSelect(filter) }, shape = CircleShape, color = if (active) colors.foreground else colors.background,
                border = if (active) null else androidx.compose.foundation.BorderStroke(1.dp, colors.border), modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    .semantics { role = Role.Tab; this.selected = active }) {
                Row(Modifier.padding(horizontal = 15.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (active) Icon(Icons.Outlined.Check, null, tint = colors.background, modifier = Modifier.size(15.dp))
                    Text(filter.label, color = if (active) colors.background else colors.secondary, fontSize = 13.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun BottomNavigation(destination: Destination, colors: PhotosColors, onSelect: (Destination) -> Unit) {
    val navItems = listOf(
        Destination.PHOTOS to ("Photos" to Icons.Outlined.Image),
        Destination.ALBUMS to ("Albums" to Icons.Outlined.Collections),
        Destination.EXPLORE to ("Explore" to Icons.Outlined.Explore),
        Destination.SETTINGS to ("Settings" to Icons.Outlined.Settings),
    )
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(30.dp)).background(colors.surface).padding(horizontal = 3.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        navItems.forEach { (id, item) ->
            val active = id == destination
            Column(Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).clip(RoundedCornerShape(23.dp)).clickable { onSelect(id) }
                .semantics { role = Role.Tab; selected = active }.padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Icon(item.second, item.first, tint = if (active) colors.foreground else colors.muted, modifier = Modifier.size(21.dp))
                val indicator by animateColorAsState(if (active) colors.accent else Color.Transparent, tween(160), label = "tab-indicator")
                Box(Modifier.width(18.dp).height(2.dp).clip(CircleShape).background(indicator))
                Text(item.first, color = if (active) colors.foreground else colors.secondary, fontSize = 11.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun PermissionCard(colors: PhotosColors, onRequest: () -> Unit, onPick: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(26.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Outlined.PhotoLibrary, null, tint = colors.secondary, modifier = Modifier.size(42.dp))
        Spacer(Modifier.height(18.dp))
        Text("YOUR PHOTOS STAY HERE", color = colors.foreground, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Spacer(Modifier.height(8.dp))
        Text("Allow access to show your local photos and videos. Photos does not upload your library.", color = colors.secondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 20.sp)
        Spacer(Modifier.height(18.dp))
        Button(onClick = onRequest, shape = RoundedCornerShape(20.dp)) { Text("CHOOSE ACCESS") }
        TextButton(onClick = onPick) { Text("PICK PHOTOS INSTEAD") }
    }
}

@Composable
private fun EmptyGallery(filter: GalleryFilter, colors: PhotosColors, onAdd: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 30.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (filter == GalleryFilter.TRASH) "TRASH IS EMPTY" else "A LITTLE SPACE TO FILL", color = colors.foreground, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Spacer(Modifier.height(7.dp))
        Text(if (filter == GalleryFilter.TRASH) "Items moved here can be restored or permanently deleted." else "Your camera roll is quiet. Pick a photo to bring it in.", color = colors.secondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (filter != GalleryFilter.TRASH) {
            Spacer(Modifier.height(14.dp))
            OutlinedButton(onClick = onAdd, shape = RoundedCornerShape(20.dp)) { Text("CHOOSE PHOTOS") }
        }
    }
}

@Composable
private fun EmptyCustomAlbum(colors: PhotosColors, onAdd: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("THIS ALBUM IS EMPTY", color = colors.foreground, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        Spacer(Modifier.height(8.dp))
        Text("Add photos or videos from the device picker. Your originals stay where they are.", color = colors.secondary, fontSize = 13.sp, lineHeight = 19.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(15.dp))
        Button(onClick = onAdd, shape = RoundedCornerShape(20.dp)) { Text("ADD MEDIA") }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaGrid(
    media: List<MediaItem>, settings: AppSettings, colors: PhotosColors, loading: Boolean,
    favorites: Set<String>, selected: Set<String>, showDates: Boolean,
    onClick: (MediaItem) -> Unit, onLongClick: (MediaItem) -> Unit,
) {
    if (loading && media.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = colors.accent, modifier = Modifier.size(25.dp), strokeWidth = 2.dp) }
        return
    }
    val groups = if (showDates) media.groupBy { dateHeading(it.date) } else linkedMapOf("" to media)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = if (maxWidth >= 600.dp) (settings.columns + 2).coerceAtMost(6) else settings.columns
        LazyVerticalGrid(columns = GridCells.Fixed(columns), contentPadding = PaddingValues(start = 7.dp, end = 7.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(settings.spacing.dp), verticalArrangement = Arrangement.spacedBy(settings.spacing.dp)) {
            groups.forEach { (date, group) ->
                if (date.isNotBlank()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(date, Modifier.fillMaxWidth().padding(start = 8.dp, top = 14.dp, bottom = 3.dp), fontSize = 15.sp, color = colors.foreground, fontWeight = FontWeight.Medium)
                }
                items(group, key = { it.uri.toString() }) { mediaItem ->
                    MediaTile(mediaItem, settings, colors, mediaItem.uri.toString() in favorites, mediaItem.uri.toString() in selected,
                        onClick = { onClick(mediaItem) }, onLongClick = { onLongClick(mediaItem) })
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaTile(item: MediaItem, settings: AppSettings, colors: PhotosColors, favorite: Boolean, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val radius = if (settings.rounded) 11.dp else 1.dp
    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(radius)).background(colors.surface)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        AsyncImage(model = item.uri, contentDescription = item.name.ifBlank { if (item.isVideo) "Video" else "Photo" }, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.fillMaxSize())
        if (item.isVideo && settings.showVideoDuration) {
            Text(formatDuration(item.duration), Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xAA000000)).padding(horizontal = 5.dp, vertical = 2.dp),
                color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium)
            Icon(Icons.Outlined.PlayArrow, "Video", tint = Color.White, modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).size(17.dp))
        }
        if (favorite) Icon(Icons.Outlined.Favorite, "Favorite", tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(15.dp))
        if (selected) Box(Modifier.fillMaxSize().background(colors.accent.copy(alpha = .24f)))
        if (selected) Icon(Icons.Outlined.CheckCircle, "Selected", tint = colors.accent, modifier = Modifier.align(Alignment.TopEnd).padding(7.dp).size(22.dp))
    }
}

@Composable
private fun SelectionActions(
    items: List<MediaItem>, colors: PhotosColors, onFavorite: () -> Unit, onShare: () -> Unit,
    onRemove: () -> Unit, removeLabel: String, onPermanentDelete: (() -> Unit)? = null,
    onSetCover: (() -> Unit)? = null, showRemove: Boolean = Build.VERSION.SDK_INT >= 30,
) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(17.dp)).background(colors.surface).padding(horizontal = 5.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
        Text("${items.size} SELECTED", Modifier.padding(horizontal = 8.dp), color = colors.secondary, fontSize = 10.sp, letterSpacing = .8.sp)
        TextButton(onClick = onFavorite) { Icon(Icons.Outlined.FavoriteBorder, null, Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text("FAV", fontSize = 10.sp) }
        TextButton(onClick = onShare) { Icon(Icons.Outlined.Share, null, Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text("SHARE", fontSize = 10.sp) }
        if (onSetCover != null) TextButton(onClick = onSetCover) { Icon(Icons.Outlined.Image, null, Modifier.size(17.dp)); Spacer(Modifier.width(4.dp)); Text("COVER", fontSize = 9.sp) }
        if (showRemove) TextButton(onClick = onRemove) {
            val restore = removeLabel == "RESTORE"
            Icon(if (restore) Icons.Outlined.Restore else Icons.Outlined.DeleteOutline, null, Modifier.size(17.dp), tint = if (restore) colors.foreground else Color(0xFFFF453A))
            Spacer(Modifier.width(4.dp)); Text(removeLabel, fontSize = 9.sp, color = if (restore) colors.foreground else Color(0xFFFF453A))
        }
        if (onPermanentDelete != null) TextButton(onClick = onPermanentDelete) {
            Icon(Icons.Outlined.DeleteForever, "Delete permanently", Modifier.size(17.dp), tint = Color(0xFFFF453A))
        }
    }
}

private fun dateHeading(timestamp: Long): String = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(timestamp))
private fun formatDuration(milliseconds: Long): String = "%d:%02d".format(Locale.getDefault(), milliseconds / 60000, (milliseconds / 1000) % 60)

@Composable
private fun AlbumsContent(
    media: List<MediaItem>, store: PhotosStore, colors: PhotosColors,
    onOpen: (AlbumTarget) -> Unit, onCreate: () -> Unit,
    onRename: (UserAlbum) -> Unit, onDelete: (UserAlbum) -> Unit,
) {
    val favorites = store.favorites()
    val folders = media.filter { it.folder.isNotBlank() }.groupBy { it.folder }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
    val customAlbums = store.albums()
    LazyColumn(contentPadding = PaddingValues(horizontal = PhotosSpacing.Screen, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("DEVICE LIBRARY", Modifier.weight(1f), color = colors.secondary, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold)
                Text("${media.size} ITEMS", color = colors.muted, fontSize = 10.sp, letterSpacing = 1.sp)
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val photos = media.filterNot { it.isVideo }
                    AlbumCard("All Photos", photos.size, photos.firstOrNull(), Icons.Outlined.Image, colors, Modifier.weight(1f)) {
                        onOpen(AlbumTarget("all", "All Photos", false))
                    }
                    val favItems = media.filter { it.uri.toString() in favorites }
                    AlbumCard("Favorites", favItems.size, favItems.firstOrNull(), Icons.Outlined.FavoriteBorder, colors, Modifier.weight(1f)) {
                        onOpen(AlbumTarget("favorites", "Favorites", false))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val videos = media.filter { it.isVideo }
                    AlbumCard("Videos", videos.size, videos.firstOrNull(), Icons.Outlined.PlayArrow, colors, Modifier.weight(1f)) {
                        onOpen(AlbumTarget("videos", "Videos", false))
                    }
                    val shots = media.filter { it.isScreenshot }
                    AlbumCard("Screenshots", shots.size, shots.firstOrNull(), Icons.Outlined.PhotoCamera, colors, Modifier.weight(1f)) {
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
                            AlbumCard(name, entries.size, entries.firstOrNull(), Icons.Outlined.Folder, colors, Modifier.weight(1f)) {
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
                Text("MY ALBUMS", Modifier.weight(1f), color = colors.secondary, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = onCreate) { Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("NEW ALBUM", fontSize = 10.sp, letterSpacing = .6.sp) }
            }
        }
        if (customAlbums.isEmpty()) {
            item { Text("Your own collections live here. Create one to group items without moving the originals.", color = colors.muted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(bottom = 20.dp)) }
        } else customAlbums.chunked(2).forEach { row ->
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { album ->
                        val entries = media.filter { it.uri.toString() in album.uris }
                        val selectedCover = store.albumCover(album.id)?.let { uri -> entries.firstOrNull { it.uri.toString() == uri } }
                        AlbumCard(album.name, album.uris.size, selectedCover ?: entries.firstOrNull(), Icons.Outlined.Collections, colors, Modifier.weight(1f), custom = true,
                            onClick = { onOpen(AlbumTarget(album.id, album.name, true, album.uris)) },
                            onLongClick = { onRename(album) }, onRename = { onRename(album) }, onDelete = { onDelete(album) })
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        item { Spacer(Modifier.height(6.dp)) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumCard(
    title: String, count: Int, cover: MediaItem?, icon: androidx.compose.ui.graphics.vector.ImageVector,
    colors: PhotosColors, modifier: Modifier = Modifier, custom: Boolean = false,
    onLongClick: () -> Unit = {}, onRename: () -> Unit = {}, onDelete: () -> Unit = {}, onClick: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    Column(modifier.clip(RoundedCornerShape(21.dp)).background(colors.surface).combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(10.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.38f).clip(RoundedCornerShape(15.dp)).background(colors.raised), contentAlignment = Alignment.Center) {
            if (cover != null) AsyncImage(cover.uri, "Cover for $title", Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            else Icon(icon, null, Modifier.size(30.dp), tint = colors.secondary)
            if (custom) IconButton(onClick = { showMenu = true }, modifier = Modifier.align(Alignment.TopEnd).size(36.dp).background(Color(0x55000000), CircleShape)) {
                Icon(Icons.Outlined.MoreVert, "Album options", tint = Color.White, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Outlined.Edit, null) }, onClick = { showMenu = false; onRename() })
                DropdownMenuItem(text = { Text("Delete album", color = Color(0xFFFF453A)) }, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = Color(0xFFFF453A)) }, onClick = { showMenu = false; onDelete() })
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = colors.foreground, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(2.dp))
        Text("$count ${if (count == 1) "item" else "items"}", color = colors.secondary, fontSize = 12.sp)
    }
}

@Composable
private fun SectionHeading(title: String, colors: PhotosColors) {
    Text(title, color = colors.secondary, style = PhotosTypography.SectionLabel, modifier = Modifier.padding(top = 5.dp, bottom = 1.dp))
}

@Composable
private fun ExploreContent(
    media: List<MediaItem>, store: PhotosStore, colors: PhotosColors, loading: Boolean, hasAccess: Boolean,
    onPermission: () -> Unit, onOpen: (GalleryFilter) -> Unit, onSearch: () -> Unit,
) {
    val favoriteCount = if (hasAccess) store.favorites().count { uri -> media.any { it.uri.toString() == uri && !it.trashed } } else 0
    val videoCount = media.count { it.isVideo && !it.trashed }
    val screenshotCount = media.count { it.isScreenshot && !it.trashed }
    val trashCount = media.count { it.trashed }
    val bytes = media.filterNot { it.trashed }.sumOf { it.size }
    LazyColumn(contentPadding = PaddingValues(horizontal = PhotosSpacing.Screen, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(PhotosSpacing.Control)) {
        item { SectionHeading("TOOLS", colors) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ExploreCard("Search", "Find in photos", Icons.Outlined.Search, colors, Modifier.weight(1f), onClick = onSearch)
                ExploreCard("Favorites", if (hasAccess) "$favoriteCount saved" else "Allow access to view", Icons.Outlined.FavoriteBorder, colors, Modifier.weight(1f), onClick = { onOpen(GalleryFilter.FAVORITES) })
            }
        }
        item { SectionHeading("YOUR LIBRARY", colors) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ExploreCard("Videos", if (hasAccess) "$videoCount items" else "Allow access to view", Icons.Outlined.PlayArrow, colors, Modifier.weight(1f), onClick = { onOpen(GalleryFilter.VIDEOS) })
                ExploreCard("Screenshots", if (hasAccess) "$screenshotCount items" else "Allow access to view", Icons.Outlined.PhotoCamera, colors, Modifier.weight(1f), onClick = { onOpen(GalleryFilter.SCREENSHOTS) })
            }
        }
        item {
            ExploreCard("Recently added", if (!hasAccess) "Allow access to view" else if (loading) "Updating library" else "Added in the last 30 days", Icons.Outlined.Schedule, colors, Modifier.fillMaxWidth(), onClick = { onOpen(GalleryFilter.RECENT) })
        }
        if (Build.VERSION.SDK_INT >= 30) item {
            ExploreCard("Trash", if (hasAccess) "$trashCount ${if (trashCount == 1) "item" else "items"} · restore or remove" else "Allow access to view", Icons.Outlined.DeleteOutline, colors, Modifier.fillMaxWidth(), onClick = { onOpen(GalleryFilter.TRASH) })
        }
        item {
            SurfaceCard(Modifier.fillMaxWidth(), colors) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Storage, null, tint = colors.secondary, modifier = Modifier.size(23.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("STORAGE IN VIEW", color = colors.secondary, fontSize = 10.sp, letterSpacing = 1.2.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(if (hasAccess) formatBytes(bytes) else "Allow access to view", color = colors.foreground, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    }
                    Text("LOCAL", color = colors.muted, fontSize = 10.sp, letterSpacing = 1.sp)
                }
            }
        }
        if (!hasAccess) item {
            TextButton(onClick = onPermission, modifier = Modifier.fillMaxWidth()) { Text("ALLOW LOCAL MEDIA ACCESS") }
        }
    }
}

@Composable
private fun ExploreCard(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, colors: PhotosColors, modifier: Modifier = Modifier, onClick: () -> Unit) {
    SurfaceCard(modifier.clickable(onClick = onClick), colors) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = colors.secondary, modifier = Modifier.size(23.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, color = colors.foreground, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(3.dp))
                Text(subtitle, color = colors.secondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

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
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameColumn >= 0) name = cursor.getString(nameColumn) ?: name
                if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) size = cursor.getLong(sizeColumn)
            }
        }
    }
    return MediaItem(uri, name, context.contentResolver.getType(uri).orEmpty(), System.currentTimeMillis() / 1000,
        0, size, 0, 0, 0, "Imported")
}

@Composable
private fun SettingsContent(settings: AppSettings, colors: PhotosColors, onUpdate: (AppSettings) -> Unit, onRepo: () -> Unit) {
    val context = LocalContext.current
    LazyColumn(contentPadding = PaddingValues(start = PhotosSpacing.Screen, end = PhotosSpacing.Screen, top = 11.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(PhotosSpacing.Control)) {
        item { DisplayHeading("Settings", settings.dotDisplay, colors, Modifier.padding(start = 3.dp, bottom = 4.dp)) }
        item {
            SurfaceCard(Modifier.fillMaxWidth(), colors) {
                Row(Modifier.fillMaxWidth().clickable(onClick = onRepo), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(colors.raised), contentAlignment = Alignment.Center) {
                        Text("N", color = colors.foreground, fontSize = 23.sp, fontWeight = FontWeight.Light)
                    }
                    Spacer(Modifier.width(14.dp))
                    Text("Maintained and owned by Neptunium", Modifier.weight(1f), color = colors.foreground, fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp)
                    Icon(Icons.Outlined.ChevronRight, "Open repository", tint = colors.secondary)
                }
            }
        }
        item { SectionHeading("APPEARANCE", colors) }
        item {
            SurfaceCard(Modifier.fillMaxWidth(), colors) {
                Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    Text("Theme", color = colors.foreground, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        AppTheme.entries.forEach { theme ->
                            val selected = settings.theme == theme
                            Surface(onClick = { onUpdate(settings.copy(theme = theme)) }, shape = CircleShape,
                                color = if (selected) colors.foreground else colors.raised,
                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).semantics { role = Role.Tab; this.selected = selected }) {
                                Box(contentAlignment = Alignment.Center) { Text(theme.name.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 10.sp,
                                    color = if (selected) colors.background else colors.secondary, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) }
                            }
                        }
                    }
                    Text("Accent colour", color = colors.foreground, fontSize = 14.sp, fontWeight = FontWeight.Medium)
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
                            Text("Grid columns", color = colors.foreground, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("${settings.columns} columns", color = colors.secondary, fontSize = 12.sp)
                        }
                        IconButton(onClick = { onUpdate(settings.copy(columns = (settings.columns - 1).coerceAtLeast(2))) }, enabled = settings.columns > 2) { Icon(Icons.Outlined.Remove, "Fewer columns", tint = colors.foreground) }
                        Text("${settings.columns}", color = colors.foreground, fontSize = 14.sp, modifier = Modifier.width(22.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        IconButton(onClick = { onUpdate(settings.copy(columns = (settings.columns + 1).coerceAtMost(5))) }, enabled = settings.columns < 5) { Icon(Icons.Outlined.Add, "More columns", tint = colors.foreground) }
                    }
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Thumbnail spacing", Modifier.weight(1f), color = colors.foreground, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("${settings.spacing} dp", color = colors.secondary, fontSize = 12.sp)
                        }
                        Slider(value = settings.spacing.toFloat(), onValueChange = { onUpdate(settings.copy(spacing = it.roundToInt())) }, valueRange = 0f..12f, steps = 11)
                    }
                    PreferenceSwitch("Rounded thumbnails", "Use soft corners in the media grid", settings.rounded, colors) { onUpdate(settings.copy(rounded = it)) }
                    PreferenceSwitch("Dot matrix headings", "Use the display style in page titles", settings.dotDisplay, colors) { onUpdate(settings.copy(dotDisplay = it)) }
                }
            }
        }
        item { SectionHeading("GALLERY PREFERENCES", colors) }
        item {
            SurfaceCard(Modifier.fillMaxWidth(), colors) {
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
            SurfaceCard(Modifier.fillMaxWidth(), colors) {
                Column {
                    Text("LOCAL BY DESIGN", color = colors.foreground, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp)
                    Spacer(Modifier.height(6.dp))
                    Text("Photos reads media on this device for your library. It does not upload your photos or use analytics. Android controls the media access you grant.", color = colors.secondary, fontSize = 13.sp, lineHeight = 19.sp)
                }
            }
        }
        item { SectionHeading("ABOUT", colors) }
        item {
            SurfaceCard(Modifier.fillMaxWidth(), colors) {
                Column {
                    AboutLine("Application", "Photos", colors)
                    AboutLine("Version", BuildConfig.VERSION_NAME, colors)
                    AboutLine("License", "GPL-3.0", colors)
                    Row(Modifier.fillMaxWidth().clickable(onClick = onRepo).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Repository", Modifier.weight(1f), color = colors.foreground, fontSize = 13.sp)
                        Text("github.com/neptuniumnet/photos", color = colors.secondary, fontSize = 12.sp)
                        Spacer(Modifier.width(5.dp))
                        Icon(Icons.Outlined.OpenInNew, "Open GitHub repository", tint = colors.secondary, modifier = Modifier.size(16.dp))
                    }
                    Row(Modifier.fillMaxWidth().clickable {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/neptuniumnet/photos/issues/new"))) }
                    }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Report an issue", Modifier.weight(1f), color = colors.foreground, fontSize = 13.sp)
                        Text("GitHub Issues", color = colors.secondary, fontSize = 12.sp)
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
    Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 58.dp).clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp, horizontal = 1.dp)) {
            Text(title, color = colors.foreground, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(description, color = colors.secondary, fontSize = 11.sp, lineHeight = 15.sp)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun AboutLine(title: String, value: String, colors: PhotosColors) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = colors.foreground, fontSize = 13.sp)
        Text(value, color = colors.secondary, fontSize = 12.sp)
    }
}

@Composable
private fun NameAlbumDialog(title: String, action: String, colors: PhotosColors, initialName: String = "", onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember(title, initialName) { mutableStateOf(initialName) }
    AlertDialog(onDismissRequest = onDismiss, containerColor = colors.surface,
        title = { Text(title, color = colors.foreground) },
        text = {
            OutlinedTextField(value = name, onValueChange = { name = it.take(48) }, label = { Text("Album name") }, singleLine = true,
                shape = RoundedCornerShape(14.dp), colors = OutlinedTextFieldDefaults.colors(focusedTextColor = colors.foreground, unfocusedTextColor = colors.foreground,
                    focusedBorderColor = colors.accent, unfocusedBorderColor = colors.border, focusedLabelColor = colors.accent, unfocusedLabelColor = colors.secondary))
        },
        confirmButton = { TextButton(onClick = { onSave(name.trim()) }, enabled = name.isNotBlank()) { Text(action) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL") } })
}

@Composable
private fun ConfirmDialog(title: String, message: String, action: String, colors: PhotosColors, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, containerColor = colors.surface,
        title = { Text(title, color = colors.foreground) },
        text = { Text(message, color = colors.secondary, lineHeight = 19.sp) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(action, color = Color(0xFFFF453A)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL") } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Viewer(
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
    val index = media.indexOfFirst { it.uri == item.uri }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (item.isVideo) {
                AndroidView(factory = { viewContext ->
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
                }, modifier = Modifier.fillMaxSize())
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
                    IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "Close viewer", tint = Color.White) }
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(item.name.ifBlank { if (item.isVideo) "Video" else "Photo" }, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(dateHeading(item.date), color = Color(0xFFBBBBBB), fontSize = 11.sp)
                    }
                    IconButton(onClick = onFavorite) { Icon(if (favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, if (favorite) "Remove from favorites" else "Add to favorites", tint = if (favorite) colors.accent else Color.White) }
                    IconButton(onClick = onShare) { Icon(Icons.Outlined.Share, "Share", tint = Color.White) }
                    if (Build.VERSION.SDK_INT >= 30) IconButton(onClick = onTrash) {
                        Icon(if (item.trashed) Icons.Outlined.Restore else Icons.Outlined.DeleteOutline,
                            if (item.trashed) "Restore from trash" else "Move to trash", tint = Color.White)
                    }
                }
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xB8000000)).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${(index + 1).coerceAtLeast(1)} / ${media.size}", Modifier.weight(1f).padding(start = 7.dp), color = Color.White, fontSize = 12.sp)
                    IconButton(onClick = { detailsVisible = true }) { Icon(Icons.Outlined.Info, "Media details", tint = Color.White) }
                }
            }
        }
        if (detailsVisible) ModalBottomSheet(onDismissRequest = { detailsVisible = false }, containerColor = colors.surface) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Text("MEDIA DETAILS", color = colors.foreground, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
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

@Composable
private fun DetailRow(label: String, value: String, colors: PhotosColors) {
    Row(verticalAlignment = Alignment.Top) {
        Text(label, Modifier.width(95.dp), color = colors.secondary, fontSize = 12.sp)
        Text(value, Modifier.weight(1f), color = colors.foreground, fontSize = 12.sp)
    }
}
