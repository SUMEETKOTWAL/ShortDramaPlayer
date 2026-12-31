package com.example.shortdramaplayer

import android.Manifest
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Rational
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

data class MediaItem(
    val id: Long,
    val title: String,
    val uri: Uri,
    val durationMs: Long,
    val sizeBytes: Long,
    val isAudio: Boolean = false,
    val isPortrait: Boolean = false,
    val isUrl: Boolean = false
)

data class PhotoItem(
    val id: Long,
    val name: String,
    val uri: Uri,
    val sizeBytes: Long,
    val bucketName: String
)

private val SpeedOptions = listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)
private val VideoQualities = listOf("Auto", "1080p", "720p", "480p", "360p")
private val AudioQualities = listOf("High (320k)", "Normal (128k)", "Data Saver (64k)")
private val EqPresets = listOf("Normal", "Bass Boost", "Vocal", "Rock", "Pop")
private val ScaleModes = listOf("Fit", "Fill", "Crop", "Stretch")
private val AspectRatios = listOf("Original", "16:9", "4:3")

private val ThemeModes = listOf("Dark", "AMOLED", "Light")
private val AccentChoices = listOf(
    "Purple" to Color(0xFF7C4DFF),
    "Blue" to Color(0xFF2979FF),
    "Red" to Color(0xFFFF3D57),
    "Emerald" to Color(0xFF00C853)
)

private val AppIconOptions = listOf(
    "Neon Boy" to "com.example.shortdramaplayer.IconNeonBoy",
    "Purple Play" to "com.example.shortdramaplayer.IconPurple",
    "AMOLED Dark" to "com.example.shortdramaplayer.IconAmoled"
)

private val GalleryFolders = listOf("Pictures/ShortDramaPlayer", "DCIM/Camera", "Pictures/Edited", "Download")

class MainActivity : ComponentActivity() {
    var onEnterPip: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            ShortDramaApp(activity = this)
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

    fun setFullScreen(enabled: Boolean) {
        WindowCompat.setDecorFitsSystemWindows(window, !enabled)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (enabled) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShortDramaApp(activity: MainActivity) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("playback_prefs", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()

    var themeMode by remember { mutableStateOf(prefs.getString("theme_mode", "Dark") ?: "Dark") }
    var accentIndex by remember { mutableIntStateOf(prefs.getInt("accent_idx", 0).coerceIn(0, AccentChoices.lastIndex)) }
    val accentColor = AccentChoices[accentIndex].second
    val bgColor = when (themeMode) {
        "AMOLED" -> Color.Black
        "Light" -> Color(0xFFF4F4F8)
        else -> Color(0xFF0E0E14)
    }
    val cardColor = when (themeMode) {
        "AMOLED" -> Color(0xFF121218)
        "Light" -> Color.White
        else -> Color(0xFF1A1A26)
    }
    val textPrimary = if (themeMode == "Light") Color(0xFF14141C) else Color(0xFFF5F5FA)
    val textSecondary = if (themeMode == "Light") Color(0xFF606070) else Color(0xFFA0A0B8)
    val accentSoft = accentColor.copy(alpha = 0.18f)

    var userName by remember { mutableStateOf(prefs.getString("user_name", "") ?: "") }
    var userEmail by remember { mutableStateOf(prefs.getString("user_email", "") ?: "") }
    var defaultSpeedIndex by remember { mutableIntStateOf(prefs.getInt("default_speed_idx", 1).coerceIn(0, SpeedOptions.lastIndex)) }
    var videoQuality by remember { mutableStateOf(prefs.getString("video_quality", "Auto") ?: "Auto") }
    var audioQuality by remember { mutableStateOf(prefs.getString("audio_quality", AudioQualities[0]) ?: AudioQualities[0]) }
    var eqPreset by remember { mutableStateOf(prefs.getString("eq_preset", "Normal") ?: "Normal") }
    var audioBoostPct by remember { mutableIntStateOf(prefs.getInt("audio_boost_pct", 100)) }
    var autoFullScreen by remember { mutableStateOf(prefs.getBoolean("auto_fullscreen", true)) }
    var gesturesEnabled by remember { mutableStateOf(prefs.getBoolean("gestures_enabled", true)) }

    val permissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_IMAGES
            )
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
    ) { result -> hasPermission = result.values.all { it } }

    var videos by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var audios by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var photos by remember { mutableStateOf<List<PhotoItem>>(emptyList()) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var showUrlDialog by remember { mutableStateOf(false) }

    var activeVideo by remember { mutableStateOf<MediaItem?>(null) }
    var activeAudio by remember { mutableStateOf<MediaItem?>(null) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var activePhoto by remember { mutableStateOf<PhotoItem?>(null) }
    var editingPhoto by remember { mutableStateOf<PhotoItem?>(null) }
    var showDuplicates by remember { mutableStateOf(false) }
    var audioPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var isAudioPlaying by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { if (!hasPermission) launcher.launch(permissions) }
    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            videos = loadVideos(context)
            audios = loadAudios(context)
            photos = loadPhotos(context)
        }
    }
    LaunchedEffect(autoFullScreen, activeVideo, activePhoto) {
        if (activeVideo == null && activePhoto == null) {
            activity.setFullScreen(autoFullScreen)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            audioPlayer?.release()
            audioPlayer = null
        }
    }

    fun refreshPhotos() {
        scope.launch {
            photos = withContext(Dispatchers.IO) { loadPhotos(context) }
        }
    }

    fun playAudioItem(item: MediaItem) {
        audioPlayer?.release()
        val mp = MediaPlayer().apply {
            setDataSource(context, item.uri)
            prepare()
            val savedPos = prefs.getInt("pos_${item.id}", 0)
            if (savedPos > 0 && savedPos < duration - 2000) seekTo(savedPos)
            applyAudioEffects(audioSessionId, eqPreset, audioBoostPct)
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

    MaterialTheme(
        colorScheme = if (themeMode == "Light") lightColorScheme(
            background = bgColor, surface = cardColor, primary = accentColor
        ) else darkColorScheme(
            background = bgColor, surface = cardColor, primary = accentColor
        )
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = bgColor) {
            BackHandler(
                enabled = activeVideo != null ||
                    editingPhoto != null ||
                    activePhoto != null ||
                    selectedFolder != null ||
                    showDuplicates ||
                    showSettings ||
                    showUrlDialog ||
                    selectedTab != 0
            ) {
                when {
                    showUrlDialog -> showUrlDialog = false
                    activeVideo != null -> {
                        activity.setFullScreen(autoFullScreen)
                        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        activity.onEnterPip = null
                        activeVideo = null
                    }
                    editingPhoto != null -> editingPhoto = null
                    activePhoto != null -> activePhoto = null
                    selectedFolder != null -> selectedFolder = null
                    showDuplicates -> showDuplicates = false
                    showSettings -> showSettings = false
                    selectedTab != 0 -> selectedTab = 0
                }
            }

            activeVideo?.let { video ->
                VideoPlayerScreen(
                    video = video,
                    activity = activity,
                    prefs = prefs,
                    accentColor = accentColor,
                    initialSpeedIndex = defaultSpeedIndex,
                    initialFullScreen = autoFullScreen,
                    gesturesEnabled = gesturesEnabled,
                    eqPreset = eqPreset,
                    audioBoostPct = audioBoostPct,
                    onSwitchToAudioOnly = { item ->
                        activeVideo = null
                        activity.setFullScreen(autoFullScreen)
                        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        playAudioItem(item.copy(isAudio = true))
                    },
                    onClose = {
                        activity.setFullScreen(autoFullScreen)
                        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        activity.onEnterPip = null
                        activeVideo = null
                    }
                )
                return@Surface
            }

            editingPhoto?.let { photo ->
                PhotoEditorScreen(
                    photo = photo,
                    bgColor = bgColor,
                    cardColor = cardColor,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    accentColor = accentColor,
                    onChanged = {
                        refreshPhotos()
                        editingPhoto = null
                        activePhoto = null
                    },
                    onBack = { editingPhoto = null }
                )
                return@Surface
            }

            activePhoto?.let { photo ->
                PhotoViewerScreen(
                    photo = photo,
                    activity = activity,
                    cardColor = cardColor,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    accentColor = accentColor,
                    onEdit = { editingPhoto = photo },
                    onChanged = {
                        refreshPhotos()
                        activePhoto = null
                    },
                    onBack = { activePhoto = null }
                )
                return@Surface
            }

            if (showDuplicates) {
                DuplicateFinderScreen(
                    photos = photos,
                    bgColor = bgColor,
                    cardColor = cardColor,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    accentColor = accentColor,
                    onDeleted = { refreshPhotos() },
                    onBack = { showDuplicates = false }
                )
                return@Surface
            }

            if (showSettings) {
                SettingsScreen(
                    bgColor = bgColor,
                    cardColor = cardColor,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    accentColor = accentColor,
                    accentSoft = accentSoft,
                    userName = userName,
                    userEmail = userEmail,
                    themeMode = themeMode,
                    accentIndex = accentIndex,
                    videoQuality = videoQuality,
                    audioQuality = audioQuality,
                    eqPreset = eqPreset,
                    audioBoostPct = audioBoostPct,
                    defaultSpeedIndex = defaultSpeedIndex,
                    autoFullScreen = autoFullScreen,
                    gesturesEnabled = gesturesEnabled,
                    videos = videos,
                    audios = audios,
                    onSignIn = { name, email ->
                        userName = name
                        userEmail = email
                        prefs.edit().putString("user_name", name).putString("user_email", email).apply()
                    },
                    onSignOut = {
                        userName = ""
                        userEmail = ""
                        prefs.edit().remove("user_name").remove("user_email").apply()
                    },
                    onThemeChange = { m ->
                        themeMode = m
                        prefs.edit().putString("theme_mode", m).apply()
                    },
                    onAccentChange = { idx ->
                        accentIndex = idx
                        prefs.edit().putInt("accent_idx", idx).apply()
                    },
                    onVideoQualityChange = { q ->
                        videoQuality = q
                        prefs.edit().putString("video_quality", q).apply()
                    },
                    onAudioQualityChange = { q ->
                        audioQuality = q
                        prefs.edit().putString("audio_quality", q).apply()
                    },
                    onEqChange = { p ->
                        eqPreset = p
                        prefs.edit().putString("eq_preset", p).apply()
                    },
                    onBoostChange = { pct ->
                        audioBoostPct = pct
                        prefs.edit().putInt("audio_boost_pct", pct).apply()
                    },
                    onSpeedChange = { idx ->
                        defaultSpeedIndex = idx
                        prefs.edit().putInt("default_speed_idx", idx).apply()
                    },
                    onAutoFullScreenChange = { e ->
                        autoFullScreen = e
                        prefs.edit().putBoolean("auto_fullscreen", e).apply()
                    },
                    onGesturesChange = { e ->
                        gesturesEnabled = e
                        prefs.edit().putBoolean("gestures_enabled", e).apply()
                    },
                    onClearHistory = {
                        val ed = prefs.edit()
                        prefs.all.keys.filter { it.startsWith("pos_") }.forEach { ed.remove(it) }
                        ed.apply()
                    },
                    onBack = { showSettings = false }
                )
                return@Surface
            }

            Scaffold(
                containerColor = bgColor,
                bottomBar = {
                    NavigationBar(containerColor = cardColor) {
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
                            icon = { Icon(Icons.Default.PhoneAndroid, contentDescription = "Dramas") },
                            label = { Text("Dramas") }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 3,
                            onClick = { selectedTab = 3 },
                            icon = { Icon(Icons.Default.PhotoLibrary, contentDescription = "Gallery") },
                            label = { Text("Gallery") }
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when (selectedTab) {
                                    1 -> "Music Library"
                                    2 -> "Short Dramas"
                                    3 -> "Gallery"
                                    else -> "Local Videos"
                                },
                                color = textPrimary,
                                fontSize = 23.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (userName.isNotBlank()) {
                                Text("Hi, $userName", color = accentColor, fontSize = 12.sp)
                            }
                        }
                        if (selectedTab == 3) {
                            IconButton(onClick = { showDuplicates = true }) {
                                Icon(Icons.Default.FilterNone, contentDescription = "Duplicate Finder", tint = accentColor)
                            }
                        } else {
                            IconButton(onClick = { showUrlDialog = true }) {
                                Icon(Icons.Default.Link, contentDescription = "Play URL", tint = accentColor)
                            }
                        }
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Default.Settings, contentDescription = "Settings", tint = textPrimary)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                when (selectedTab) {
                                    1 -> "Search songs..."
                                    3 -> "Search photos or folders..."
                                    else -> "Search videos..."
                                },
                                color = textSecondary
                            )
                        },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = accentColor) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = cardColor,
                            unfocusedContainerColor = cardColor,
                            focusedBorderColor = accentColor,
                            unfocusedBorderColor = Color.Transparent,
                            focusedTextColor = textPrimary,
                            unfocusedTextColor = textPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    activeAudio?.let { track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(accentSoft)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = accentColor)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = track.title,
                                color = textPrimary,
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
                                    tint = textPrimary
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
                                Icon(Icons.Default.Close, contentDescription = "Close", tint = textSecondary)
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    if (!hasPermission) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Button(
                                onClick = { launcher.launch(permissions) },
                                colors = ButtonDefaults.buttonColors(containerColor = accentColor)
                            ) { Text("Grant Media Permission") }
                        }
                    } else if (selectedTab == 3) {
                        val folders = remember(photos) {
                            photos.groupBy { it.bucketName.ifBlank { "Other" } }
                                .toList()
                                .sortedByDescending { it.second.size }
                        }

                        if (selectedFolder == null && searchQuery.isBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${folders.size} folders • ${photos.size} photos", color = textSecondary, fontSize = 12.sp)
                                TextButton(onClick = { showDuplicates = true }) {
                                    Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp), tint = accentColor)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Find Duplicates", color = accentColor, fontSize = 12.sp)
                                }
                            }
                            if (folders.isEmpty()) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("No photo folders found", color = textSecondary)
                                }
                            } else {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(2),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    contentPadding = PaddingValues(bottom = 16.dp)
                                ) {
                                    items(folders, key = { it.first }) { (folderName, itemsInFolder) ->
                                        Column(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(cardColor)
                                                .clickable { selectedFolder = folderName }
                                                .padding(8.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .aspectRatio(1f)
                                                    .clip(RoundedCornerShape(10.dp))
                                            ) {
                                                PhotoGridTile(
                                                    photo = itemsInFolder.first(),
                                                    cardColor = cardColor,
                                                    onClick = { selectedFolder = folderName }
                                                )
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                folderName,
                                                color = textPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "${itemsInFolder.size} photos",
                                                color = textSecondary,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            val folderPhotos = photos.filter { p ->
                                (selectedFolder == null || p.bucketName.ifBlank { "Other" } == selectedFolder) &&
                                    (searchQuery.isBlank() || p.name.contains(searchQuery, ignoreCase = true) || p.bucketName.contains(searchQuery, ignoreCase = true))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (selectedFolder != null) {
                                    IconButton(onClick = { selectedFolder = null }) {
                                        Icon(Icons.Default.ArrowBack, contentDescription = "Back to folders", tint = textPrimary)
                                    }
                                }
                                Text(
                                    text = selectedFolder ?: "Search Results",
                                    color = textPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text("${folderPhotos.size}", color = textSecondary, fontSize = 12.sp)
                            }
                            if (folderPhotos.isEmpty()) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("No photos in this folder", color = textSecondary)
                                }
                            } else {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(3),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    contentPadding = PaddingValues(bottom = 16.dp)
                                ) {
                                    items(folderPhotos, key = { it.id }) { photo ->
                                        PhotoGridTile(photo = photo, cardColor = cardColor) {
                                            activePhoto = photo
                                        }
                                    }
                                }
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
                                Text("No items found", color = textSecondary)
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(bottom = 16.dp)
                            ) {
                                items(filteredList, key = { "${it.isAudio}_${it.id}" }) { item ->
                                    val savedMs = prefs.getInt("pos_${item.id}", 0)
                                    MediaCard(
                                        item = item,
                                        cardColor = cardColor,
                                        textPrimary = textPrimary,
                                        textSecondary = textSecondary,
                                        accentColor = accentColor,
                                        accentSoft = accentSoft,
                                        resumePosMs = savedMs
                                    ) {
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

            if (showUrlDialog) {
                var urlInput by remember { mutableStateOf("") }
                AlertDialog(
                    onDismissRequest = { showUrlDialog = false },
                    containerColor = cardColor,
                    title = { Text("Play Video by URL", color = textPrimary) },
                    text = {
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it },
                            label = { Text("Video / Stream URL (http/https)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val cleaned = urlInput.trim()
                                if (cleaned.startsWith("http://") || cleaned.startsWith("https://")) {
                                    audioPlayer?.pause()
                                    isAudioPlaying = false
                                    activeVideo = MediaItem(
                                        id = cleaned.hashCode().toLong(),
                                        title = cleaned.substringAfterLast('/').ifBlank { "Network Stream" },
                                        uri = Uri.parse(cleaned),
                                        durationMs = 0L,
                                        sizeBytes = 0L,
                                        isUrl = true
                                    )
                                    showUrlDialog = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = accentColor)
                        ) { Text("Play") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showUrlDialog = false }) {
                            Text("Cancel", color = textSecondary)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun PhotoGridTile(photo: PhotoItem, cardColor: Color, onClick: () -> Unit) {
    val context = LocalContext.current
    var thumb by remember(photo.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(photo.id) {
        thumb = withContext(Dispatchers.IO) { loadScaledBitmap(context, photo.uri, 320) }
    }
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(cardColor)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        val bmp = thumb
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = photo.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(Icons.Default.Image, contentDescription = null, tint = Color.Gray)
        }
    }
}

@Composable
private fun PhotoViewerScreen(
    photo: PhotoItem,
    activity: MainActivity,
    cardColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentColor: Color,
    onEdit: () -> Unit,
    onChanged: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var fullBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showChrome by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showFolderDialog by remember { mutableStateOf(false) }
    var pendingMove by remember { mutableStateOf(false) }

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    val deleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            Toast.makeText(context, "Photo deleted", Toast.LENGTH_SHORT).show()
            onChanged()
        }
    }

    LaunchedEffect(photo.uri) {
        fullBitmap = withContext(Dispatchers.IO) { loadScaledBitmap(context, photo.uri, 2048) }
    }

    DisposableEffect(Unit) {
        activity.setFullScreen(true)
        onDispose { activity.setFullScreen(false) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { showChrome = !showChrome },
                    onDoubleTap = {
                        if (scale > 1f) {
                            scale = 1f; offsetX = 0f; offsetY = 0f
                        } else {
                            scale = 2.5f
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(1f, 5f)
                    scale = newScale
                    if (newScale > 1f) {
                        offsetX += pan.x
                        offsetY += pan.y
                    } else {
                        offsetX = 0f
                        offsetY = 0f
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val bmp = fullBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = photo.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offsetX,
                        translationY = offsetY
                    )
            )
        } else {
            CircularProgressIndicator(color = accentColor)
        }

        if (showChrome) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    photo.name,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    fontSize = 15.sp
                )
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Options", tint = Color.White)
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        modifier = Modifier.background(cardColor)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Edit / AI Enhance", color = textPrimary) },
                            leadingIcon = { Icon(Icons.Default.AutoFixHigh, contentDescription = null, tint = accentColor) },
                            onClick = { menuExpanded = false; onEdit() }
                        )
                        DropdownMenuItem(
                            text = { Text("Copy to folder", color = textPrimary) },
                            leadingIcon = { Icon(Icons.Default.FileCopy, contentDescription = null, tint = textPrimary) },
                            onClick = { menuExpanded = false; pendingMove = false; showFolderDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Move to folder", color = textPrimary) },
                            leadingIcon = { Icon(Icons.Default.DriveFileMove, contentDescription = null, tint = textPrimary) },
                            onClick = { menuExpanded = false; pendingMove = true; showFolderDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = Color(0xFFFF5252)) },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFFF5252)) },
                            onClick = {
                                menuExpanded = false
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    val pi = MediaStore.createDeleteRequest(context.contentResolver, listOf(photo.uri))
                                    deleteLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                                } else {
                                    context.contentResolver.delete(photo.uri, null, null)
                                    Toast.makeText(context, "Photo deleted", Toast.LENGTH_SHORT).show()
                                    onChanged()
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showFolderDialog) {
        AlertDialog(
            onDismissRequest = { showFolderDialog = false },
            containerColor = cardColor,
            title = { Text(if (pendingMove) "Move photo to..." else "Copy photo to...", color = textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GalleryFolders.forEach { folder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black.copy(alpha = 0.25f))
                                .clickable {
                                    showFolderDialog = false
                                    scope.launch {
                                        val ok = withContext(Dispatchers.IO) {
                                            copyOrMovePhoto(context, photo, folder, move = pendingMove)
                                        }
                                        Toast.makeText(
                                            context,
                                            if (ok) "${if (pendingMove) "Moved" else "Copied"} to $folder" else "Operation failed",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        if (ok) onChanged()
                                    }
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Folder, contentDescription = null, tint = accentColor)
                            Spacer(Modifier.width(10.dp))
                            Text(folder, color = textPrimary, fontSize = 14.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFolderDialog = false }) { Text("Cancel", color = textSecondary) }
            }
        )
    }
}

@Composable
private fun PhotoEditorScreen(
    photo: PhotoItem,
    bgColor: Color,
    cardColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentColor: Color,
    onChanged: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var baseBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var saturation by remember { mutableFloatStateOf(1f) }
    var rotationDeg by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(photo.uri) {
        baseBitmap = withContext(Dispatchers.IO) { loadScaledBitmap(context, photo.uri, 1280) }
    }

    LaunchedEffect(baseBitmap, brightness, contrast, saturation, rotationDeg) {
        val src = baseBitmap ?: return@LaunchedEffect
        previewBitmap = withContext(Dispatchers.Default) {
            applyBitmapAdjustments(src, brightness, contrast, saturation, rotationDeg)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(bgColor)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = textPrimary)
            }
            Text(
                photo.name,
                color = textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Box(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = previewBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = photo.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))
                )
            } else {
                CircularProgressIndicator(color = accentColor)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(cardColor)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        brightness = 14f
                        contrast = 1.18f
                        saturation = 1.25f
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("AI Enhance", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { rotationDeg = (rotationDeg + 90f) % 360f },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Rotate", fontSize = 12.sp)
                }
                Button(
                    onClick = {
                        val out = previewBitmap ?: return@Button
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                saveBitmapToGallery(context, out, "edited_${System.currentTimeMillis()}.jpg", "Pictures/Edited")
                            }
                            Toast.makeText(context, if (ok) "Saved to Pictures/Edited" else "Save failed", Toast.LENGTH_SHORT).show()
                            if (ok) onChanged()
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Save", fontSize = 12.sp) }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Bright", color = textSecondary, fontSize = 11.sp, modifier = Modifier.width(50.dp))
                Slider(value = brightness, onValueChange = { brightness = it }, valueRange = -60f..60f, modifier = Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Contrast", color = textSecondary, fontSize = 11.sp, modifier = Modifier.width(50.dp))
                Slider(value = contrast, onValueChange = { contrast = it }, valueRange = 0.6f..1.8f, modifier = Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Color", color = textSecondary, fontSize = 11.sp, modifier = Modifier.width(50.dp))
                Slider(value = saturation, onValueChange = { saturation = it }, valueRange = 0f..2f, modifier = Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = { brightness = 0f; contrast = 1f; saturation = 1f; rotationDeg = 0f }) { Text("Reset", color = textSecondary, fontSize = 12.sp) }
                TextButton(onClick = { brightness = 0f; contrast = 1.25f; saturation = 0f }) { Text("B&W", color = textPrimary, fontSize = 12.sp) }
                TextButton(onClick = { brightness = 10f; contrast = 1.1f; saturation = 1.5f }) { Text("Vivid", color = accentColor, fontSize = 12.sp) }
                TextButton(onClick = { brightness = -10f; contrast = 1.35f; saturation = 0.85f }) { Text("Drama", color = textPrimary, fontSize = 12.sp) }
            }
        }
    }
}

@Composable
private fun DuplicateFinderScreen(
    photos: List<PhotoItem>,
    bgColor: Color,
    cardColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentColor: Color,
    onDeleted: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var scanning by remember { mutableStateOf(true) }
    var duplicateGroups by remember { mutableStateOf<List<List<PhotoItem>>>(emptyList()) }

    val deleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            Toast.makeText(context, "Duplicates deleted", Toast.LENGTH_SHORT).show()
            onDeleted()
            onBack()
        }
    }

    LaunchedEffect(photos) {
        scanning = true
        duplicateGroups = withContext(Dispatchers.IO) { findExactDuplicates(context, photos) }
        scanning = false
    }

    Column(modifier = Modifier.fillMaxSize().background(bgColor).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = textPrimary)
            }
            Text("Duplicate Image Finder", color = textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        when {
            scanning -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = accentColor)
                        Spacer(Modifier.height(10.dp))
                        Text("Scanning ${photos.size} photos by file hash...", color = textSecondary)
                    }
                }
            }
            duplicateGroups.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No exact duplicate images found!", color = textSecondary)
                }
            }
            else -> {
                val extras = duplicateGroups.flatMap { it.drop(1) }
                Button(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            val pi = MediaStore.createDeleteRequest(context.contentResolver, extras.map { it.uri })
                            deleteLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                        } else {
                            extras.forEach { context.contentResolver.delete(it.uri, null, null) }
                            Toast.makeText(context, "Deleted ${extras.size} duplicates", Toast.LENGTH_SHORT).show()
                            onDeleted()
                            onBack()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252)),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Delete ${extras.size} Extra Copies") }
                Spacer(Modifier.height(12.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(duplicateGroups) { group ->
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardColor).padding(12.dp)
                        ) {
                            Text("${group.size} copies  •  ${formatSize(group.first().sizeBytes)} each", color = accentColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            group.forEachIndexed { idx, p ->
                                Text(
                                    "${if (idx == 0) "Keep" else "Duplicate"}: ${p.bucketName}/${p.name}",
                                    color = if (idx == 0) textPrimary else textSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    bgColor: Color,
    cardColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentColor: Color,
    accentSoft: Color,
    userName: String,
    userEmail: String,
    themeMode: String,
    accentIndex: Int,
    videoQuality: String,
    audioQuality: String,
    eqPreset: String,
    audioBoostPct: Int,
    defaultSpeedIndex: Int,
    autoFullScreen: Boolean,
    gesturesEnabled: Boolean,
    videos: List<MediaItem>,
    audios: List<MediaItem>,
    onSignIn: (String, String) -> Unit,
    onSignOut: () -> Unit,
    onThemeChange: (String) -> Unit,
    onAccentChange: (Int) -> Unit,
    onVideoQualityChange: (String) -> Unit,
    onAudioQualityChange: (String) -> Unit,
    onEqChange: (String) -> Unit,
    onBoostChange: (Int) -> Unit,
    onSpeedChange: (Int) -> Unit,
    onAutoFullScreenChange: (Boolean) -> Unit,
    onGesturesChange: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    var showLoginDialog by remember { mutableStateOf(false) }
    var historyCleared by remember { mutableStateOf(false) }
    var selectedIconIdx by remember {
        mutableIntStateOf(
            ctx.getSharedPreferences("playback_prefs", Context.MODE_PRIVATE)
                .getInt("app_icon_idx", 0)
                .coerceIn(0, AppIconOptions.lastIndex)
        )
    }

    val videoBytes = videos.sumOf { it.sizeBytes }
    val audioBytes = audios.sumOf { it.sizeBytes }
    val dramaBytes = videos.filter { it.isPortrait }.sumOf { it.sizeBytes }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = textPrimary)
            }
            Text("Settings", color = textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(14.dp))

        SectionTitle("Account (Gmail Profile)", accentColor)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(cardColor)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(46.dp).clip(CircleShape).background(accentSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Person, contentDescription = null, tint = accentColor)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(if (userName.isNotBlank()) userName else "Guest User", color = textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(if (userEmail.isNotBlank()) userEmail else "Sign in with Gmail", color = textSecondary, fontSize = 12.sp)
            }
            if (userName.isBlank()) {
                Button(onClick = { showLoginDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = accentColor)) {
                    Text("Login")
                }
            } else {
                TextButton(onClick = onSignOut) { Text("Sign out", color = Color(0xFFFF6B6B)) }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        SectionTitle("UI Mode, Themes & App Icon", accentColor)
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cardColor).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingRow("Theme Mode", themeMode, textPrimary, textSecondary, accentColor) {
                val idx = ThemeModes.indexOf(themeMode)
                onThemeChange(ThemeModes[(idx + 1) % ThemeModes.size])
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Accent Color", color = textPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccentChoices.forEachIndexed { i, pair ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(pair.second)
                                .clickable { onAccentChange(i) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (i == accentIndex) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
            SettingRow("App Icon", AppIconOptions[selectedIconIdx].first, textPrimary, textSecondary, accentColor) {
                val nextIdx = (selectedIconIdx + 1) % AppIconOptions.size
                selectedIconIdx = nextIdx
                ctx.getSharedPreferences("playback_prefs", Context.MODE_PRIVATE)
                    .edit()
                    .putInt("app_icon_idx", nextIdx)
                    .apply()
                switchAppIcon(ctx, AppIconOptions[nextIdx].second)
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        SectionTitle("Quality, Equalizer & Audio Boost", accentColor)
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cardColor).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingRow("Video Streaming Quality", videoQuality, textPrimary, textSecondary, accentColor) {
                val idx = VideoQualities.indexOf(videoQuality)
                onVideoQualityChange(VideoQualities[(idx + 1) % VideoQualities.size])
            }
            SettingRow("Music Streaming Quality", audioQuality, textPrimary, textSecondary, accentColor) {
                val idx = AudioQualities.indexOf(audioQuality)
                onAudioQualityChange(AudioQualities[(idx + 1) % AudioQualities.size])
            }
            SettingRow("Equalizer Preset", eqPreset, textPrimary, textSecondary, accentColor) {
                val idx = EqPresets.indexOf(eqPreset)
                onEqChange(EqPresets[(idx + 1) % EqPresets.size])
            }
            Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Audio Boost", color = textPrimary, fontSize = 14.sp)
                    Text("$audioBoostPct%", color = accentColor, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Slider(
                    value = audioBoostPct.toFloat(),
                    onValueChange = { onBoostChange(it.roundToInt()) },
                    valueRange = 100f..200f
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        SectionTitle("Playback Preferences", accentColor)
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cardColor).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingRow("Default Speed", "${SpeedOptions[defaultSpeedIndex]}x", textPrimary, textSecondary, accentColor) {
                onSpeedChange((defaultSpeedIndex + 1) % SpeedOptions.size)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto Full-Screen", color = textPrimary, fontSize = 14.sp)
                    Text("Hide status & nav bars on play", color = textSecondary, fontSize = 11.sp)
                }
                Switch(checked = autoFullScreen, onCheckedChange = onAutoFullScreenChange)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Swipe Gestures", color = textPrimary, fontSize = 14.sp)
                    Text("Seek, brightness & volume swipes", color = textSecondary, fontSize = 11.sp)
                }
                Switch(checked = gesturesEnabled, onCheckedChange = onGesturesChange)
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        SectionTitle("Storage Analyzer", accentColor)
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cardColor).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Videos: ${videos.size} files  •  ${formatSize(videoBytes)}", color = textPrimary, fontSize = 14.sp)
            Text("Short Dramas: ${videos.count { it.isPortrait }} files  •  ${formatSize(dramaBytes)}", color = textSecondary, fontSize = 13.sp)
            Text("Music: ${audios.size} files  •  ${formatSize(audioBytes)}", color = textSecondary, fontSize = 13.sp)
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = {
                    onClearHistory()
                    historyCleared = true
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252))
            ) {
                Text(if (historyCleared) "Watch History Cleared" else "Clear Smart Watch History")
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
    }

    if (showLoginDialog) {
        var nameInput by remember { mutableStateOf("") }
        var emailInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showLoginDialog = false },
            containerColor = cardColor,
            title = { Text("Gmail Profile Login", color = textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = nameInput, onValueChange = { nameInput = it }, label = { Text("Your Name") }, singleLine = true)
                    OutlinedTextField(value = emailInput, onValueChange = { emailInput = it }, label = { Text("Gmail Address") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (nameInput.isNotBlank()) {
                            onSignIn(nameInput.trim(), emailInput.trim())
                            showLoginDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accentColor)
                ) { Text("Login") }
            },
            dismissButton = {
                TextButton(onClick = { showLoginDialog = false }) { Text("Cancel", color = textSecondary) }
            }
        )
    }
}

@Composable
private fun SectionTitle(title: String, color: Color) {
    Text(title, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp))
}

@Composable
private fun SettingRow(
    title: String,
    value: String,
    textPrimary: Color,
    textSecondary: Color,
    accentColor: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = textPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = accentColor, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = textSecondary)
    }
}

@Composable
fun MediaCard(
    item: MediaItem,
    cardColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentColor: Color,
    accentSoft: Color,
    resumePosMs: Int,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cardColor)
            .clickable { onClick() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (item.isAudio) Icons.Default.MusicNote else Icons.Default.PlayArrow,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            val resumeText = if (resumePosMs > 3000) "  •  Resume ${formatDuration(resumePosMs.toLong())}" else ""
            Text(
                text = "${formatDuration(item.durationMs)}  •  ${formatSize(item.sizeBytes)}$resumeText",
                color = if (resumePosMs > 3000) accentColor else textSecondary,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
fun VideoPlayerScreen(
    video: MediaItem,
    activity: MainActivity,
    prefs: SharedPreferences,
    accentColor: Color,
    initialSpeedIndex: Int,
    initialFullScreen: Boolean,
    gesturesEnabled: Boolean,
    eqPreset: String,
    audioBoostPct: Int,
    onSwitchToAudioOnly: (MediaItem) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var showControls by remember { mutableStateOf(true) }

    var speedIndex by remember { mutableIntStateOf(initialSpeedIndex) }
    val sleepOptions = listOf(0, 5, 15, 30, 60)
    var sleepMinutes by remember { mutableIntStateOf(0) }
    var isLandscape by remember { mutableStateOf(!video.isPortrait) }
    var isOrientationLocked by remember { mutableStateOf(false) }
    var isFullScreen by remember { mutableStateOf(initialFullScreen) }

    var scaleModeIdx by remember { mutableIntStateOf(0) }
    var aspectIdx by remember { mutableIntStateOf(0) }

    var pointA by remember { mutableStateOf<Int?>(null) }
    var pointB by remember { mutableStateOf<Int?>(null) }

    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var mediaPlayerRef by remember { mutableStateOf<MediaPlayer?>(null) }

    var overlayText by remember { mutableStateOf<String?>(null) }
    var currentBrightness by remember {
        val initial = activity.window.attributes.screenBrightness
        mutableFloatStateOf(if (initial >= 0f) initial else 0.5f)
    }
    var currentVolume by remember {
        mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume)
    }
    var dragAccumulatorX by remember { mutableFloatStateOf(0f) }
    var startSeekPos by remember { mutableIntStateOf(0) }
    var isSeeking by remember { mutableStateOf(false) }

    DisposableEffect(video.id) {
        activity.setFullScreen(initialFullScreen)
        activity.onEnterPip = { activity.enterPipMode(video.isPortrait) }
        onDispose {
            videoViewRef?.let { vv ->
                prefs.edit().putInt("pos_${video.id}", vv.currentPosition).apply()
            }
            val lp = activity.window.attributes
            lp.screenBrightness = -1f
            activity.window.attributes = lp
            activity.onEnterPip = null
        }
    }

    LaunchedEffect(pointA, pointB) {
        while (pointA != null && pointB != null && pointB!! > pointA!!) {
            val vv = videoViewRef
            if (vv != null && vv.isPlaying && vv.currentPosition >= pointB!!) {
                vv.seekTo(pointA!!)
            }
            delay(300)
        }
    }

    LaunchedEffect(sleepMinutes) {
        if (sleepMinutes > 0) {
            delay(sleepMinutes * 60_000L)
            videoViewRef?.pause()
            sleepMinutes = 0
        }
    }

    val modeScaleX = when (ScaleModes[scaleModeIdx]) {
        "Fill", "Crop" -> 1.32f
        "Stretch" -> 1.45f
        else -> 1f
    }
    val modeScaleY = when (ScaleModes[scaleModeIdx]) {
        "Crop" -> 1.32f
        "Stretch" -> 1.0f
        else -> 1f
    }

    val ratioModifier = when (AspectRatios[aspectIdx]) {
        "16:9" -> Modifier.fillMaxWidth().aspectRatio(16f / 9f)
        "4:3" -> Modifier.fillMaxWidth().aspectRatio(4f / 3f)
        else -> Modifier.fillMaxSize()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { showControls = !showControls },
                    onDoubleTap = {
                        videoViewRef?.let { vv ->
                            if (vv.isPlaying) {
                                vv.pause()
                                overlayText = "Paused"
                            } else {
                                vv.start()
                                overlayText = "Playing"
                            }
                        }
                    }
                )
            }
            .pointerInput(gesturesEnabled) {
                if (!gesturesEnabled) return@pointerInput
                detectDragGestures(
                    onDragStart = {
                        dragAccumulatorX = 0f
                        isSeeking = false
                        startSeekPos = videoViewRef?.currentPosition ?: 0
                    },
                    onDragEnd = {
                        if (isSeeking) {
                            videoViewRef?.let { vv ->
                                val deltaMs = (dragAccumulatorX * 150f).roundToInt()
                                val target = (startSeekPos + deltaMs).coerceIn(0, vv.duration.coerceAtLeast(0))
                                vv.seekTo(target)
                            }
                        }
                        isSeeking = false
                        overlayText = null
                    },
                    onDragCancel = {
                        isSeeking = false
                        overlayText = null
                    },
                    onDrag = { change, dragAmount ->
                        if (scale > 1.05f) return@detectDragGestures
                        change.consume()
                        if (isSeeking || abs(dragAmount.x) > abs(dragAmount.y) * 1.2f) {
                            isSeeking = true
                            dragAccumulatorX += dragAmount.x
                            val deltaSec = (dragAccumulatorX * 0.15f).roundToInt()
                            val vv = videoViewRef
                            val targetMs = if (vv != null) (startSeekPos + deltaSec * 1000).coerceIn(0, vv.duration.coerceAtLeast(0)) else 0
                            overlayText = "${if (deltaSec >= 0) "+" else ""}${deltaSec}s  (${formatDuration(targetMs.toLong())})"
                        } else {
                            val isLeftSide = change.position.x < size.width / 2f
                            val delta = -dragAmount.y / (size.height * 0.65f)
                            if (isLeftSide) {
                                currentBrightness = (currentBrightness + delta).coerceIn(0.05f, 1f)
                                val lp = activity.window.attributes
                                lp.screenBrightness = currentBrightness
                                activity.window.attributes = lp
                                overlayText = "Brightness: ${(currentBrightness * 100).roundToInt()}%"
                            } else {
                                currentVolume = (currentVolume + delta).coerceIn(0f, 1f)
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (currentVolume * maxVolume).roundToInt(), 0)
                                overlayText = "Volume: ${(currentVolume * 100).roundToInt()}%"
                            }
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    if (zoom != 1f || scale > 1f) {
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
            },
        contentAlignment = Alignment.Center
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
                        if (savedPos > 0 && savedPos < mp.duration - 2000) seekTo(savedPos)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            mp.playbackParams = PlaybackParams().setSpeed(SpeedOptions[speedIndex])
                        }
                        applyAudioEffects(mp.audioSessionId, eqPreset, audioBoostPct)
                        start()
                    }
                    setOnCompletionListener {
                        prefs.edit().putInt("pos_${video.id}", 0).apply()
                    }
                }
            },
            modifier = ratioModifier.graphicsLayer(
                scaleX = scale * modeScaleX,
                scaleY = scale * modeScaleY,
                translationX = offsetX,
                translationY = offsetY
            )
        )

        overlayText?.let { text ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 22.dp, vertical = 14.dp)
            ) {
                Text(text, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (showControls) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 6.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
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
                    TextButton(onClick = {
                        speedIndex = (speedIndex + 1) % SpeedOptions.size
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            mediaPlayerRef?.playbackParams = PlaybackParams().setSpeed(SpeedOptions[speedIndex])
                        }
                    }) { Text("${SpeedOptions[speedIndex]}x", color = accentColor, fontWeight = FontWeight.Bold) }
                    IconButton(onClick = {
                        val idx = sleepOptions.indexOf(sleepMinutes)
                        sleepMinutes = sleepOptions[(idx + 1) % sleepOptions.size]
                    }) {
                        Icon(Icons.Default.Timer, contentDescription = "Sleep", tint = if (sleepMinutes > 0) accentColor else Color.White)
                    }
                    IconButton(onClick = {
                        isFullScreen = !isFullScreen
                        activity.setFullScreen(isFullScreen)
                    }) {
                        Icon(if (isFullScreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, contentDescription = "Full", tint = Color.White)
                    }
                    IconButton(onClick = { activity.enterPipMode(video.isPortrait) }) {
                        Icon(Icons.Default.PictureInPictureAlt, contentDescription = "PiP", tint = Color.White)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { scaleModeIdx = (scaleModeIdx + 1) % ScaleModes.size }) {
                        Text(ScaleModes[scaleModeIdx], color = Color.White, fontSize = 12.sp)
                    }
                    TextButton(onClick = { aspectIdx = (aspectIdx + 1) % AspectRatios.size }) {
                        Text(AspectRatios[aspectIdx], color = Color.White, fontSize = 12.sp)
                    }
                    TextButton(onClick = {
                        val pos = videoViewRef?.currentPosition ?: 0
                        when {
                            pointA == null -> { pointA = pos; overlayText = "A set" }
                            pointB == null -> { pointB = pos; overlayText = "A-B Repeat ON" }
                            else -> { pointA = null; pointB = null; overlayText = "A-B Cleared" }
                        }
                    }) {
                        val label = when {
                            pointA != null && pointB != null -> "A-B ON"
                            pointA != null -> "Set B"
                            else -> "A-B"
                        }
                        Text(label, color = if (pointA != null) accentColor else Color.White, fontSize = 12.sp)
                    }
                    IconButton(onClick = {
                        if (!isOrientationLocked) {
                            isLandscape = !isLandscape
                            activity.requestedOrientation = if (isLandscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        }
                    }) { Icon(Icons.Default.ScreenRotation, contentDescription = "Rotate", tint = Color.White) }
                    IconButton(onClick = {
                        isOrientationLocked = !isOrientationLocked
                        activity.requestedOrientation = if (isOrientationLocked) ActivityInfo.SCREEN_ORIENTATION_LOCKED else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }) {
                        Icon(if (isOrientationLocked) Icons.Default.Lock else Icons.Default.LockOpen, contentDescription = "Lock", tint = if (isOrientationLocked) accentColor else Color.White)
                    }
                    if (!video.isUrl) {
                        IconButton(onClick = { onSwitchToAudioOnly(video) }) {
                            Icon(Icons.Default.Headphones, contentDescription = "Audio Mode", tint = accentColor)
                        }
                    }
                }
            }
        }
    }
}

private fun switchAppIcon(context: Context, targetAlias: String) {
    val pm = context.packageManager
    AppIconOptions.forEach { (_, aliasName) ->
        val state = if (aliasName == targetAlias) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        pm.setComponentEnabledSetting(
            ComponentName(context.packageName, aliasName),
            state,
            PackageManager.DONT_KILL_APP
        )
    }
}

private fun applyAudioEffects(audioSessionId: Int, preset: String, boostPct: Int) {
    try {
        if (boostPct > 100 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            val gainMb = ((boostPct - 100) * 15).coerceAtMost(1500)
            LoudnessEnhancer(audioSessionId).apply {
                setTargetGain(gainMb)
                enabled = true
            }
        }
        val eq = Equalizer(0, audioSessionId)
        val bands = eq.numberOfBands
        val max = eq.bandLevelRange[1]
        val min = eq.bandLevelRange[0]
        for (i in 0 until bands) {
            val level: Short = when (preset) {
                "Bass Boost" -> if (i <= 1) (max * 0.7).toInt().toShort() else 0
                "Vocal" -> if (i in 1..3) (max * 0.5).toInt().toShort() else (min * 0.2).toInt().toShort()
                "Rock" -> if (i == 0 || i == bands - 1) (max * 0.6).toInt().toShort() else 0
                "Pop" -> if (i == 1 || i == bands - 2) (max * 0.5).toInt().toShort() else 0
                else -> 0
            }
            eq.setBandLevel(i.toShort(), level)
        }
        eq.enabled = true
    } catch (_: Exception) { }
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
    context.contentResolver.query(
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI, projection, null, null, "${MediaStore.Video.Media.DATE_ADDED} DESC"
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
    context.contentResolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, "${MediaStore.Audio.Media.DATE_ADDED} DESC"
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

private fun loadPhotos(context: Context): List<PhotoItem> {
    val list = mutableListOf<PhotoItem>()
    val projection = arrayOf(
        MediaStore.Images.Media._ID,
        MediaStore.Images.Media.DISPLAY_NAME,
        MediaStore.Images.Media.SIZE,
        MediaStore.Images.Media.BUCKET_DISPLAY_NAME
    )
    context.contentResolver.query(
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        projection,
        null,
        null,
        "${MediaStore.Images.Media.DATE_ADDED} DESC"
    )?.use { c ->
        val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
        val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
        val sizeCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
        val bucketCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
        while (c.moveToNext()) {
            val id = c.getLong(idCol)
            list.add(
                PhotoItem(
                    id = id,
                    name = c.getString(nameCol) ?: "Photo",
                    uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id),
                    sizeBytes = c.getLong(sizeCol),
                    bucketName = c.getString(bucketCol) ?: "Gallery"
                )
            )
        }
    }
    return list
}

private fun loadScaledBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    } catch (_: Exception) { null }
}

private fun applyBitmapAdjustments(
    src: Bitmap,
    brightness: Float,
    contrast: Float,
    saturation: Float,
    rotationDeg: Float
): Bitmap {
    val satMatrix = ColorMatrix().apply { setSaturation(saturation) }
    val scale = contrast
    val translate = (-0.5f * scale + 0.5f) * 255f + brightness
    val bcMatrix = ColorMatrix(
        floatArrayOf(
            scale, 0f, 0f, 0f, translate,
            0f, scale, 0f, 0f, translate,
            0f, 0f, scale, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )
    )
    satMatrix.postConcat(bcMatrix)

    val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(satMatrix) }
    canvas.drawBitmap(src, 0f, 0f, paint)

    if (rotationDeg == 0f) return out
    val m = Matrix().apply { postRotate(rotationDeg) }
    return Bitmap.createBitmap(out, 0, 0, out.width, out.height, m, true)
}

private fun saveBitmapToGallery(context: Context, bitmap: Bitmap, filename: String, relativePath: String): Boolean {
    return try {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
            }
        }
        val dest = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        context.contentResolver.openOutputStream(dest)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        true
    } catch (_: Exception) { false }
}

private fun copyOrMovePhoto(context: Context, photo: PhotoItem, targetFolder: String, move: Boolean): Boolean {
    return try {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, if (move) photo.name else "copy_${photo.name}")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, targetFolder)
            }
        }
        val dest = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        context.contentResolver.openInputStream(photo.uri)?.use { input ->
            context.contentResolver.openOutputStream(dest)?.use { output ->
                input.copyTo(output)
            }
        }
        if (move) {
            try { context.contentResolver.delete(photo.uri, null, null) } catch (_: Exception) { }
        }
        true
    } catch (_: Exception) { false }
}

private fun findExactDuplicates(context: Context, photos: List<PhotoItem>): List<List<PhotoItem>> {
    val bySize = photos.filter { it.sizeBytes > 0 }.groupBy { it.sizeBytes }.values.filter { it.size > 1 }
    val groups = mutableListOf<List<PhotoItem>>()
    for (sameSize in bySize) {
        val byHash = mutableMapOf<String, MutableList<PhotoItem>>()
        for (p in sameSize) {
            val hash = try {
                val md = MessageDigest.getInstance("MD5")
                context.contentResolver.openInputStream(p.uri)?.use { stream ->
                    val buf = ByteArray(8192)
                    var read: Int
                    while (stream.read(buf).also { read = it } != -1) {
                        md.update(buf, 0, read)
                    }
                }
                md.digest().joinToString("") { "%02x".format(it) }
            } catch (_: Exception) { continue }
            byHash.getOrPut(hash) { mutableListOf() }.add(p)
        }
        groups.addAll(byHash.values.filter { it.size > 1 })
    }
    return groups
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
