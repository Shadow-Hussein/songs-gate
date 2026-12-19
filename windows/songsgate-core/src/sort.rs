//! Sorting a playlist's songs. The Android app does the same in `data/PlaylistSort.kt`;
//! both run `docs/test-vectors/sort.json`.

use std::cmp::Ordering;
use std::collections::HashMap;

use crate::model::Track;

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum SortBy {
    Title,
    Artist,
    Album,
    /// Newest first.
    Added,
    /// Shortest first.
    Duration,
    Reverse,
}

impl SortBy {
    pub fn parse(s: &str) -> Option<SortBy> {
        Some(match s {
            "title" => SortBy::Title,
            "artist" => SortBy::Artist,
            "album" => SortBy::Album,
            "added" => SortBy::Added,
            "duration" => SortBy::Duration,
            "reverse" => SortBy::Reverse,
            _ => return None,
        })
    }

    pub fn key(self) -> &'static str {
        match self {
            SortBy::Title => "title",
            SortBy::Artist => "artist",
            SortBy::Album => "album",
            SortBy::Added => "added",
            SortBy::Duration => "duration",
            SortBy::Reverse => "reverse",
        }
    }
}

/// Ignores case; empty text goes after everything else.
pub(crate) fn text(a: &str, b: &str) -> Ordering {
    match (a.is_empty(), b.is_empty()) {
        (true, true) => Ordering::Equal,
        (true, false) => Ordering::Greater,
        (false, true) => Ordering::Less,
        _ => a.to_lowercase().cmp(&b.to_lowercase()),
    }
}

/// The playlist's ids in the new order. Ids without a known track stay at the end.
pub fn sort_playlist(ids: &[String], tracks: &HashMap<&str, &Track>, by: SortBy) -> Vec<String> {
    let (mut known, unknown): (Vec<(&String, &Track)>, Vec<&String>) = {
        let mut known = vec![];
        let mut unknown = vec![];
        for id in ids {
            match tracks.get(id.as_str()) {
                Some(t) => known.push((id, *t)),
                None => unknown.push(id),
            }
        }
        (known, unknown)
    };
    if by == SortBy::Reverse {
        known.reverse();
    } else {
        // A stable sort, so ties keep the old order.
        known.sort_by(|(_, a), (_, b)| match by {
            SortBy::Title => text(&a.title, &b.title).then_with(|| text(&a.artist, &b.artist)),
            SortBy::Artist => text(&a.artist, &b.artist)
                .then_with(|| text(&a.album, &b.album))
                .then_with(|| text(&a.title, &b.title)),
            SortBy::Album => text(&a.album, &b.album).then_with(|| text(&a.title, &b.title)),
            SortBy::Added => b.added_at.cmp(&a.added_at).then_with(|| text(&a.title, &b.title)),
            SortBy::Duration => a.duration_ms.cmp(&b.duration_ms).then_with(|| text(&a.title, &b.title)),
            SortBy::Reverse => Ordering::Equal,
        });
    }
    known.into_iter().map(|(id, _)| id.clone()).chain(unknown.into_iter().cloned()).collect()
}

/// Takes the entry at `from` out and puts it back at `to`, so the ones between shift by one
/// (dragging a song in a playlist). False if either position is outside the list.
pub fn move_entry<T>(v: &mut Vec<T>, from: usize, to: usize) -> bool {
    if from >= v.len() || to >= v.len() {
        return false;
    }
    let x = v.remove(from);
    v.insert(to, x);
    true
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn moves_an_entry() {
        let mut v = vec!["a", "b", "c", "d"];
        assert!(move_entry(&mut v, 0, 2));
        assert_eq!(v, ["b", "c", "a", "d"]);
        assert!(move_entry(&mut v, 3, 0));
        assert_eq!(v, ["d", "b", "c", "a"]);
        assert!(move_entry(&mut v, 1, 1));
        assert_eq!(v, ["d", "b", "c", "a"]);
        assert!(!move_entry(&mut v, 4, 0));
        assert!(!move_entry(&mut v, 0, 4));
    }

    #[test]
    fn sort_vectors() {
        let path = concat!(env!("CARGO_MANIFEST_DIR"), "/../../docs/test-vectors/sort.json");
        let v: serde_json::Value = serde_json::from_str(&std::fs::read_to_string(path).unwrap()).unwrap();
        let tracks: Vec<Track> = v["tracks"]
            .as_array()
            .unwrap()
            .iter()
            .map(|t| Track {
                id: t["id"].as_str().unwrap().into(),
                title: t["title"].as_str().unwrap().into(),
                artist: t["artist"].as_str().unwrap().into(),
                album: t["album"].as_str().unwrap().into(),
                duration_ms: t["duration_ms"].as_i64().unwrap(),
                added_at: t["added_at"].as_i64().unwrap(),
                ..Default::default()
            })
            .collect();
        let map: HashMap<&str, &Track> = tracks.iter().map(|t| (t.id.as_str(), t)).collect();
        let ids: Vec<String> = serde_json::from_value(v["playlist"].clone()).unwrap();
        let cases = v["cases"].as_array().unwrap();
        assert!(!cases.is_empty());
        for c in cases {
            let by = c["by"].as_str().unwrap();
            let expect: Vec<String> = serde_json::from_value(c["expect"].clone()).unwrap();
            assert_eq!(sort_playlist(&ids, &map, SortBy::parse(by).unwrap()), expect, "{by}");
        }
    }
}
