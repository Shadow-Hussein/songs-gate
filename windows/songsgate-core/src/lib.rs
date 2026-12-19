//! Library, sync rules and the hub server for Songs;Gate.
//! The protocol is described in `docs/sync-protocol.md` at the repo root.

pub mod art;
pub mod clock;
pub mod db;
pub mod filter;
pub mod library;
pub mod mdns;
pub mod merge;
pub mod model;
pub mod server;
pub mod sort;
pub mod youtube;

pub const APP_NAME: &str = "Songs;Gate";
pub const PROTOCOL: u32 = 1;
pub const DEFAULT_PORT: u16 = 52801;
pub const SERVICE_TYPE: &str = "_songsgate._tcp.local.";

pub fn now_ms() -> i64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}
