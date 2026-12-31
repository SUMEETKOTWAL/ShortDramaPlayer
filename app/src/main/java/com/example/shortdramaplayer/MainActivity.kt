package com.example.shortdramaplayer

import android.Manifest
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.ContentUris
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Rational
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.concurrent.TimeUnit

data class MediaItem(
    val id: Long,
    val title: String,
    val uri: Uri,
    val durationMs: Long,
    val sizeBytes: Long,
    val isAudio: Boolean = false,
    val isPortrait: Boolean = false
)

private val BgDark = Color(0xFF0E0E14)
private val CardDark = Color(0xFF1A1A26)
private val AccentPurple = Color(0xFF7C4DFF)
private val AccentSoft = Color(0xFF2D224D)
private val TextPrimary = Color(0xFFF5F5FA)
private val TextSecondary = Color(0xFFA0A0B8)

class MainActivity : ComponentActivity() {
    var onEnterPip: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = BgDark,
                    surface = CardDark,
                    primary = AccentPurple,
                    onBackground = TextPrimary,
                    onSurface = TextPrimary
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = BgDark) {
                    ShortDramaApp(activity = this)
                }
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        onEnterPip?.invoke()
    }

    fun enterPipMode(isPortrait: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ratio = if (isPortrait) Rational(9, 16) else Rational(16, 9)
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(ratio)
                .build()
            enterPictureInPictureMode(params)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShortDramaApp(activity: MainActivity) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("playback_prefs", Context.MODE_PRIVATE) }

    val permissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    var hasPermission by remember {
        mutableStateOf(permissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        })
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasPermission = result.values.all { it }
    }

    var videos by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var audios by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0=Videos, 1=Music, 2=Short Dramas
    var searchQuery by remember { mutableStateOf("") }

    var activeVideo by remember { mutableStateOf<MediaItem?>(null) }
    var activeAudio by remember { mutableStateOf<MediaItem?>(null) }
    var audioPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var isAudioPlaying by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!hasPermission) launcher.launch(permissions)
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            videos = loadVideos(context)
            audios = loadAudios(context)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            audioPlayer?.release()
            audioPlayer = null
        }
    }

    fun playAudioItem(item: MediaItem) {
        audioPlayer?.release()
        val mp = MediaPlayer().apply {
            setDataSource(context, item.uri)
            prepare()
            val savedPos = prefs.getInt("pos_${item.id}", 0)
            if (savedPos > 0 && savedPos < duration - 2000) seekTo(savedPos)
            start()
            setOnCompletionListener {
                prefs.edit().putInt("pos_${item.id}", 0).apply()
                isAudioPlaying = false
            }
        }
        audioPlayer = mp
        activeAudio = item
        isAudioPlaying = true
    }

    // If a video is open, show full video player
    activeVideo?.let { video ->
        VideoPlayerScreen(
            video = video,
            activity = activity,
            prefs = prefs,
            onClose = {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                activity.onEnterPip = null
                activeVideo = null
            }
        )
        return
    }

    Scaffold(
        containerColor = BgDark,
        bottomBar = {
            NavigationBar(containerColor = CardDark) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.VideoLibrary, contentDescription = "Videos") },
                    label = { Text("Videos") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.MusicNote, contentDescription = "Music") },
                    label = { Text("Music") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.PhoneAndroid, contentDescription = "Short Dramas") },
                    label = { Text("Dramas") }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = when (selectedTab) {
                    1 -> "Music Library"
                    2 -> "Short Dramas"
                    else -> "Local Videos"
                },
                color = TextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        if (selectedTab == 1) "Search songs..." else "Search videos...",
                        color = TextSecondary
                    )
                },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = AccentPurple) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = CardDark,
                    unfocusedContainerColor = CardDark,
                    focusedBorderColor = AccentPurple,
                    unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Mini audio bar if playing music
            activeAudio?.let { track ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(AccentSoft)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = AccentPurple)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = track.title,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    IconButton(onClick = {
                        audioPlayer?.let { mp ->
                            if (mp.isPlaying) {
                                mp.pause()
                                prefs.edit().putInt("pos_${track.id}", mp.currentPosition).apply()
                                isAudioPlaying = false
                            } else {
                                mp.start()
                                isAudioPlaying = true
                            }
                        }
                    }) {
                        Icon(
                            if (isAudioPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = TextPrimary
                        )
                    }
                    IconButton(onClick = {
                        audioPlayer?.let { mp ->
                            prefs.edit().putInt("pos_${track.id}", mp.currentPosition).apply()
                            mp.release()
                        }
                        audioPlayer = null
                        activeAudio = null
                        isAudioPlaying = false
                    }) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (!hasPermission) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Button(
                        onClick = { launcher.launch(permissions) },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentPurple)
                    ) {
                        Text("Grant Media Permission")
                    }
                }
            } else {
                val baseList = when (selectedTab) {
                    1 -> audios
                    2 -> videos.filter { it.isPortrait }
                    else -> videos
                }
                val filteredList = baseList.filter {
                    it.title.contains(searchQuery, ignoreCase = true)
                }

                if (filteredList.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No items found", color = TextSecondary)
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        items(filteredList, key = { "${it.isAudio}_${it.id}" }) { item ->
                            MediaCard(item = item) {
                                if (item.isAudio) {
                                    playAudioItem(item)
                                } else {
                                    audioPlayer?.pause()
                                    isAudioPlaying = false
                                    activeVideo = item
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MediaCard(item: MediaItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardDark)
            .clickable { onClick() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(AccentSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (item.isAudio) Icons.Default.MusicNote else Icons.Default.PlayArrow,
                contentDescription = null,
                tint = AccentPurple,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${formatDuration(item.durationMs)}  •  ${formatSize(item.sizeBytes)}",
                color = TextSecondary,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
fun VideoPlayerScreen(
    video: MediaItem,
    activity: MainActivity,
    prefs: android.content.SharedPreferences,
    onClose: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var showControls by remember { mutableStateOf(true) }

    val speeds = listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)
    var speedIndex by remember { mutableIntStateOf(1) }
    val sleepOptions = listOf(0, 5, 15, 30, 60)
    var sleepMinutes by remember { mutableIntStateOf(0) }
    var isLandscape by remember { mutableStateOf(!video.isPortrait) }

    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var mediaPlayerRef by remember { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(video.id) {
        activity.onEnterPip = { activity.enterPipMode(video.isPortrait) }
        onDispose {
            videoViewRef?.let { vv ->
                prefs.edit().putInt("pos_${video.id}", vv.currentPosition).apply()
            }
            activity.onEnterPip = null
        }
    }

    // Sleep timer countdown
    LaunchedEffect(sleepMinutes) {
        if (sleepMinutes > 0) {
            delay(sleepMinutes * 60_000L)
            videoViewRef?.pause()
            sleepMinutes = 0
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { showControls = !showControls },
                    onDoubleTap = {
                        scale = 1f
                        offsetX = 0f
                        offsetY = 0f
                    }
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(1f, 3f)
                    scale = newScale
                    if (newScale > 1f) {
                        offsetX += pan.x
                        offsetY += pan.y
                    } else {
                        offsetX = 0f
                        offsetY = 0f
                    }
                }
            }
    ) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    videoViewRef = this
                    val mc = MediaController(ctx)
                    mc.setAnchorView(this)
                    setMediaController(mc)
                    setVideoURI(video.uri)
                    setOnPreparedListener { mp ->
                        mediaPlayerRef = mp
                        val savedPos = prefs.getInt("pos_${video.id}", 0)
                        if (savedPos > 0 && savedPos < mp.duration - 2000) {
                            seekTo(savedPos)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            mp.playbackParams = PlaybackParams().setSpeed(speeds[speedIndex])
                        }
                        start()
                    }
                    setOnCompletionListener {
                        prefs.edit().putInt("pos_${video.id}", 0).apply()
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offsetX,
                    translationY = offsetY
                )
        )

        if (showControls) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    text = video.title,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    fontSize = 14.sp
                )
                // Playback Speed
                TextButton(onClick = {
                    speedIndex = (speedIndex + 1) % speeds.size
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        mediaPlayerRef?.playbackParams = PlaybackParams().setSpeed(speeds[speedIndex])
                    }
                }) {
                    Text("${speeds[speedIndex]}x", color = AccentPurple, fontWeight = FontWeight.Bold)
                }
                // Sleep Timer
                IconButton(onClick = {
                    val idx = sleepOptions.indexOf(sleepMinutes)
                    sleepMinutes = sleepOptions[(idx + 1) % sleepOptions.size]
                }) {
                    Icon(
                        Icons.Default.Timer,
                        contentDescription = "Sleep Timer",
                        tint = if (sleepMinutes > 0) AccentPurple else Color.White
                    )
                }
                // Rotate
                IconButton(onClick = {
                    isLandscape = !isLandscape
                    activity.requestedOrientation = if (isLandscape) {
                        ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
                }) {
                    Icon(Icons.Default.ScreenRotation, contentDescription = "Rotate", tint = Color.White)
                }
                // PiP
                IconButton(onClick = { activity.enterPipMode(video.isPortrait) }) {
                    Icon(Icons.Default.PictureInPictureAlt, contentDescription = "PiP", tint = Color.White)
                }
            }

            if (sleepMinutes > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 64.dp, end = 16.dp)
                        .clip(CircleShape)
                        .background(AccentPurple.copy(alpha = 0.85f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("Sleep: ${sleepMinutes}m", color = Color.White, fontSize = 12.sp)
                }
            }
        }
    }
}

private fun loadVideos(context: Context): List<MediaItem> {
    val list = mutableListOf<MediaItem>()
    val projection = arrayOf(
        MediaStore.Video.Media._ID,
        MediaStore.Video.Media.DISPLAY_NAME,
        MediaStore.Video.Media.DURATION,
        MediaStore.Video.Media.SIZE,
        MediaStore.Video.Media.WIDTH,
        MediaStore.Video.Media.HEIGHT
    )
    val sort = "${MediaStore.Video.Media.DATE_ADDED} DESC"
    context.contentResolver.query(
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI, projection, null, null, sort
    )?.use { c ->
        val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
        val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
        val durCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
        val sizeCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
        val wCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
        val hCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
        while (c.moveToNext()) {
            val id = c.getLong(idCol)
            val w = c.getInt(wCol)
            val h = c.getInt(hCol)
            list.add(
                MediaItem(
                    id = id,
                    title = c.getString(nameCol) ?: "Video",
                    uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id),
                    durationMs = c.getLong(durCol),
                    sizeBytes = c.getLong(sizeCol),
                    isAudio = false,
                    isPortrait = h > w && w > 0
                )
            )
        }
    }
    return list
}

private fun loadAudios(context: Context): List<MediaItem> {
    val list = mutableListOf<MediaItem>()
    val projection = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.DISPLAY_NAME,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.SIZE
    )
    val sort = "${MediaStore.Audio.Media.DATE_ADDED} DESC"
    context.contentResolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, sort
    )?.use { c ->
        val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        val nameCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
        val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
        val sizeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
        while (c.moveToNext()) {
            val id = c.getLong(idCol)
            list.add(
                MediaItem(
                    id = id,
                    title = c.getString(nameCol) ?: "Audio",
                    uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id),
                    durationMs = c.getLong(durCol),
                    sizeBytes = c.getLong(sizeCol),
                    isAudio = true
                )
            )
        }
    }
    return list
}

private fun formatDuration(ms: Long): String {
    val totalSec = TimeUnit.MILLISECONDS.toSeconds(ms)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format(Locale.getDefault(), "%d:%02d:%02d", h, m, s)
    else String.format(Locale.getDefault(), "%02d:%02d", m, s)
}

private fun formatSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024) String.format(Locale.getDefault(), "%.1f GB", mb / 1024.0)
    else String.format(Locale.getDefault(), "%.1f MB", mb)
}
