package com.songsgate.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.songsgate.player.SongsGateApp
import com.songsgate.player.yt.YtHit
import com.songsgate.player.yt.YtProbe

/** A link whose file types are being offered; [title] is shown while it is looked up. */
private data class PickFor(val url: String, val title: String)

@Composable
fun YouTubeScreen(app: SongsGateApp, sharedUrl: MutableState<String?>) {
    val hits by app.youtube.hits.collectAsStateWithLifecycle()
    val searching by app.youtube.searching.collectAsStateWithLifecycle()
    val items by app.youtube.items.collectAsStateWithLifecycle()
    val status by app.youtube.status.collectAsStateWithLifecycle()
    val version by app.youtube.version.collectAsStateWithLifecycle()
    val signedIn by app.youtube.signedIn.collectAsStateWithLifecycle()
    var signingIn by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var sub by rememberSaveable { mutableIntStateOf(0) }
    var pickFor by remember { mutableStateOf<PickFor?>(null) }
    val focus = LocalFocusManager.current

    fun submit() {
        val q = query.trim()
        if (q.isEmpty()) return
        focus.clearFocus()
        if (q.startsWith("http")) {
            pickFor = PickFor(q, "")
            query = ""
        } else {
            sub = 0
            app.youtube.search(q)
        }
    }

    LaunchedEffect(sharedUrl.value) {
        sharedUrl.value?.let { pickFor = PickFor(it, ""); sharedUrl.value = null }
    }
    LaunchedEffect(Unit) { app.youtube.loadVersion() }

    Column(Modifier.fillMaxSize()) {
        Header("YouTube")
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                query, { query = it }, singleLine = true, placeholder = { Text("Search, or paste a link") },
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
            )
            IconButton(onClick = { submit() }, enabled = query.isNotBlank() && !searching) { Icon(Icons.Filled.Search, "Search") }
        }
        if (searching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
        if (status.isNotEmpty()) {
            Text(status, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium)
        }
        PrimaryTabRow(selectedTabIndex = sub, modifier = Modifier.padding(top = 4.dp)) {
            Tab(selected = sub == 0, onClick = { sub = 0 }, text = { Text("Results") })
            Tab(selected = sub == 1, onClick = { sub = 1 }, text = { Text(if (items.isEmpty()) "Downloads" else "Downloads (${items.size})") })
        }
        if (sub == 0) {
            if (hits.isEmpty()) {
                // Weighted so the yt-dlp and account bar below stays on screen.
                Box(Modifier.weight(1f)) { Empty("Search for a song or paste a link. Pick a result to choose its file type and quality. Downloads sync to your PC.") }
            } else {
                LazyColumn(Modifier.weight(1f)) {
                    items(hits, key = { it.id }) { h -> HitRow(h) { pickFor = PickFor(h.url, h.title) } }
                }
            }
        } else {
            if (items.isEmpty()) {
                Box(Modifier.weight(1f)) { Empty("Nothing downloaded yet.") }
            } else {
                LazyColumn(Modifier.weight(1f)) {
                    items(items.asReversed(), key = { it.key }) { d ->
                        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                            Text(d.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(d.status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (d.progress > 0f && d.progress < 1f) {
                                LinearProgressIndicator(progress = { d.progress }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                (if (version.isEmpty()) "yt-dlp" else "yt-dlp $version") + if (signedIn) " · Signed in" else "",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { app.youtube.update() }) { Text("Update yt-dlp") }
            if (signedIn) {
                TextButton(onClick = { app.youtube.signOut() }) { Text("Sign out") }
            } else {
                TextButton(onClick = { signingIn = true }) { Text("Sign in") }
            }
        }
    }

    if (signingIn) {
        SignInDialog(onCookies = { app.youtube.saveSignIn(it) }, onDismiss = { signingIn = false })
    }

    pickFor?.let { p ->
        FormatSheet(app, p, onDismiss = { pickFor = null }) { probe, index ->
            app.youtube.download(p.url, probe, probe.choices[index])
            pickFor = null
            sub = 1
        }
    }
}

@Composable
private fun HitRow(h: YtHit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(h.thumbnail, Modifier.width(128.dp).height(72.dp).clip(RoundedCornerShape(8.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(h.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            if (h.channel.isNotEmpty()) {
                Text(h.channel, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
            if (h.info.isNotEmpty()) {
                Text(h.info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FormatSheet(app: SongsGateApp, p: PickFor, onDismiss: () -> Unit, onPick: (YtProbe, Int) -> Unit) {
    var probe by remember(p) { mutableStateOf<YtProbe?>(null) }
    var error by remember(p) { mutableStateOf<String?>(null) }
    LaunchedEffect(p) {
        app.youtube.lookup(p.url).onSuccess { probe = it }.onFailure { error = it.message ?: "Couldn't read that link." }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            val pr = probe
            Text(
                pr?.title ?: p.title.ifEmpty { "Looking up the link…" },
                style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Text(
                when {
                    error != null -> error!!
                    pr == null -> "Getting the available formats…"
                    pr.isPlaylist -> "Playlist with ${pr.entries.size} videos. Each is saved in the format you pick, and a matching playlist is made."
                    else -> "Pick a file type and quality. Video files play as sound in Songs;Gate, and every file syncs to your PC."
                },
                color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            if (pr == null && error == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp))
            if (pr != null) {
                LazyColumn {
                    itemsIndexed(pr.choices) { i, c ->
                        ListItem(
                            modifier = Modifier.clickable { onPick(pr, i) },
                            leadingContent = {
                                Icon(
                                    if (c.video) Icons.Filled.Movie else Icons.Filled.Audiotrack, null, Modifier.size(22.dp),
                                    tint = if (c.video) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                )
                            },
                            headlineContent = { Text(c.label) },
                            trailingContent = { if (!pr.isPlaylist) Text(c.sizeText(), style = MaterialTheme.typography.bodyMedium) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        )
                    }
                }
            }
        }
    }
}
