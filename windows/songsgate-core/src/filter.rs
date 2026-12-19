//! Narrowing a song list by artist, album, file type or missing file, and the library's
//! own order. Each list keeps its filter on this device only; nothing here syncs.
//! The Android app does the same in `data/SongFilter.kt`; both run
//! `docs/test-vectors/filter.json`.

use std::cmp::Ordering;
use std::collections::BTreeSet;

use serde::{Deserialize, Serialize};

use crate::model::Track;
use crate::sort::{self, SortBy};

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Facet {
    Artist,
    Album,
    Type,
}

impl Facet {
    pub const ALL: [Facet; 3] = [Facet::Artist, Facet::Album, Facet::Type];

    pub fn key(self) -> &'static str {
        match self {
            Facet::Artist => "artist",
            Facet::Album => "album",
            Facet::Type => "type",
        }
    }

    pub fn parse(s: &str) -> Option<Facet> {
        Facet::ALL.into_iter().find(|f| f.key() == s)
    }

    pub fn of(self, t: &Track) -> String {
        match self {
            Facet::Artist => t.artist.clone(),
            Facet::Album => t.album.clone(),
            Facet::Type => file_type(&t.file_name),
        }
    }
}

/// The extension in lowercase, or empty.
pub fn file_type(file_name: &str) -> String {
    match file_name.rsplit_once('.') {
        Some((_, ext)) if !ext.is_empty() && !ext.contains(['/', '\\', ' ']) => ext.to_lowercase(),
        _ => String::new(),
    }
}

#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct Filter {
    #[serde(default, skip_serializing_if = "BTreeSet::is_empty")]
    pub artists: BTreeSet<String>,
    #[serde(default, skip_serializing_if = "BTreeSet::is_empty")]
    pub albums: BTreeSet<String>,
    #[serde(default, skip_serializing_if = "BTreeSet::is_empty")]
    pub types: BTreeSet<String>,
    /// Only songs whose file isn't on this device.
    #[serde(default, skip_serializing_if = "std::ops::Not::not")]
    pub missing: bool,
    /// The library's order, a `SortBy` key; empty means by title. Playlists keep their own order.
    #[serde(default, skip_serializing_if = "String::is_empty")]
    pub sort: String,
}

/// One value a facet can be ticked to, with the songs in the list that have it.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Count {
    pub value: String,
    pub count: usize,
    pub checked: bool,
}

impl Filter {
    /// A stored filter; anything unreadable is no filter, so songs never stay hidden by mistake.
    pub fn from_json(s: &str) -> Filter {
        serde_json::from_str(s).unwrap_or_default()
    }

    pub fn to_json(&self) -> String {
        serde_json::to_string(self).unwrap_or_default()
    }

    /// Whether any song can be hidden. The sort alone hides nothing.
    pub fn is_active(&self) -> bool {
        !self.artists.is_empty() || !self.albums.is_empty() || !self.types.is_empty() || self.missing
    }

    /// Drops everything that hides songs and keeps the sort.
    pub fn clear(&mut self) {
        *self = Filter { sort: std::mem::take(&mut self.sort), ..Filter::default() };
    }

    fn set(&self, f: Facet) -> &BTreeSet<String> {
        match f {
            Facet::Artist => &self.artists,
            Facet::Album => &self.albums,
            Facet::Type => &self.types,
        }
    }

    pub fn toggle(&mut self, f: Facet, value: &str) {
        let set = match f {
            Facet::Artist => &mut self.artists,
            Facet::Album => &mut self.albums,
            Facet::Type => &mut self.types,
        };
        if !set.remove(value) {
            set.insert(value.to_string());
        }
    }

    /// `present`: the song's file is on this device.
    pub fn matches(&self, t: &Track, present: bool) -> bool {
        Facet::ALL.into_iter().all(|f| {
            let set = self.set(f);
            set.is_empty() || set.contains(&f.of(t))
        }) && (!self.missing || !present)
    }

    /// The values of `f` in the list, counted without any filter, plus ticked values no song
    /// has, so they can still be unticked.
    pub fn facet<'a>(&self, f: Facet, tracks: impl IntoIterator<Item = &'a Track>) -> Vec<Count> {
        let mut counts: std::collections::HashMap<String, usize> = Default::default();
        for t in tracks {
            *counts.entry(f.of(t)).or_default() += 1;
        }
        for v in self.set(f) {
            counts.entry(v.clone()).or_default();
        }
        let ticked = self.set(f);
        let mut out: Vec<Count> = counts
            .into_iter()
            .map(|(value, count)| Count { checked: ticked.contains(&value), value, count })
            .collect();
        out.sort_by(|a, b| order(&a.value, &b.value));
        out
    }

    /// The library's order. Reverse only makes sense for a playlist, so it reads as title.
    pub fn sort_by(&self) -> SortBy {
        SortBy::parse(&self.sort).filter(|b| *b != SortBy::Reverse).unwrap_or(SortBy::Title)
    }
}

/// Ignoring case, then exactly, so values differing only in case keep a fixed order; empty last.
fn order(a: &str, b: &str) -> Ordering {
    sort::text(a, b).then_with(|| a.cmp(b))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn vectors() -> serde_json::Value {
        let path = concat!(env!("CARGO_MANIFEST_DIR"), "/../../docs/test-vectors/filter.json");
        serde_json::from_str(&std::fs::read_to_string(path).unwrap()).unwrap()
    }

    fn tracks(v: &serde_json::Value) -> Vec<(Track, bool)> {
        v["tracks"]
            .as_array()
            .unwrap()
            .iter()
            .map(|t| {
                let track = Track {
                    id: t["id"].as_str().unwrap().into(),
                    artist: t["artist"].as_str().unwrap().into(),
                    album: t["album"].as_str().unwrap().into(),
                    file_name: t["file_name"].as_str().unwrap().into(),
                    ..Default::default()
                };
                (track, !t["missing"].as_bool().unwrap())
            })
            .collect()
    }

    #[test]
    fn filter_vectors() {
        let v = vectors();
        let tracks = tracks(&v);
        let cases = v["cases"].as_array().unwrap();
        assert!(!cases.is_empty());
        for c in cases {
            let f = Filter::from_json(&c["filter"].to_string());
            let shown: Vec<&str> =
                tracks.iter().filter(|(t, present)| f.matches(t, *present)).map(|(t, _)| t.id.as_str()).collect();
            let expect: Vec<String> = serde_json::from_value(c["shown"].clone()).unwrap();
            assert_eq!(shown, expect, "{}", c["filter"]);
            assert_eq!(f.is_active(), c["active"].as_bool().unwrap(), "{}", c["filter"]);
            // Storing and reading it back changes nothing.
            assert_eq!(Filter::from_json(&f.to_json()), f);
        }
    }

    #[test]
    fn facet_vectors() {
        let v = vectors();
        let tracks = tracks(&v);
        let fv = &v["facets"];
        let f = Filter::from_json(&fv["filter"].to_string());
        for facet in Facet::ALL {
            let got = f.facet(facet, tracks.iter().map(|(t, _)| t));
            let expect: Vec<Count> = fv[facet.key()]
                .as_array()
                .unwrap()
                .iter()
                .map(|e| Count {
                    value: e[0].as_str().unwrap().into(),
                    count: e[1].as_u64().unwrap() as usize,
                    checked: e[2].as_bool().unwrap(),
                })
                .collect();
            assert_eq!(got, expect, "{}", facet.key());
        }
    }

    #[test]
    fn toggles_and_clears_but_keeps_the_sort() {
        let mut f = Filter { sort: "artist".into(), ..Filter::default() };
        f.toggle(Facet::Artist, "Queen");
        f.toggle(Facet::Type, "m4a");
        f.missing = true;
        assert!(f.is_active());
        f.toggle(Facet::Type, "m4a");
        assert!(f.types.is_empty());
        f.clear();
        assert_eq!(f, Filter { sort: "artist".into(), ..Filter::default() });
        assert_eq!(f.sort_by(), SortBy::Artist);
        assert_eq!(Filter::from_json("not json"), Filter::default());
        assert_eq!(Filter { sort: "reverse".into(), ..Filter::default() }.sort_by(), SortBy::Title);
    }

    #[test]
    fn file_type_vectors() {
        for e in vectors()["file_types"].as_array().unwrap() {
            assert_eq!(file_type(e[0].as_str().unwrap()), e[1].as_str().unwrap(), "{}", e[0]);
        }
    }
}
