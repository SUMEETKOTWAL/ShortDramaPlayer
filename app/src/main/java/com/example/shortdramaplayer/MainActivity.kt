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
import android.view.WindowManager
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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

data class MediaItem(val id: Long, val title: String, val uri: Uri, val durationMs: Long, val sizeBytes: Long, val isAudio: Boolean = false, val isPortrait: Boolean = false, val isUrl: Boolean = false)
data class PhotoItem(val id: Long, val name: String, val uri: Uri, val sizeBytes: Long, val bucketName: String)

private val SpeedOptions = listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)
private val VideoQualities = listOf("Auto", "1080p", "720p", "480p", "360p")
private val AudioQualities = listOf("High (320k)", "Normal (128k)", "Data Saver (64k)")
private val EqPresets = listOf("Normal", "Bass Boost", "Vocal", "Rock", "Pop")
private val ScaleModes = listOf("Fit", "Fill", "Crop", "Stretch")
private val AspectRatios = listOf("Original", "16:9", "4:3")
private val ThemeModes = listOf("Dark", "AMOLED", "Light")
private val AccentChoices = listOf("Purple" to Color(0xFF7C4DFF), "Blue" to Color(0xFF2979FF), "Red" to Color(0xFFFF3D57), "Emerald" to Color(0xFF00C853))
private val AppIconOptions = listOf("Neon Boy" to "com.example.shortdramaplayer.IconNeonBoy", "Purple Play" to "com.example.shortdramaplayer.IconPurple", "AMOLED Dark" to "com.example.shortdramaplayer.IconAmoled")
private val GalleryFolders = listOf("Pictures/ShortDramaPlayer", "DCIM/Camera", "Pictures/Edited", "Download")

class MainActivity : ComponentActivity() {
    var onEnterPip: (() -> Unit)? = null
    private var currentFullScreen = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent { ShortDramaApp(activity = this) }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && currentFullScreen) setFullScreen(true)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        onEnterPip?.invoke()
    }

    fun enterPipMode(isPortrait: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(if (isPortrait) Rational(9, 16) else Rational(16, 9)).build())
        }
    }

    fun setFullScreen(enabled: Boolean) {
        currentFullScreen = enabled
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val c = WindowCompat.getInsetsController(window, window.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (enabled) c.hide(WindowInsetsCompat.Type.systemBars()) else c.show(WindowInsetsCompat.Type.systemBars())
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
    val bgColor = when (themeMode) { "AMOLED" -> Color.Black; "Light" -> Color(0xFFF4F4F8); else -> Color(0xFF0E0E14) }
    val cardColor = when (themeMode) { "AMOLED" -> Color(0xFF121218); "Light" -> Color.White; else -> Color(0xFF1A1A26) }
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_IMAGES)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    var hasPermission by remember { mutableStateOf(permissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> hasPermission = r.values.all { it } }

    var videos by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var audios by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var photos by remember { mutableStateOf<List<PhotoItem>>(emptyList()) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0:Videos 1:Music 2:Gallery 3:Dramas
    var searchQuery by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var showUrlDialog by remember { mutableStateOf(false) }
    var activeVideo by remember { mutableStateOf<MediaItem?>(null) }
    var activeAudio by remember { mutableStateOf<MediaItem?>(null) }
    var selectedFolder
