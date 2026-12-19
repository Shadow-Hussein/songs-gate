package com.songsgate.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.songsgate.player.data.Facet
import com.songsgate.player.data.SongFilter
import com.songsgate.player.data.SortBy
import com.songsgate.player.data.TrackRow

private fun facetLabel(f: Facet, value: String): String = when {
    value.isNotEmpty() -> if (f == Facet.TYPE) value.uppercase() else value
    f == Facet.ARTIST -> "Unknown artist"
    f == Facet.ALBUM -> "No album"
    else -> "Other"
}

private fun facetHeading(f: Facet) = when (f) {
    Facet.ARTIST -> "Artist"
    Facet.ALBUM -> "Album"
    Facet.TYPE -> "File type"
}

/**
 * Ticks for the list's artists, albums and file types, counted over the whole list ([rows]).
 * The library's sheet also picks its order.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilterSheet(
    filter: SongFilter,
    rows: List<TrackRow>,
    library: Boolean,
    onChange: (SongFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    val tracks = remember(rows) { rows.map { it.track } }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding()) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (library) "Sort and filter" else "Filter",
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { onChange(filter.cleared()) }, enabled = filter.isActive) { Text("Clear") }
                }
                Text(
                    "Show only the songs you tick. " +
                        (if (library) "The library" else "This playlist") + " keeps its filter on this phone.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            if (library) item {
                SectionLabel("Sort by")
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (by in SortBy.entries) {
                        if (by == SortBy.REVERSE) continue
                        FilterChip(
                            selected = filter.sortBy == by,
                            onClick = { onChange(filter.copy(sort = by.key)) },
                            label = { Text(by.label) },
                        )
                    }
                }
            }
            item {
                CheckRow("Only songs not on this phone", "", filter.missing) { onChange(filter.copy(missing = !filter.missing)) }
            }
            for (f in Facet.entries) {
                val counts = filter.facet(f, tracks)
                if (counts.isEmpty()) continue
                item(key = "h-${f.key}") { SectionLabel(facetHeading(f)) }
                items(counts, key = { "${f.key}-${it.value}" }) { c ->
                    CheckRow(facetLabel(f, c.value), c.count.toString(), c.checked) { onChange(filter.toggled(f, c.value)) }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun CheckRow(label: String, count: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(start = 8.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(count, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

/** "Showing 3 of 40 songs", with a way out, while a filter hides songs. */
@Composable
internal fun FilteredBar(shown: Int, total: Int, onClear: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Showing $shown of $total songs",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onClear) { Text("Clear filters") }
    }
}
