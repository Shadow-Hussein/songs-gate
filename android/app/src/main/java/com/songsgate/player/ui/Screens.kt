package com.songsgate.player.ui

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistRemove
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.songsgate.player.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.songsgate.player.SongsGateApp
import com.songsgate.player.data.PlaylistSort
import com.songsgate.player.data.SongFilter
import com.songsgate.player.data.SortBy
import com.songsgate.player.data.TrackRow
import com.songsgate.player.player.NowPlaying
import com.songsgate.player.player.PlayerController
import com.songsgate.player.player.QueueItem
import com.songsgate.player.sync.FoundHub
import com.songsgate.player.sync.SyncClient
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private data class Tab(val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("Library", Icons.Filled.LibraryMusic),
    Tab("Playlists", Icons.AutoMirrored.Filled.QueueMusic),
    Tab("YouTube", Icons.Filled.Download),
    Tab("Sync & settings", Icons.Filled.Sync),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(app: SongsGateApp, sharedUrl: MutableState<String?>) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var openPlaylist by rememberSaveable { mutableStateOf<String?>(null) }
    var nowPlayingOpen by remember { mutableStateOf(false) }
    val np by app.player.state.collectAsStateWithLifecycle()
    val allTracks by app.library.tracks.collectAsStateWithLifecycle()
    val byId = remember(allTracks) { allTracks.associateBy { it.track.id } }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(sharedUrl.value) { if (sharedUrl.value != null) tab = 2 }
    // Closed (Clear all, or the notification swiped away): nothing left to show. Playing something
    // else leaves nothing to undo.
    LaunchedEffect(np.trackId) {
        if (np.trackId == null) nowPlayingOpen = false else snackbar.currentSnackbarData?.dismiss()
    }
    BackHandler(enabled = tab == 1 && openPlaylist != null) { openPlaylist = null }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Column {
                if (np.trackId != null) MiniPlayer(np, app.player, byId[np.trackId]) { nowPlayingOpen = true }
                NavigationBar {
                    tabs.forEachIndexed { i, t ->
                        NavigationBarItem(
                            selected = tab == i,
                            onClick = { if (tab == i && i == 1) openPlaylist = null; tab = i },
                            icon = { Icon(t.icon, contentDescription = null) },
                            // One line, shrunk to fit: with a large font size "Sync & settings"
                            // wrapped onto two lines and pushed its icon out of line.
                            label = {
                                Text(
                                    t.label, maxLines = 1, softWrap = false,
                                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = LocalTextStyle.current.fontSize),
                                )
                            },
                        )
                    }
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Wordmark(Modifier.padding(start = 16.dp, top = 2.dp, bottom = 6.dp).height(30.dp))
            Box(Modifier.weight(1f)) {
                when (tab) {
                    0 -> LibraryScreen(app, np)
                    1 -> openPlaylist?.let { PlaylistScreen(app, np, it) { openPlaylist = null } }
                        ?: PlaylistsScreen(app) { openPlaylist = it }
                    2 -> YouTubeScreen(app, sharedUrl)
                    else -> SyncScreen(app)
                }
            }
        }
    }
    if (nowPlayingOpen) {
        ModalBottomSheet(
            onDismissRequest = { nowPlayingOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            NowPlayingSheet(np, app.player, byId) {
                nowPlayingOpen = false
                app.player.clearAll()
                scope.launch {
                    val r = snackbar.showSnackbar(
                        "Cleared the queue and the playing song", actionLabel = "Undo", duration = SnackbarDuration.Long,
                    )
                    if (r == SnackbarResult.ActionPerformed) app.player.undoClear()
                }
            }
        }
    }
}

// ---------- shared pieces ----------

/** The theme's wordmark, for the top of the app and the About card. */
@Composable
internal fun Wordmark(modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.isDark
    Image(
        painterResource(if (dark) R.drawable.wordmark_dark else R.drawable.wordmark_light), "Songs;Gate",
        modifier.aspectRatio(680f / 119f), contentScale = ContentScale.Fit,
    )
}

@Composable
internal fun Header(
    title: String,
    back: (() -> Unit)? = null,
    subtitle: String? = null,
    // The buttons on their own line under the title, so a long name (a playlist's) still shows.
    stacked: Boolean = false,
    actions: @Composable () -> Unit = {},
) {
    if (stacked) {
        Column(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp)) {
            Row(Modifier.padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (back != null) IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    subtitle.orEmpty(), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                actions()
            }
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().padding(start = if (back == null) 16.dp else 4.dp, end = 4.dp, top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (back != null) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        actions()
    }
}

/** The main button of a list's header, filled with ink as on the PC. */
@Composable
internal fun PlayAllButton(enabled: Boolean, onClick: () -> Unit) {
    FilledIconButton(
        onClick = onClick, enabled = enabled, modifier = Modifier.size(40.dp),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.onSurface, contentColor = MaterialTheme.colorScheme.surface,
        ),
    ) { Icon(Icons.Filled.PlayArrow, "Play all") }
}

/** A short note where a list has nothing to show, such as "No matches." */
@Composable
internal fun Empty(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    }
}

/** An empty list: the logo's mark and brush line, and what to do. */
@Composable
internal fun EmptyState(title: String, text: String) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Mark(76.dp)
        Spacer(Modifier.height(8.dp))
        BrushLine(150.dp)
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
    }
}

/** Opens a list's filter; tinted while the filter hides songs. */
@Composable
internal fun FilterButton(active: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            Icons.Filled.FilterList, if (active) "Filter (on)" else "Filter",
            tint = if (active) MaterialTheme.colorScheme.primary else androidx.compose.material3.LocalContentColor.current,
        )
    }
}

fun fmtMs(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

internal fun toast(ctx: android.content.Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

/** Queues songs after the current one (`next`) or at the end, and says so. */
private fun queueSongs(ctx: android.content.Context, app: SongsGateApp, rows: List<TrackRow>, next: Boolean) {
    val n = app.player.enqueue(rows, next)
    val what = if (n == 1 && rows.size == 1) "\"${rows[0].track.title}\"" else if (n == 1) "1 song" else "$n songs"
    toast(
        ctx,
        when {
            n == 0 -> if (rows.size == 1) "This song isn't on this phone yet" else "None of these songs are on this phone yet"
            next -> "$what will play next"
            else -> "Added $what to the queue"
        },
    )
}

/** The "Play next" and "Add to queue" entries of a song's menu. */
@Composable
private fun QueueMenuItems(onQueue: (next: Boolean) -> Unit) {
    DropdownMenuItem(text = { Text("Play next") }, onClick = { onQueue(true) })
    DropdownMenuItem(text = { Text("Add to queue") }, onClick = { onQueue(false) })
}

/** A selection bar button with "Play next" and "Add to queue". */
@Composable
private fun QueueButton(onQueue: (next: Boolean) -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menuOpen = true }) { Icon(Icons.AutoMirrored.Filled.PlaylistPlay, "Queue selected") }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            QueueMenuItems { menuOpen = false; onQueue(it) }
        }
    }
}

/**
 * One song. Long-press starts selecting; while selecting, a tap toggles the row instead of
 * playing it (so songs still waiting for sync can be selected too).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRowItem(
    row: TrackRow,
    playing: Boolean,
    onClick: () -> Unit,
    selecting: Boolean = false,
    checked: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    handle: Boolean = false,
    dragging: Boolean = false,
    modifier: Modifier = Modifier,
    menu: @Composable (close: () -> Unit) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val missing = row.path == null
    ListItem(
        modifier = modifier.then(if (dragging) Modifier.shadow(8.dp) else Modifier).combinedClickable(
            onClick = { if (selecting || !missing) onClick() },
            onLongClick = onLongClick,
            onLongClickLabel = "Select",
        ),
        leadingContent = {
            if (selecting) {
                Checkbox(checked = checked, onCheckedChange = null)
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                // Dragging is handled by the list (RowDrag), which knows where the handle is.
                if (handle) {
                    Icon(
                        Icons.Filled.DragHandle, "Drag to reorder",
                        tint = if (dragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Box(contentAlignment = Alignment.Center) {
                    TrackThumb(row, 44.dp)
                    if (playing) {
                        Box(
                            Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.5f)),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Filled.GraphicEq, "Playing", tint = MaterialTheme.colorScheme.primary) }
                    }
                }
            }
        },
        headlineContent = {
            Text(
                row.track.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = when {
                    playing -> MaterialTheme.colorScheme.primary
                    missing -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
        },
        supportingContent = {
            val sub = if (missing) "Waiting for sync" else listOf(row.track.artist, row.track.album)
                .filter { it.isNotBlank() }.joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (row.track.durationMs > 0) Text(fmtMs(row.track.durationMs), style = MaterialTheme.typography.bodySmall)
                if (!selecting) {
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "More") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) { menu { menuOpen = false } }
                    }
                }
            }
        },
        colors = ListItemDefaults.colors(
            containerColor = if (dragging) MaterialTheme.colorScheme.surfaceContainerHigh
            else if (checked) MaterialTheme.colorScheme.secondaryContainer
            else androidx.compose.ui.graphics.Color.Transparent,
        ),
    )
}

/**
 * Dragging a playlist row by its handle, as on YouTube: the row follows the finger, the rows it
 * passes make room, and the list scrolls when the row is held near its top or bottom edge. The
 * gesture sits on the list, not the row, so it keeps going when the row scrolls out of view.
 */
private class RowDrag(private val list: LazyListState) {
    /** The row being dragged, or -1. */
    var from by mutableIntStateOf(-1)
        private set
    private var dy by mutableFloatStateOf(0f)
    private var rowHeight = 1f
    private var count = 0
    private var startY = 0f
    private var fingerY = 0f
    private var scrolled = 0f

    /** Where the dragged row would land. */
    private val to get() = if (from < 0) -1 else (from + (dy / rowHeight).roundToInt()).coerceIn(0, count - 1)

    /** How far row `i` is drawn from its place. */
    fun offsetOf(i: Int): Float {
        val t = to
        return when {
            from < 0 -> 0f
            i == from -> dy
            i in (from + 1)..t -> -rowHeight
            i in t until from -> rowHeight
            else -> 0f
        }
    }

    fun gesture(rows: Int, onMove: (from: Int, to: Int) -> Unit) = Modifier.pointerInput(rows) {
        val handleWidth = 64.dp.toPx()
        awaitEachGesture {
            // Seen before the list's own scrolling, so a drag on the handle doesn't scroll.
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            if (down.position.x > handleWidth) return@awaitEachGesture
            val item = list.layoutInfo.visibleItemsInfo.firstOrNull {
                down.position.y >= it.offset && down.position.y < it.offset + it.size
            } ?: return@awaitEachGesture
            down.consume()
            count = rows
            rowHeight = item.size.toFloat()
            startY = down.position.y
            fingerY = startY
            scrolled = 0f
            dy = 0f
            from = item.index
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                change.consume()
                fingerY = change.position.y
                dy = fingerY - startY + scrolled
            }
            val (a, b) = from to to
            from = -1
            dy = 0f
            if (a != b) onMove(a, b)
        }
    }

    suspend fun autoScroll() {
        while (from >= 0) {
            val height = list.layoutInfo.viewportSize.height
            val edge = rowHeight
            val step = when {
                fingerY < edge -> -rowHeight / 6
                fingerY > height - edge -> rowHeight / 6
                else -> 0f
            }
            if (step != 0f) {
                scrolled += list.scrollBy(step)
                dy = fingerY - startY + scrolled
            }
            kotlinx.coroutines.delay(16)
        }
    }
}

/** Replaces the header while songs are selected. */
@Composable
private fun SelectionBar(count: Int, onClose: () -> Unit, onSelectAll: () -> Unit, actions: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Stop selecting") }
        Text(
            "$count selected", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, fontSize = 18.sp,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onSelectAll) { Icon(Icons.Filled.SelectAll, "Select all") }
        actions()
    }
}

private fun songs(n: Int) = if (n == 1) "1 song" else "$n songs"

@Composable
private fun AddToPlaylistDialog(
    app: SongsGateApp,
    trackIds: List<String>,
    exclude: String? = null,
    onDone: (added: Boolean) -> Unit,
) {
    val ctx = LocalContext.current
    val all by app.library.playlists.collectAsStateWithLifecycle()
    val playlists = all.filter { it.id != exclude }
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { onDone(false) },
        title = { Text(if (trackIds.size == 1) "Add to playlist" else "Add ${trackIds.size} songs to playlist") },
        text = {
            Column {
                playlists.forEach { p ->
                    Text(
                        p.name,
                        Modifier.fillMaxWidth().clickable {
                            val added = app.library.addToPlaylist(p.id, trackIds)
                            val asked = trackIds.distinct().size
                            toast(ctx, when {
                                added == 0 && asked == 1 -> "Already in ${p.name}"
                                added == 0 -> "All of them are already in ${p.name}"
                                added == 1 && asked == 1 -> "Added to ${p.name}"
                                added == asked -> "Added ${songs(added)} to ${p.name}"
                                else -> "Added ${songs(added)} to ${p.name} (${asked - added} already there)"
                            })
                            onDone(true)
                        }.padding(vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                OutlinedTextField(
                    newName, { newName = it }, label = { Text("New playlist") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = newName.isNotBlank(), onClick = {
                val p = app.library.createPlaylist(newName)
                val added = app.library.addToPlaylist(p.id, trackIds)
                toast(ctx, if (added == 1) "Added to ${p.name}" else "Added ${songs(added)} to ${p.name}")
                onDone(true)
            }) { Text("Create and add") }
        },
        dismissButton = { TextButton(onClick = { onDone(false) }) { Text("Cancel") } },
    )
}

/** Asks, then deletes songs from the library on both devices. */
@Composable
private fun DeleteSongsDialog(app: SongsGateApp, list: List<TrackRow>, onDeleted: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        if (list.size == 1) "Delete song" else "Delete ${songs(list.size)}",
        if (list.size == 1) "Delete \"${list[0].track.title}\"? It is deleted on this phone and, at the next sync, on your PC too."
        else "Delete ${songs(list.size)}? They are deleted on this phone and, at the next sync, on your PC too.",
        "Delete",
        onConfirm = {
            list.forEach { app.player.forget(it.track.id) }
            app.library.deleteTracks(list.map { it.track.id })
            onDeleted()
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun NameDialog(title: String, initial: String, action: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim()); onDismiss() }) { Text(action) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------- library ----------

@Composable
private fun LibraryScreen(app: SongsGateApp, np: NowPlaying) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val rows by app.library.tracks.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var addFor by remember { mutableStateOf<List<String>?>(null) }
    var deleteFor by remember { mutableStateOf<List<TrackRow>?>(null) }
    var finding by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    val selecting = selected.isNotEmpty()
    // Songs deleted by a sync drop out of the selection.
    LaunchedEffect(rows) {
        val live = rows.mapTo(HashSet()) { it.track.id }
        selected = selected.filterTo(HashSet()) { it in live }
    }
    BackHandler(enabled = selecting) { selected = emptySet() }
    fun toggle(id: String) {
        selected = if (id in selected) selected - id else selected + id
    }
    val filters by app.library.filters.collectAsStateWithLifecycle()
    val filter = filters[SongFilter.LIBRARY_KEY] ?: SongFilter()
    var filtering by rememberSaveable { mutableStateOf(false) }
    // In the library's chosen order; playing a song queues the songs the filter leaves.
    val sorted = remember(rows, filter.sortBy) {
        val map = rows.associateBy { it.track.id }
        PlaylistSort.sort(rows.map { it.track.id }, map.mapValues { it.value.track }, filter.sortBy).mapNotNull { map[it] }
    }
    val listed = remember(sorted, filter) { sorted.filter { filter.matches(it.track, it.path != null) } }
    val shown = remember(listed, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) listed
        else listed.filter { r -> listOf(r.track.title, r.track.artist, r.track.album).any { it.lowercase().contains(q) } }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            toast(ctx, "Importing ${uris.size} files…")
            val r = app.library.importUris(uris)
            toast(ctx, buildString {
                append("Imported ${r.added}")
                if (r.duplicates > 0) append(", ${r.duplicates} already here")
                if (r.failed > 0) append(", ${r.failed} failed")
            })
            app.sync.syncNow(quiet = true)
        }
    }

    if (finding) {
        FindOnPhoneScreen(app) { finding = false }
        return
    }
    Column {
        if (selecting) {
            val chosen = shown.filter { it.track.id in selected }
            SelectionBar(selected.size, onClose = { selected = emptySet() }, onSelectAll = {
                selected = shown.mapTo(HashSet()) { it.track.id }
            }) {
                IconButton(onClick = { app.player.play(chosen, 0); selected = emptySet() }) {
                    Icon(Icons.Filled.PlayArrow, "Play selected")
                }
                QueueButton { queueSongs(ctx, app, chosen, it); selected = emptySet() }
                IconButton(onClick = { addFor = chosen.map { it.track.id } }) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Add selected to playlist")
                }
                IconButton(onClick = { deleteFor = chosen }) { Icon(Icons.Filled.Delete, "Delete selected") }
            }
        } else Header("Library", subtitle = countText(shown.size, rows.size, filter.isActive || query.isNotBlank())) {
            PlayAllButton(shown.isNotEmpty()) { app.player.playAll(shown) }
            IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, if (searching) "Close search" else "Search")
            }
            FilterButton(filter.isActive) { filtering = true }
            IconButton(onClick = { picker.launch(arrayOf("audio/*", "video/*")) }) { Icon(Icons.Filled.Add, "Import songs or videos") }
            IconButton(onClick = { finding = true }) { Icon(Icons.Filled.PhoneAndroid, "Find songs and videos on this phone") }
        }
        if (searching) {
            OutlinedTextField(
                query, { query = it }, singleLine = true, placeholder = { Text("Search") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (filter.isActive) FilteredBar(listed.size, rows.size) { app.library.setFilter(SongFilter.LIBRARY_KEY, filter.cleared()) }
        if (rows.isEmpty()) {
            EmptyState(
                "No songs yet",
                "Tap + to import files, the phone icon to find songs and videos on this phone, download from YouTube, or pair with your PC in Sync & settings.",
            )
        } else if (shown.isEmpty()) {
            Empty(if (listed.isEmpty()) "No songs match the filters." else "No matches.")
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(shown, key = { _, r -> r.track.id }) { i, r ->
                    TrackRowItem(
                        r, np.trackId == r.track.id,
                        onClick = { if (selecting) toggle(r.track.id) else app.player.play(shown, i) },
                        selecting = selecting,
                        checked = r.track.id in selected,
                        onLongClick = { toggle(r.track.id) },
                    ) { close ->
                        DropdownMenuItem(text = { Text("Play") }, enabled = r.path != null, onClick = { app.player.play(shown, i); close() })
                        QueueMenuItems { close(); queueSongs(ctx, app, listOf(r), it) }
                        DropdownMenuItem(text = { Text("Add to playlist") }, onClick = { addFor = listOf(r.track.id); close() })
                        DropdownMenuItem(text = { Text("Select") }, onClick = { toggle(r.track.id); close() })
                        DropdownMenuItem(text = { Text("Delete from library") }, onClick = { deleteFor = listOf(r); close() })
                    }
                }
            }
        }
    }
    if (filtering) {
        FilterSheet(filter, rows, library = true, onChange = { app.library.setFilter(SongFilter.LIBRARY_KEY, it) }) {
            filtering = false
        }
    }
    addFor?.let { ids -> AddToPlaylistDialog(app, ids) { added -> addFor = null; if (added) selected = emptySet() } }
    deleteFor?.let { list -> DeleteSongsDialog(app, list, onDeleted = { selected = emptySet() }, onDismiss = { deleteFor = null }) }
}

/** "6 songs", or "Showing 2 of 6 songs" while a filter or search hides some. */
private fun countText(shown: Int, total: Int, narrowed: Boolean) =
    if (narrowed) "Showing $shown of ${songs(total)}" else songs(total)

// ---------- playlists ----------

@Composable
private fun PlaylistsScreen(app: SongsGateApp, onOpen: (String) -> Unit) {
    val playlists by app.library.playlists.collectAsStateWithLifecycle()
    val tracks by app.library.tracks.collectAsStateWithLifecycle()
    val live = remember(tracks) { tracks.map { it.track.id }.toSet() }
    var creating by remember { mutableStateOf(false) }
    Column {
        Header("Playlists", subtitle = if (playlists.size == 1) "1 playlist" else "${playlists.size} playlists") {
            IconButton(onClick = { creating = true }) { Icon(Icons.Filled.Add, "New playlist") }
        }
        if (playlists.isEmpty()) {
            EmptyState("No playlists yet", "Tap + to make one, or download a YouTube playlist.")
        } else {
            LazyColumn {
                items(playlists, key = { it.id }) { p ->
                    val n = p.trackIds.count { it in live }
                    ListItem(
                        modifier = Modifier.clickable { onOpen(p.id) },
                        leadingContent = {
                            Box(
                                Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.AutoMirrored.Filled.QueueMusic, null) }
                        },
                        headlineContent = { Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(if (n == 1) "1 song" else "$n songs") },
                        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    )
                }
            }
        }
    }
    if (creating) {
        NameDialog("New playlist", "", "Create", onSave = { onOpen(app.library.createPlaylist(it).id) }, onDismiss = { creating = false })
    }
}

@Composable
private fun PlaylistScreen(app: SongsGateApp, np: NowPlaying, id: String, back: () -> Unit) {
    val ctx = LocalContext.current
    val playlists by app.library.playlists.collectAsStateWithLifecycle()
    val tracks by app.library.tracks.collectAsStateWithLifecycle()
    val p = playlists.firstOrNull { it.id == id }
    if (p == null) {
        LaunchedEffect(Unit) { back() }
        return
    }
    // Rows with their position in the playlist (tracks not known yet are hidden).
    val rows = remember(p, tracks) {
        val map = tracks.associateBy { it.track.id }
        p.trackIds.mapIndexedNotNull { k, tid -> map[tid]?.let { k to it } }
    }
    // Keyed by the playlist, so opening another one starts without a search, as on the PC.
    var query by rememberSaveable(id) { mutableStateOf("") }
    var searching by rememberSaveable(id) { mutableStateOf(false) }
    val filters by app.library.filters.collectAsStateWithLifecycle()
    val filter = filters[SongFilter.playlistKey(id)] ?: SongFilter()
    var filtering by rememberSaveable(id) { mutableStateOf(false) }
    // What playing queues: the songs the filter leaves, in the playlist's order.
    val listed = remember(rows, filter) { rows.filter { filter.matches(it.second.track, it.second.path != null) } }
    // The rows the search leaves, with their index in `listed`: playing one still queues every listed song.
    val shown = remember(listed, query) {
        val q = query.trim().lowercase()
        listed.withIndex().filter { (_, kr) ->
            q.isEmpty() || listOf(kr.second.track.title, kr.second.track.artist, kr.second.track.album)
                .any { it.lowercase().contains(q) }
        }
    }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var sorting by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    // Selected positions in the playlist (a song can be in it twice).
    var selected by remember { mutableStateOf(setOf<Int>()) }
    var addFor by remember { mutableStateOf<List<String>?>(null) }
    var deleteFor by remember { mutableStateOf<List<TrackRow>?>(null) }
    val selecting = selected.isNotEmpty()
    // Positions shift when the playlist changes, so start over.
    LaunchedEffect(p.trackIds) { selected = emptySet() }
    // Songs hidden by the search drop out of the selection, as on the PC.
    LaunchedEffect(shown) {
        val visible = shown.mapTo(HashSet()) { it.value.first }
        selected = selected.filterTo(HashSet()) { it in visible }
    }
    BackHandler(enabled = selecting) { selected = emptySet() }
    fun toggle(k: Int) {
        selected = if (k in selected) selected - k else selected + k
    }
    Column {
        if (selecting) {
            val chosen = rows.filter { it.first in selected }.map { it.second }
            SelectionBar(selected.size, onClose = { selected = emptySet() }, onSelectAll = {
                selected = shown.mapTo(HashSet()) { it.value.first }
            }) {
                IconButton(onClick = { app.player.play(chosen, 0); selected = emptySet() }) {
                    Icon(Icons.Filled.PlayArrow, "Play selected")
                }
                QueueButton { queueSongs(ctx, app, chosen, it); selected = emptySet() }
                IconButton(onClick = { addFor = chosen.map { it.track.id } }) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Add selected to another playlist")
                }
                IconButton(onClick = { app.library.removeFromPlaylist(id, selected); selected = emptySet() }) {
                    Icon(Icons.Filled.PlaylistRemove, "Remove selected from this playlist")
                }
                IconButton(onClick = { deleteFor = chosen }) { Icon(Icons.Filled.Delete, "Delete selected") }
            }
        } else Header(p.name, back = back, subtitle = countText(shown.size, rows.size, filter.isActive || query.isNotBlank()), stacked = true) {
            PlayAllButton(listed.isNotEmpty()) { app.player.playAll(listed.map { it.second }) }
            IconButton(onClick = { searching = !searching; if (!searching) query = "" }, enabled = rows.isNotEmpty()) {
                Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, if (searching) "Close search" else "Search")
            }
            FilterButton(filter.isActive, enabled = rows.isNotEmpty()) { filtering = true }
            Box {
                IconButton(onClick = { sorting = true }, enabled = rows.size > 1) {
                    Icon(Icons.AutoMirrored.Filled.Sort, "Sort playlist")
                }
                DropdownMenu(expanded = sorting, onDismissRequest = { sorting = false }) {
                    for (by in SortBy.entries) {
                        DropdownMenuItem(
                            text = { Text(if (by == SortBy.REVERSE) by.label else "Sort by ${by.label.replaceFirstChar { it.lowercase() }}") },
                            onClick = { sorting = false; app.library.sortPlaylist(id, by) },
                        )
                    }
                }
            }
            // Rename and delete go in a menu so the title still has room beside the search button.
            Box {
                IconButton(onClick = { more = true }) { Icon(Icons.Filled.MoreVert, "More") }
                DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                    DropdownMenuItem(
                        text = { Text("Rename") }, leadingIcon = { Icon(Icons.Filled.Edit, null) },
                        onClick = { more = false; renaming = true },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete playlist") }, leadingIcon = { Icon(Icons.Filled.Delete, null) },
                        onClick = { more = false; deleting = true },
                    )
                }
            }
        }
        if (searching) {
            OutlinedTextField(
                query, { query = it }, singleLine = true, placeholder = { Text("Search") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (filter.isActive) FilteredBar(listed.size, rows.size) { app.library.setFilter(SongFilter.playlistKey(id), filter.cleared()) }
        if (rows.isEmpty()) {
            EmptyState("This playlist is empty", "In the library, use ⋮ → Add to playlist, or long-press to select several songs.")
        } else if (shown.isEmpty()) {
            Empty(if (listed.isEmpty()) "No songs match the filters." else "No matches.")
        } else {
            val listState = rememberLazyListState()
            // Not while searching or filtering, when the rows shown skip some of the playlist.
            val canDrag = !selecting && query.isBlank() && !filter.isActive
            val drag = remember(id) { RowDrag(listState) }
            LaunchedEffect(drag.from >= 0) { drag.autoScroll() }
            LazyColumn(
                Modifier.fillMaxSize().then(
                    if (canDrag) drag.gesture(shown.size) { a, b ->
                        app.library.movePlaylistItem(id, shown[a].value.first, shown[b].value.first)
                    } else Modifier
                ),
                state = listState,
            ) {
                itemsIndexed(shown, key = { _, (_, kr) -> "${kr.first}-${kr.second.track.id}" }) { i, (j, kr) ->
                    val (k, r) = kr
                    TrackRowItem(
                        r, np.trackId == r.track.id,
                        onClick = { if (selecting) toggle(k) else app.player.play(listed.map { it.second }, j) },
                        selecting = selecting,
                        checked = k in selected,
                        onLongClick = { toggle(k) },
                        handle = canDrag,
                        dragging = drag.from == i,
                        modifier = Modifier.zIndex(if (drag.from == i) 1f else 0f)
                            .graphicsLayer { translationY = drag.offsetOf(i) },
                    ) { close ->
                        DropdownMenuItem(text = { Text("Play") }, enabled = r.path != null, onClick = {
                            app.player.play(listed.map { it.second }, j); close()
                        })
                        QueueMenuItems { close(); queueSongs(ctx, app, listOf(r), it) }
                        DropdownMenuItem(text = { Text("Add to playlist") }, onClick = { addFor = listOf(r.track.id); close() })
                        DropdownMenuItem(text = { Text("Remove from this playlist") }, onClick = {
                            app.library.removeFromPlaylist(id, setOf(k)); close()
                        })
                        DropdownMenuItem(text = { Text("Move to top") }, enabled = k > 0, onClick = {
                            app.library.movePlaylistItem(id, k, 0); close()
                        })
                        DropdownMenuItem(text = { Text("Move to bottom") }, enabled = k < p.trackIds.lastIndex, onClick = {
                            app.library.movePlaylistItem(id, k, Int.MAX_VALUE); close()
                        })
                        DropdownMenuItem(text = { Text("Select") }, onClick = { toggle(k); close() })
                        DropdownMenuItem(text = { Text("Delete from library") }, onClick = { deleteFor = listOf(r); close() })
                    }
                }
            }
        }
    }
    if (filtering) {
        FilterSheet(filter, rows.map { it.second }, library = false, onChange = { app.library.setFilter(SongFilter.playlistKey(id), it) }) {
            filtering = false
        }
    }
    addFor?.let { ids -> AddToPlaylistDialog(app, ids, exclude = id) { added -> addFor = null; if (added) selected = emptySet() } }
    deleteFor?.let { list -> DeleteSongsDialog(app, list, onDeleted = { selected = emptySet() }, onDismiss = { deleteFor = null }) }
    if (renaming) NameDialog("Rename playlist", p.name, "Rename", onSave = { app.library.renamePlaylist(id, it) }, onDismiss = { renaming = false })
    if (deleting) {
        ConfirmDialog(
            "Delete playlist", "Delete \"${p.name}\"? The songs stay in your library. It is also deleted on your PC.",
            "Delete", onConfirm = { app.library.deletePlaylist(id); back() }, onDismiss = { deleting = false },
        )
    }
}

// ---------- sync ----------

private fun ago(ms: Long): String {
    if (ms <= 0) return "Never synced"
    val m = (System.currentTimeMillis() - ms) / 60_000
    return when {
        m < 1 -> "Synced just now"
        m < 60 -> "Synced $m min ago"
        m < 1440 -> "Synced ${m / 60} h ago"
        else -> "Synced ${m / 1440} days ago"
    }
}

@Composable
private fun SyncScreen(app: SongsGateApp) {
    val ui by app.sync.ui.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var unpairing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Header("Sync & settings")
        if (ui.paired) {
            OutlinedCard(Modifier.fillMaxWidth().padding(16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Paired with ${ui.hubName}", style = MaterialTheme.typography.titleMedium)
                    Text("${ago(ui.lastSync)} · ${ui.hubAddress}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (ui.message.isNotEmpty()) Text(ui.message)
                    if (ui.running) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Button(onClick = { app.sync.syncNow() }, enabled = !ui.running, colors = inkButtonColors()) { Text("Sync now") }
                        OutlinedButton(onClick = { unpairing = true }) { Text("Unpair") }
                    }
                }
            }
            Text(
                "Songs and playlists stay the same on both devices. While this app is open, changes on either device sync within seconds. Syncing also runs when you open the app and every few hours on Wi-Fi.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        } else {
            PairCard(app, ui.message) { host, port, code ->
                scope.launch { app.sync.pair(host, port, code) }
            }
        }
        AppearanceCard()
        DeviceNameCard(app)
        LibraryFolderCard(app)
        AboutCard()
    }
    if (unpairing) {
        ConfirmDialog(
            "Unpair", "Stop syncing with ${ui.hubName}? Nothing is deleted on either device.", "Unpair",
            onConfirm = { app.sync.unpair() }, onDismiss = { unpairing = false },
        )
    }
}

@Composable
private fun PairCard(app: SongsGateApp, message: String, pair: (String, Int, String) -> Unit) {
    val found = remember { mutableStateListOf<FoundHub>() }
    var address by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) {
        app.sync.discovery.hubs().collect { h ->
            if (found.none { it.id == h.id }) found.add(h)
            if (address.isEmpty()) address = "${h.host}:${h.port}"
        }
    }
    OutlinedCard(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Pair with your PC", style = MaterialTheme.typography.titleMedium)
            Text(
                "On the PC, open Songs;Gate → Sync & settings. Both devices must be on the same Wi-Fi. Enter the 6-digit code it shows.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (found.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LinearProgressIndicator(Modifier.width(48.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Looking for PCs… or type the address shown on the PC.", style = MaterialTheme.typography.bodySmall)
                }
            }
            found.forEach { h ->
                val addr = "${h.host}:${h.port}"
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (address == addr) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth().clickable { address = addr },
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(h.name, fontWeight = FontWeight.SemiBold)
                        Text(addr, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            OutlinedTextField(
                address, { address = it.trim() }, singleLine = true, label = { Text("PC address") },
                placeholder = { Text("192.168.1.20") }, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            OutlinedTextField(
                code, { code = it.filter { c -> c.isDigit() }.take(6) }, singleLine = true, label = { Text("Code") },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            )
            if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.error)
            Button(
                colors = inkButtonColors(),
                enabled = address.isNotBlank() && code.length == 6,
                onClick = {
                    val host = address.substringBeforeLast(':').takeIf { address.count { it == ':' } == 1 } ?: address
                    val port = if (address.count { it == ':' } == 1) address.substringAfterLast(':').toIntOrNull()
                        ?: SyncClient.DEFAULT_PORT else SyncClient.DEFAULT_PORT
                    pair(host, port, code)
                },
            ) { Text("Pair") }
        }
    }
}

/** Light, dark or following the phone; kept on this phone. */
@Composable
private fun AppearanceCard() {
    val ctx = LocalContext.current
    val mode = ThemeSetting.get(ctx)
    OutlinedCard(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Appearance", style = MaterialTheme.typography.titleMedium)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val order = listOf(ThemeMode.Light, ThemeMode.Dark, ThemeMode.System)
                order.forEachIndexed { i, m ->
                    SegmentedButton(
                        selected = mode == m, onClick = { ThemeSetting.set(ctx, m) },
                        shape = SegmentedButtonDefaults.itemShape(i, order.size),
                        icon = {},
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = MaterialTheme.colorScheme.onSurface,
                            activeContentColor = MaterialTheme.colorScheme.surface,
                        ),
                    ) { Text(m.label) }
                }
            }
            Text(
                "System follows the phone's light or dark mode. Kept on this phone, not synced.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DeviceNameCard(app: SongsGateApp) {
    val ctx = LocalContext.current
    var name by rememberSaveable { mutableStateOf(app.sync.deviceName) }
    OutlinedCard(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("This phone", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name shown on the PC") }, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = { app.sync.setDeviceName(name); toast(ctx, "Saved. The PC shows it after the next pairing.") }) { Text("Save") }
        }
    }
}

@Composable
private fun AboutCard() {
    val ctx = LocalContext.current
    val version = remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
    }
    OutlinedCard(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Wordmark(Modifier.height(34.dp))
            Spacer(Modifier.height(4.dp))
            Text("Version $version")
            TextButton(
                onClick = {
                    val view = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(REPO_URL))
                    runCatching { ctx.startActivity(view) }
                },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            ) { Text("github.com/Shadow-Hussein/songs-gate") }
        }
    }
}

private const val REPO_URL = "https://github.com/Shadow-Hussein/songs-gate"

// ---------- player ----------

/** Cover art from the playing file, or the song's list thumbnail when the file has none. */
@Composable
private fun Artwork(bytes: ByteArray?, fallback: TrackRow?, size: androidx.compose.ui.unit.Dp?, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current.applicationContext
    val bmp = remember(bytes) { bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
    val id = fallback?.track?.id
    // Tagged with its song, as the state outlives a change of song: a song without art never
    // shows the last song's picture.
    val loaded by produceState<Pair<String, ImageBitmap?>?>(null, id, bmp) {
        if (bmp == null && fallback != null && Covers.cached(fallback.track.id) == null) {
            value = fallback.track.id to Covers.load(ctx, fallback)
        }
    }
    val shown = bmp ?: id?.let { Covers.cached(it) } ?: loaded?.takeIf { it.first == id }?.second
    val m = (if (size != null) modifier.size(size) else modifier).clip(RoundedCornerShape(8.dp))
    if (shown != null) {
        Image(shown, null, m, contentScale = ContentScale.Crop)
    } else {
        Box(m.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MiniPlayer(np: NowPlaying, player: PlayerController, row: TrackRow?, onOpen: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.clickable(onClick = onOpen)) {
        Column {
            LinearProgressIndicator(
                progress = { if (np.durationMs > 0) np.positionMs.toFloat() / np.durationMs else 0f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(np.artwork, row, 44.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(np.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    if (np.artist.isNotEmpty()) Text(np.artist, maxLines = 1, style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = { player.toggle() }) {
                    Icon(if (np.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (np.isPlaying) "Pause" else "Play")
                }
                IconButton(onClick = { player.next() }) { Icon(Icons.Filled.SkipNext, "Next") }
            }
        }
    }
}

/**
 * The playing song and its controls fill the sheet, with the "Up next" bar showing below them.
 * Dragging up scrolls the queue into view; tapping the bar does the same.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NowPlayingSheet(np: NowPlaying, player: PlayerController, byId: Map<String, TrackRow>, onClearAll: () -> Unit) {
    val queue by player.queue.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val screen = LocalConfiguration.current.screenHeightDp.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val room = if (constraints.hasBoundedHeight && maxHeight < screen) maxHeight else screen
        // Leaves space for the drag handle above and the "Up next" bar below.
        val playerHeight = (room - 150.dp).coerceAtLeast(380.dp)
        LazyColumn(state = list, modifier = Modifier.fillMaxWidth()) {
            item(key = "player") {
                PlayerPanel(np, player, byId[np.trackId], Modifier.fillMaxWidth().height(playerHeight))
            }
            stickyHeader(key = "up-next") {
                UpNextBar(
                    count = queue.size,
                    onOpen = { scope.launch { list.animateScrollToItem(1) } },
                    onClear = { player.clearQueue() },
                    onClearAll = onClearAll,
                )
            }
            items(queue, key = { "${it.index}:${it.id}" }) { q ->
                QueueRow(q, byId[q.id], onPlay = { player.playQueueItem(q.index) }, onRemove = { player.removeQueueItem(q.index) })
            }
            // Room to scroll the last songs up past the bottom edge.
            item(key = "end") { Spacer(Modifier.height(32.dp)) }
        }
    }
}

@Composable
private fun PlayerPanel(np: NowPlaying, player: PlayerController, row: TrackRow?, modifier: Modifier) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val progress = if (np.durationMs > 0) np.positionMs.toFloat() / np.durationMs else 0f
    Column(
        modifier.padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // Shrinks on short screens so the controls always fit.
        Artwork(np.artwork, row, null, Modifier.weight(1f, fill = false).fillMaxWidth(0.85f).aspectRatio(1f))
        Spacer(Modifier.height(20.dp))
        Text(np.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (np.artist.isNotEmpty()) Text(np.artist, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = if (dragging) dragValue else progress,
            onValueChange = { dragging = true; dragValue = it },
            onValueChangeFinished = { player.seekTo((dragValue * np.durationMs).toLong()); dragging = false },
            modifier = Modifier.padding(top = 12.dp),
        )
        Row(Modifier.fillMaxWidth()) {
            Text(fmtMs(if (dragging) (dragValue * np.durationMs).toLong() else np.positionMs), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.weight(1f))
            Text(fmtMs(np.durationMs), style = MaterialTheme.typography.bodySmall)
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { player.toggleShuffle() }) {
                Icon(Icons.Filled.Shuffle, "Shuffle", tint = if (np.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { player.previous() }) { Icon(Icons.Filled.SkipPrevious, "Previous", Modifier.size(32.dp)) }
            FilledIconButton(
                onClick = { player.toggle() }, modifier = Modifier.size(64.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.onSurface, contentColor = MaterialTheme.colorScheme.surface,
                ),
            ) {
                Icon(if (np.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (np.isPlaying) "Pause" else "Play", Modifier.size(36.dp))
            }
            IconButton(onClick = { player.next() }) { Icon(Icons.Filled.SkipNext, "Next", Modifier.size(32.dp)) }
            IconButton(onClick = { player.cycleRepeat() }) {
                Icon(
                    if (np.repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat, "Repeat",
                    tint = if (np.repeatMode != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpNextBar(count: Int, onOpen: () -> Unit, onClear: () -> Unit, onClearAll: () -> Unit) {
    // Opaque, so the songs scrolling under it stay hidden.
    Surface(color = BottomSheetDefaults.ContainerColor, modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Column {
            HorizontalDivider()
            Row(
                Modifier.padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Up next", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        if (count == 0) "Nothing after this song" else songs(count),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onClear, enabled = count > 0) {
                    Icon(Icons.Filled.ClearAll, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear")
                }
                // Also stops and removes the playing song, closing the player.
                TextButton(onClick = onClearAll) { Text("Clear all") }
            }
        }
    }
}

@Composable
private fun QueueRow(q: QueueItem, row: TrackRow?, onPlay: () -> Unit, onRemove: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onPlay),
        leadingContent = { TrackThumb(row, 44.dp) },
        headlineContent = { Text(q.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { if (q.artist.isNotEmpty()) Text(q.artist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = { IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, "Remove from queue") } },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}
