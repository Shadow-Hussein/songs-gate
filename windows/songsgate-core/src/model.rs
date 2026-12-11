use serde::{Deserialize, Serialize};

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
pub struct Track {
    pub id: String,
    pub file_name: String,
    pub title: String,
    #[serde(default)]
    pub artist: String,
    #[serde(default)]
    pub album: String,
    #[serde(default)]
    pub duration_ms: i64,
    #[serde(default)]
    pub size: i64,
    #[serde(default)]
    pub added_at: i64,
    pub updated_at: i64,
    pub updated_by: String,
    #[serde(default)]
    pub deleted: bool,
}

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
pub struct Playlist {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub track_ids: Vec<String>,
    #[serde(default)]
    pub source_url: String,
    pub updated_at: i64,
    pub updated_by: String,
    #[serde(default)]
    pub deleted: bool,
}

/// A track plus the device-local columns that are never synced.
#[derive(Clone, Debug, PartialEq)]
pub struct TrackRow {
    pub track: Track,
    /// Where the file is on this device, if it is here.
    pub path: Option<String>,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
pub struct ChangeSet {
    #[serde(default)]
    pub tracks: Vec<Track>,
    #[serde(default)]
    pub playlists: Vec<Playlist>,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
pub struct ChangesResponse {
    pub cursor: i64,
    #[serde(default)]
    pub tracks: Vec<Track>,
    #[serde(default)]
    pub playlists: Vec<Playlist>,
}

#[derive(Clone, Debug)]
pub struct Peer {
    pub device_id: String,
    pub name: String,
    pub paired_at: i64,
    pub last_sync: i64,
}

/// Result of applying remote records.
#[derive(Debug, Default)]
pub struct Applied {
    pub count: usize,
    /// Files to delete because their track became a tombstone.
    pub removed_paths: Vec<String>,
}
