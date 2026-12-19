package com.songsgate.player.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.songsgate.player.SongsGateApp
import com.songsgate.player.data.DeviceFile
import com.songsgate.player.data.DeviceMedia
import com.songsgate.player.data.Library
import com.songsgate.player.yt.Formats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Songs and videos elsewhere on the phone, to copy into the library (and so to the PC). */
@Composable
fun FindOnPhoneScreen(app: SongsGateApp, back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val tracks by app.library.tracks.collectAsStateWithLifecycle()
    var allowed by remember { mutableStateOf(DeviceMedia.hasPermission(ctx)) }
    var files by remember { mutableStateOf<List<DeviceFile>?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    // 0 = all, 1 = audio, 2 = video
    var kind by rememberSaveable { mutableIntStateOf(0) }
    val picked = remember { mutableStateOf(setOf<Uri>()) }
    var adding by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = DeviceMedia.hasPermission(ctx)
    }
    BackHandler(onBack = back)
    LaunchedEffect(allowed) {
        if (allowed) files = withContext(Dispatchers.IO) { DeviceMedia.list(ctx) }
    }
    // Files already in the library: in its folder, or the same name and size as a song in it.
    val inLibrary: (DeviceFile) -> Boolean = remember(tracks, app.library.dir) {
        val prefix = app.library.dir.absolutePath + File.separator
        val known = tracks.map { it.track.fileName to it.track.size }.toSet()
        val check: (DeviceFile) -> Boolean = { f -> f.path.startsWith(prefix) || (f.name to f.size) in known }
        check
    }
    val shown = remember(files, query, kind) {
        val q = query.trim().lowercase()
        files.orEmpty().filter { f ->
            (kind == 0 || (kind == 2) == f.video) &&
                (q.isEmpty() || listOf(f.title, f.artist, f.name, f.folder).any { it.lowercase().contains(q) })
        }
    }

    Column(Modifier.fillMaxSize()) {
        Header("Find on this phone", back = back)
        if (!allowed) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Songs;Gate needs permission to see the music and videos on this phone. It only reads them; files you add are copied into the library.")
                Button(onClick = { ask.launch(DeviceMedia.permissions()) }) { Text("Allow access") }
            }
            return@Column
        }
        OutlinedTextField(
            query, { query = it }, singleLine = true, placeholder = { Text("Search songs and videos") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "Audio", "Video").forEachIndexed { i, label ->
                FilterChip(selected = kind == i, onClick = { kind = i }, label = { Text(label) })
            }
        }
        val list = files
        when {
            list == null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
            shown.isEmpty() -> Box(Modifier.weight(1f)) {
                Empty(if (list.isEmpty()) "No songs or videos found on this phone." else "No matches.")
            }
            else -> LazyColumn(Modifier.weight(1f)) {
                items(shown, key = { it.uri.toString() }) { f ->
                    val here = inLibrary(f)
                    val checked = f.uri in picked.value
                    ListItem(
                        modifier = Modifier.clickable(enabled = !here) {
                            picked.value = if (checked) picked.value - f.uri else picked.value + f.uri
                        },
                        leadingContent = {
                            Icon(if (f.video) Icons.Filled.Movie else Icons.Filled.Audiotrack, null)
                        },
                        headlineContent = { Text(f.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = {
                            val parts = listOfNotNull(
                                f.artist.takeIf { it.isNotBlank() },
                                f.durationMs.takeIf { it > 0 }?.let { fmtMs(it) },
                                f.size.takeIf { it > 0 }?.let { Formats.size(it) },
                                f.folder.takeIf { it.isNotBlank() },
                            )
                            Text(
                                if (here) "In your library" else parts.joinToString(" · "),
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = {
                            Checkbox(checked = checked || here, enabled = !here, onCheckedChange = {
                                picked.value = if (it) picked.value + f.uri else picked.value - f.uri
                            })
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
            }
        }
        Surface(tonalElevation = 3.dp) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (adding) "Copying into the library…" else "${picked.value.size} selected",
                    modifier = Modifier.weight(1f),
                )
                Button(
                    enabled = picked.value.isNotEmpty() && !adding,
                    onClick = {
                        adding = true
                        scope.launch {
                            val r = app.library.importUris(picked.value.toList())
                            toast(ctx, buildString {
                                append("Added ${r.added}")
                                if (r.duplicates > 0) append(", ${r.duplicates} already here")
                                if (r.failed > 0) append(", ${r.failed} failed")
                            })
                            picked.value = emptySet()
                            adding = false
                            app.sync.syncNow(quiet = true)
                        }
                    },
                ) { Text("Add to library") }
            }
        }
    }
}

/** Where synced and downloaded songs are saved. */
@Composable
fun LibraryFolderCard(app: SongsGateApp) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val path by app.library.dirPath.collectAsStateWithLifecycle()
    var chosen by remember { mutableStateOf<File?>(null) }
    var resetting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    // Re-read after returning from the system settings.
    var accessTick by remember { mutableIntStateOf(0) }
    val hasAccess = remember(path, accessTick) { app.library.hasAccess() }

    val tree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val dir = Library.folderFor(uri)
        if (dir == null) toast(ctx, "Pick a folder on the phone's storage or SD card.") else chosen = dir
    }
    val allFiles = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        accessTick++
        if (Library.hasStorageAccess(ctx)) tree.launch(null) else toast(ctx, "Songs;Gate needs that access to use your own folder.")
    }
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        accessTick++
        if (ok) tree.launch(null) else toast(ctx, "Songs;Gate needs storage access to use your own folder.")
    }
    fun choose() {
        when {
            Library.hasStorageAccess(ctx) -> tree.launch(null)
            Build.VERSION.SDK_INT >= 30 -> allFiles.launch(
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}")),
            )
            else -> legacy.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
    fun apply(target: File?, move: Boolean) {
        busy = true
        scope.launch {
            runCatching { app.library.changeDir(target, move) }
                .onSuccess { n -> toast(ctx, if (n > 0) "Moved $n files. New songs are saved here." else "New songs are saved here.") }
                .onFailure { toast(ctx, it.message ?: "Couldn't use that folder.") }
            busy = false
            app.sync.syncNow(quiet = true)
        }
    }

    OutlinedCard(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Library folder", style = MaterialTheme.typography.titleMedium)
            Text(path, style = MaterialTheme.typography.bodySmall)
            Text(
                if (app.library.usesOwnDir) {
                    "Synced and downloaded songs are saved in the app's own folder. Other apps can't see it, and uninstalling Songs;Gate deletes it. Choose a folder to keep them somewhere else."
                } else {
                    "Synced and downloaded songs are saved here. Songs and videos you put in this folder join the library and sync to your PC."
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!hasAccess) {
                Text(
                    "Songs;Gate can't reach this folder anymore. Tap Choose folder to allow access again.",
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { choose() }, enabled = !busy, colors = inkButtonColors()) { Text("Choose folder") }
                if (!app.library.usesOwnDir) {
                    OutlinedButton(onClick = { resetting = true }, enabled = !busy) { Text("Use app folder") }
                }
            }
        }
    }

    chosen?.let { dir ->
        MoveDialog(
            title = "Use this folder?",
            text = "${dir.absolutePath}\n\nSongs and videos already in it join your library and sync to your PC. Move the songs you have now there too?",
            onMove = { apply(dir, true) },
            onKeep = { apply(dir, false) },
            onDismiss = { chosen = null },
        )
    }
    if (resetting) {
        MoveDialog(
            title = "Use the app's folder?",
            text = "New songs are saved in the app's own folder again. Move the songs from $path back there too?",
            onMove = { apply(null, true) },
            onKeep = { apply(null, false) },
            onDismiss = { resetting = false },
        )
    }
}

@Composable
private fun MoveDialog(title: String, text: String, onMove: () -> Unit, onKeep: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = { onMove(); onDismiss() }) { Text("Move my songs") }
                TextButton(onClick = { onKeep(); onDismiss() }) { Text("Leave them where they are") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
