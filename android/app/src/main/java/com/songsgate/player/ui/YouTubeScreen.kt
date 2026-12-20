package com.songsgate.player.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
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
import com.songsgate.player.yt.Formats
import com.songsgate.player.yt.YtHit
import com.songsgate.player.yt.YtProbe

/**
 * A link whose file types are being offered; [title] is shown while it is looked up. [signedIn]
 * looks it up with the account, for the account's private playlists.
 */
private data class PickFor(val url: String, val title: String, val signedIn: Boolean = false)

/** [ForYou] and [Playlists] are the signed-in user's recommendations and YouTube playlists. */
private enum class YtTab { ForYou, Playlists, Results, Downloads }

/** YouTube's own red, so signing in stands out from the app's other buttons. */
private val YouTubeRed = Color(0xFFFF0033)

@Composable
fun YouTubeScreen(app: SongsGateApp, sharedUrl: MutableState<String?>) {
    val hits by app.youtube.hits.collectAsStateWithLifecycle()
    val searching by app.youtube.searching.collectAsStateWithLifecycle()
    val items by app.youtube.items.collectAsStateWithLifecycle()
    val status by app.youtube.status.collectAsStateWithLifecycle()
    val version by app.youtube.version.collectAsStateWithLifecycle()
    val signedIn by app.youtube.signedIn.collectAsStateWithLifecycle()
    val recs by app.youtube.recs.collectAsStateWithLifecycle()
    val recsLoading by app.youtube.recsLoading.collectAsStateWithLifecycle()
    val recsNote by app.youtube.recsNote.collectAsStateWithLifecycle()
    val playlists by app.youtube.playlists.collectAsStateWithLifecycle()
    val playlistsLoading by app.youtube.playlistsLoading.collectAsStateWithLifecycle()
    val playlistsNote by app.youtube.playlistsNote.collectAsStateWithLifecycle()
    var signingIn by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf(YtTab.Results) }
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
            tab = YtTab.Results
            app.youtube.search(q)
        }
    }

    LaunchedEffect(sharedUrl.value) {
        sharedUrl.value?.let { pickFor = PickFor(it, ""); sharedUrl.value = null }
    }
    LaunchedEffect(Unit) { app.youtube.loadVersion() }
    LaunchedEffect(signedIn) {
        if (signedIn) {
            if (app.youtube.recs.value.isEmpty()) app.youtube.loadRecommended()
            if (app.youtube.hits.value.isEmpty()) tab = YtTab.ForYou
        } else if (tab == YtTab.ForYou || tab == YtTab.Playlists) {
            tab = YtTab.Results
        }
    }
    LaunchedEffect(tab, signedIn) {
        if (tab == YtTab.Playlists && signedIn && app.youtube.playlists.value.isEmpty()) app.youtube.loadPlaylists()
    }

    Column(Modifier.fillMaxSize()) {
        Header("YouTube") {
            YtAccountButton(signedIn, onSignIn = { signingIn = true }, onSignOut = { app.youtube.signOut() })
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                query, { query = it }, singleLine = true, placeholder = { Text("Search YouTube, or paste a link") },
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
        val tabs = if (signedIn) YtTab.entries else listOf(YtTab.Results, YtTab.Downloads)
        PrimaryTabRow(selectedTabIndex = tabs.indexOf(tab).coerceAtLeast(0), modifier = Modifier.padding(top = 4.dp)) {
            tabs.forEach { t ->
                Tab(
                    selected = tab == t, onClick = { tab = t },
                    selectedContentColor = MaterialTheme.colorScheme.onSurface,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    text = {
                        Text(
                            when (t) {
                                YtTab.ForYou -> "For you"
                                YtTab.Playlists -> "Playlists"
                                YtTab.Results -> "Results"
                                YtTab.Downloads -> if (items.isEmpty()) "Downloads" else "Downloads (${items.size})"
                            },
                        )
                    },
                )
            }
        }
        if (tab == YtTab.ForYou) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Your YouTube Music mix", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { app.youtube.loadRecommended() }, enabled = !recsLoading) { Icon(Icons.Filled.Refresh, "Refresh") }
            }
            if (recsLoading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
            if (recsNote.isNotEmpty()) {
                Text(recsNote, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium)
            }
            if (recs.isEmpty()) {
                Box(Modifier.weight(1f)) {
                    if (recsNote.isEmpty()) Empty(if (recsLoading) "Getting your YouTube Music mix…" else "Songs YouTube Music picks for you show here.")
                }
            } else {
                // A grid of cards, like YouTube's home page: one column on a phone, more on a tablet.
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(280.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    gridItems(recs, key = { it.id }) { h -> HitCard(h) { pickFor = PickFor(h.url, h.title) } }
                }
            }
        } else if (tab == YtTab.Playlists) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Your YouTube playlists", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { app.youtube.loadPlaylists() }, enabled = !playlistsLoading) { Icon(Icons.Filled.Refresh, "Refresh") }
            }
            if (playlistsLoading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
            if (playlistsNote.isNotEmpty()) {
                Text(playlistsNote, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium)
            }
            if (playlists.isEmpty()) {
                Box(Modifier.weight(1f)) {
                    if (playlistsNote.isEmpty()) Empty(if (playlistsLoading) "Getting your playlists…" else "Your YouTube playlists show here.")
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(280.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    gridItems(playlists, key = { it.id }) { h -> HitCard(h) { pickFor = PickFor(h.url, h.title, signedIn = true) } }
                }
            }
        } else if (tab == YtTab.Results) {
            if (hits.isEmpty()) {
                // Weighted so the yt-dlp and account bar below stays on screen.
                Box(Modifier.weight(1f)) { Empty("Search for a song or paste a video or playlist link. Pick a result to choose its file type and quality. A playlist link also makes a playlist. Downloads sync to your PC.") }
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
                if (version.isEmpty()) "yt-dlp" else "yt-dlp $version",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { app.youtube.update() }) { Text("Update yt-dlp") }
        }
    }

    if (signingIn) {
        SignInDialog(onCookies = { app.youtube.saveSignIn(it) }, onDismiss = { signingIn = false })
    }

    pickFor?.let { p ->
        FormatSheet(app, p, onDismiss = { pickFor = null }) { probe, index ->
            app.youtube.download(p.url, probe, probe.choices[index])
            pickFor = null
            tab = YtTab.Downloads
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
        IconButton(onClick = onClick) { Icon(Icons.Filled.Download, "Download", tint = MaterialTheme.colorScheme.primary) }
    }
}

/** A recommendation or playlist as YouTube's home page shows one: a large thumbnail with its length, then title, channel and views. */
@Composable
private fun HitCard(h: YtHit, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(bottom = 4.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))) {
            Thumbnail(h.thumbnail, Modifier.fillMaxSize())
            h.duration?.takeIf { it > 0 }?.let { d ->
                Text(
                    Formats.duration(d),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                        .background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        }
        Row(Modifier.padding(start = 4.dp, top = 8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(h.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                val sub = listOfNotNull(h.channel.ifEmpty { null }, h.views?.let { Formats.views(it) }).joinToString(" · ")
                if (sub.isNotEmpty()) {
                    Text(
                        sub, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = onClick) { Icon(Icons.Filled.Download, "Download", tint = MaterialTheme.colorScheme.primary) }
        }
    }
}

/** A red YouTube-style "Sign in" button, or once signed in, the account with "Sign out". */
@Composable
private fun YtAccountButton(signedIn: Boolean, onSignIn: () -> Unit, onSignOut: () -> Unit) {
    if (!signedIn) {
        Button(
            onClick = onSignIn,
            modifier = Modifier.padding(end = 8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed, contentColor = Color.White),
            contentPadding = PaddingValues(start = 6.dp, end = 16.dp),
        ) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, null, tint = YouTubeRed, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text("Sign in to YouTube", fontWeight = FontWeight.Bold)
        }
    } else {
        Surface(
            modifier = Modifier.padding(end = 8.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, YouTubeRed.copy(alpha = 0.5f)),
        ) {
            Row(Modifier.padding(start = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(YouTubeRed), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Person, null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Text("Signed in", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
                TextButton(
                    onClick = onSignOut,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Sign out", fontWeight = FontWeight.SemiBold) }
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
        app.youtube.lookup(p.url, p.signedIn).onSuccess { probe = it }.onFailure { error = it.message ?: "Couldn't read that link." }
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
