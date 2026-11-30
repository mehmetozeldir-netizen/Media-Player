package com.mediaplayer.app

import android.Manifest
import android.content.Context
import android.content.ContentUris
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import org.json.JSONArray
import org.json.JSONObject

private data class LocalMedia(
    val id: Long,
    val title: String,
    val artist: String,
    val uri: android.net.Uri,
    val isVideo: Boolean,
    val sizeBytes: Long = 0L,
    val dateAddedSeconds: Long = 0L,
    val durationMs: Long = 0L
)

class MainActivity : ComponentActivity() {
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { setContent { MediaPlayerApp(hasPermission = hasMediaPermission()) } }

    private fun requiredPermissions(): Array<String> = if (Build.VERSION.SDK_INT >= 33) {
        arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO)
    } else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

    private fun hasMediaPermission(): Boolean = requiredPermissions().all {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MediaPlayerApp(hasPermission = hasMediaPermission(), onRequestPermission = {
            permissionLauncher.launch(requiredPermissions())
        }) }
    }
}

@Composable
private fun MediaPlayerApp(hasPermission: Boolean, onRequestPermission: () -> Unit = {}) {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var library by remember { mutableStateOf<List<LocalMedia>>(emptyList()) }
    var current by remember { mutableStateOf<LocalMedia?>(null) }
    val store = remember(context) { MediaLibraryStore(context) }
    var sortMode by remember { mutableStateOf(MediaSortMode.NAME_ASC) }
    var libraryDataVersion by remember { mutableIntStateOf(0) }
    var sortExpanded by remember { mutableStateOf(false) }
    var libraryFilter by remember { mutableStateOf("all") }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var showPlaylistPicker by remember { mutableStateOf<LocalMedia?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var multiSelect by remember { mutableStateOf(false) }
    var selectedUris by remember { mutableStateOf(setOf<String>()) }
    val player = remember { ExoPlayer.Builder(context).build() }

    DisposableEffect(Unit) { onDispose { player.release() } }

    fun scanLibrary() {
        val found = mutableListOf<LocalMedia>()
        val audioCollection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val audioProjection = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.DURATION)
        context.contentResolver.query(audioCollection, audioProjection, null, null, MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC")?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                found += LocalMedia(id, cursor.getString(titleCol) ?: "Bilinmeyen parça",
                    cursor.getString(artistCol) ?: "Bilinmeyen sanatçı",
                    ContentUris.withAppendedId(audioCollection, id), false,
                    cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)),
                    cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)),
                    cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)))
            }
        }
        val videoCollection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val videoProjection = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.TITLE, MediaStore.Video.Media.SIZE, MediaStore.Video.Media.DATE_ADDED, MediaStore.Video.Media.DURATION)
        context.contentResolver.query(videoCollection, videoProjection, null, null, MediaStore.Video.Media.TITLE + " COLLATE NOCASE ASC")?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                found += LocalMedia(id, cursor.getString(titleCol) ?: "Adsız video", "Video",
                    ContentUris.withAppendedId(videoCollection, id), true,
                    cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)),
                    cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)),
                    cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)))
            }
        }
        library = found
    }

    LaunchedEffect(hasPermission) { if (hasPermission) scanLibrary() }
    val _libraryVersion = libraryDataVersion
    val baseItems = library.filter { it.isVideo == (selectedTab == 1) &&
        (it.title.contains(query, true) || it.artist.contains(query, true)) }
    val filteredItems = when (libraryFilter) {
        "favorites" -> baseItems.filter { store.isFavorite(it.uri.toString()) }
        "recent" -> {
            val recentUris = store.recent(selectedTab == 1)
            baseItems.sortedBy { recentUris.indexOf(it.uri.toString()).let { index -> if (index < 0) Int.MAX_VALUE else index } }
                .filter { recentUris.contains(it.uri.toString()) }
        }
        else -> baseItems
    }
    val visibleItems = when (sortMode) {
        MediaSortMode.NAME_ASC -> filteredItems.sortedBy { it.title.lowercase() }
        MediaSortMode.NAME_DESC -> filteredItems.sortedByDescending { it.title.lowercase() }
        MediaSortMode.SIZE_ASC -> filteredItems.sortedBy { it.sizeBytes }
        MediaSortMode.SIZE_DESC -> filteredItems.sortedByDescending { it.sizeBytes }
        MediaSortMode.DATE_ASC -> filteredItems.sortedBy { it.dateAddedSeconds }
        MediaSortMode.DATE_DESC -> filteredItems.sortedByDescending { it.dateAddedSeconds }
        MediaSortMode.DURATION_ASC -> filteredItems.sortedBy { it.durationMs }
        MediaSortMode.DURATION_DESC -> filteredItems.sortedByDescending { it.durationMs }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFF9B8CFF), secondary = Color(0xFF55D6BE),
        background = Color(0xFF0B0D16), surface = Color(0xFF171A27),
        onBackground = Color(0xFFF4F3FA), onSurface = Color(0xFFF4F3FA)
    )) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF0B0D16)) {
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(24.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(
                        Brush.linearGradient(listOf(Color(0xFF8B79FF), Color(0xFF4DD7C0)))
                    ), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.GraphicEq, null, tint = Color.White, modifier = Modifier.size(27.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("MEDIA PLAYER", color = Color(0xFFAAA6C4), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Text("Kütüphanen", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = { if (hasPermission) scanLibrary() else onRequestPermission() }) {
                        Icon(Icons.Default.Refresh, "Yenile", tint = Color(0xFFB8B2D8))
                    }
                }
                Spacer(Modifier.height(22.dp))
                Text("Her anına eşlik eden müzik.", color = Color(0xFFAAA9BA), fontSize = 14.sp)
                Spacer(Modifier.height(18.dp))
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Şarkı veya video ara…", color = Color(0xFF77798B)) },
                    leadingIcon = { Icon(Icons.Default.Search, null, tint = Color(0xFFAAA6C4)) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Temizle") } },
                    singleLine = true, shape = RoundedCornerShape(17.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedBorderColor = Color(0xFF292D40), focusedBorderColor = Color(0xFF8B79FF),
                        unfocusedContainerColor = Color(0xFF151827), focusedContainerColor = Color(0xFF151827)
                    )
                )
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Color(0xFF171A27)).padding(4.dp)) {
                    listOf("Müzikler", "Videolar").forEachIndexed { index, label ->
                        val active = selectedTab == index
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                            .background(if (active) Color(0xFF8170ED) else Color.Transparent)
                            .clickable { selectedTab = index }.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            Text(label, color = if (active) Color.White else Color(0xFFAAA9BA), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("all" to "Tümü", "favorites" to "Favoriler", "recent" to "Son çalınanlar").forEach { (key, label) ->
                        FilterChip(selected = libraryFilter == key, onClick = { libraryFilter = key }, label = { Text(label, fontSize = 11.sp) })
                    }
                    IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Settings, "Ayarlar") }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (selectedTab == 0) "Tüm müzikler" else "Tüm videolar", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Box {
                        TextButton(onClick = { sortExpanded = true }) { Icon(Icons.Default.Sort, null); Text("Sırala", fontSize = 12.sp) }
                        DropdownMenu(expanded = sortExpanded, onDismissRequest = { sortExpanded = false }) {
                            MediaSortMode.values().forEach { mode -> DropdownMenuItem(text = { Text(mode.label) }, onClick = { sortMode = mode; sortExpanded = false }) }
                        }
                    }
                    Text("${visibleItems.size} öğe", color = Color(0xFF8D8FA2), fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
                if (!hasPermission) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.FolderOpen, null, tint = Color(0xFF9B8CFF), modifier = Modifier.size(48.dp))
                            Spacer(Modifier.height(12.dp))
                            Text("Medya kitaplığına erişim gerekli", fontWeight = FontWeight.SemiBold)
                            Text("Telefondaki müzik ve videoları listelemek için izin ver.", color = Color(0xFFAAA9BA), fontSize = 13.sp)
                            Spacer(Modifier.height(16.dp))
                            Button(onClick = onRequestPermission) { Text("İzin ver") }
                        }
                    }
                } else if (visibleItems.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(if (selectedTab == 0) Icons.Default.MusicNote else Icons.Default.VideoLibrary,
                                null, tint = Color(0xFF8170ED), modifier = Modifier.size(48.dp))
                            Spacer(Modifier.height(10.dp))
                            Text(if (query.isBlank()) "Henüz medya bulunamadı" else "Sonuç bulunamadı", fontWeight = FontWeight.SemiBold)
                            Text("Dosyaların telefonunda olduğundan emin ol.", color = Color(0xFF8D8FA2), fontSize = 12.sp)
                        }
                    }
                } else {
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(visibleItems, key = { "${it.isVideo}-${it.id}" }) { item ->
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                                .background(if (current?.id == item.id && current?.isVideo == item.isVideo) Color(0xFF292544) else Color(0xFF151827))
                                .clickable {
                                    current = item
                                    store.recordPlayed(item.uri.toString(), item.isVideo)
                                    store.saveLastMedia(item.uri.toString(), 0L)
                                    player.setMediaItem(ExoMediaItem.fromUri(item.uri))
                                    player.prepare()
                                    player.playWhenReady = true
                                }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF28243F)), contentAlignment = Alignment.Center) {
                                    Icon(if (item.isVideo) Icons.Default.PlayCircle else Icons.Default.MusicNote, null, tint = Color(0xFFAA9BFF))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text(item.artist, maxLines = 1, color = Color(0xFF9294A7), fontSize = 12.sp)
                                }
                                IconButton(onClick = { store.toggleFavorite(item.uri.toString()); libraryDataVersion++ }) {
                                    Icon(if (store.isFavorite(item.uri.toString())) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                        "Favoriye ekle", tint = if (store.isFavorite(item.uri.toString())) Color(0xFFFF6B91) else Color(0xFF9A9BAE))
                                }
                                IconButton(onClick = { showPlaylistPicker = item }) { Icon(Icons.Default.PlaylistAdd, "Çalma listesine ekle", tint = Color(0xFFB6A9FF)) }
                                Icon(Icons.Default.PlayArrow, "Oynat", tint = Color(0xFFB6A9FF))
                            }
                        }
                    }
                }
                if (showSettings) {
                    AlertDialog(onDismissRequest = { showSettings = false },
                        title = { Text("Ayarlar ve uygulama bilgisi") },
                        text = { Text("Media Player\nSürüm 1.0.0\n\nSıralama seçiminiz bu oturum boyunca uygulanır. Favoriler, çalma listeleri ve dinleme geçmişi cihazınızda saklanır.") },
                        confirmButton = { TextButton(onClick = { showSettings = false }) { Text("Kapat") } })
                }
                if (showPlaylistDialog) {
                    AlertDialog(onDismissRequest = { showPlaylistDialog = false },
                        title = { Text("Yeni çalma listesi") },
                        text = { OutlinedTextField(value = newPlaylistName, onValueChange = { newPlaylistName = it }, label = { Text("Liste adı") }, singleLine = true) },
                        confirmButton = { TextButton(onClick = { if (store.createPlaylist(newPlaylistName)) newPlaylistName = ""; showPlaylistDialog = false }) { Text("Oluştur") } },
                        dismissButton = { TextButton(onClick = { showPlaylistDialog = false }) { Text("İptal") } })
                }
                showPlaylistPicker?.let { selected ->
                    val lists = store.playlists().keys.toList()
                    AlertDialog(onDismissRequest = { showPlaylistPicker = null },
                        title = { Text("Çalma listesine ekle") },
                        text = { Column {
                            if (lists.isEmpty()) Text("Henüz çalma listesi yok.")
                            lists.forEach { name -> TextButton(onClick = { store.addToPlaylist(name, selected.uri.toString()); libraryDataVersion++; showPlaylistPicker = null }) { Text(name) } }
                            TextButton(onClick = { showPlaylistPicker = null; showPlaylistDialog = true }) { Text("+ Yeni liste oluştur") }
                        } },
                        confirmButton = { TextButton(onClick = { showPlaylistPicker = null }) { Text("Kapat") } })
                }
                current?.let { playing ->
                    if (playing.isVideo) {
                        AndroidView(factory = { viewContext -> PlayerView(viewContext).also { view -> view.player = player; view.useController = true } },
                            modifier = Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(16.dp)))
                    } else {
                        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp).clip(RoundedCornerShape(17.dp))
                            .background(Color(0xFF24213A)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.GraphicEq, null, tint = Color(0xFFB5A5FF), modifier = Modifier.size(30.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(playing.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text("Şimdi çalıyor", color = Color(0xFFAAA3C7), fontSize = 11.sp)
                            }
                            IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                                Icon(if (player.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Oynat veya duraklat", tint = Color.White)
                            }
                            IconButton(onClick = { player.seekToNextMediaItem() }) {
                                Icon(Icons.Default.SkipNext, "Sonraki", tint = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistent user library data. This class does not request or modify Android permissions.
 * Media is identified by its content URI so IDs remain distinct across audio/video collections.
 */
class MediaLibraryStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("media_library_v1", Context.MODE_PRIVATE)

    fun favorites(): Set<String> = prefs.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()

    fun isFavorite(uri: String): Boolean = favorites().contains(uri)

    fun toggleFavorite(uri: String): Boolean {
        val values = favorites().toMutableSet()
        val nowFavorite = if (values.contains(uri)) {
            values.remove(uri)
            false
        } else {
            values.add(uri)
            true
        }
        prefs.edit().putStringSet("favorites", values).apply()
        return nowFavorite
    }

    fun recordPlayed(uri: String, video: Boolean) {
        val key = if (video) "recent_videos" else "recent_audio"
        val values = JSONArray(prefs.getString(key, "[]") ?: "[]")
        val updated = JSONArray().put(uri)
        for (i in 0 until values.length()) {
            val value = values.optString(i)
            if (value.isNotBlank() && value != uri && updated.length() < 50) updated.put(value)
        }
        prefs.edit().putString(key, updated.toString()).apply()
    }

    fun recent(video: Boolean): List<String> {
        val key = if (video) "recent_videos" else "recent_audio"
        val array = JSONArray(prefs.getString(key, "[]") ?: "[]")
        return (0 until array.length()).map { array.optString(it) }.filter { it.isNotBlank() }
    }

    fun playlists(): Map<String, List<String>> {
        val root = runCatching { JSONObject(prefs.getString("playlists", "{}") ?: "{}") }.getOrDefault(JSONObject())
        val result = linkedMapOf<String, List<String>>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val name = keys.next()
            val array = root.optJSONArray(name) ?: JSONArray()
            result[name] = (0 until array.length()).map { array.optString(it) }.filter { it.isNotBlank() }
        }
        return result
    }

    fun createPlaylist(name: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty()) return false
        val all = playlists().toMutableMap()
        if (all.keys.any { it.equals(clean, ignoreCase = true) }) return false
        all[clean] = emptyList()
        savePlaylists(all)
        return true
    }

    fun addToPlaylist(name: String, uri: String): Boolean {
        val all = playlists().toMutableMap()
        val current = all[name]?.toMutableList() ?: return false
        if (!current.contains(uri)) current.add(uri)
        all[name] = current
        savePlaylists(all)
        return true
    }

    fun removeFromPlaylist(name: String, uri: String) {
        val all = playlists().toMutableMap()
        all[name] = all[name].orEmpty().filterNot { it == uri }
        savePlaylists(all)
    }

    private fun savePlaylists(all: Map<String, List<String>>) {
        val root = JSONObject()
        all.forEach { (name, items) ->
            root.put(name, JSONArray().also { array -> items.forEach(array::put) })
        }
        prefs.edit().putString("playlists", root.toString()).apply()
    }

    fun lastMedia(): String? = prefs.getString("last_media_uri", null)
    fun saveLastMedia(uri: String, positionMs: Long) {
        prefs.edit().putString("last_media_uri", uri).putLong("last_position_ms", positionMs).apply()
    }
    fun lastPositionMs(): Long = prefs.getLong("last_position_ms", 0L)
}

enum class MediaSortMode(val label: String) {
    NAME_ASC("Adı: A → Z"),
    NAME_DESC("Adı: Z → A"),
    SIZE_ASC("Boyut: küçükten büyüğe"),
    SIZE_DESC("Boyut: büyükten küçüğe"),
    DATE_ASC("Eklenme: eskiden yeniye"),
    DATE_DESC("Eklenme: yeniden eskiye"),
    DURATION_ASC("Süre: kısadan uzuna"),
    DURATION_DESC("Süre: uzundan kısaya")
}
