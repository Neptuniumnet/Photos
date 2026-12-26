package com.neptunium.photos

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Ink = Color(0xFF111111)
private val Paper = Color(0xFFF5F5F2)
private val Muted = Color(0xFF777873)
private val Signal = Color(0xFFE51C2A)

data class Photo(val uri: Uri, val date: Long)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(245, 245, 242)
        window.navigationBarColor = android.graphics.Color.rgb(245, 245, 242)
        window.decorView.systemUiVisibility =
            android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        setContent { PhotosApp() }
    }
}

@Composable
private fun PhotosApp() {
    val context = LocalContext.current
    var photos by remember { mutableStateOf(emptyList<Photo>()) }
    var selected by remember { mutableStateOf<Photo?>(null) }
    var permissionReady by remember {
        mutableStateOf(hasPhotoPermission(context))
    }

    fun refresh() {
        if (hasPhotoPermission(context)) {
            permissionReady = true
            photos = loadPhotos(context)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        permissionReady = result.values.any { it } || hasPhotoPermission(context)
        if (permissionReady) photos = loadPhotos(context)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            permissionReady = true
            photos = (uris.map { Photo(it, System.currentTimeMillis()) } + photos)
                .distinctBy { it.uri }
        }
    }

    LaunchedEffect(Unit) { refresh() }
    MaterialTheme(colorScheme = lightColorScheme(background = Paper, surface = Paper, primary = Ink)) {
        Column(Modifier.fillMaxSize().background(Paper)) {
            Header(onAdd = { picker.launch("image/*") })
            Row(
                Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("ALL PHOTOS", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp, color = Ink)
                Spacer(Modifier.weight(1f))
                Text(if (permissionReady) "${photos.size} ITEMS" else "YOUR LIBRARY", fontSize = 10.sp, letterSpacing = 1.4.sp, color = Muted)
            }
            when {
                !permissionReady -> PermissionEmpty { permissionLauncher.launch(readPermissions()) }
                photos.isEmpty() -> EmptyLibrary(onBrowse = { picker.launch("image/*") })
                else -> {
                    val grouped = photos.groupBy { dateLabel(it.date) }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(start = 3.dp, end = 3.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        grouped.forEach { (label, group) ->
                            item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                                Text(label.uppercase(Locale.getDefault()), Modifier.padding(start = 19.dp, top = 13.dp, bottom = 8.dp), fontSize = 10.sp, letterSpacing = 1.5.sp, color = Muted, fontWeight = FontWeight.SemiBold)
                            }
                            itemsIndexed(group) { _, photo ->
                                AsyncImage(
                                    model = photo.uri,
                                    contentDescription = "Photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(1f).clickable { selected = photo }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    selected?.let { photo ->
        Dialog(onDismissRequest = { selected = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                AsyncImage(photo.uri, "Selected photo", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                IconButton(onClick = { selected = null }, modifier = Modifier.align(Alignment.TopStart).padding(16.dp).background(Color(0x66000000), CircleShape)) {
                    Icon(Icons.Default.Close, "Close", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun Header(onAdd: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 22.dp, end = 14.dp, top = 17.dp, bottom = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("PHOTOS", fontSize = 27.sp, fontWeight = FontWeight.Black, letterSpacing = (-1.5).sp, color = Ink)
                Spacer(Modifier.width(7.dp))
                Box(Modifier.size(8.dp).background(Signal, CircleShape))
            }
            Text("NEPTUNIUM  /  YOUR WORLD, IN FRAME", fontSize = 8.sp, letterSpacing = 1.25.sp, color = Muted)
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onAdd, modifier = Modifier.size(42.dp).background(Ink, RoundedCornerShape(14.dp))) {
            Icon(Icons.Default.Add, "Add photos", tint = Color.White)
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFE4E4DF)))
}

@Composable
private fun PermissionEmpty(onAllow: () -> Unit) {
    EmptyState(
        title = "LET’S FIND YOUR PHOTOS",
        detail = "Give Photos access to see your camera roll here.",
        action = "GIVE ACCESS",
        onAction = onAllow
    )
}

@Composable
private fun EmptyLibrary(onBrowse: () -> Unit) {
    EmptyState(
        title = "A LITTLE SPACE TO FILL",
        detail = "Your camera roll is quiet. Add a few photos to get started.",
        action = "CHOOSE PHOTOS",
        onAction = onBrowse
    )
}

@Composable
private fun EmptyState(title: String, detail: String, action: String, onAction: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(76.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFFEAEAE5)), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.PhotoLibrary, null, tint = Ink, modifier = Modifier.size(32.dp))
            Box(Modifier.align(Alignment.TopEnd).padding(15.dp).size(7.dp).background(Signal, CircleShape))
        }
        Spacer(Modifier.height(22.dp))
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, color = Ink)
        Spacer(Modifier.height(9.dp))
        Text(detail, fontSize = 13.sp, color = Muted, lineHeight = 19.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(22.dp))
        Button(onClick = onAction, colors = ButtonDefaults.buttonColors(containerColor = Ink), shape = RoundedCornerShape(12.dp)) {
            Text(action, fontSize = 10.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp))
        }
    }
}

private fun readPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun hasPhotoPermission(context: android.content.Context): Boolean = when {
    Build.VERSION.SDK_INT >= 34 -> context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
        context.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
    Build.VERSION.SDK_INT >= 33 -> context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
    else -> context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
}

private fun loadPhotos(context: android.content.Context): List<Photo> {
    val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED)
    val photos = mutableListOf<Photo>()
    try {
        context.contentResolver.query(
            collection,
            projection,
            null,
            null,
            "${MediaStore.Images.Media.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val dateColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            while (cursor.moveToNext()) {
                val uri = ContentUris.withAppendedId(collection, cursor.getLong(idColumn))
                photos += Photo(uri, cursor.getLong(dateColumn) * 1000)
            }
        }
    } catch (_: SecurityException) {
        // Permission may have changed while the app was in the background.
    }
    return photos
}

private fun dateLabel(timestamp: Long): String = SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()).format(Date(timestamp))
