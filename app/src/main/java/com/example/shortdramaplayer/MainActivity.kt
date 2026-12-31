    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var viewerPhotos by remember { mutableStateOf<List<PhotoItem>>(emptyList()) }
    var viewerStartIndex by remember { mutableIntStateOf(0) }
    var showPhotoViewer by remember { mutableStateOf(false) }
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
    LaunchedEffect(autoFullScreen, activeVideo, showPhotoViewer) {
        activity.setFullScreen(if (showPhotoViewer || activeVideo != null) true else autoFullScreen)
    }
    DisposableEffect(Unit) { onDispose { audioPlayer?.release(); audioPlayer = null } }

    fun refreshPhotos() { scope.launch { photos = withContext(Dispatchers.IO) { loadPhotos(context) } } }

    fun playAudioItem(item: MediaItem) {
        audioPlayer?.release()
        audioPlayer = MediaPlayer().apply {
            setDataSource(context, item.uri); prepare()
            val saved = prefs.getInt("pos_${item.id}", 0)
            if (saved > 0 && saved < duration - 2000) seekTo(saved)
            applyAudioEffects(audioSessionId, eqPreset, audioBoostPct)
            start()
            setOnCompletionListener { prefs.edit().putInt("pos_${item.id}", 0).apply(); isAudioPlaying = false }
        }
        activeAudio = item; isAudioPlaying = true
    }

    MaterialTheme(colorScheme = if (themeMode == "Light") lightColorScheme(background = bgColor, surface = cardColor, primary = accentColor) else darkColorScheme(background = bgColor, surface = cardColor, primary = accentColor)) {
        Surface(modifier = Modifier.fillMaxSize(), color = bgColor) {
            BackHandler(enabled = activeVideo != null || editingPhoto != null || showPhotoViewer || selectedFolder != null || showDuplicates || showSettings || showUrlDialog || selectedTab != 0) {
                when {
                    showUrlDialog -> showUrlDialog = false
                    activeVideo != null -> { activity.setFullScreen(autoFullScreen); activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED; activity.onEnterPip = null; activeVideo = null }
                    editingPhoto != null -> editingPhoto = null
                    showPhotoViewer -> showPhotoViewer = false
                    selectedFolder != null -> selectedFolder = null
                    showDuplicates -> showDuplicates = false
                    showSettings -> showSettings = false
                    selectedTab != 0 -> selectedTab = 0
                }
            }

            activeVideo?.let { video ->
                VideoPlayerScreen(video, activity, prefs, accentColor, defaultSpeedIndex, autoFullScreen, gesturesEnabled, eqPreset, audioBoostPct,
                    onSwitchToAudioOnly = { item -> activeVideo = null; activity.setFullScreen(autoFullScreen); activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED; playAudioItem(item.copy(isAudio = true)) },
                    onClose = { activity.setFullScreen(autoFullScreen); activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED; activity.onEnterPip = null; activeVideo = null }
                )
                return@Surface
            }
            editingPhoto?.let { photo ->
                PhotoEditorScreen(photo, bgColor, cardColor, textPrimary, textSecondary, accentColor, onChanged = { refreshPhotos(); editingPhoto = null; showPhotoViewer = false }, onBack = { editingPhoto = null })
                return@Surface
            }
            if (showPhotoViewer && viewerPhotos.isNotEmpty()) {
                PhotoViewerScreen(viewerPhotos, viewerStartIndex.coerceIn(0, viewerPhotos.lastIndex), activity, cardColor, textPrimary, textSecondary, accentColor, onEdit = { editingPhoto = it }, onChanged = { refreshPhotos(); showPhotoViewer = false }, onBack = { showPhotoViewer = false })
                return@Surface
            }
            if (showDuplicates) {
                DuplicateFinderScreen(photos, bgColor, cardColor, textPrimary, textSecondary, accentColor, onDeleted = { refreshPhotos() }, onBack = { showDuplicates = false })
                return@Surface
            }
            if (showSettings) {
                SettingsScreen(bgColor, cardColor, textPrimary, textSecondary, accentColor, accentSoft, userName, userEmail, themeMode, accentIndex, videoQuality, audioQuality, eqPreset, audioBoostPct, defaultSpeedIndex, autoFullScreen, gesturesEnabled, videos, audios,
                    onSignIn = { n, e -> userName = n; userEmail = e; prefs.edit().putString("user_name", n).putString("user_email", e).apply() },
                    onSignOut = { userName = ""; userEmail = ""; prefs.edit().remove("user_name").remove("user_email").apply() },
                    onThemeChange = { m -> themeMode = m; prefs.edit().putString("theme_mode", m).apply() },
                    onAccentChange = { i -> accentIndex = i; prefs.edit().putInt("accent_idx", i).apply() },
                    onVideoQualityChange = { q -> videoQuality = q; prefs.edit().putString("video_quality", q).apply() },
                    onAudioQualityChange = { q -> audioQuality = q; prefs.edit().putString("audio_quality", q).apply() },
                    onEqChange = { p -> eqPreset = p; prefs.edit().putString("eq_preset", p).apply() },
                    onBoostChange = { pct -> audioBoostPct = pct; prefs.edit().putInt("audio_boost_pct", pct).apply() },
                    onSpeedChange = { i -> defaultSpeedIndex = i; prefs.edit().putInt("default_speed_idx", i).apply() },
                    onAutoFullScreenChange = { e -> autoFullScreen = e; prefs.edit().putBoolean("auto_fullscreen", e).apply() },
                    onGesturesChange = { e -> gesturesEnabled = e; prefs.edit().putBoolean("gestures_enabled", e).apply() },
                    onClearHistory = { val ed = prefs.edit(); prefs.all.keys.filter { it.startsWith("pos_") }.forEach { ed.remove(it) }; ed.apply() },
                    onBack = { showSettings = false }
                )
                return@Surface
            }

            Scaffold(containerColor = bgColor, bottomBar = {
                NavigationBar(containerColor = cardColor) {
                    NavigationBarItem(selected = selectedTab == 0, onClick = { selectedTab = 0 }, icon = { Icon(Icons.Default.VideoLibrary, null) }, label = { Text("Videos") })
                    NavigationBarItem(selected = selectedTab == 1, onClick = { selectedTab = 1 }, icon = { Icon(Icons.Default.MusicNote, null) }, label = { Text("Music") })
                    NavigationBarItem(selected = selectedTab == 2, onClick = { selectedTab = 2 }, icon = { Icon(Icons.Default.PhotoLibrary, null) }, label = { Text("Gallery") })
                    NavigationBarItem(selected = selectedTab == 3, onClick = { selectedTab = 3 }, icon = { Icon(Icons.Default.PhoneAndroid, null) }, label = { Text("Dramas") })
                }
            }) { padding ->
                Column(modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
                    Spacer(Modifier.height(14.dp))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(when (selectedTab) { 1 -> "Music Library"; 2 -> "Gallery"; 3 -> "Short Dramas"; else -> "Local Videos" }, color = textPrimary, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                            if (userName.isNotBlank()) Text("Hi, $userName", color = accentColor, fontSize = 12.sp)
                        }
                        if (selectedTab == 2) IconButton(onClick = { showDuplicates = true }) { Icon(Icons.Default.FilterNone, "Duplicates", tint = accentColor) }
                        else IconButton(onClick = { showUrlDialog = true }) { Icon(Icons.Default.Link, "Play URL", tint = accentColor) }
                        IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Settings, "Settings", tint = textPrimary) }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(value = searchQuery, onValueChange = { searchQuery = it }, placeholder = { Text(when (selectedTab) { 1 -> "Search songs..."; 2 -> "Search photos or folders..."; else -> "Search videos..." }, color = textSecondary) },
                        leadingIcon = { Icon(Icons.Default.Search, null, tint = accentColor) }, singleLine = true, shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = cardColor, unfocusedContainerColor = cardColor, focusedBorderColor = accentColor, unfocusedBorderColor = Color.Transparent, focusedTextColor = textPrimary, unfocusedTextColor = textPrimary),
                        modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))

                    activeAudio?.let { track ->
                        Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(accentSoft).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.MusicNote, null, tint = accentColor)
                            Spacer(Modifier.width(10.dp))
                            Text(track.title, color = textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), fontSize = 14.sp)
                            IconButton(onClick = { audioPlayer?.let { mp -> if (mp.isPlaying) { mp.pause(); prefs.edit().putInt("pos_${track.id}", mp.currentPosition).apply(); isAudioPlaying = false } else { mp.start(); isAudioPlaying = true } } }) { Icon(if (isAudioPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = textPrimary) }
                            IconButton(onClick = { audioPlayer?.let { mp -> prefs.edit().putInt("pos_${track.id}", mp.currentPosition).apply(); mp.release() }; audioPlayer = null; activeAudio = null; isAudioPlaying = false }) { Icon(Icons.Default.Close, null, tint = textSecondary) }
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    if (!hasPermission) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Button(onClick = { launcher.launch(permissions) }, colors = ButtonDefaults.buttonColors(containerColor = accentColor)) { Text("Grant Media Permission") } }
                    } else if (selectedTab == 2) {
                        val folders = remember(photos) { photos.groupBy { it.bucketName.ifBlank { "Other" } }.toList().sortedByDescending { it.second.size } }
                        if (selectedFolder == null && searchQuery.isBlank()) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${folders.size} folders • ${photos.size} photos", color = textSecondary, fontSize = 12.sp)
                                TextButton(onClick = { showDuplicates = true }) { Icon(Icons.Default.AutoFixHigh, null, Modifier.size(16.dp), tint = accentColor); Spacer(Modifier.width(6.dp)); Text("Find Duplicates", color = accentColor, fontSize = 12.sp) }
                            }
                            if (folders.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No photo folders found", color = textSecondary) }
                            else LazyVerticalGrid(GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                                items(folders, key = { it.first }) { (name, list) ->
                                    Column(Modifier.clip(RoundedCornerShape(14.dp)).background(cardColor).clickable { selectedFolder = name }.padding(8.dp)) {
                                        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp))) { PhotoGridTile(list.first(), cardColor) { selectedFolder = name } }
                                        Spacer(Modifier.height(6.dp))
                                        Text(name, color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${list.size} photos", color = textSecondary, fontSize = 12.sp)
                                    }
                                }
                            }
                        } else {
                            val folderPhotos = photos.filter { p -> (selectedFolder == null || p.bucketName.ifBlank { "Other" } == selectedFolder) && (searchQuery.isBlank() || p.name.contains(searchQuery, true) || p.bucketName.contains(searchQuery, true)) }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                if (selectedFolder != null) IconButton(onClick = { selectedFolder = null }) { Icon(Icons.Default.ArrowBack, null, tint = textPrimary) }
                                Text(selectedFolder ?: "Search Results", color = textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Text("${folderPhotos.size}", color = textSecondary, fontSize = 12.sp)
                            }
                            if (folderPhotos.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No photos found", color = textSecondary) }
                            else LazyVerticalGrid(GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                                items(folderPhotos, key = { it.id }) { photo ->
                                    PhotoGridTile(photo, cardColor) {
                                        viewerPhotos = folderPhotos
                                        viewerStartIndex = folderPhotos.indexOfFirst { it.id == photo.id }.coerceAtLeast(0)
                                        showPhotoViewer = true
                                    }
                                }
                            }
                        }
                    } else {
                        val baseList = when (selectedTab) { 1 -> audios; 3 -> videos.filter { it.isPortrait }; else -> videos }
                        val filtered = baseList.filter { it.title.contains(searchQuery, true) }
                        if (filtered.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No items found", color = textSecondary) }
                        else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                            items(filtered, key = { "${it.isAudio}_${it.id}" }) { item ->
                                MediaCard(item, cardColor, textPrimary, textSecondary, accentColor, accentSoft, prefs.getInt("pos_${item.id}", 0)) {
                                    if (item.isAudio) playAudioItem(item) else { audioPlayer?.pause(); isAudioPlaying = false; activeVideo = item }
                                }
                            }
                        }
                    }
                }
            }

            if (showUrlDialog) {
                var urlInput by remember { mutableStateOf("") }
                AlertDialog(onDismissRequest = { showUrlDialog = false }, containerColor = cardColor, title = { Text("Play Video by URL", color = textPrimary) },
                    text = { OutlinedTextField(urlInput, { urlInput = it }, label = { Text("Video URL (http/https)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
                    confirmButton = { Button(onClick = { val c = urlInput.trim(); if (c.startsWith("http://") || c.startsWith("https://")) { audioPlayer?.pause(); isAudioPlaying = false; activeVideo = MediaItem(c.hashCode().toLong(), c.substringAfterLast('/').ifBlank { "Stream" }, Uri.parse(c), 0L, 0L, isUrl = true); showUrlDialog = false } }, colors = ButtonDefaults.buttonColors(containerColor = accentColor)) { Text("Play") } },
                    dismissButton = { TextButton(onClick = { showUrlDialog = false }) { Text("Cancel", color = textSecondary) } })
            }
        }
    }
}

@Composable
private fun PhotoGridTile(photo: PhotoItem, cardColor: Color, onClick: () -> Unit) {
    val context = LocalContext.current
    var thumb by remember(photo.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(photo.id) { thumb = withContext(Dispatchers.IO) { loadScaledBitmap(context, photo.uri, 320) } }
    Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(cardColor).clickable { onClick() }, contentAlignment = Alignment.Center) {
        val bmp = thumb
        if (bmp != null) Image(bmp.asImageBitmap(), photo.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(Icons.Default.Image, null, tint = Color.Gray)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoViewerScreen(photos: List<PhotoItem>, initialIndex: Int, activity: MainActivity, cardColor: Color, textPrimary: Color, textSecondary: Color, accentColor: Color, onEdit: (PhotoItem) -> Unit, onChanged: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = initialIndex) { photos.size }
    val currentPhoto = photos.getOrNull(pagerState.currentPage) ?: photos.first()
    var showChrome by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showFolderDialog by remember { mutableStateOf(false) }
    var pendingMove by remember { mutableStateOf(false) }
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { if (it.resultCode == Activity.RESULT_OK) { Toast.makeText(context, "Photo deleted", Toast.LENGTH_SHORT).show(); onChanged() } }
    DisposableEffect(Unit) { activity.setFullScreen(true); onDispose { } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val photo = photos[page]
            var fullBitmap by remember(photo.id) { mutableStateOf<Bitmap?>(null) }
            var scale by remember(photo.id) { mutableFloatStateOf(1f) }
            var ox by remember(photo.id) { mutableFloatStateOf(0f) }
            var oy by remember(photo.id) { mutableFloatStateOf(0f) }
            LaunchedEffect(photo.uri) { fullBitmap = withContext(Dispatchers.IO) { loadScaledBitmap(context, photo.uri, 2048) } }
            Box(Modifier.fillMaxSize()
                .pointerInput(photo.id) { detectTapGestures(onTap = { showChrome = !showChrome }, onDoubleTap = { if (scale > 1f) { scale = 1f; ox = 0f; oy = 0f } else scale = 2.5f }) }
                .pointerInput(photo.id) { detectTransformGestures { _, pan, zoom, _ -> val ns = (scale * zoom).coerceIn(1f, 5f); scale = ns; if (ns > 1f) { ox += pan.x; oy += pan.y } else { ox = 0f; oy = 0f } } },
                contentAlignment = Alignment.Center) {
                val bmp = fullBitmap
                if (bmp != null) Image(bmp.asImageBitmap(), photo.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = ox, translationY = oy))
                else CircularProgressIndicator(color = accentColor)
            }
        }
        if (showChrome) {
            Row(Modifier.fillMaxWidth().align(Alignment.TopCenter).background(Color.Black.copy(0.7f)).padding(horizontal = 6.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(currentPhoto.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                    Text("${pagerState.currentPage + 1} / ${photos.size}", color = Color.LightGray, fontSize = 11.sp)
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) { Icon(Icons.Default.MoreVert, null, tint = Color.White) }
                    DropdownMenu(menuExpanded, { menuExpanded = false }, modifier = Modifier.background(cardColor)) {
                        DropdownMenuItem({ Text("Edit / AI Enhance", color = textPrimary) }, { menuExpanded = false; onEdit(currentPhoto) }, leadingIcon = { Icon(Icons.Default.AutoFixHigh, null, tint = accentColor) })
                        DropdownMenuItem({ Text("Copy to folder", color = textPrimary) }, { menuExpanded = false; pendingMove = false; showFolderDialog = true }, leadingIcon = { Icon(Icons.Default.FileCopy, null, tint = textPrimary) })
                        DropdownMenuItem({ Text("Move to folder", color = textPrimary) }, { menuExpanded = false; pendingMove = true; showFolderDialog = true }, leadingIcon = { Icon(Icons.Default.DriveFileMove, null, tint = textPrimary) })
                        DropdownMenuItem({ Text("Delete", color = Color(0xFFFF5252)) }, {
                            menuExpanded = false
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) deleteLauncher.launch(IntentSenderRequest.Builder(MediaStore.createDeleteRequest(context.contentResolver, listOf(currentPhoto.uri)).intentSender).build())
                            else { context.contentResolver.delete(currentPhoto.uri, null, null); Toast.makeText(context, "Photo deleted", Toast.LENGTH_SHORT).show(); onChanged() }
                        }, leadingIcon = { Icon(Icons.Default.Delete, null, tint = Color(0xFFFF5252)) })
                    }
                }
            }
        }
    }
    if (showFolderDialog) {
        AlertDialog(onDismissRequest = { showFolderDialog = false }, containerColor = cardColor, title = { Text(if (pendingMove) "Move to..." else "Copy to...", color = textPrimary) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { GalleryFolders.forEach { f -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(0.25f)).clickable { showFolderDialog = false; scope.launch { val ok = withContext(Dispatchers.IO) { copyOrMovePhoto(context, currentPhoto, f, pendingMove) }; Toast.makeText(context, if (ok) "Done: $f" else "Failed", Toast.LENGTH_SHORT).show(); if (ok) onChanged() } }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Folder, null, tint = accentColor); Spacer(Modifier.width(10.dp)); Text(f, color = textPrimary) } } } },
            confirmButton = { TextButton(onClick = { showFolderDialog = false }) { Text("Cancel", color = textSecondary) } })
    }
}

@Composable
private fun PhotoEditorScreen(photo: PhotoItem, bgColor: Color, cardColor: Color, textPrimary: Color, textSecondary: Color, accentColor: Color, onChanged: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var baseBmp by remember { mutableStateOf<Bitmap?>(null) }
    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var saturation by remember { mutableFloatStateOf(1f) }
    var rotation by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(photo.uri) { baseBmp = withContext(Dispatchers.IO) { loadScaledBitmap(context, photo.uri, 1280) } }
    LaunchedEffect(baseBmp, brightness, contrast, saturation, rotation) { baseBmp?.let { s -> previewBmp = withContext(Dispatchers.Default) { applyBitmapAdjustments(s, brightness, contrast, saturation, rotation) } } }

    Column(Modifier.fillMaxSize().background(bgColor)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = textPrimary) }
            Text(photo.name, color = textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
            val b = previewBmp
            if (b != null) Image(b.asImageBitmap(), photo.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)))
            else CircularProgressIndicator(color = accentColor)
        }
        Column(Modifier.fillMaxWidth().background(cardColor).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { brightness = 14f; contrast = 1.18f; saturation = 1.25f }, colors = ButtonDefaults.buttonColors(containerColor = accentColor), modifier = Modifier.weight(1f)) { Text("AI Enhance", fontSize = 12.sp) }
                OutlinedButton(onClick = { rotation = (rotation + 90f) % 360f }, modifier = Modifier.weight(1f)) { Text("Rotate", fontSize = 12.sp) }
                Button(onClick = { val o = previewBmp ?: return@Button; scope.launch { val ok = withContext(Dispatchers.IO) { saveBitmapToGallery(context, o, "edited_${System.currentTimeMillis()}.jpg", "Pictures/Edited") }; Toast.makeText(context, if (ok) "Saved to Pictures/Edited" else "Save failed", Toast.LENGTH_SHORT).show(); if (ok) onChanged() } }, modifier = Modifier.weight(1f)) { Text("Save", fontSize = 12.sp) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Bright", color = textSecondary, fontSize = 11.sp, modifier = Modifier.width(50.dp)); Slider(brightness, { brightness = it }, valueRange = -60f..60f, modifier = Modifier.weight(1f)) }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Contrast", color = textSecondary, fontSize = 11.sp, modifier = Modifier.width(50.dp)); Slider(contrast, { contrast = it }, valueRange = 0.6f..1.8f, modifier = Modifier.weight(1f)) }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Color", color = textSecondary, fontSize = 11.sp, modifier = Modifier.width(50.dp)); Slider(saturation, { saturation = it }, valueRange = 0f..2f, modifier = Modifier.weight(1f)) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton({ brightness = 0f; contrast = 1f; saturation = 1f; rotation = 0f }) { Text("Reset", color = textSecondary, fontSize = 12.sp) }
                TextButton({ brightness = 0f; contrast = 1.25f; saturation = 0f }) { Text("B&W", color = textPrimary, fontSize = 12.sp) }
                TextButton({ brightness = 10f; contrast = 1.1f; saturation = 1.5f }) { Text("Vivid", color = accentColor, fontSize = 12.sp) }
                TextButton({ brightness = -10f; contrast = 1.35f; saturation = 0.85f }) { Text("Drama", color = textPrimary, fontSize = 12.sp) }
            }
        }
    }
}

@Composable
private fun DuplicateFinderScreen(photos: List<PhotoItem>, bgColor: Color, cardColor: Color, textPrimary: Color, textSecondary: Color, accentColor: Color, onDeleted: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    var scanning by remember { mutableStateOf(true) }
    var groups by remember { mutableStateOf<List<List<PhotoItem>>>(emptyList()) }
    val delLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { if (it.resultCode == Activity.RESULT_OK) { Toast.makeText(context, "Duplicates deleted", Toast.LENGTH_SHORT).show(); onDeleted(); onBack() } }
    LaunchedEffect(photos) { scanning = true; groups = withContext(Dispatchers.IO) { findExactDuplicates(context, photos) }; scanning = false }

    Column(Modifier.fillMaxSize().background(bgColor).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = textPrimary) }; Text("Duplicate Image Finder", color = textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(12.dp))
        when {
            scanning -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = accentColor) }
            groups.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No duplicates found!", color = textSecondary) }
            else -> {
                val extras = groups.flatMap { it.drop(1) }
                Button(onClick = { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) delLauncher.launch(IntentSenderRequest.Builder(MediaStore.createDeleteRequest(context.contentResolver, extras.map { it.uri }).intentSender).build()) else { extras.forEach { context.contentResolver.delete(it.uri, null, null) }; onDeleted(); onBack() } }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252)), modifier = Modifier.fillMaxWidth()) { Text("Delete ${extras.size} Extra Copies") }
                Spacer(Modifier.height(12.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(groups) { g -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardColor).padding(12.dp)) { Text("${g.size} copies • ${formatSize(g.first().sizeBytes)}", color = accentColor, fontSize = 13.sp, fontWeight = FontWeight.Bold); g.forEachIndexed { i, p -> Text("${if (i == 0) "Keep" else "Dup"}: ${p.bucketName}/${p.name}", color = if (i == 0) textPrimary else textSecondary, fontSize = 12.sp, maxLines = 1) } } }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(bgColor: Color, cardColor: Color, textPrimary: Color, textSecondary: Color, accentColor: Color, accentSoft: Color, userName: String, userEmail: String, themeMode: String, accentIndex: Int, videoQuality: String, audioQuality: String, eqPreset: String, audioBoostPct: Int, defaultSpeedIndex: Int, autoFullScreen: Boolean, gesturesEnabled: Boolean, videos: List<MediaItem>, audios: List<MediaItem>, onSignIn: (String, String) -> Unit, onSignOut: () -> Unit, onThemeChange: (String) -> Unit, onAccentChange: (Int) -> Unit, onVideoQualityChange: (String) -> Unit, onAudioQualityChange: (String) -> Unit, onEqChange: (String) -> Unit, onBoostChange: (Int) -> Unit, onSpeedChange: (Int) -> Unit, onAutoFullScreenChange: (Boolean) -> Unit, onGesturesChange: (Boolean) -> Unit, onClearHistory: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var showLogin by remember { mutableStateOf(false) }
    var cleared by remember { mutableStateOf(false) }
    var iconIdx by remember { mutableIntStateOf(ctx.getSharedPreferences("playback_prefs", Context.MODE_PRIVATE).getInt("app_icon_idx", 0).coerceIn(0, AppIconOptions.lastIndex)) }

    Column(Modifier.fillMaxSize().background(bgColor).verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = textPrimary) }; Text("Settings", color = textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(14.dp))
        SectionTitle("Account", accentColor)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cardColor).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(accentSoft), contentAlignment = Alignment.Center) { Icon(Icons.Default.Person, null, tint = accentColor) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { Text(userName.ifBlank { "Guest User" }, color = textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold); Text(userEmail.ifBlank { "Sign in with Gmail" }, color = textSecondary, fontSize = 12.sp) }
            if (userName.isBlank()) Button({ showLogin = true }, colors = ButtonDefaults.buttonColors(containerColor = accentColor)) { Text("Login") } else TextButton(onSignOut) { Text("Sign out", color = Color(0xFFFF6B6B)) }
        }
        Spacer(Modifier.height(16.dp))
        SectionTitle("Themes & App Icon", accentColor)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cardColor).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingRow("Theme Mode", themeMode, textPrimary, textSecondary, accentColor) { onThemeChange(ThemeModes[(ThemeModes.indexOf(themeMode) + 1) % ThemeModes.size]) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Accent Color", color = textPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { AccentChoices.forEachIndexed { i, pair -> Box(Modifier.size(28.dp).clip(CircleShape).background(pair.second).clickable { onAccentChange(i) }, contentAlignment = Alignment.Center) { if (i == accentIndex) Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(16.dp)) } } }
            }
            SettingRow("App Icon", AppIconOptions[iconIdx].first, textPrimary, textSecondary, accentColor) {
                val n = (iconIdx + 1) % AppIconOptions.size; iconIdx = n
                ctx.getSharedPreferences("playback_prefs", Context.MODE_PRIVATE).edit().putInt("app_icon_idx", n).apply()
                switchAppIcon(ctx, AppIconOptions[n].second)
            }
        }
        Spacer(Modifier.height(16.dp))
        SectionTitle("Quality & Audio", accentColor)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cardColor).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingRow("Video Quality", videoQuality, textPrimary, textSecondary, accentColor) { onVideoQualityChange(VideoQualities[(VideoQualities.indexOf(videoQuality) + 1) % VideoQualities.size]) }
            SettingRow("Music Quality", audioQuality, textPrimary, textSecondary, accentColor) { onAudioQualityChange(AudioQualities[(AudioQualities.indexOf(audioQuality) + 1) % AudioQualities.size]) }
            SettingRow("Equalizer", eqPreset, textPrimary, textSecondary, accentColor) { onEqChange(EqPresets[(EqPresets.indexOf(eqPreset) + 1) % EqPresets.size]) }
            Column { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Audio Boost", color = textPrimary, fontSize = 14.sp); Text("$audioBoostPct%", color = accentColor, fontWeight = FontWeight.Bold) }; Slider(audioBoostPct.toFloat(), { onBoostChange(it.roundToInt()) }, valueRange = 100f..200f) }
        }
        Spacer(Modifier.height(16.dp))
        SectionTitle("Playback", accentColor)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cardColor).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingRow("Default Speed", "${SpeedOptions[defaultSpeedIndex]}x", textPrimary, textSecondary, accentColor) { onSpeedChange((defaultSpeedIndex + 1) % SpeedOptions.size) }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Auto Full-Screen", color = textPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f)); Switch(autoFullScreen, onAutoFullScreenChange) }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Swipe Gestures", color = textPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f)); Switch(gesturesEnabled, onGesturesChange) }
        }
        Spacer(Modifier.height(16.dp))
        SectionTitle("Storage", accentColor)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cardColor).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Videos: ${videos.size} • ${formatSize(videos.sumOf { it.sizeBytes })}", color = textPrimary, fontSize = 14.sp)
            Text("Music: ${audios.size} • ${formatSize(audios.sumOf { it.sizeBytes })}", color = textSecondary, fontSize = 13.sp)
            Button({ onClearHistory(); cleared = true }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252))) { Text(if (cleared) "History Cleared" else "Clear Watch History") }
        }
        Spacer(Modifier.height(24.dp))
    }
    if (showLogin) {
        var n by remember { mutableStateOf("") }; var e by remember { mutableStateOf("") }
        AlertDialog({ showLogin = false }, containerColor = cardColor, title = { Text("Gmail Login", color = textPrimary) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { OutlinedTextField(n, { n = it }, label = { Text("Name") }, singleLine = true); OutlinedTextField(e, { e = it }, label = { Text("Gmail") }, singleLine = true) } },
            confirmButton = { Button({ if (n.isNotBlank()) { onSignIn(n.trim(), e.trim()); showLogin = false } }, colors = ButtonDefaults.buttonColors(containerColor = accentColor)) { Text("Login") } },
            dismissButton = { TextButton({ showLogin = false }) { Text("Cancel", color = textSecondary) } })
    }
}

@Composable private fun SectionTitle(t: String, c: Color) { Text(t, color = c, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp)) }
@Composable private fun SettingRow(t: String, v: String, p: Color, s: Color, a: Color, onClick: () -> Unit) { Row(Modifier.fillMaxWidth().clickable { onClick() }, verticalAlignment = Alignment.CenterVertically) { Text(t, color = p, fontSize = 14.sp, modifier = Modifier.weight(1f)); Text(v, color = a, fontSize = 14.sp, fontWeight = FontWeight.Bold); Icon(Icons.Default.ChevronRight, null, tint = s) } }

@Composable
fun MediaCard(item: MediaItem, cardColor: Color, textPrimary: Color, textSecondary: Color, accentColor: Color, accentSoft: Color, resumePosMs: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cardColor).clickable { onClick() }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(accentSoft), contentAlignment = Alignment.Center) { Icon(if (item.isAudio) Icons.Default.MusicNote else Icons.Default.PlayArrow, null, tint = accentColor, modifier = Modifier.size(28.dp)) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, color = textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${formatDuration(item.durationMs)} • ${formatSize(item.sizeBytes)}${if (resumePosMs > 3000) " • Resume ${formatDuration(resumePosMs.toLong())}" else ""}", color = if (resumePosMs > 3000) accentColor else textSecondary, fontSize = 12.sp)
        }
    }
}

@Composable
fun VideoPlayerScreen(video: MediaItem, activity: MainActivity, prefs: SharedPreferences, accentColor: Color, initialSpeedIndex: Int, initialFullScreen: Boolean, gesturesEnabled: Boolean, eqPreset: String, audioBoostPct: Int, onSwitchToAudioOnly: (MediaItem) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val am = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVol = remember { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var scale by remember { mutableFloatStateOf(1f) }
    var ox by remember { mutableFloatStateOf(0f) }
    var oy by remember { mutableFloatStateOf(0f) }
    var showCtrl by remember { mutableStateOf(true) }
    var speedIdx by remember { mutableIntStateOf(initialSpeedIndex) }
    var sleepMin by remember { mutableIntStateOf(0) }
    var isLand by remember { mutableStateOf(!video.isPortrait) }
    var locked by remember { mutableStateOf(false) }
    var isFs by remember { mutableStateOf(initialFullScreen) }
    var scaleIdx by remember { mutableIntStateOf(0) }
    var aspectIdx by remember { mutableIntStateOf(0) }
    var pA by remember { mutableStateOf<Int?>(null) }
    var pB by remember { mutableStateOf<Int?>(null) }
    var vvRef by remember { mutableStateOf<VideoView?>(null) }
    var mpRef by remember { mutableStateOf<MediaPlayer?>(null) }
    var overlay by remember { mutableStateOf<String?>(null) }
    var br by remember { val i = activity.window.attributes.screenBrightness; mutableFloatStateOf(if (i >= 0f) i else 0.5f) }
    var vol by remember { mutableFloatStateOf(am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var startPos by remember { mutableIntStateOf(0) }
    var seeking by remember { mutableStateOf(false) }

    DisposableEffect(video.id) {
        activity.setFullScreen(initialFullScreen)
        activity.onEnterPip = { activity.enterPipMode(video.isPortrait) }
        onDispose { vvRef?.let { prefs.edit().putInt("pos_${video.id}", it.currentPosition).apply() }; activity.window.attributes = activity.window.attributes.apply { screenBrightness = -1f }; activity.onEnterPip = null }
    }
    LaunchedEffect(pA, pB) { while (pA != null && pB != null && pB!! > pA!!) { vvRef?.let { if (it.isPlaying && it.currentPosition >= pB!!) it.seekTo(pA!!) }; delay(300) } }
    LaunchedEffect(sleepMin) { if (sleepMin > 0) { delay(sleepMin * 60_000L); vvRef?.pause(); sleepMin = 0 } }

    Box(Modifier.fillMaxSize().background(Color.Black)
        .pointerInput(Unit) { detectTapGestures(onTap = { showCtrl = !showCtrl }, onDoubleTap = { vvRef?.let { if (it.isPlaying) { it.pause(); overlay = "Paused" } else { it.start(); overlay = "Playing" } } }) }
        .pointerInput(gesturesEnabled) {
            if (!gesturesEnabled) return@pointerInput
            detectDragGestures(
                onDragStart = { dragX = 0f; seeking = false; startPos = vvRef?.currentPosition ?: 0 },
                onDragEnd = { if (seeking) vvRef?.let { it.seekTo((startPos + (dragX * 150f).roundToInt()).coerceIn(0, it.duration.coerceAtLeast(0))) }; seeking = false; overlay = null },
                onDragCancel = { seeking = false; overlay = null },
                onDrag = { ch, d ->
                    if (scale > 1.05f) return@detectDragGestures
                    ch.consume()
                    if (seeking || abs(d.x) > abs(d.y) * 1.2f) { seeking = true; dragX += d.x; val sec = (dragX * 0.15f).roundToInt(); overlay = "${if (sec >= 0) "+" else ""}${sec}s" }
                    else {
                        val delta = -d.y / (size.height * 0.65f)
                        if (ch.position.x < size.width / 2f) { br = (br + delta).coerceIn(0.05f, 1f); activity.window.attributes = activity.window.attributes.apply { screenBrightness = br }; overlay = "Brightness ${(br * 100).roundToInt()}%" }
                        else { vol = (vol + delta).coerceIn(0f, 1f); am.setStreamVolume(AudioManager.STREAM_MUSIC, (vol * maxVol).roundToInt(), 0); overlay = "Volume ${(vol * 100).roundToInt()}%" }
                    }
                }
            )
        }
        .pointerInput(Unit) { detectTransformGestures { _, pan, zoom, _ -> if (zoom != 1f || scale > 1f) { val ns = (scale * zoom).coerceIn(1f, 3f); scale = ns; if (ns > 1f) { ox += pan.x; oy += pan.y } else { ox = 0f; oy = 0f } } } },
        contentAlignment = Alignment.Center) {
        val sx = when (ScaleModes[scaleIdx]) { "Fill", "Crop" -> 1.32f; "Stretch" -> 1.45f; else -> 1f }
        val sy = when (ScaleModes[scaleIdx]) { "Crop" -> 1.32f; else -> 1f }
        val rm = when (AspectRatios[aspectIdx]) { "16:9" -> Modifier.fillMaxWidth().aspectRatio(16f / 9f); "4:3" -> Modifier.fillMaxWidth().aspectRatio(4f / 3f); else -> Modifier.fillMaxSize() }
        AndroidView({ ctx -> VideoView(ctx).apply { vvRef = this; setMediaController(MediaController(ctx).apply { setAnchorView(this@apply) }); setVideoURI(video.uri); setOnPreparedListener { mp -> mpRef = mp; val sp = prefs.getInt("pos_${video.id}", 0); if (sp > 0 && sp < mp.duration - 2000) seekTo(sp); if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) mp.playbackParams = PlaybackParams().setSpeed(SpeedOptions[speedIdx]); applyAudioEffects(mp.audioSessionId, eqPreset, audioBoostPct); start() }; setOnCompletionListener { prefs.edit().putInt("pos_${video.id}", 0).apply() } } },
            modifier = rm.graphicsLayer(scaleX = scale * sx, scaleY = scale * sy, translationX = ox, translationY = oy))
        overlay?.let { Box(Modifier.align(Alignment.Center).clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(0.78f)).padding(20.dp, 12.dp)) { Text(it, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) } }
        if (showCtrl) Column(Modifier.fillMaxWidth().align(Alignment.TopCenter).background(Color.Black.copy(0.68f)).padding(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
                Text(video.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), fontSize = 14.sp)
                TextButton({ speedIdx = (speedIdx + 1) % SpeedOptions.size; if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) mpRef?.playbackParams = PlaybackParams().setSpeed(SpeedOptions[speedIdx]) }) { Text("${SpeedOptions[speedIdx]}x", color = accentColor, fontWeight = FontWeight.Bold) }
                IconButton({ isFs = !isFs; activity.setFullScreen(isFs) }) { Icon(if (isFs) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, null, tint = Color.White) }
                IconButton({ activity.enterPipMode(video.isPortrait) }) { Icon(Icons.Default.PictureInPictureAlt, null, tint = Color.White) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton({ scaleIdx = (scaleIdx + 1) % ScaleModes.size }) { Text(ScaleModes[scaleIdx], color = Color.White, fontSize = 12.sp) }
                TextButton({ aspectIdx = (aspectIdx + 1) % AspectRatios.size }) { Text(AspectRatios[aspectIdx], color = Color.White, fontSize = 12.sp) }
                TextButton({ val p = vvRef?.currentPosition ?: 0; when { pA == null -> { pA = p; overlay = "A set" }; pB == null -> { pB = p; overlay = "A-B ON" }; else -> { pA = null; pB = null; overlay = "Cleared" } } }) { Text(if (pA != null && pB != null) "A-B ON" else if (pA != null) "Set B" else "A-B", color = if (pA != null) accentColor else Color.White, fontSize = 12.sp) }
                IconButton({ if (!locked) { isLand = !isLand; activity.requestedOrientation = if (isLand) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT } }) { Icon(Icons.Default.ScreenRotation, null, tint = Color.White) }
                IconButton({ locked = !locked; activity.requestedOrientation = if (locked) ActivityInfo.SCREEN_ORIENTATION_LOCKED else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }) { Icon(if (locked) Icons.Default.Lock else Icons.Default.LockOpen, null, tint = if (locked) accentColor else Color.White) }
                if (!video.isUrl) IconButton({ onSwitchToAudioOnly(video) }) { Icon(Icons.Default.Headphones, null, tint = accentColor) }
            }
        }
    }
}

private fun switchAppIcon(context: Context, targetAlias: String) {
    try {
        val pm = context.packageManager; val pkg = context.packageName
