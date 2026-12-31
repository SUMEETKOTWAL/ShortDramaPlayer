package com.example.shortdramaplayer

import android.Manifest
import android.content.ContentUris
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

data class LocalVideo(val title: String, val uri: Uri)
data class DramaClip(val title: String, val episode: String, val url: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
                    MainAppScreen()
                }
            }
        }
    }
}

@Composable
fun MainAppScreen() {
    var selectedTab by remember { mutableStateOf(0) }
    var playingLocalVideo by remember { mutableStateOf<LocalVideo?>(null) }

    if (playingLocalVideo != null) {
        VideoPlayerScreen(
            uri = playingLocalVideo!!.uri,
            title = playingLocalVideo!!.title,
            onBack = { playingLocalVideo = null }
        )
    } else {
        Scaffold(
            bottomBar = {
                NavigationBar(containerColor = Color(0xFF121212)) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.VideoLibrary, contentDescription = "Local") },
                        label = { Text("My Videos") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.Whatshot, contentDescription = "Dramas") },
                        label = { Text("Short Dramas") }
                    )
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
                if (selectedTab == 0) {
                    LocalVideosTab(onVideoClick = { playingLocalVideo = it })
                } else {
                    ShortDramaFeedTab()
                }
            }
        }
    }
}

@Composable
fun LocalVideosTab(onVideoClick: (LocalVideo) -> Unit) {
    val context = LocalContext.current
    var videos by remember { mutableStateOf<List<LocalVideo>>(emptyList()) }
    var hasPermission by remember { mutableStateOf(false) }

    val permissionToRequest = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_VIDEO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
    }

    LaunchedEffect(Unit) {
        launcher.launch(permissionToRequest)
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            val found = mutableListOf<LocalVideo>()
            val projection = arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME
            )
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection, null, null,
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: "Video"
                    val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    found.add(LocalVideo(name, uri))
                }
            }
            videos = found
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.Black).padding(16.dp)) {
        Text(
            "Local Videos",
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(12.dp))
        if (!hasPermission) {
            Button(onClick = { launcher.launch(permissionToRequest) }) {
                Text("Allow Video Storage Access")
            }
        } else if (videos.isEmpty()) {
            Text("No videos found on device.", color = Color.Gray)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(videos) { video ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF1E1E1E))
                            .clickable { onVideoClick(video) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color(0xFFBB86FC))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(video.title, color = Color.White, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun VideoPlayerScreen(uri: Uri, title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val exoPlayer = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(Unit) {
        onDispose { exoPlayer.release() }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.5f))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text(title, color = Color.White, maxLines = 1)
        }
    }
}

@Composable
fun ShortDramaFeedTab() {
    val sampleDramas = remember {
        listOf(
            DramaClip(
                "Midnight Secret",
                "Episode 1",
                "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4"
            ),
            DramaClip(
                "Midnight Secret",
                "Episode 2",
                "https://storage.googleapis.com/exoplayer-test-media-0/Jazz_In_Paris.mp3"
            )
        )
    }
    val pagerState = rememberPagerState(pageCount = { sampleDramas.size })

    VerticalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
        val drama = sampleDramas[page]
        val context = LocalContext.current
        val isCurrent = pagerState.currentPage == page
        val exoPlayer = remember(drama.url) {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(drama.url))
                prepare()
            }
        }

        LaunchedEffect(isCurrent) {
            exoPlayer.playWhenReady = isCurrent
        }

        DisposableEffect(Unit) {
            onDispose { exoPlayer.release() }
        }

        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = true
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(16.dp)
                    .padding(bottom = 56.dp)
            ) {
                Text(drama.title, color = Color.White, fontWeight = FontWeight.Bold)
                Text(drama.episode, color = Color.LightGray)
            }
        }
    }
}
