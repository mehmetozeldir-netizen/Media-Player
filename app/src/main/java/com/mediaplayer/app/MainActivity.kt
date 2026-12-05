package com.mediaplayer.app

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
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
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import kotlinx.coroutines.delay
import android.util.Log

private data class LocalMedia(
    val id: Long, val title: String, val artist: String, val uri: android.net.Uri,
    val isVideo: Boolean, val size: Long, val dateAdded: Long, val folder: String
) { val key: String get() = (if (isVideo) "v" else "a") + id }

class MainActivity : ComponentActivity() {
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        setContent { MediaPlayerApp(hasPermission = hasMediaPermission()) }
    }
    private fun requiredPermissions(): Array<String> = if (Build.VERSION.SDK_INT >= 33)
        arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO)
    else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    private fun hasMediaPermission(): Boolean = requiredPermissions().all {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MobileAds.initialize(this) {}
        setContent { MediaPlayerApp(hasPermission = hasMediaPermission(), onRequestPermission = {
            permissionLauncher.launch(requiredPermissions())
        }) }
    }
}

@Composable
private fun AdBanner() {
    val context = LocalContext.current
    var adError by remember { mutableStateOf("") }
    val adWidth = (context.resources.configuration.screenWidthDp - 32).coerceAtLeast(320)
    val adSize = remember(context, adWidth) {
        AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, adWidth)
    }
    val adView = remember(context, adWidth) {
        AdView(context).apply {
            setAdSize(adSize)
            adUnitId = "ca-app-pub-6649630139538487/6150393141"
            adListener = object : com.google.android.gms.ads.AdListener() {
                override fun onAdLoaded() {
                    adError = ""
                    android.util.Log.i("MediaPlayerAds", "Gerçek reklam yüklendi.")
                }
                override fun onAdFailedToLoad(error: com.google.android.gms.ads.LoadAdError) {
                    adError = "Reklam yüklenemedi (" + error.code + "): " + error.message
                    android.util.Log.e("MediaPlayerAds", adError)
                }
            }
            loadAd(AdRequest.Builder().build())
        }
    }
    DisposableEffect(adView) {
        onDispose { adView.destroy() }
    }
    Column(
        modifier = Modifier.fillMaxWidth().background(Color(0xFF171A27)),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AndroidView(
            factory = { adView },
            modifier = Modifier.fillMaxWidth().height(adSize.height.dp)
        )
        if (adError.isNotEmpty()) {
            Text(adError, color = Color(0xFFFFB4AB), fontSize = 9.sp)
        }
    }
}
@Composable
private fun MediaPlayerApp(hasPermission: Boolean, onRequestPermission: () -> Unit = {}) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val prefs = remember { context.getSharedPreferences("media_player_data", 0) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var library by remember { mutableStateOf<List<LocalMedia>>(emptyList()) }
    var current by remember { mutableStateOf<LocalMedia?>(null) }
    var sortMode by remember { mutableStateOf("name") }
    var sortMenu by remember { mutableStateOf(false) }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var playlistName by remember { mutableStateOf("") }
    var playlists by remember { mutableStateOf(prefs.getStringSet("playlists", emptySet())?.toSet() ?: emptySet()) }
    var favorites by remember { mutableStateOf(prefs.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()) }
    var recent by remember { mutableStateOf(prefs.getString("recent", "")?.split("|")?.filter { it.isNotBlank() } ?: emptyList()) }
    var fullscreen by remember { mutableStateOf(false) }
    BackHandler(enabled = fullscreen) { fullscreen = false }
    SideEffect {
        activity?.let { host ->
            host.requestedOrientation = if (fullscreen) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            WindowCompat.setDecorFitsSystemWindows(host.window, !fullscreen)
            val controller = WindowInsetsControllerCompat(host.window, host.window.decorView)
            if (fullscreen) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    var toolsMenu by remember { mutableStateOf(false) }
    var lightTheme by remember { mutableStateOf(prefs.getBoolean("light_theme", false)) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var folderFilter by remember { mutableStateOf("Tümü") }
    var folderMenu by remember { mutableStateOf(false) }
    var showEqualizer by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var sleepTimerMillis by remember { mutableLongStateOf(0L) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    val player = remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(Unit) { onDispose { player.release() } }

    fun scanLibrary() {
        val found = mutableListOf<LocalMedia>()
        val audio = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val ap = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.DATE_ADDED, MediaStore.MediaColumns.DATA)
        context.contentResolver.query(audio, ap, null, null, null)?.use { c ->
            val id = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val title = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val size = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val date = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val data = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
            while (c.moveToNext()) {
                val n = c.getLong(id)
                found += LocalMedia(n, c.getString(title) ?: "Bilinmeyen parça", c.getString(artist) ?: "Bilinmeyen sanatçı",
                    ContentUris.withAppendedId(audio, n), false, c.getLong(size), c.getLong(date), java.io.File(c.getString(data) ?: "").parentFile?.name ?: "Bilinmeyen klasör")
            }
        }
        val video = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val vp = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.TITLE, MediaStore.Video.Media.SIZE, MediaStore.Video.Media.DATE_ADDED, MediaStore.MediaColumns.DATA)
        context.contentResolver.query(video, vp, null, null, null)?.use { c ->
            val id = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val title = c.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
            val size = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            val date = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
            val data = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
            while (c.moveToNext()) {
                val n = c.getLong(id)
                found += LocalMedia(n, c.getString(title) ?: "Adsız video", "Video", ContentUris.withAppendedId(video, n), true, c.getLong(size), c.getLong(date), java.io.File(c.getString(data) ?: "").parentFile?.name ?: "Bilinmeyen klasör")
            }
        }
        library = found
    }
    fun play(item: LocalMedia) {
        current = item
        player.setMediaItem(ExoMediaItem.fromUri(item.uri))
        player.prepare()
        player.playWhenReady = true
        recent = (listOf(item.key) + recent.filter { it != item.key }).take(100)
        prefs.edit().putString("recent", recent.joinToString("|")).apply()
    }
    fun toggleFavorite(item: LocalMedia) {
        favorites = if (item.key in favorites) favorites - item.key else favorites + item.key
        prefs.edit().putStringSet("favorites", favorites).apply()
    }
    LaunchedEffect(hasPermission) { if (hasPermission) scanLibrary() }
    MediaPlayerSleepTimer(durationMillis = sleepTimerMillis) {
        player.pause()
        sleepTimerMillis = 0L
    }
    LaunchedEffect(player, current) {
        while (true) {
            position = player.currentPosition.coerceAtLeast(0L)
            duration = player.duration.takeIf { it > 0 } ?: 0L
            delay(500)
        }
    }
    val filtered = library.filter { item ->
        (when (selectedTab) {
            0 -> !item.isVideo
            1 -> item.isVideo
            2 -> item.key in favorites
            3 -> item.key in recent
            else -> true
        }) && (query.isBlank() || item.title.contains(query, true) || item.artist.contains(query, true)) &&
            (folderFilter == "Tümü" || item.folder == folderFilter)
    }.let { list -> when (sortMode) {
        "size" -> list.sortedByDescending { it.size }
        "date" -> list.sortedByDescending { it.dateAdded }
        else -> list.sortedBy { it.title.lowercase() }
    } }
    fun playAdjacent(step: Int) {
        val index = filtered.indexOfFirst { it.key == current?.key }
        val target = if (index < 0) null else filtered.getOrNull(index + step)
        if (target != null) play(target)
    }
    fun time(ms: Long): String = "%d:%02d".format(ms / 60000, (ms / 1000) % 60)

    MaterialTheme(colorScheme = if (lightTheme) lightColorScheme(primary = Color(0xFF6554C0), secondary = Color(0xFF087F70),
        background = Color(0xFFF4F5FA), surface = Color.White, onBackground = Color(0xFF171827), onSurface = Color(0xFF171827))
        else darkColorScheme(primary = Color(0xFF9B8CFF), secondary = Color(0xFF55D6BE),
        background = Color(0xFF0B0D16), surface = Color(0xFF171A27), onBackground = Color(0xFFF4F3FA), onSurface = Color(0xFFF4F3FA))) {
        Surface(Modifier.fillMaxSize(), color = if (lightTheme) Color(0xFFF4F5FA) else Color(0xFF0B0D16)) {
            if (fullscreen && current?.isVideo == true) {
                AndroidView(
                    factory = { ctx -> PlayerView(ctx).apply { this.player = player; useController = true } },
                    update = { it.player = player },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                Spacer(Modifier.height(22.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(Color(0xFF8B79FF), Color(0xFF4DD7C0)))), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.GraphicEq, null, tint = Color.White)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("MEDIA PLAYER", color = Color(0xFFAAA6C4), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Text("Kitaplığım", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    }
                    Box {
                        IconButton(onClick = { toolsMenu = true }) { Icon(Icons.Default.MoreVert, "Araçlar") }
                        DropdownMenu(expanded = toolsMenu, onDismissRequest = { toolsMenu = false }) {
                            DropdownMenuItem(text = { Text("Uyku zamanlayıcısı") }, onClick = { toolsMenu = false; showSleepTimer = true })
                            DropdownMenuItem(text = { Text("Ekolayzır") }, onClick = { toolsMenu = false; showEqualizer = true })
                            DropdownMenuItem(text = { Text("Oynatma hızı") }, onClick = { toolsMenu = false; showSpeedDialog = true })
                            DropdownMenuItem(text = { Text(if (lightTheme) "Koyu tema" else "Açık tema") }, onClick = {
                                lightTheme = !lightTheme
                                prefs.edit().putBoolean("light_theme", lightTheme).apply()
                                toolsMenu = false
                            })
                        }
                    }
                    IconButton(onClick = { if (hasPermission) scanLibrary() else onRequestPermission() }) { Icon(Icons.Default.Refresh, "Yenile") }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Şarkı veya video ara…") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true, shape = RoundedCornerShape(15.dp))
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("Müzik", "Video", "Favoriler", "Geçmiş").forEachIndexed { i, label ->
                        FilterChip(selected = selectedTab == i, onClick = { selectedTab = i }, label = { Text(label, fontSize = 10.sp) })
                    }
                    Box {
                        IconButton(onClick = { sortMenu = true }) { Icon(Icons.Default.Sort, "Sırala") }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            DropdownMenuItem(text = { Text("Ada göre") }, onClick = { sortMode = "name"; sortMenu = false })
                            DropdownMenuItem(text = { Text("Dosya boyutuna göre") }, onClick = { sortMode = "size"; sortMenu = false })
                            DropdownMenuItem(text = { Text("Eklenme tarihine göre") }, onClick = { sortMode = "date"; sortMenu = false })
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Klasör: " + folderFilter, modifier = Modifier.weight(1f), color = Color(0xFF9294A7), fontSize = 12.sp)
                    Box {
                        TextButton(onClick = { folderMenu = true }) { Text("Klasör seç") }
                        DropdownMenu(expanded = folderMenu, onDismissRequest = { folderMenu = false }) {
                            (listOf("Tümü") + library.map { it.folder }.distinct().sorted()).forEach { folder ->
                                DropdownMenuItem(text = { Text(folder) }, onClick = { folderFilter = folder; folderMenu = false })
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(filtered.size.toString() + " öğe", color = Color(0xFF9294A7), fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showPlaylistDialog = true }) { Icon(Icons.Default.PlaylistAdd, null); Text("Liste oluştur") }
                }
                if (!hasPermission) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Button(onClick = onRequestPermission) { Text("Medya erişim izni ver") }
                    }
                } else {
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        items(filtered, key = { it.key }) { item ->
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                .background(if (lightTheme) Color.White else if (current?.key == item.key) Color(0xFF292544) else Color(0xFF151827))
                                .clickable { play(item); if (item.isVideo) fullscreen = true }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (item.isVideo) Icons.Default.VideoLibrary else Icons.Default.MusicNote, null, tint = Color(0xFFAA9BFF), modifier = Modifier.size(30.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(item.artist + " • " + android.text.format.Formatter.formatFileSize(context, item.size), maxLines = 1, color = Color(0xFF9294A7), fontSize = 11.sp)
                                }
                                IconButton(onClick = { toggleFavorite(item) }) {
                                    Icon(if (item.key in favorites) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Favori",
                                        tint = if (item.key in favorites) Color(0xFFFF6B91) else Color.LightGray)
                                }
                                IconButton(onClick = { play(item); if (item.isVideo) fullscreen = true }) { Icon(Icons.Default.PlayArrow, "Oynat") }
                            }
                        }
                    }
                }
                current?.let { playing ->
                    if (playing.isVideo) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(playing.title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { fullscreen = !fullscreen }) { Icon(Icons.Default.Fullscreen, "Tam ekran") }
                        }
                        AndroidView(factory = { ctx -> PlayerView(ctx).apply { this.player = player; useController = true } },
                            update = { it.player = player }, modifier = Modifier.fillMaxWidth().height(if (fullscreen) 300.dp else 180.dp))
                    } else {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (lightTheme) Color(0xFFE6E7F1) else Color(0xFF24213A)).padding(horizontal = 10.dp, vertical = 5.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(playing.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                    Text("Şimdi çalıyor", color = if (lightTheme) Color(0xFF6554C0) else Color(0xFFAAA3C7), fontSize = 11.sp)
                                }
                                IconButton(onClick = { player.shuffleModeEnabled = !player.shuffleModeEnabled }) { Icon(Icons.Default.Shuffle, "Karışık çal", tint = if (player.shuffleModeEnabled) Color(0xFF9B8CFF) else LocalContentColor.current) }
                                IconButton(onClick = { player.repeatMode = if (player.repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE) androidx.media3.common.Player.REPEAT_MODE_OFF else androidx.media3.common.Player.REPEAT_MODE_ONE }) { Icon(Icons.Default.RepeatOne, "Tekrarla", tint = if (player.repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE) Color(0xFF9B8CFF) else LocalContentColor.current) }
                                IconButton(onClick = { playAdjacent(-1) }) { Icon(Icons.Default.SkipPrevious, "Önceki parça") }
                                IconButton(onClick = { player.seekTo((player.currentPosition - 10000).coerceAtLeast(0)) }) { Icon(Icons.Default.Replay10, "10 saniye geri") }
                                IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) { Icon(if (player.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Oynat") }
                                IconButton(onClick = { player.seekTo(player.currentPosition + 10000) }) { Icon(Icons.Default.Forward10, "10 saniye ileri") }
                                IconButton(onClick = { playAdjacent(1) }) { Icon(Icons.Default.SkipNext, "Sonraki parça") }
                            }
                            Slider(value = if (duration > 0) position.toFloat().coerceIn(0f, duration.toFloat()) else 0f,
                                onValueChange = { position = it.toLong() }, onValueChangeFinished = { player.seekTo(position) },
                                valueRange = 0f..duration.coerceAtLeast(1L).toFloat())
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(time(position), fontSize = 10.sp, color = Color.LightGray)
                                Text(time(duration), fontSize = 10.sp, color = Color.LightGray)
                            }
                        }
                    }
                }
                AdBanner()
            }
            }
        }
    }
    if (showEqualizer) {
        MediaPlayerEqualizerDialog(audioSessionId = player.audioSessionId) { showEqualizer = false }
    }
    if (showSleepTimer) {
        MediaPlayerSleepTimerDialog(
            onDismiss = { showSleepTimer = false },
            onStart = { millis -> sleepTimerMillis = millis; showSleepTimer = false }
        )
    }
    if (showSpeedDialog) {
        MediaPlayerSpeedDialog(onDismiss = { showSpeedDialog = false }, onSelect = { speed ->
            player.setPlaybackSpeed(speed)
            showSpeedDialog = false
        })
    }
    if (showPlaylistDialog) {
        AlertDialog(onDismissRequest = { showPlaylistDialog = false }, title = { Text("Yeni çalma listesi") },
            text = { OutlinedTextField(value = playlistName, onValueChange = { playlistName = it }, label = { Text("Liste adı") }) },
            confirmButton = { TextButton(onClick = {
                if (playlistName.isNotBlank()) {
                    playlists = playlists + playlistName.trim()
                    prefs.edit().putStringSet("playlists", playlists).apply()
                }
                playlistName = ""; showPlaylistDialog = false
            }) { Text("Oluştur") } },
            dismissButton = { TextButton(onClick = { showPlaylistDialog = false }) { Text("İptal") } })
    }
}
