package com.neptunium.photos

import android.app.KeyguardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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

private enum class Destination { PHOTOS, ALBUMS, STACK, FAVS, SETTINGS }
private enum class GalleryFilter(val label: String) { ALL("All"), PHOTOS("Photos"), VIDEOS("Videos"), FAVORITES("Favorites"), SCREENSHOTS("Screenshots"), RECENT("Recent"), TRASH("Trash") }
private data class AlbumTarget(val id: String, val name: String, val custom: Boolean, val uris: Set<String> = emptySet())

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { PhotosApp() }
    }

    private fun authenticateForSecret(onSuccess: () -> Unit, onError: (Int, String) -> Unit) {
        if (Build.VERSION.SDK_INT < 29) return
        runCatching {
            val builder = BiometricPrompt.Builder(this)
                .setTitle("Secret photos")
                .setSubtitle("Confirm your fingerprint or phone passcode")
            if (Build.VERSION.SDK_INT >= 30) {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            } else {
                @Suppress("DEPRECATION")
                builder.setDeviceCredentialAllowed(true)
            }
            builder.build().authenticate(
                CancellationSignal(),
                mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        onError(errorCode, errString?.toString().orEmpty())
                    }
                },
            )
        }.onFailure { onError(-1, it.message ?: "Authentication unavailable") }
    }

    @Suppress("DEPRECATION")
    private fun secretCredentialIntent(): Intent? {
        val manager = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return null
        if (!manager.isDeviceSecure) return null
        return manager.createConfirmDeviceCredentialIntent("Secret photos", "Confirm your phone passcode")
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
        var albumShapes by remember { mutableStateOf(store.albumShapes()) }
        var secretUris by remember { mutableStateOf(store.secretUris()) }
        var secretOpen by remember { mutableStateOf(false) }
        var secretUnlocked by remember { mutableStateOf(false) }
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
        val keyguardLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == android.app.Activity.RESULT_OK) {
                secretUnlocked = true
                secretOpen = true
                selectedUris = emptySet()
            } else {
                toast = "Authentication required"
            }
        }
        fun openSecret() {
            if (Build.VERSION.SDK_INT >= 29) {
                authenticateForSecret(
                    onSuccess = {
                        secretUnlocked = true
                        secretOpen = true
                        selectedUris = emptySet()
                    },
                    onError = { code, message ->
                        if (code != 5 && code != 10) toast = message.ifBlank { "Authentication unavailable" }
                    },
                )
            } else {
                val intent = secretCredentialIntent()
                if (intent != null) keyguardLauncher.launch(intent) else toast = "Set up a phone passcode first"
            }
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
        val visibleMedia = remember(allMedia, secretUris) { allMedia.filterNot { it.uri.toString() in secretUris } }
        val secretMedia = remember(allMedia, secretUris) { allMedia.filter { it.uri.toString() in secretUris } }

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

        val currentItems = remember(visibleMedia, filter, searchQuery, settings, albumTarget, destination, store.favorites()) {
            val favorites = store.favorites()
            val recentCutoff = System.currentTimeMillis() / 1000 - 30L * 24 * 60 * 60
            val sorted = if (settings.sortNewestFirst) visibleMedia.sortedByDescending { it.date } else visibleMedia.sortedBy { it.date }
            val activeFilter = if (albumTarget == null && destination == Destination.FAVS) GalleryFilter.FAVORITES else filter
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
                } else when (activeFilter) {
                    GalleryFilter.ALL -> !item.trashed
                    GalleryFilter.PHOTOS -> !item.trashed && !item.isVideo
                    GalleryFilter.VIDEOS -> !item.trashed && item.isVideo
                    GalleryFilter.FAVORITES -> !item.trashed && item.uri.toString() in favorites
                    GalleryFilter.SCREENSHOTS -> !item.trashed && item.isScreenshot
                    GalleryFilter.RECENT -> !item.trashed && item.dateAdded >= recentCutoff
                    GalleryFilter.TRASH -> item.trashed
                }
                inAlbum && visibleByFilter && (settings.showScreenshots || !item.isScreenshot || activeFilter == GalleryFilter.SCREENSHOTS) &&
                    (searchQuery.isBlank() || item.name.contains(searchQuery, true) || item.folder.contains(searchQuery, true))
            }
        }
        val selectedItems = currentItems.filter { it.uri.toString() in selectedUris }
        val secretSorted = remember(secretMedia, settings.sortNewestFirst) {
            val live = secretMedia.filterNot { it.trashed }
            if (settings.sortNewestFirst) live.sortedByDescending { it.date } else live.sortedBy { it.date }
        }
        val secretSelectedItems = secretSorted.filter { it.uri.toString() in selectedUris }
        val back = {
            when {
                viewer != null -> viewer = null
                secretOpen -> { secretOpen = false; secretUnlocked = false; selectedUris = emptySet() }
                albumTarget != null -> albumTarget = null
                searchOpen -> { searchOpen = false; searchQuery = "" }
                selectedUris.isNotEmpty() -> selectedUris = emptySet()
                else -> destination = Destination.PHOTOS
            }
        }
        BackHandler(enabled = viewer != null || secretOpen || albumTarget != null || searchOpen || selectedUris.isNotEmpty() || destination != Destination.PHOTOS, onBack = back)

        MaterialTheme(colorScheme = colors.material()) {
            Box(Modifier.fillMaxSize().background(colors.background)) {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                    if (viewer == null && albumTarget == null && !secretOpen) {
                        NothingAppBar(
                            title = when (destination) {
                                Destination.PHOTOS -> "Home"
                                Destination.ALBUMS -> "Albums"
                                Destination.STACK -> "Stack"
                                Destination.FAVS -> "Favs"
                                Destination.SETTINGS -> "Settings"
                            },
                            colors = colors,
                            headlineFont = settings.headlineFont,
                            searchOpen = searchOpen,
                            query = searchQuery,
                            showSearch = destination == Destination.PHOTOS,
                            onSearch = { searchOpen = !searchOpen; if (!searchOpen) searchQuery = "" },
                            onQuery = { searchQuery = it },
                            onSettings = { destination = Destination.SETTINGS },
                            actions = {
                                if (destination == Destination.PHOTOS) {
                                    NothingIconButton(onClick = { destination = Destination.STACK }, colors = colors, size = 40.dp) {
                                        Icon(Icons.Outlined.Layers, "Stack", tint = colors.foreground, modifier = Modifier.size(20.dp))
                                    }
                                }
                                if (destination == Destination.ALBUMS) {
                                    NothingIconButton(onClick = { showCreateAlbum = true }, colors = colors, size = 40.dp) {
                                        Icon(Icons.Outlined.Add, "Create album", tint = colors.foreground, modifier = Modifier.size(20.dp))
                                    }
                                }
                            },
                        )
                    }

                    AnimatedContent(
                        targetState = Triple(destination, albumTarget != null, secretOpen),
                        transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(100)) },
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        label = "destination-transition",
                    ) { (activeDestination, showingAlbum, showingSecret) ->
                        if (showingSecret) {
                            Column(Modifier.fillMaxSize()) {
                                SubpageHeader("Secret photos", colors, settings.headlineFont, onBack = back) {}
                                if (!secretUnlocked) {
                                    Box(Modifier.fillMaxWidth().weight(1f).padding(24.dp), contentAlignment = Alignment.Center) {
                                        GlassCard(Modifier.fillMaxWidth(), colors = colors, contentPadding = PaddingValues(24.dp)) {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Icon(Icons.Outlined.Fingerprint, null, tint = colors.secondary, modifier = Modifier.size(34.dp))
                                                Spacer(Modifier.height(12.dp))
                                                MonoText("LOCKED", color = colors.foreground, style = NothingTypography.SectionLabel)
                                                Spacer(Modifier.height(6.dp))
                                                MonoText("Unlock with your fingerprint or phone passcode to view secret photos.", color = colors.secondary, style = NothingTypography.BodySmall, textAlign = TextAlign.Center, maxLines = 3)
                                                Spacer(Modifier.height(16.dp))
                                                NothingPill(onClick = ::openSecret, colors = colors, selected = true) {
                                                    Icon(Icons.Outlined.LockOpen, null, tint = colors.onAccent, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    MonoText("UNLOCK", color = colors.onAccent, style = NothingTypography.Button)
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    if (secretSelectedItems.isNotEmpty()) {
                                        NothingSelectionBar(
                                            items = secretSelectedItems,
                                            colors = colors,
                                            allItems = secretSorted,
                                            selectedCount = secretSelectedItems.size,
                                            onFavorite = { secretSelectedItems.forEach { store.toggleFavorite(it.uri) }; refreshToken++; selectedUris = emptySet() },
                                            onShare = { shareMedia(secretSelectedItems.map { it.uri }) },
                                            onRemove = {
                                                store.removeSecret(secretSelectedItems.map { it.uri.toString() })
                                                secretUris = store.secretUris()
                                                selectedUris = emptySet()
                                                toast = "Removed from secret photos"
                                            },
                                            removeLabel = "REMOVE FROM SECRET",
                                            onSelectAll = {
                                                selectedUris = if (secretSelectedItems.size == secretSorted.size && secretSorted.isNotEmpty()) emptySet() else secretSorted.map { it.uri.toString() }.toSet()
                                            },
                                            allSelected = secretSelectedItems.size == secretSorted.size && secretSorted.isNotEmpty(),
                                        )
                                    }
                                    Box(Modifier.fillMaxWidth().weight(1f)) {
                                        if (secretSorted.isEmpty()) {
                                            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                                GlassCard(Modifier.fillMaxWidth(), colors = colors, contentPadding = PaddingValues(24.dp)) {
                                                    Column(Modifier.fillMaxWidth()) {
                                                        MonoText("SECRET PHOTOS", color = colors.foreground, style = NothingTypography.SectionLabel)
                                                        Spacer(Modifier.height(8.dp))
                                                        MonoText("Select photos in Home, Albums or Favs, then tap SECRET to hide them here. They stay hidden from the rest of your library.",
                                                            color = colors.secondary, style = NothingTypography.BodySmall, maxLines = 4)
                                                    }
                                                }
                                            }
                                        } else {
                                            NothingMediaGrid(secretSorted, settings, colors, loading = false, store.favorites(), selectedUris, settings.showDates,
                                                onClick = { item ->
                                                    if (selectedUris.isNotEmpty()) selectedUris = if (item.uri.toString() in selectedUris) selectedUris - item.uri.toString() else selectedUris + item.uri.toString()
                                                    else viewer = item
                                                }, onLongClick = { item -> selectedUris = selectedUris + item.uri.toString() })
                                        }
                                    }
                                }
                            }
                        } else if (showingAlbum && albumTarget != null) {
                            Column(Modifier.fillMaxSize()) {
                                SubpageHeader(albumTarget!!.name, colors, settings.headlineFont, onBack = back, actions = {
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
                                        onSecret = {
                                            store.addSecret(selectedItems.map { it.uri })
                                            secretUris = store.secretUris()
                                            refreshToken++
                                            selectedUris = emptySet()
                                            toast = "Moved to secret photos"
                                        },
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
                                Box(Modifier.fillMaxWidth().weight(1f)) {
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
                                            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                                if (albumTarget!!.custom) NothingEmptyAlbum(colors) { documentPicker.launch(arrayOf("image/*", "video/*")) }
                                                else NothingEmptyGallery(GalleryFilter.ALL, colors) {
                                                    pickerSingle.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else when (activeDestination) {
                            Destination.PHOTOS -> Column(Modifier.fillMaxSize()) {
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
                                            onSecret = if (filter != GalleryFilter.TRASH) ({
                                                store.addSecret(selectedItems.map { it.uri })
                                                secretUris = store.secretUris()
                                                refreshToken++
                                                selectedUris = emptySet()
                                                toast = "Moved to secret photos"
                                            }) else null,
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
                                    Box(Modifier.fillMaxWidth().weight(1f)) {
                                        NothingMediaGrid(currentItems, settings, colors, loading, store.favorites(), selectedUris, settings.showDates,
                                            onClick = { item ->
                                                if (selectedUris.isNotEmpty()) selectedUris = if (item.uri.toString() in selectedUris) selectedUris - item.uri.toString() else selectedUris + item.uri.toString()
                                                else viewer = item
                                            }, onLongClick = { item -> selectedUris = selectedUris + item.uri.toString() })
                                        if (currentItems.isEmpty() && !loading) {
                                            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                                NothingEmptyGallery(filter, colors, onAdd = {
                                                    pickerSingle.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                                                })
                                            }
                                        }
                                    }
                                }
                            }
                            Destination.FAVS -> Column(Modifier.fillMaxSize()) {
                                if (!hasAccess) {
                                    NothingPermissionCard(colors,
                                        onRequest = { permissionLauncher.launch(readPermissions()) },
                                        onPick = { pickerSingle.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) })
                                } else {
                                    if (selectedUris.isNotEmpty()) {
                                        NothingSelectionBar(
                                            items = selectedItems,
                                            colors = colors,
                                            allItems = currentItems,
                                            selectedCount = selectedItems.size,
                                            onFavorite = { selectedItems.forEach { store.toggleFavorite(it.uri) }; refreshToken++; selectedUris = emptySet() },
                                            onShare = { shareMedia(selectedItems.map { it.uri }) },
                                            onSecret = {
                                                store.addSecret(selectedItems.map { it.uri })
                                                secretUris = store.secretUris()
                                                refreshToken++
                                                selectedUris = emptySet()
                                                toast = "Moved to secret photos"
                                            },
                                            onRemove = { mediaRequest(selectedItems.map { it.uri }, true) },
                                            removeLabel = "MOVE TO TRASH",
                                            onSelectAll = {
                                                selectedUris = if (selectedItems.size == currentItems.size && currentItems.isNotEmpty()) emptySet() else currentItems.map { it.uri.toString() }.toSet()
                                                refreshToken++
                                            },
                                            allSelected = selectedItems.size == currentItems.size && currentItems.isNotEmpty(),
                                        )
                                    }
                                    Box(Modifier.fillMaxWidth().weight(1f)) {
                                        NothingMediaGrid(currentItems, settings, colors, loading, store.favorites(), selectedUris, settings.showDates,
                                            onClick = { item ->
                                                if (selectedUris.isNotEmpty()) selectedUris = if (item.uri.toString() in selectedUris) selectedUris - item.uri.toString() else selectedUris + item.uri.toString()
                                                else viewer = item
                                            }, onLongClick = { item -> selectedUris = selectedUris + item.uri.toString() })
                                        if (currentItems.isEmpty() && !loading) {
                                            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                                NothingEmptyGallery(GalleryFilter.FAVORITES, colors, onAdd = {
                                                    pickerSingle.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                                                })
                                            }
                                        }
                                    }
                                }
                            }
                            Destination.ALBUMS -> {
                                if (!hasAccess) {
                                    NothingPermissionCard(colors,
                                        onRequest = { permissionLauncher.launch(readPermissions()) },
                                        onPick = { pickerSingle.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) })
                                } else {
                                    NothingAlbumsContent(visibleMedia.filterNot { it.trashed }, store, colors, settings, albumShapes,
                                        onShapeChange = { key, shape ->
                                            store.setAlbumShape(key, shape)
                                            albumShapes = store.albumShapes()
                                        },
                                        onOpen = { target ->
                                            albumTarget = target
                                            filter = GalleryFilter.ALL
                                            if (settings.rememberAlbum) store.setLastAlbum(target.id)
                                        }, onCreate = { showCreateAlbum = true }, onRename = { renameAlbum = it }, onDelete = { deleteAlbum = it })
                                }
                            }
                            Destination.STACK -> {
                                NothingStackContent(visibleMedia.filterNot { it.trashed }, settings, colors,
                                    onOpen = { item -> viewer = item })
                            }
                            Destination.SETTINGS -> NothingSettingsContent(settings, colors, onUpdate = ::updateSettings,
                                onOpenSecret = ::openSecret,
                                onRepo = {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/neptuniumnet/photos"))) }
                                })
                        }
                    }

                    if (viewer == null && albumTarget == null && !secretOpen && selectedUris.isEmpty()) {
                        NothingBottomNavigation(destination, colors) { destination = it }
                    }
                }

                SnackbarHost(
                    hostState = snackbarHost,
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 88.dp),
                )
            }

            if (showCreateAlbum) NameAlbumDialog("New album", "Create", colors, onDismiss = { showCreateAlbum = false }, onSave = { name ->
                store.createAlbum(name); showCreateAlbum = false; refreshToken++
            })
            renameAlbum?.let { album -> NameAlbumDialog("Rename album", "Save", colors, album.name, onDismiss = { renameAlbum = null }, onSave = { name ->
                store.renameAlbum(album.id, name); albumTarget = albumTarget?.copy(name = name); renameAlbum = null; refreshToken++
            }) }
            deleteAlbum?.let { album -> ConfirmDialog("Delete ‘${album.name}’?", "This removes the album and its organization only. Your original media stays on this device.", "DELETE ALBUM", colors,
                onDismiss = { deleteAlbum = null }, onConfirm = {
                    store.deleteAlbum(album.id)
                    albumShapes = store.albumShapes()
                    if (albumTarget?.id == album.id) albumTarget = null
                    deleteAlbum = null
                    refreshToken++
                }) }
            if (confirmPermanentDelete) ConfirmDialog("Delete permanently?", "These items will be removed from this device. This cannot be undone.", "DELETE", colors,
                onDismiss = { confirmPermanentDelete = false }, onConfirm = {
                    deleteForever(selectedItems.map { it.uri })
                    confirmPermanentDelete = false
                })
            viewer?.let { item ->
                val pool = if (secretOpen) secretSorted else visibleMedia.filter { it.trashed == item.trashed }
                NothingViewer(item, pool, store.isFavorite(item.uri), settings, colors,
                    actionsVisible = viewerActionsVisible,
                    onToggleChrome = { viewerActionsVisible = !viewerActionsVisible },
                    onFavorite = { store.toggleFavorite(item.uri); refreshToken++ },
                    onShare = { shareMedia(listOf(item.uri)) },
                    onTrash = { mediaRequest(listOf(item.uri), !item.trashed) },
                    onClose = { viewer = null },
                    onNext = { direction ->
                        val index = pool.indexOfFirst { it.uri == item.uri }
                        val next = (index + direction).coerceIn(0, pool.lastIndex)
                        if (next in pool.indices) viewer = pool[next]
                    })
            }
        }

        LaunchedEffect(destination, albumTarget?.id) {
            if (destination != Destination.PHOTOS || albumTarget != null) {
                searchOpen = false
                searchQuery = ""
            }
        }
        LaunchedEffect(toast) { toast?.let { snackbarHost.showSnackbar(it); toast = null } }
    }

    @Composable
    private fun NothingAppBar(
        title: String, colors: PhotosColors, headlineFont: HeadlineFont,
        searchOpen: Boolean, query: String, showSearch: Boolean,
        onSearch: () -> Unit, onQuery: (String) -> Unit, onSettings: () -> Unit,
        actions: @Composable RowScope.() -> Unit = {},
    ) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp),
            colors = colors,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (searchOpen && showSearch) {
                    BasicTextField(
                        value = query,
                        onValueChange = onQuery,
                        modifier = Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 8.dp),
                        singleLine = true,
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.accent),
                        textStyle = TextStyle(fontFamily = NothingTypography.Ntype82Mono, fontSize = 15.sp, color = colors.foreground),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) MonoText("Search photos", color = colors.muted, style = NothingTypography.Body)
                                inner()
                            }
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    NothingIconButton(onClick = onSearch, colors = colors, size = 40.dp) {
                        Icon(Icons.Outlined.Close, "Close search", tint = colors.foreground, modifier = Modifier.size(20.dp))
                    }
                } else {
                    HeadlineTitle(title, headlineFont, colors.foreground, Modifier.weight(1f), dotSize = 2.2.dp)
                    Spacer(Modifier.width(8.dp))
                    Row(content = actions, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically)
                    Spacer(Modifier.width(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (showSearch) {
                            NothingIconButton(onClick = onSearch, colors = colors, size = 40.dp) {
                                Icon(Icons.Outlined.Search, "Search", tint = colors.foreground, modifier = Modifier.size(20.dp))
                            }
                        }
                        NothingIconButton(onClick = onSettings, colors = colors, size = 40.dp) {
                            Icon(Icons.Outlined.Settings, "Settings", tint = colors.foreground, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun NothingFilterRow(selected: GalleryFilter, colors: PhotosColors, onSelect: (GalleryFilter) -> Unit) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GalleryFilter.entries.filter { it != GalleryFilter.TRASH || Build.VERSION.SDK_INT >= 30 }.forEach { filter ->
                val active = filter == selected
                NothingPill(
                    onClick = { onSelect(filter) },
                    colors = colors,
                    selected = active,
                    enabled = !(filter == GalleryFilter.TRASH && Build.VERSION.SDK_INT < 30),
                ) {
                    if (active) {
                        Icon(Icons.Outlined.Check, null, tint = colors.onAccent, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    MonoText(filter.label, color = if (active) colors.onAccent else colors.secondary, style = NothingTypography.Button)
                }
            }
        }
    }

    @Composable
    private fun NothingBottomNavigation(destination: Destination, colors: PhotosColors, onSelect: (Destination) -> Unit) {
        val navItems = listOf(
            Destination.PHOTOS to ("Home" to Icons.Outlined.Home),
            Destination.ALBUMS to ("Albums" to Icons.Outlined.Collections),
            Destination.FAVS to ("Favs" to Icons.Outlined.FavoriteBorder),
        )
        val pillShape = RoundedCornerShape(PhotosSpacing.Pill)
        Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Soft accent halo behind the glass so the pill feels like Nothing OS frosted blur.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                    .blur(26.dp)
                    .clip(pillShape)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                colors.accent.copy(alpha = 0.20f),
                                colors.accent.copy(alpha = 0.05f),
                                colors.accent.copy(alpha = 0.20f),
                            )
                        )
                    ),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(
                        elevation = 18.dp,
                        shape = pillShape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.45f),
                        spotColor = Color.Black.copy(alpha = 0.55f),
                    )
                    .clip(pillShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                colors.surface.copy(alpha = 0.88f),
                                colors.surface.copy(alpha = 0.66f),
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.30f),
                                colors.border.copy(alpha = 0.45f),
                            )
                        ),
                        shape = pillShape,
                    )
                    .padding(5.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                navItems.forEach { (id, item) ->
                    val active = id == destination
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(pillShape)
                            .background(
                                if (active) colors.accent
                                else Color.Transparent
                            )
                            .clickable { onSelect(id) }
                            .semantics { role = Role.Tab; selected = active }
                            .padding(vertical = 9.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            item.second,
                            item.first,
                            tint = if (active) colors.onAccent else colors.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        MonoText(
                            item.first,
                            color = if (active) colors.onAccent else colors.secondary,
                            style = NothingTypography.Caption,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun NothingPermissionCard(colors: PhotosColors, onRequest: () -> Unit, onPick: () -> Unit) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            GlassCard(modifier = Modifier.fillMaxWidth(), colors = colors, contentPadding = PaddingValues(24.dp)) {
                Column(verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(64.dp).clip(CircleShape).background(colors.raised), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.PhotoLibrary, null, tint = colors.secondary, modifier = Modifier.size(30.dp))
                    }
                    Spacer(Modifier.height(16.dp))
                    MonoText("YOUR PHOTOS STAY HERE", color = colors.foreground, style = NothingTypography.SectionLabel)
                    Spacer(Modifier.height(8.dp))
                    MonoText("Allow access to show your local photos and videos. Photos does not upload your library.",
                        color = colors.secondary, style = NothingTypography.BodySmall, textAlign = TextAlign.Center, maxLines = 4)
                    Spacer(Modifier.height(18.dp))
                    NothingPill(onClick = onRequest, colors = colors, selected = true) {
                        MonoText("CHOOSE ACCESS", color = colors.onAccent, style = NothingTypography.Button)
                    }
                    Spacer(Modifier.height(8.dp))
                    NothingPill(onClick = onPick, colors = colors, selected = false) {
                        MonoText("PICK PHOTOS INSTEAD", color = colors.accent, style = NothingTypography.Button)
                    }
                }
            }
        }
    }

    @Composable
    private fun NothingEmptyGallery(filter: GalleryFilter, colors: PhotosColors, onAdd: () -> Unit) {
        val title = when (filter) {
            GalleryFilter.TRASH -> "TRASH IS EMPTY"
            GalleryFilter.FAVORITES -> "NO FAVOURITES YET"
            else -> "A LITTLE SPACE TO FILL"
        }
        val body = when (filter) {
            GalleryFilter.TRASH -> "Items moved here can be restored or permanently deleted."
            GalleryFilter.FAVORITES -> "Tap the heart on a photo in Home or Albums to collect it here."
            else -> "Your camera roll is quiet. Pick a photo to bring it in."
        }
        GlassCard(modifier = Modifier.fillMaxWidth(), colors = colors, contentPadding = PaddingValues(24.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                MonoText(title, color = colors.foreground, style = NothingTypography.SectionLabel)
                Spacer(Modifier.height(7.dp))
                MonoText(body, color = colors.secondary, style = NothingTypography.BodySmall, textAlign = TextAlign.Center, maxLines = 3)
                if (filter != GalleryFilter.TRASH && filter != GalleryFilter.FAVORITES) {
                    Spacer(Modifier.height(16.dp))
                    NothingPill(onClick = onAdd, colors = colors, selected = true) {
                        MonoText("CHOOSE PHOTOS", color = colors.onAccent, style = NothingTypography.Button)
                    }
                }
            }
        }
    }

    @Composable
    private fun NothingEmptyAlbum(colors: PhotosColors, onAdd: () -> Unit) {
        GlassCard(modifier = Modifier.fillMaxWidth(), colors = colors, contentPadding = PaddingValues(24.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                MonoText("THIS ALBUM IS EMPTY", color = colors.foreground, style = NothingTypography.SectionLabel)
                Spacer(Modifier.height(8.dp))
                MonoText("Add photos or videos from the device picker. Your originals stay where they are.",
                    color = colors.secondary, style = NothingTypography.BodySmall, textAlign = TextAlign.Center, maxLines = 3)
                Spacer(Modifier.height(16.dp))
                NothingPill(onClick = onAdd, colors = colors, selected = true) {
                    MonoText("ADD MEDIA", color = colors.onAccent, style = NothingTypography.Button)
                }
            }
        }
    }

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
            LazyVerticalGrid(columns = GridCells.Fixed(columns), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(settings.spacing.dp), verticalArrangement = Arrangement.spacedBy(settings.spacing.dp)) {
                groups.forEach { (date, group) ->
                    if (date.isNotBlank()) item(span = { GridItemSpan(maxLineSpan) }) {
                        MonoText(date, Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp),
                            color = colors.secondary, style = NothingTypography.SectionLabel)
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
        val shape = RoundedCornerShape(radius)
        GlassCard(
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            colors = colors,
            shape = shape,
        ) {
            Box(Modifier.fillMaxSize().clip(shape)) {
                AsyncImage(model = item.uri, contentDescription = item.name.ifBlank { if (item.isVideo) "Video" else "Photo" },
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
                if (item.isVideo) {
                    if (settings.showVideoDuration) {
                        Text(formatDuration(item.duration), Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(6.dp))
                            .background(Color(0xAA000000)).padding(horizontal = 6.dp, vertical = 3.dp),
                            color = Color.White, style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium, fontFamily = NothingTypography.Ntype82Mono))
                    }
                    Icon(Icons.Outlined.PlayArrow, "Video", tint = Color.White, modifier = Modifier.align(Alignment.BottomStart).padding(7.dp).size(18.dp))
                }
                if (favorite) {
                    Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Favorite, "Favorite", tint = Color.White, modifier = Modifier.size(13.dp))
                    }
                }
                if (selected) Box(Modifier.fillMaxSize().background(colors.accent.copy(alpha = 0.28f)))
                if (selected) {
                    Box(Modifier.align(Alignment.TopStart).padding(6.dp).size(22.dp).clip(CircleShape).background(colors.accent), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Check, "Selected", tint = colors.onAccent, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }

    @Composable
    private fun NothingSelectionBar(
        items: List<MediaItem>, colors: PhotosColors, allItems: List<MediaItem>, selectedCount: Int,
        onFavorite: () -> Unit, onShare: () -> Unit, onRemove: () -> Unit, removeLabel: String,
        onSecret: (() -> Unit)? = null,
        onPermanentDelete: (() -> Unit)? = null, onSetCover: (() -> Unit)? = null,
        onSelectAll: () -> Unit = {}, allSelected: Boolean = false,
    ) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            colors = colors,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MonoText("$selectedCount SELECTED", color = colors.secondary, style = NothingTypography.Caption)
                if (allItems.isNotEmpty()) {
                    NothingPill(onClick = onSelectAll, colors = colors, selected = allSelected) {
                        MonoText(if (allSelected) "DESELECT ALL" else "SELECT ALL", color = if (allSelected) colors.onAccent else colors.accent, style = NothingTypography.Caption)
                    }
                }
                NothingPill(onClick = onFavorite, colors = colors) {
                    Icon(Icons.Outlined.FavoriteBorder, null, modifier = Modifier.size(16.dp), tint = colors.accent)
                    Spacer(Modifier.width(5.dp))
                    MonoText("FAV", color = colors.accent, style = NothingTypography.Caption)
                }
                NothingPill(onClick = onShare, colors = colors) {
                    Icon(Icons.Outlined.Share, null, modifier = Modifier.size(16.dp), tint = colors.accent)
                    Spacer(Modifier.width(5.dp))
                    MonoText("SHARE", color = colors.accent, style = NothingTypography.Caption)
                }
                if (onSecret != null) NothingPill(onClick = onSecret, colors = colors) {
                    Icon(Icons.Outlined.Lock, null, modifier = Modifier.size(16.dp), tint = colors.accent)
                    Spacer(Modifier.width(4.dp))
                    MonoText("SECRET", color = colors.accent, style = NothingTypography.Caption)
                }
                if (onSetCover != null) NothingPill(onClick = onSetCover, colors = colors) {
                    Icon(Icons.Outlined.Image, null, modifier = Modifier.size(16.dp), tint = colors.accent)
                    Spacer(Modifier.width(4.dp))
                    MonoText("COVER", color = colors.accent, style = NothingTypography.Caption)
                }
                NothingPill(onClick = onRemove, colors = colors) {
                    val restore = removeLabel == "RESTORE"
                    val fromSecret = removeLabel == "REMOVE FROM SECRET"
                    val neutral = restore || fromSecret
                    Icon(
                        when {
                            restore -> Icons.Outlined.Restore
                            fromSecret -> Icons.Outlined.LockOpen
                            else -> Icons.Outlined.DeleteOutline
                        },
                        null,
                        modifier = Modifier.size(16.dp),
                        tint = if (neutral) colors.foreground else Color(0xFFFF453A),
                    )
                    Spacer(Modifier.width(4.dp))
                    MonoText(removeLabel, color = if (neutral) colors.foreground else Color(0xFFFF453A), style = NothingTypography.Caption)
                }
                if (onPermanentDelete != null) NothingPill(onClick = onPermanentDelete, colors = colors) {
                    Icon(Icons.Outlined.DeleteForever, "Delete permanently", modifier = Modifier.size(16.dp), tint = Color(0xFFFF453A))
                    Spacer(Modifier.width(4.dp))
                    MonoText("DELETE FOREVER", color = Color(0xFFFF453A), style = NothingTypography.Caption)
                }
            }
        }
    }

    @Composable
    private fun SubpageHeader(title: String, colors: PhotosColors, headlineFont: HeadlineFont, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NothingIconButton(onClick = onBack, colors = colors, size = 40.dp) {
                Icon(Icons.Outlined.ArrowBack, "Back", tint = colors.foreground, modifier = Modifier.size(20.dp))
            }
            HeadlineTitle(title, headlineFont, colors.foreground, Modifier.weight(1f).padding(start = 4.dp), dotSize = 2.2.dp)
            Row(content = actions, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically)
        }
    }

    @Composable
    private fun NothingAlbumsContent(
        media: List<MediaItem>, store: PhotosStore, colors: PhotosColors, settings: AppSettings,
        albumShapes: Map<String, String>,
        onShapeChange: (String, String?) -> Unit,
        onOpen: (AlbumTarget) -> Unit, onCreate: () -> Unit,
        onRename: (UserAlbum) -> Unit, onDelete: (UserAlbum) -> Unit,
    ) {
        val favorites = store.favorites()
        val folders = media.filter { it.folder.isNotBlank() }.groupBy { it.folder }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
        val customAlbums = store.albums()
        fun shapeKeyFor(key: String): String = albumShapes[key] ?: settings.albumShape
        fun shapeFor(key: String) = AlbumShape.shapeFor(shapeKeyFor(key))
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = PhotosSpacing.Screen, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    MonoText("DEVICE LIBRARY", color = colors.secondary, style = NothingTypography.SectionLabel)
                    Spacer(Modifier.width(8.dp))
                    MonoText("${media.size} ITEMS", color = colors.muted, style = NothingTypography.BodySmall)
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val photos = media.filterNot { it.isVideo }
                        NothingAlbumCard("All Photos", photos.size, photos.firstOrNull(), Icons.Outlined.Image, colors, Modifier.weight(1f),
                            shape = shapeFor("all"), albumKey = "all", shapeKey = shapeKeyFor("all"), defaultShapeKey = settings.albumShape,
                            hasShapeOverride = albumShapes.containsKey("all"), onShapeChange = { onShapeChange("all", it) }) {
                            onOpen(AlbumTarget("all", "All Photos", false))
                        }
                        val favItems = media.filter { it.uri.toString() in favorites }
                        NothingAlbumCard("Favorites", favItems.size, favItems.firstOrNull(), Icons.Outlined.FavoriteBorder, colors, Modifier.weight(1f),
                            shape = shapeFor("favorites"), albumKey = "favorites", shapeKey = shapeKeyFor("favorites"), defaultShapeKey = settings.albumShape,
                            hasShapeOverride = albumShapes.containsKey("favorites"), onShapeChange = { onShapeChange("favorites", it) }) {
                            onOpen(AlbumTarget("favorites", "Favorites", false))
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val videos = media.filter { it.isVideo }
                        NothingAlbumCard("Videos", videos.size, videos.firstOrNull(), Icons.Outlined.PlayArrow, colors, Modifier.weight(1f),
                            shape = shapeFor("videos"), albumKey = "videos", shapeKey = shapeKeyFor("videos"), defaultShapeKey = settings.albumShape,
                            hasShapeOverride = albumShapes.containsKey("videos"), onShapeChange = { onShapeChange("videos", it) }) {
                            onOpen(AlbumTarget("videos", "Videos", false))
                        }
                        val shots = media.filter { it.isScreenshot }
                        NothingAlbumCard("Screenshots", shots.size, shots.firstOrNull(), Icons.Outlined.PhotoCamera, colors, Modifier.weight(1f),
                            shape = shapeFor("screenshots"), albumKey = "screenshots", shapeKey = shapeKeyFor("screenshots"), defaultShapeKey = settings.albumShape,
                            hasShapeOverride = albumShapes.containsKey("screenshots"), onShapeChange = { onShapeChange("screenshots", it) }) {
                            onOpen(AlbumTarget("screenshots", "Screenshots", false))
                        }
                    }
                }
            }
            if (folders.isNotEmpty()) {
                item { SectionHeading("DEVICE FOLDERS", colors) }
                folders.toList().chunked(2).forEach { row ->
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { (name, entries) ->
                                val key = "folder:$name"
                                NothingAlbumCard(name, entries.size, entries.firstOrNull(), Icons.Outlined.Folder, colors, Modifier.weight(1f),
                                    shape = shapeFor(key), albumKey = key, shapeKey = shapeKeyFor(key), defaultShapeKey = settings.albumShape,
                                    hasShapeOverride = albumShapes.containsKey(key), onShapeChange = { onShapeChange(key, it) }) {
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
                    MonoText("MY ALBUMS", color = colors.secondary, style = NothingTypography.SectionLabel, modifier = Modifier.weight(1f))
                    NothingPill(onClick = onCreate, colors = colors, selected = false) {
                        Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp), tint = colors.accent)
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
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { album ->
                            val entries = media.filter { it.uri.toString() in album.uris }
                            val selectedCover = store.albumCover(album.id)?.let { uri -> entries.firstOrNull { it.uri.toString() == uri } }
                            val key = album.id
                            NothingAlbumCard(album.name, album.uris.size, selectedCover ?: entries.firstOrNull(), Icons.Outlined.Collections, colors, Modifier.weight(1f), custom = true,
                                shape = shapeFor(key), albumKey = key, shapeKey = shapeKeyFor(key), defaultShapeKey = settings.albumShape,
                                hasShapeOverride = albumShapes.containsKey(key), onShapeChange = { onShapeChange(key, it) },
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
        colors: PhotosColors, modifier: Modifier = Modifier, shape: RoundedCornerShape = RoundedCornerShape(PhotosSpacing.Radius),
        albumKey: String = "", shapeKey: String = AlbumShape.Rounded, defaultShapeKey: String = AlbumShape.Rounded,
        hasShapeOverride: Boolean = false, onShapeChange: (String?) -> Unit = {},
        custom: Boolean = false,
        onLongClick: () -> Unit = {}, onRename: () -> Unit = {}, onDelete: () -> Unit = {}, onClick: () -> Unit,
    ) {
        var showMenu by remember { mutableStateOf(false) }
        val defaultLabel = AlbumShape.all.firstOrNull { it.first == defaultShapeKey }?.second ?: "Rounded"
        GlassCard(modifier = modifier, colors = colors) {
            Column(Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
                Box(Modifier.fillMaxWidth().aspectRatio(1.25f), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.matchParentSize().clip(shape).background(colors.raised),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (cover != null) AsyncImage(cover.uri, "Cover for $title", Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                        else Icon(icon, null, Modifier.size(30.dp), tint = colors.secondary)
                    }
                    Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                        NothingIconButton(onClick = { showMenu = true }, colors = colors, size = 32.dp) {
                            Icon(Icons.Outlined.MoreVert, "Options for $title", tint = colors.foreground, modifier = Modifier.size(16.dp))
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }, containerColor = colors.surface) {
                            MonoText(
                                "ALBUM SHAPE",
                                color = colors.secondary,
                                style = NothingTypography.SectionLabel,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                            AlbumShape.all.forEach { (key, label) ->
                                val active = key == shapeKey
                                val itemShape = AlbumShape.shapeFor(key)
                                DropdownMenuItem(
                                    text = { MonoText(label, color = if (active) colors.accent else colors.foreground) },
                                    leadingIcon = {
                                        Box(
                                            Modifier.size(18.dp).clip(itemShape)
                                                .background(colors.raised)
                                                .border(1.dp, if (active) colors.accent else colors.border, itemShape),
                                        )
                                    },
                                    trailingIcon = {
                                        if (active) Icon(Icons.Outlined.Check, "Current shape", tint = colors.accent, modifier = Modifier.size(16.dp))
                                    },
                                    onClick = { showMenu = false; onShapeChange(key) },
                                )
                            }
                            if (hasShapeOverride) {
                                HorizontalDivider(color = colors.border)
                                DropdownMenuItem(
                                    text = { MonoText("Use default ($defaultLabel)", color = colors.secondary) },
                                    leadingIcon = { Icon(Icons.Outlined.Undo, null, tint = colors.secondary) },
                                    onClick = { showMenu = false; onShapeChange(null) },
                                )
                            }
                            if (custom) {
                                HorizontalDivider(color = colors.border)
                                DropdownMenuItem(
                                    text = { MonoText("Rename", color = colors.foreground) },
                                    leadingIcon = { Icon(Icons.Outlined.Edit, null, tint = colors.foreground) },
                                    onClick = { showMenu = false; onRename() },
                                )
                                DropdownMenuItem(
                                    text = { MonoText("Delete album", color = Color(0xFFFF453A)) },
                                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = Color(0xFFFF453A)) },
                                    onClick = { showMenu = false; onDelete() },
                                )
                            }
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
                    MonoText(title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = colors.foreground, style = NothingTypography.Body)
                    Spacer(Modifier.height(2.dp))
                    MonoText("$count ${if (count == 1) "item" else "items"}", color = colors.secondary, style = NothingTypography.BodySmall)
                }
            }
        }
    }

    @Composable
    private fun NothingStackContent(
        media: List<MediaItem>, settings: AppSettings, colors: PhotosColors,
        onOpen: (MediaItem) -> Unit,
    ) {
        val stack = remember(media) { media.take(8) }
        var current by remember(stack) { mutableIntStateOf(0) }
        val ordered = if (stack.isEmpty()) emptyList() else {
            val start = current.mod(stack.size)
            stack.drop(start) + stack.take(start)
        }
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = PhotosSpacing.Screen, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    MonoText("STACK", color = colors.secondary, style = NothingTypography.SectionLabel)
                    Spacer(Modifier.width(8.dp))
                    MonoText(if (stack.isEmpty()) "EMPTY" else "${stack.size} RECENT", color = colors.muted, style = NothingTypography.BodySmall)
                }
            }
            if (stack.isEmpty()) {
                item {
                    GlassCard(Modifier.fillMaxWidth(), colors = colors, contentPadding = PaddingValues(24.dp)) {
                        Column(Modifier.fillMaxWidth()) {
                            MonoText("NOTHING TO STACK YET", color = colors.foreground, style = NothingTypography.SectionLabel)
                            Spacer(Modifier.height(8.dp))
                            MonoText("Your newest photos will pile up here.", color = colors.secondary, style = NothingTypography.BodySmall)
                        }
                    }
                }
            } else {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(360.dp)
                            .pointerInput(ordered.size) {
                                var total = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = { total = 0f },
                                    onHorizontalDrag = { _, dragAmount -> total += dragAmount },
                                    onDragEnd = {
                                        if (total > 60f) current = (current - 1 + stack.size) % stack.size
                                        else if (total < -60f) current = (current + 1) % stack.size
                                        total = 0f
                                    },
                                    onDragCancel = { total = 0f },
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        ordered.reversed().forEachIndexed { drawIndex, item ->
                            val depth = ordered.lastIndex - drawIndex
                            val scale = 1f - depth * 0.055f
                            val rotation = when {
                                depth == 0 -> 0f
                                depth % 2 == 0 -> 2.2f
                                else -> -2.2f
                            }
                            val offsetY = (depth * 10).dp
                            val cardShape = RoundedCornerShape(28.dp)
                            Box(
                                modifier = Modifier
                                    .width(230.dp)
                                    .height(290.dp)
                                    .offset(y = offsetY)
                                    .graphicsLayer(scaleX = scale, scaleY = scale, rotationZ = rotation, transformOrigin = TransformOrigin.Center)
                                    .clip(cardShape)
                                    .then(if (depth == 0) Modifier.clickable { onOpen(item) } else Modifier),
                            ) {
                                GlassCard(modifier = Modifier.fillMaxSize(), colors = colors, shape = cardShape) {
                                    AsyncImage(item.uri, item.name.ifBlank { "Photo" }, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                                    Box(
                                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(120.dp)
                                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD000000)))),
                                    )
                                    if (item.isVideo) {
                                        Box(Modifier.align(Alignment.TopStart).padding(12.dp).size(32.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Outlined.PlayArrow, "Video", tint = Color.White, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    if (depth == 0) {
                                        Box(Modifier.align(Alignment.TopEnd).padding(12.dp).clip(RoundedCornerShape(PhotosSpacing.Pill)).background(Color(0x99000000)).padding(horizontal = 10.dp, vertical = 5.dp)) {
                                            MonoText("${current.mod(stack.size) + 1} / ${stack.size}", color = Color.White, style = NothingTypography.Caption)
                                        }
                                    }
                                    Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                                        MonoText(item.name.ifBlank { if (item.isVideo) "Video" else "Photo" }, color = Color.White, style = NothingTypography.Body, maxLines = 1)
                                        Spacer(Modifier.height(2.dp))
                                        MonoText(dateHeading(item.date), color = Color(0xCCFFFFFF), style = NothingTypography.BodySmall, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    MonoText("Swipe the heap to flick through — tap the top photo to open it.", color = colors.muted, style = NothingTypography.BodySmall, maxLines = 2)
                }
            }
        }
    }

    @Composable
    private fun NothingSettingsContent(
        settings: AppSettings, colors: PhotosColors, onUpdate: (AppSettings) -> Unit,
        onOpenSecret: () -> Unit, onRepo: () -> Unit,
    ) {
        val context = LocalContext.current
        val cardPadding = PaddingValues(PhotosSpacing.CardPadding)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = PhotosSpacing.Screen, top = 8.dp, end = PhotosSpacing.Screen, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(PhotosSpacing.Control),
        ) {
            item {
                GlassCard(Modifier.fillMaxWidth(), colors, contentPadding = cardPadding) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onRepo),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            MonoText("Photos", color = colors.foreground, style = NothingTypography.Body)
                            MonoText("Maintained and developed by Neptunium", color = colors.secondary, style = NothingTypography.BodySmall)
                        }
                        Icon(Icons.Outlined.ChevronRight, "Open repository", tint = colors.secondary)
                    }
                }
            }
            item { SectionHeading("APPEARANCE", colors) }
            item {
                GlassCard(Modifier.fillMaxWidth(), colors, contentPadding = cardPadding) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        MonoText("Theme", color = colors.foreground, style = NothingTypography.Body)
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AppTheme.entries.forEach { theme ->
                                val selected = settings.theme == theme
                                NothingPill(
                                    onClick = { onUpdate(settings.copy(theme = theme)) },
                                    colors = colors,
                                    selected = selected,
                                ) {
                                    MonoText(theme.name.lowercase().replaceFirstChar { it.uppercase() },
                                        color = if (selected) colors.onAccent else colors.secondary, style = NothingTypography.Button)
                                }
                            }
                        }
                        MonoText("Accent colour", color = colors.foreground, style = NothingTypography.Body)
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf(0xFFFFFFFF to "White", 0xFFFF453A to "Red", 0xFF7C83FF to "Periwinkle", 0xFF7BCFA5 to "Mint", 0xFFFFC857 to "Amber").forEach { (accent, accentName) ->
                                val active = settings.accent == accent
                                val swatch = Color(accent)
                                Box(
                                    Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .border(if (active) 2.dp else 1.dp, if (active) colors.foreground else colors.border, CircleShape)
                                        .clickable { onUpdate(settings.copy(accent = accent)) }
                                        .semantics { role = Role.Tab; selected = active; contentDescription = "Accent colour $accentName" }
                                        .padding(5.dp)
                                        .clip(CircleShape)
                                        .background(swatch),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (active) Icon(Icons.Outlined.Check, "Selected accent", tint = if (swatch.luminance() > .55f) Color.Black else Color.White, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        HorizontalDivider(color = colors.border)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                MonoText("Grid columns", color = colors.foreground, style = NothingTypography.Body)
                                MonoText("${settings.columns} columns", color = colors.secondary, style = NothingTypography.BodySmall)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                NothingIconButton(onClick = { onUpdate(settings.copy(columns = (settings.columns - 1).coerceAtLeast(2))) }, enabled = settings.columns > 2, colors = colors, size = 36.dp) {
                                    Icon(Icons.Outlined.Remove, "Fewer columns", tint = colors.foreground, modifier = Modifier.size(16.dp))
                                }
                                MonoText("${settings.columns}", color = colors.foreground, modifier = Modifier.width(18.dp), textAlign = TextAlign.Center, style = NothingTypography.Body)
                                NothingIconButton(onClick = { onUpdate(settings.copy(columns = (settings.columns + 1).coerceAtMost(5))) }, enabled = settings.columns < 5, colors = colors, size = 36.dp) {
                                    Icon(Icons.Outlined.Add, "More columns", tint = colors.foreground, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        Column {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                MonoText("Thumbnail spacing", Modifier.weight(1f), color = colors.foreground, style = NothingTypography.Body)
                                MonoText("${settings.spacing} dp", color = colors.secondary, style = NothingTypography.BodySmall)
                            }
                            Slider(
                                value = settings.spacing.toFloat(),
                                onValueChange = { onUpdate(settings.copy(spacing = it.roundToInt())) },
                                valueRange = 0f..12f,
                                steps = 11,
                                colors = SliderDefaults.colors(
                                    thumbColor = colors.accent,
                                    activeTrackColor = colors.accent,
                                    inactiveTrackColor = colors.raised,
                                    activeTickColor = colors.onAccent,
                                    inactiveTickColor = colors.secondary,
                                ),
                            )
                        }
                        PreferenceSwitch("Rounded thumbnails", "Use soft corners in the media grid", settings.rounded, colors) { onUpdate(settings.copy(rounded = it)) }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            MonoText("Headline font", color = colors.foreground, style = NothingTypography.Body)
                            MonoText("Choose the typeface used for page titles.", color = colors.secondary, style = NothingTypography.BodySmall)
                        }
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HeadlineFont.entries.forEach { font ->
                                val active = settings.headlineFont == font
                                NothingPill(
                                    onClick = { onUpdate(settings.copy(headlineFont = font)) },
                                    colors = colors,
                                    selected = active,
                                ) {
                                    MonoText(font.label, color = if (active) colors.onAccent else colors.accent, style = NothingTypography.Button)
                                }
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            MonoText("Default album shape", color = colors.foreground, style = NothingTypography.Body)
                            MonoText("Each album can override this from its ⋮ menu.", color = colors.secondary, style = NothingTypography.BodySmall)
                        }
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AlbumShape.all.forEach { (key, label) ->
                                val active = settings.albumShape == key
                                NothingPill(
                                    onClick = { onUpdate(settings.copy(albumShape = key)) },
                                    colors = colors,
                                    selected = active,
                                ) {
                                    MonoText(label, color = if (active) colors.onAccent else colors.accent, style = NothingTypography.Button)
                                }
                            }
                        }
                    }
                }
            }
            item { SectionHeading("GALLERY PREFERENCES", colors) }
            item {
                GlassCard(Modifier.fillMaxWidth(), colors, contentPadding = cardPadding) {
                    Column(Modifier.fillMaxWidth()) {
                        PreferenceSwitch("Newest first", "Sort the timeline by capture date", settings.sortNewestFirst, colors) { onUpdate(settings.copy(sortNewestFirst = it)) }
                        PreferenceSwitch("Show screenshots", "Include screenshots in All Photos", settings.showScreenshots, colors) { onUpdate(settings.copy(showScreenshots = it)) }
                        PreferenceSwitch("Show date headings", "Group media into day sections", settings.showDates, colors) { onUpdate(settings.copy(showDates = it)) }
                        PreferenceSwitch("Video duration", "Show length on video thumbnails", settings.showVideoDuration, colors) { onUpdate(settings.copy(showVideoDuration = it)) }
                        PreferenceSwitch("Auto-play videos", "Start videos when they open", settings.autoPlayVideos, colors) { onUpdate(settings.copy(autoPlayVideos = it)) }
                        PreferenceSwitch("Remember last album", "Reopen the last album from Albums", settings.rememberAlbum, colors) { onUpdate(settings.copy(rememberAlbum = it)) }
                    }
                }
            }
            item { SectionHeading("SECURITY", colors) }
            item {
                GlassCard(Modifier.fillMaxWidth(), colors, contentPadding = cardPadding) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onOpenSecret).padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(colors.raised),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.Fingerprint, null, tint = colors.accent, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            MonoText("Secret photos", color = colors.foreground, style = NothingTypography.Body)
                            MonoText("Unlock with fingerprint or phone passcode", color = colors.secondary, style = NothingTypography.BodySmall)
                        }
                        Icon(Icons.Outlined.ChevronRight, "Open secret photos", tint = colors.secondary)
                    }
                }
            }
            item { SectionHeading("PRIVACY", colors) }
            item {
                GlassCard(Modifier.fillMaxWidth(), colors, contentPadding = cardPadding) {
                    Column(Modifier.fillMaxWidth()) {
                        MonoText("LOCAL BY DESIGN", color = colors.foreground, style = NothingTypography.SectionLabel)
                        Spacer(Modifier.height(8.dp))
                        MonoText("Photos reads media on this device for your library. It does not upload your photos or use analytics. Android controls the media access you grant.",
                            color = colors.secondary, style = NothingTypography.BodySmall, maxLines = 5)
                    }
                }
            }
            item { SectionHeading("ABOUT", colors) }
            item {
                GlassCard(Modifier.fillMaxWidth(), colors, contentPadding = cardPadding) {
                    Column(Modifier.fillMaxWidth()) {
                        AboutLine("Application", "Photos", colors)
                        AboutLine("Version", BuildConfig.VERSION_NAME, colors)
                        AboutLine("License", "GPL-3.0", colors)
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onRepo).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            MonoText("Repository", color = colors.foreground)
                            Spacer(Modifier.width(8.dp))
                            MonoText("github.com/neptuniumnet/photos", Modifier.weight(1f), color = colors.secondary, style = NothingTypography.BodySmall, textAlign = TextAlign.End)
                            Spacer(Modifier.width(5.dp))
                            Icon(Icons.Outlined.OpenInNew, "Open GitHub repository", tint = colors.secondary, modifier = Modifier.size(15.dp))
                        }
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/neptuniumnet/photos/issues/new"))) }
                        }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            MonoText("Report an issue", color = colors.foreground)
                            Spacer(Modifier.width(8.dp))
                            MonoText("GitHub Issues", Modifier.weight(1f), color = colors.secondary, style = NothingTypography.BodySmall, textAlign = TextAlign.End)
                            Spacer(Modifier.width(5.dp))
                            Icon(Icons.Outlined.OpenInNew, "Open GitHub issues", tint = colors.secondary, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun PreferenceSwitch(title: String, description: String, checked: Boolean, colors: PhotosColors, onChange: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).clip(RoundedCornerShape(12.dp)).clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                MonoText(title, color = colors.foreground, style = NothingTypography.Body)
                MonoText(description, color = colors.secondary, style = NothingTypography.BodySmall)
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = checked,
                onCheckedChange = onChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colors.onAccent,
                    checkedTrackColor = colors.accent,
                    checkedBorderColor = colors.accent,
                    uncheckedThumbColor = colors.secondary,
                    uncheckedTrackColor = colors.raised,
                    uncheckedBorderColor = colors.border,
                ),
            )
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
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = colors.surface,
            shape = RoundedCornerShape(PhotosSpacing.Radius),
            title = { MonoText(title, color = colors.foreground, style = NothingTypography.Body.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium)) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(48) },
                    label = { MonoText("Album name", color = colors.secondary, style = NothingTypography.BodySmall) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.foreground,
                        unfocusedTextColor = colors.foreground,
                        cursorColor = colors.accent,
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.border,
                        focusedLabelColor = colors.accent,
                        unfocusedLabelColor = colors.secondary,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = { onSave(name.trim()) }, enabled = name.isNotBlank()) {
                    MonoText(action.uppercase(), color = if (name.isNotBlank()) colors.accent else colors.muted, style = NothingTypography.Button)
                }
            },
            dismissButton = { TextButton(onClick = onDismiss) { MonoText("CANCEL", color = colors.secondary, style = NothingTypography.Button) } },
        )
    }

    @Composable
    private fun ConfirmDialog(title: String, message: String, action: String, colors: PhotosColors, onDismiss: () -> Unit, onConfirm: () -> Unit) {
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = colors.surface,
            shape = RoundedCornerShape(PhotosSpacing.Radius),
            title = { MonoText(title, color = colors.foreground, style = NothingTypography.Body.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium), maxLines = 2) },
            text = { MonoText(message, color = colors.secondary, style = NothingTypography.BodySmall, maxLines = 5) },
            confirmButton = { TextButton(onClick = onConfirm) { MonoText(action.uppercase(), color = Color(0xFFFF453A), style = NothingTypography.Button) } },
            dismissButton = { TextButton(onClick = onDismiss) { MonoText("CANCEL", color = colors.secondary, style = NothingTypography.Button) } },
        )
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
        val chromeColors = colors.copy(
            background = Color.Black,
            surface = Color(0xFF171717),
            raised = Color(0xFF222222),
            foreground = Color.White,
            secondary = Color(0xFFB8B8BC),
            muted = Color(0xFF77777C),
            border = Color(0x33FFFFFF),
            accent = if (colors.accent.luminance() < .25f) Color.White else colors.accent,
        )
        val index = media.indexOfFirst { it.uri == item.uri }.coerceAtLeast(0)
        val swipeThreshold = with(density) { 64.dp.toPx() }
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
                    }, modifier = Modifier.fillMaxSize(), onRelease = { it.stopPlayback() })
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(item.uri) {
                                detectTapGestures(
                                    onTap = { onToggleChrome() },
                                    onDoubleTap = {
                                        scale = if (scale > 1f) 1f else 2.5f
                                        if (scale == 1f) offset = Offset.Zero
                                    },
                                )
                            }
                            .pointerInput(item.uri, scale > 1f) {
                                if (scale <= 1f) {
                                    var total = 0f
                                    detectHorizontalDragGestures(
                                        onHorizontalDrag = { _, dragAmount -> total += dragAmount },
                                        onDragEnd = {
                                            if (total > swipeThreshold) onNext(-1)
                                            if (total < -swipeThreshold) onNext(1)
                                            total = 0f
                                        },
                                        onDragCancel = { total = 0f },
                                    )
                                }
                            },
                    ) {
                        AsyncImage(
                            model = item.uri,
                            contentDescription = item.name.ifBlank { "Photo" },
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y, transformOrigin = TransformOrigin.Center)
                                .transformable(transformState),
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                        )
                    }
                }
                if (actionsVisible) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color(0x66000000), Color.Transparent)))
                            .statusBarsPadding()
                            .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        NothingIconButton(onClick = onClose, colors = chromeColors, size = 40.dp) {
                            Icon(Icons.Outlined.Close, "Close viewer", tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                            MonoText(item.name.ifBlank { if (item.isVideo) "Video" else "Photo" }, color = Color.White, style = NothingTypography.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            MonoText(dateHeading(item.date), color = Color(0xFFCCCCCC), style = NothingTypography.BodySmall, maxLines = 1)
                        }
                        NothingIconButton(onClick = onFavorite, colors = chromeColors, size = 40.dp) {
                            Icon(if (favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, if (favorite) "Remove from favorites" else "Add to favorites", tint = if (favorite) chromeColors.accent else Color.White, modifier = Modifier.size(19.dp))
                        }
                        NothingIconButton(onClick = onShare, colors = chromeColors, size = 40.dp) {
                            Icon(Icons.Outlined.Share, "Share", tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                        if (Build.VERSION.SDK_INT >= 30) NothingIconButton(onClick = onTrash, colors = chromeColors, size = 40.dp) {
                            Icon(if (item.trashed) Icons.Outlined.Restore else Icons.Outlined.DeleteOutline,
                                if (item.trashed) "Restore from trash" else "Move to trash", tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x66000000), Color(0xCC000000))))
                            .navigationBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MonoText("${(index + 1).coerceAtLeast(1)} / ${media.size}", Modifier.weight(1f).padding(start = 8.dp), color = Color.White, style = NothingTypography.BodySmall)
                        NothingIconButton(onClick = { detailsVisible = true }, colors = chromeColors, size = 40.dp) {
                            Icon(Icons.Outlined.Info, "Media details", tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                    }
                }
                if (detailsVisible) ModalBottomSheet(onDismissRequest = { detailsVisible = false }, containerColor = colors.surface) {
                    Column(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 22.dp, end = 22.dp, bottom = 26.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MonoText("MEDIA DETAILS", color = colors.secondary, style = NothingTypography.SectionLabel)
                        DetailRow("Name", item.name.ifBlank { "Unnamed" }, colors)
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
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            MonoText(label, Modifier.width(92.dp), color = colors.secondary, style = NothingTypography.BodySmall)
            MonoText(value, Modifier.weight(1f), color = colors.foreground, style = NothingTypography.BodySmall, maxLines = 4)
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
