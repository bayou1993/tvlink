package com.tvtools.app.ui.music

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tvtools.app.R
import com.tvtools.app.data.MusicItem
import com.tvtools.app.data.MusicPlaybackIssue
import com.tvtools.app.data.PlaybackState
import com.tvtools.app.data.matchesPlaybackTitle
import com.tvtools.app.ui.common.LoadingRow
import com.tvtools.app.ui.common.PlaybackBar
import com.tvtools.app.ui.common.formatBytes
import com.tvtools.app.ui.common.formatDuration
import com.tvtools.app.ui.theme.LocalReducedMotion

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MusicScreen(
    onBack: () -> Unit,
    viewModel: MusicViewModel = viewModel(),
) {
    val ui by viewModel.ui.collectAsState()
    val playback = ui.playback
    val visibleItems = remember(ui.items, ui.query, ui.sort) { ui.visibleItems }
    val playingPath = playback.nowPlaying?.let { media ->
        playback.current?.takeIf { it.matchesPlaybackTitle(media.title) }?.path
            ?: ui.items.filter { it.matchesPlaybackTitle(media.title) }.singleOrNull()?.path
    }
    val snackbar = remember { SnackbarHostState() }
    var deleteTarget by remember { mutableStateOf<MusicItem?>(null) }
    var showQueue by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) { viewModel.refreshPlayback() }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> if (uris.isNotEmpty()) viewModel.upload(uris) }
    val openPicker = { if (!ui.busy && !ui.reconnecting) picker.launch(arrayOf("audio/*")) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.music), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = { showQueue = true }) {
                        BadgedBox(
                            badge = {
                                if (playback.queue.isNotEmpty()) {
                                    Badge { Text("${playback.queue.size}") }
                                }
                            },
                        ) {
                            Icon(Icons.Default.QueueMusic, stringResource(R.string.queue))
                        }
                    }
                    IconButton(onClick = viewModel::scan, enabled = ui.connected && !ui.busy) {
                        Icon(Icons.Default.Refresh, stringResource(R.string.rescan))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        floatingActionButton = {
            if (!ui.busy && !ui.reconnecting) ExtendedFloatingActionButton(
                onClick = openPicker,
                icon = { Icon(Icons.Default.Upload, null) },
                text = { Text(stringResource(R.string.upload)) },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        },
        bottomBar = {
            if (ui.connected && playback.active && playback.title.isNotBlank()) {
                PlaybackBar(
                    state = playback,
                    onPlayPause = viewModel::playPause,
                    onPrevious = viewModel::previous,
                    onNext = viewModel::next,
                    onOpen = { showQueue = true },
                    onClose = viewModel::stopPlayback,
                    modifier = Modifier.navigationBarsPadding(),
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
        ) {
            item {
                MusicHero(
                    trackCount = ui.items.size,
                    totalBytes = ui.totalBytes,
                    canShuffle = ui.connected && visibleItems.isNotEmpty(),
                    onShuffle = viewModel::shuffle,
                )

                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = ui.query,
                    onValueChange = viewModel::setQuery,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.search_your_tv_music)) },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (ui.query.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setQuery("") }) {
                                Icon(Icons.Default.Close, stringResource(R.string.clear_search))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                )

                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MusicSort.entries.forEach { sort ->
                        FilterChip(
                            selected = ui.sort == sort,
                            onClick = { viewModel.setSort(sort) },
                            label = { Text(stringResource(sort.labelRes)) },
                        )
                    }
                }
                if (ui.query.isNotBlank()) {
                    Text(
                        stringResource(R.string.music_track_filter_count, visibleItems.size, ui.items.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
            }

            when {
                ui.reconnecting -> MusicLoading(stringResource(R.string.music_reconnecting))
                ui.uploadProgress != null -> ui.uploadProgress?.let { UploadProgressCard(it) }
                ui.busyLabel != null -> ui.busyLabel?.let { MusicLoading(it) }
                ui.busy -> MusicLoading(stringResource(R.string.uploading_music))
            }
            ui.uploadSummary?.let {
                UploadSummaryCard(it, viewModel::retryUpload, viewModel::dismissUploadSummary)
            }

            if (!ui.connected && !ui.reconnecting && ui.uploadSummary?.connectionLost != true) {
                MusicStatus(stringResource(R.string.music_connection_lost), stringResource(R.string.retry), viewModel::reconnect)
            } else if (ui.scanFailed && ui.connected) {
                MusicStatus(stringResource(R.string.music_scan_error), stringResource(R.string.retry), viewModel::scan)
            }
            if (ui.connected) {
                when (playback.issue) {
                    MusicPlaybackIssue.OPEN -> MusicStatus(stringResource(R.string.music_play_error))
                    MusicPlaybackIssue.CONNECTION -> MusicStatus(stringResource(R.string.music_connection_lost))
                    null -> Unit
                }
            }

            if (ui.scanningMore && ui.items.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                ) {
                    if (!LocalReducedMotion.current) LinearProgressIndicator(
                        modifier = Modifier.width(96.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        stringResource(R.string.checking_downloads_for_more_music),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            }

            when {
                ui.loading -> item { MusicLoading(stringResource(R.string.scanning_the_tv_for_music)) }
                ui.items.isEmpty() && ui.scanningMore -> item { MusicLoading(stringResource(R.string.scanning_sdcard_music_and_downloads)) }
                ui.items.isEmpty() && ui.connected && !ui.scanFailed && !ui.busy -> item { EmptyMusic(onUpload = openPicker) }
                ui.items.isEmpty() -> Unit
                visibleItems.isEmpty() -> item { Column(
                    Modifier.fillMaxWidth().padding(vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        Icons.Default.Search, null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.no_track_matches, ui.query), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.try_a_title_folder_or_file_name),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } }
                else -> items(visibleItems, key = { it.path }) { item ->
                        TrackRow(
                            item = item,
                            status = trackStatus(item, playback, playingPath),
                            selected = ui.selectedPath == item.path,
                            enabled = ui.connected,
                            canManage = ui.connected && !ui.busy,
                            onPlay = { viewModel.playOnTv(item) },
                            onToggle = viewModel::playPause,
                            onPlayNext = { viewModel.playNext(item) },
                            onAddToQueue = { viewModel.addToQueue(item) },
                            onDownload = { viewModel.download(item) },
                            onDelete = { deleteTarget = item },
                        )
                        Spacer(Modifier.height(8.dp))
                }
            }
            item { Spacer(Modifier.height(96.dp)) }
        }
    }

    if (showQueue) {
        QueueSheet(
            playback = playback,
            playingPath = playingPath,
            canPlay = ui.connected,
            onPlay = { path ->
                viewModel.playQueueItem(path)
                showQueue = false
            },
            onRemove = viewModel::removeFromQueue,
            onClear = viewModel::clearQueue,
            onDismiss = { showQueue = false },
        )
    }

    deleteTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.delete_from_the_tv)) },
            text = { Text(stringResource(R.string.delete_track_details, item.title, item.path)) },
            confirmButton = {
                Button(onClick = {
                    viewModel.delete(item)
                    deleteTarget = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun MusicHero(trackCount: Int, totalBytes: Long, canShuffle: Boolean, onShuffle: () -> Unit) {
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.tertiaryContainer,
                        )
                    )
                )
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(58.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.MusicNote, null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.music_on_your_tv),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        if (trackCount == 0) stringResource(R.string.nothing_found_yet)
                        else stringResource(R.string.music_track_summary, trackCount, formatBytes(totalBytes)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                    )
                }
                if (canShuffle) {
                    IconButton(onClick = onShuffle) {
                        Icon(Icons.Default.Shuffle, stringResource(R.string.shuffle), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
        }
    }
}

@Composable
private fun UploadProgressCard(progress: MusicUploadProgress) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.music_upload_named, progress.name), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.upload_progress, progress.item, progress.total), style = MaterialTheme.typography.bodySmall)
        val fraction = progress.fraction
        if (fraction == null) {
            Text(stringResource(R.string.music_reading_source))
            if (!LocalReducedMotion.current) LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun UploadSummaryCard(summary: MusicUploadSummary, onRetry: () -> Unit, onDismiss: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.tracks_uploaded, summary.uploaded, summary.total), style = MaterialTheme.typography.titleSmall)
            if (summary.readFailures > 0) Text(stringResource(R.string.music_read_error))
            if (summary.transferFailures > 0) Text(stringResource(R.string.music_send_error))
            if (summary.connectionLost) Text(stringResource(R.string.music_connection_lost))
            if (summary.uploaded < summary.total) TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        }
    }
}

@Composable
private fun MusicStatus(message: String, actionLabel: String? = null, onAction: () -> Unit = {}) {
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(message)
            if (actionLabel != null) TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

private fun trackStatus(item: MusicItem, playback: PlaybackState, playingPath: String?): Int? {
    val playing = playback.nowPlaying?.takeIf { item.path == playingPath }
    return when {
        playback.openingPath == item.path -> R.string.music_opening_track
        playing?.isPlaying == true -> R.string.playing
        playing != null -> R.string.paused
        playback.current?.path == item.path -> R.string.music_opened_on_tv
        playback.queue.any { it.path == item.path } -> R.string.music_track_queued
        else -> null
    }
}

@Composable
private fun MusicLoading(message: String) {
    if (LocalReducedMotion.current) {
        Text(message, Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
    } else {
        LoadingRow(message)
    }
}

@Composable
private fun TrackRow(
    item: MusicItem,
    status: Int?,
    selected: Boolean,
    enabled: Boolean,
    canManage: Boolean,
    onPlay: () -> Unit,
    onToggle: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val color = if (selected || status == R.string.playing) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)
    val animatedColor by animateColorAsState(color, tween(if (LocalReducedMotion.current) 0 else 180), label = "Track selection")
    Card(
        onClick = onPlay,
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = animatedColor),
        modifier = Modifier.fillMaxWidth().semantics { this.selected = selected },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrackCover(item, 52)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildString {
                        if (item.artist.isNotBlank()) append(item.artist)
                        if (item.album.isNotBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(item.album)
                        }
                        if (item.durationMs > 0) {
                            if (isNotEmpty()) append(" · ")
                            append(formatDuration(item.durationMs))
                        }
                        if (isEmpty()) {
                            if (item.extension.isNotBlank()) append(item.extension.uppercase())
                            if (item.size > 0) {
                                if (isNotEmpty()) append(" · ")
                                append(formatBytes(item.size))
                            }
                            if (item.folder.isNotBlank()) {
                                if (isNotEmpty()) append(" · ")
                                append(item.folder)
                            }
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val indicator = status ?: R.string.music_track_selected.takeIf { selected }
                if (indicator != null) Text(stringResource(indicator), style = MaterialTheme.typography.labelSmall)
            }
            val control = when (status) {
                R.string.playing -> R.string.pause
                R.string.paused -> R.string.play
                else -> R.string.play_on_tv
            }
            FilledIconButton(onClick = if (control == R.string.play_on_tv) onPlay else onToggle, enabled = enabled) {
                Icon(if (control == R.string.pause) Icons.Default.Pause else Icons.Default.PlayArrow, stringResource(control))
            }
            Box {
                IconButton(onClick = { menuOpen = true }, enabled = enabled) {
                    Icon(Icons.Default.MoreVert, stringResource(R.string.more))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.play_on_tv)) },
                        leadingIcon = { Icon(Icons.Default.PlayArrow, null) },
                        onClick = { menuOpen = false; onPlay() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.play_next)) },
                        leadingIcon = { Icon(Icons.Default.PlaylistPlay, null) },
                        onClick = { menuOpen = false; onPlayNext() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.add_to_queue)) },
                        leadingIcon = { Icon(Icons.Default.PlaylistAdd, null) },
                        onClick = { menuOpen = false; onAddToQueue() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.download_to_phone)) },
                        enabled = canManage,
                        leadingIcon = { Icon(Icons.Default.Download, null) },
                        onClick = { menuOpen = false; onDownload() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.delete_from_tv)) },
                        enabled = canManage,
                        leadingIcon = { Icon(Icons.Default.Delete, null) },
                        onClick = { menuOpen = false; onDelete() },
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackCover(item: MusicItem, size: Int) {
    val scheme = MaterialTheme.colorScheme
    val palettes = listOf(
        scheme.primaryContainer to scheme.tertiaryContainer,
        scheme.secondaryContainer to scheme.primaryContainer,
        scheme.tertiaryContainer to scheme.secondaryContainer,
    )
    val pair = palettes[Math.floorMod(item.path.hashCode(), palettes.size)]
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size / 4).dp))
            .background(Brush.linearGradient(listOf(pair.first, pair.second))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            item.title.take(1).uppercase(),
            color = scheme.onPrimaryContainer,
            fontWeight = FontWeight.Bold,
            fontSize = (size / 3).sp,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(
    playback: PlaybackState,
    playingPath: String?,
    canPlay: Boolean,
    onPlay: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val queue = playback.queue
    val reducedMotion = LocalReducedMotion.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .heightIn(max = 560.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.queue),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (queue.isEmpty()) stringResource(R.string.nothing_queued)
                        else stringResource(R.string.music_queue_summary, queue.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onClear, enabled = queue.isNotEmpty()) {
                    Text(stringResource(R.string.clear))
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f))
            if (queue.isEmpty()) {
                Text(
                    stringResource(R.string.open_the_menu_on_any_track_and),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 28.dp),
                )
            } else {
                LazyColumn(Modifier.fillMaxWidth()) {
                    itemsIndexed(queue, key = { _, item -> item.path }) { index, item ->
                        val status = trackStatus(item, playback, playingPath)
                        val current = playback.current?.path == item.path || playback.openingPath == item.path
                        Row(
                            modifier = (if (reducedMotion) Modifier else Modifier.animateItem())
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (current) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    else androidx.compose.ui.graphics.Color.Transparent
                                )
                                .clickable(enabled = canPlay) { onPlay(item.path) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${index + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(22.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    item.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    status?.let { stringResource(it) }
                                        ?: item.artist.ifBlank { item.folder.ifBlank { formatBytes(item.size) } },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { onRemove(item.path) }) {
                                Icon(Icons.Default.Close, stringResource(R.string.remove_from_queue))
                            }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable
private fun EmptyMusic(onUpload: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(84.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Default.MusicNote, null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(stringResource(R.string.no_music_on_the_tv_yet), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.tracks_in_sdcard_music_and_sdcard_download),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        Button(onClick = onUpload) {
            Icon(Icons.Default.Upload, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.upload_music))
        }
    }
}
