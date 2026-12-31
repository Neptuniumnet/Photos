package com.neptunium.photos

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import org.json.JSONObject
import java.util.UUID

data class MediaItem(
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val dateAdded: Long,
    val dateTaken: Long,
    val size: Long,
    val width: Int,
    val height: Int,
    val duration: Long,
    val folder: String,
    val trashed: Boolean = false,
) {
    val date: Long get() = if (dateTaken > 0) dateTaken else dateAdded * 1000
    val isVideo: Boolean get() = mimeType.startsWith("video/")
    val isScreenshot: Boolean get() = folder.equals("Screenshots", ignoreCase = true)
}

data class UserAlbum(val id: String, val name: String, val uris: Set<String>)

enum class AppTheme { SYSTEM, LIGHT, DARK, AMOLED }

enum class HeadlineFont(val label: String) {
    NTYPE("Ntype"),
    NDOT("Ndot"),
    INTER("Inter"),
}

data class AppSettings(
    val theme: AppTheme = AppTheme.AMOLED,
    val accent: Long = 0xFFFFFFFF,
    val columns: Int = 3,
    val rounded: Boolean = true,
    val spacing: Int = 3,
    val sortNewestFirst: Boolean = true,
    val showScreenshots: Boolean = true,
    val showDates: Boolean = true,
    val showVideoDuration: Boolean = true,
    val autoPlayVideos: Boolean = false,
    val rememberAlbum: Boolean = true,
    val headlineFont: HeadlineFont = HeadlineFont.NDOT,
    val albumShape: String = "rounded",
)

class PhotosStore(context: Context) {
    private val preferences = context.getSharedPreferences("photos_local", Context.MODE_PRIVATE)

    fun settings() = AppSettings(
        theme = runCatching { AppTheme.valueOf(preferences.getString("theme", "AMOLED")!!) }.getOrDefault(AppTheme.AMOLED),
        accent = preferences.getLong("accent", 0xFFFFFFFF),
        columns = preferences.getInt("columns", 3).coerceIn(2, 5),
        rounded = preferences.getBoolean("rounded", true),
        spacing = preferences.getInt("spacing", 3).coerceIn(0, 12),
        sortNewestFirst = preferences.getBoolean("sort_newest", true),
        showScreenshots = preferences.getBoolean("show_screenshots", true),
        showDates = preferences.getBoolean("show_dates", true),
        showVideoDuration = preferences.getBoolean("show_video_duration", true),
        autoPlayVideos = preferences.getBoolean("autoplay_videos", false),
        rememberAlbum = preferences.getBoolean("remember_album", true),
        headlineFont = runCatching {
            HeadlineFont.valueOf(
                preferences.getString("headline_font", null)
                    ?: if (preferences.getBoolean("dot_display", true)) HeadlineFont.NDOT.name else HeadlineFont.NTYPE.name
            )
        }.getOrDefault(HeadlineFont.NDOT),
        albumShape = preferences.getString("album_shape", "rounded") ?: "rounded",
    )

    fun saveSettings(settings: AppSettings) {
        preferences.edit()
            .putString("theme", settings.theme.name)
            .putLong("accent", settings.accent)
            .putInt("columns", settings.columns)
            .putBoolean("rounded", settings.rounded)
            .putInt("spacing", settings.spacing)
            .putBoolean("sort_newest", settings.sortNewestFirst)
            .putBoolean("show_screenshots", settings.showScreenshots)
            .putBoolean("show_dates", settings.showDates)
            .putBoolean("show_video_duration", settings.showVideoDuration)
            .putBoolean("autoplay_videos", settings.autoPlayVideos)
            .putBoolean("remember_album", settings.rememberAlbum)
            .putString("headline_font", settings.headlineFont.name)
            .putString("album_shape", settings.albumShape)
            .apply()
    }

    fun favorites(): Set<String> = preferences.getStringSet("favorites", emptySet()).orEmpty().toSet()
    fun isFavorite(uri: Uri) = uri.toString() in favorites()
    fun toggleFavorite(uri: Uri) {
        val next = favorites().toMutableSet().apply { if (!add(uri.toString())) remove(uri.toString()) }
        preferences.edit().putStringSet("favorites", next).apply()
    }

    fun secretUris(): Set<String> = preferences.getStringSet("secret_uris", emptySet()).orEmpty().toSet()
    fun addSecret(uris: Collection<Uri>) {
        if (uris.isEmpty()) return
        preferences.edit().putStringSet("secret_uris", secretUris() + uris.map { it.toString() }).apply()
    }
    fun removeSecret(uris: Collection<String>) {
        preferences.edit().putStringSet("secret_uris", secretUris() - uris.toSet()).apply()
    }

    fun albums(): List<UserAlbum> {
        val names = runCatching { JSONObject(preferences.getString("albums", "{}") ?: "{}") }.getOrDefault(JSONObject())
        return names.keys().asSequence().map { id ->
            UserAlbum(id, names.optString(id), preferences.getStringSet("album_$id", emptySet()).orEmpty().toSet())
        }.sortedBy { it.name.lowercase() }.toList()
    }

    fun createAlbum(name: String): UserAlbum {
        val album = UserAlbum(UUID.randomUUID().toString(), name.trim(), emptySet())
        val names = runCatching { JSONObject(preferences.getString("albums", "{}") ?: "{}") }.getOrDefault(JSONObject())
        names.put(album.id, album.name)
        preferences.edit().putString("albums", names.toString()).apply()
        return album
    }

    fun renameAlbum(id: String, name: String) {
        val names = runCatching { JSONObject(preferences.getString("albums", "{}") ?: "{}") }.getOrDefault(JSONObject())
        names.put(id, name.trim())
        preferences.edit().putString("albums", names.toString()).apply()
    }

    fun deleteAlbum(id: String) {
        val names = runCatching { JSONObject(preferences.getString("albums", "{}") ?: "{}") }.getOrDefault(JSONObject())
        names.remove(id)
        val shapes = runCatching { JSONObject(preferences.getString("album_shapes", "{}") ?: "{}") }.getOrDefault(JSONObject())
        shapes.remove(id)
        preferences.edit()
            .remove("album_$id")
            .remove("album_cover_$id")
            .putString("albums", names.toString())
            .putString("album_shapes", shapes.toString())
            .apply()
    }

    /** Per-album shape overrides, keyed by album id or built-in/folder key. */
    fun albumShapes(): Map<String, String> {
        val shapes = runCatching { JSONObject(preferences.getString("album_shapes", "{}") ?: "{}") }.getOrDefault(JSONObject())
        return shapes.keys().asSequence().mapNotNull { key ->
            val value = shapes.optString(key)
            if (value.isBlank()) null else key to value
        }.toMap()
    }

    fun setAlbumShape(key: String, shape: String?) {
        val shapes = runCatching { JSONObject(preferences.getString("album_shapes", "{}") ?: "{}") }.getOrDefault(JSONObject())
        if (shape == null) shapes.remove(key) else shapes.put(key, shape)
        preferences.edit().putString("album_shapes", shapes.toString()).apply()
    }

    fun setAlbumItems(id: String, uris: Set<String>) {
        preferences.edit().putStringSet("album_$id", uris.toSet()).apply()
    }

    fun pickedUris(): Set<String> = preferences.getStringSet("picked_uris", emptySet()).orEmpty().toSet()
    fun rememberPicked(uris: Collection<Uri>) {
        preferences.edit().putStringSet("picked_uris", pickedUris() + uris.map { it.toString() }).apply()
    }

    fun albumCover(id: String): String? = preferences.getString("album_cover_$id", null)
    fun setAlbumCover(id: String, uri: Uri) { preferences.edit().putString("album_cover_$id", uri.toString()).apply() }

    fun lastAlbum() = preferences.getString("last_album", null)
    fun setLastAlbum(id: String?) { preferences.edit().putString("last_album", id).apply() }
}

fun readPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

/** Full MediaStore library access: requires both image and video permissions (API 33+). */
fun hasMediaStoreAccess(context: Context): Boolean = when {
    Build.VERSION.SDK_INT >= 33 -> listOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
    ).all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    else -> context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
}

/** The user has granted enough access to show at least picked/selected media. */
fun hasMediaAccess(context: Context): Boolean = when {
    Build.VERSION.SDK_INT >= 34 -> listOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    ).any { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED } || hasMediaStoreAccess(context)
    Build.VERSION.SDK_INT >= 33 -> listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        .any { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    else -> context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
}

fun queryMedia(context: Context, includeTrash: Boolean = false): List<MediaItem> {
    val result = ArrayList<MediaItem>()
    result += queryCollection(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false, includeTrash)
    result += queryCollection(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, includeTrash)
    return result.distinctBy { it.uri }.sortedByDescending { it.date }
}

private fun queryCollection(context: Context, baseUri: Uri, video: Boolean, includeTrash: Boolean): List<MediaItem> {
    val external = if (Build.VERSION.SDK_INT >= 29) {
        if (video) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    } else baseUri
    val collection = external
    val queryArgs = if (Build.VERSION.SDK_INT >= 30 && includeTrash) {
        Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
            putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.MediaColumns.DATE_ADDED))
            putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
        }
    } else null
    val projection = buildList {
        add(MediaStore.MediaColumns._ID)
        add(MediaStore.MediaColumns.DISPLAY_NAME)
        add(MediaStore.MediaColumns.MIME_TYPE)
        add(MediaStore.MediaColumns.DATE_ADDED)
        add(MediaStore.MediaColumns.DATE_TAKEN)
        add(MediaStore.MediaColumns.SIZE)
        add(MediaStore.MediaColumns.WIDTH)
        add(MediaStore.MediaColumns.HEIGHT)
        add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
        if (video) add(MediaStore.Video.Media.DURATION)
        if (Build.VERSION.SDK_INT >= 30) add(MediaStore.MediaColumns.IS_TRASHED)
    }.toTypedArray()
    val rows = mutableListOf<MediaItem>()
    try {
        val cursor = if (queryArgs != null) {
            context.contentResolver.query(collection, projection, queryArgs, null)
        } else {
            context.contentResolver.query(collection, projection, null, null, "${MediaStore.MediaColumns.DATE_ADDED} DESC")
        }
        cursor?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val addedCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val takenCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val widthCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
            val heightCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
            val folderCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val durationCol = if (video) cursor.getColumnIndex(MediaStore.Video.Media.DURATION) else -1
            val trashCol = if (Build.VERSION.SDK_INT >= 30) cursor.getColumnIndex(MediaStore.MediaColumns.IS_TRASHED) else -1
            while (cursor.moveToNext()) {
                val uri = ContentUris.withAppendedId(collection, cursor.getLong(idCol))
                val dateTaken = if (cursor.isNull(takenCol)) 0L else cursor.getLong(takenCol)
                val trashed = trashCol >= 0 && cursor.getInt(trashCol) != 0
                if (trashed && !includeTrash) continue
                rows += MediaItem(
                    uri = uri,
                    name = cursor.getString(nameCol).orEmpty(),
                    mimeType = cursor.getString(mimeCol).orEmpty(),
                    dateAdded = cursor.getLong(addedCol),
                    dateTaken = dateTaken,
                    size = cursor.getLong(sizeCol),
                    width = cursor.getInt(widthCol),
                    height = cursor.getInt(heightCol),
                    duration = if (durationCol >= 0) cursor.getLong(durationCol) else 0L,
                    folder = cursor.getString(folderCol).orEmpty(),
                    trashed = trashed,
                )
            }
        }
    } catch (_: SecurityException) {
        // The system can revoke selected-media access while a query is running.
    }
    return rows
}
