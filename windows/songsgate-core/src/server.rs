//! The hub's HTTP server (see docs/sync-protocol.md).

use std::collections::HashMap;
use std::net::{IpAddr, SocketAddr};
use std::path::PathBuf;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, Mutex, RwLock};
use std::time::{Duration, Instant};

use axum::body::Body;
use axum::extract::{ConnectInfo, DefaultBodyLimit, Path, Query, Request, State};
use axum::http::{HeaderMap, StatusCode, header};
use axum::middleware::{self, Next};
use axum::response::{IntoResponse, Response};
use axum::routing::{get, post};
use axum::{Json, Router};
use futures_util::StreamExt;
use serde::Deserialize;
use serde_json::json;
use sha2::{Digest, Sha256};
use tokio::io::AsyncWriteExt;
use tower::ServiceExt;
use tower_http::services::ServeFile;

use crate::db::{Db, SeqMode};
use crate::library::unique_path;
use crate::model::{ChangeSet, ChangesResponse, Peer};
use crate::{PROTOCOL, now_ms};

const CODE_LIFETIME: Duration = Duration::from_secs(300);
const MAX_FAILURES: u32 = 5;
/// How long `GET /wait` holds a request open when nothing changes.
const WAIT_TIME: Duration = Duration::from_secs(25);
const WAIT_POLL: Duration = Duration::from_millis(500);
/// A device counts as connected this long after its last request.
const ONLINE_FOR: Duration = Duration::from_secs(40);

struct Pairing {
    code: String,
    created: Instant,
    failures: u32,
}

impl Pairing {
    fn new() -> Self {
        let n = uuid::Uuid::new_v4().as_u128() % 1_000_000;
        Pairing { code: format!("{n:06}"), created: Instant::now(), failures: 0 }
    }
}

pub struct Hub {
    pub db: Arc<Mutex<Db>>,
    pub root: Arc<RwLock<PathBuf>>,
    pairing: Mutex<Pairing>,
    on_change: Box<dyn Fn() + Send + Sync>,
    /// Bumped by "Sync now" on the PC; part of the `/wait` token.
    nudges: AtomicU64,
    /// When each paired device last made a request.
    seen: Mutex<HashMap<String, Instant>>,
}

impl Hub {
    pub fn new(db: Arc<Mutex<Db>>, root: Arc<RwLock<PathBuf>>, on_change: impl Fn() + Send + Sync + 'static) -> Self {
        Hub {
            db,
            root,
            pairing: Mutex::new(Pairing::new()),
            on_change: Box::new(on_change),
            nudges: AtomicU64::new(0),
            seen: Mutex::new(HashMap::new()),
        }
    }

    /// Asks every device waiting on `/wait` to sync now.
    pub fn request_sync(&self) {
        self.nudges.fetch_add(1, Ordering::Relaxed);
    }

    /// Ids of paired devices that made a request recently (a phone with the app open keeps one waiting).
    pub fn online(&self) -> Vec<String> {
        let seen = self.seen.lock().unwrap();
        seen.iter().filter(|(_, t)| t.elapsed() < ONLINE_FOR).map(|(id, _)| id.clone()).collect()
    }

    /// Notes a request from `device`, and reports a device that just came online.
    fn saw(&self, device: &str) {
        let was_online = self
            .seen
            .lock()
            .unwrap()
            .insert(device.to_string(), Instant::now())
            .is_some_and(|t| t.elapsed() < ONLINE_FOR);
        if !was_online {
            self.changed();
        }
    }

    /// Changes when the device has something to pull or the PC asked it to sync.
    fn wait_token(&self, device: &str) -> Result<String, ApiError> {
        let seq = self.db.lock().unwrap().latest_seq_from_others(device).map_err(internal)?;
        Ok(format!("{seq}.{}", self.nudges.load(Ordering::Relaxed)))
    }

    /// The current pairing code and the seconds until it changes.
    pub fn pair_code(&self) -> (String, u64) {
        let mut p = self.pairing.lock().unwrap();
        if p.created.elapsed() >= CODE_LIFETIME {
            *p = Pairing::new();
        }
        (p.code.clone(), CODE_LIFETIME.saturating_sub(p.created.elapsed()).as_secs())
    }

    fn changed(&self) {
        (self.on_change)();
    }
}

type Shared = Arc<Hub>;
type ApiError = (StatusCode, Json<serde_json::Value>);

fn err(code: StatusCode, msg: &str) -> ApiError {
    (code, Json(json!({ "error": msg })))
}

fn internal(e: impl std::fmt::Display) -> ApiError {
    err(StatusCode::INTERNAL_SERVER_ERROR, &e.to_string())
}

pub fn token_hash(token: &str) -> String {
    hex::encode(Sha256::digest(token.as_bytes()))
}

pub fn router(hub: Shared) -> Router {
    Router::new()
        .route("/info", get(info))
        .route("/pair", post(pair))
        .route("/changes", get(get_changes).post(post_changes))
        .route("/missing", get(missing))
        .route("/wait", get(wait))
        .route("/files/{id}", get(get_file).put(put_file).layer(DefaultBodyLimit::disable()))
        .layer(DefaultBodyLimit::max(64 << 20))
        .layer(middleware::from_fn(lan_only))
        .with_state(hub)
}

pub async fn serve(hub: Shared, listener: tokio::net::TcpListener) -> anyhow::Result<()> {
    axum::serve(listener, router(hub).into_make_service_with_connect_info::<SocketAddr>()).await?;
    Ok(())
}

pub fn is_lan(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => v4.is_loopback() || v4.is_private() || v4.is_link_local(),
        IpAddr::V6(v6) => {
            if let Some(v4) = v6.to_ipv4_mapped() {
                return is_lan(IpAddr::V4(v4));
            }
            let first = v6.segments()[0];
            v6.is_loopback() || (first & 0xfe00) == 0xfc00 || (first & 0xffc0) == 0xfe80
        }
    }
}

async fn lan_only(ConnectInfo(addr): ConnectInfo<SocketAddr>, req: Request, next: Next) -> Response {
    if !is_lan(addr.ip()) {
        return err(StatusCode::FORBIDDEN, "only devices on the local network may connect").into_response();
    }
    next.run(req).await
}

fn auth(hub: &Hub, headers: &HeaderMap) -> Result<Peer, ApiError> {
    let token = headers
        .get(header::AUTHORIZATION)
        .and_then(|v| v.to_str().ok())
        .and_then(|v| v.strip_prefix("Bearer "))
        .ok_or_else(|| err(StatusCode::UNAUTHORIZED, "missing token"))?;
    let peer = hub
        .db
        .lock()
        .unwrap()
        .peer_by_token_hash(&token_hash(token.trim()))
        .map_err(internal)?
        .ok_or_else(|| err(StatusCode::UNAUTHORIZED, "unknown token, pair again"))?;
    hub.saw(&peer.device_id);
    Ok(peer)
}

async fn info(State(hub): State<Shared>) -> Result<Json<serde_json::Value>, ApiError> {
    let db = hub.db.lock().unwrap();
    Ok(Json(json!({
        "app": "songs-gate",
        "protocol": PROTOCOL,
        "hub_id": db.device_id(),
        "hub_name": db.device_name().map_err(internal)?,
    })))
}

#[derive(Deserialize)]
struct PairRequest {
    code: String,
    device_id: String,
    device_name: String,
}

async fn pair(State(hub): State<Shared>, Json(req): Json<PairRequest>) -> Result<Json<serde_json::Value>, ApiError> {
    {
        let mut p = hub.pairing.lock().unwrap();
        if p.created.elapsed() >= CODE_LIFETIME {
            *p = Pairing::new();
        }
        if req.code.trim() != p.code {
            p.failures += 1;
            if p.failures >= MAX_FAILURES {
                *p = Pairing::new();
            }
            return Err(err(StatusCode::FORBIDDEN, "bad code"));
        }
        *p = Pairing::new();
    }
    if req.device_id.trim().is_empty() {
        return Err(err(StatusCode::BAD_REQUEST, "device_id is required"));
    }
    let token = format!("{}{}", uuid::Uuid::new_v4().simple(), uuid::Uuid::new_v4().simple());
    let (hub_id, hub_name) = {
        let db = hub.db.lock().unwrap();
        db.add_peer(&req.device_id, req.device_name.trim(), &token_hash(&token)).map_err(internal)?;
        (db.device_id().to_string(), db.device_name().map_err(internal)?)
    };
    hub.changed();
    Ok(Json(json!({ "token": token, "hub_id": hub_id, "hub_name": hub_name })))
}

#[derive(Deserialize)]
struct Since {
    #[serde(default)]
    since: i64,
}

async fn get_changes(
    State(hub): State<Shared>,
    headers: HeaderMap,
    Query(q): Query<Since>,
) -> Result<Json<ChangesResponse>, ApiError> {
    let peer = auth(&hub, &headers)?;
    let db = hub.db.lock().unwrap();
    let (cursor, ch) = db.changes_since(q.since, &peer.device_id).map_err(internal)?;
    db.touch_peer(&peer.device_id).map_err(internal)?;
    Ok(Json(ChangesResponse { cursor, tracks: ch.tracks, playlists: ch.playlists }))
}

async fn post_changes(
    State(hub): State<Shared>,
    headers: HeaderMap,
    Json(changes): Json<ChangeSet>,
) -> Result<Json<serde_json::Value>, ApiError> {
    let peer = auth(&hub, &headers)?;
    let applied = {
        let db = hub.db.lock().unwrap();
        let applied = db.apply_remote(&changes, SeqMode::Bump).map_err(internal)?;
        db.touch_peer(&peer.device_id).map_err(internal)?;
        applied
    };
    for p in &applied.removed_paths {
        let _ = std::fs::remove_file(p);
    }
    hub.changed();
    Ok(Json(json!({ "applied": applied.count })))
}

#[derive(Deserialize)]
struct After {
    after: Option<String>,
}

/// Long poll: answers once the token differs from `after`, or after `WAIT_TIME`.
async fn wait(State(hub): State<Shared>, headers: HeaderMap, Query(q): Query<After>) -> Result<Json<serde_json::Value>, ApiError> {
    let peer = auth(&hub, &headers)?;
    let deadline = Instant::now() + WAIT_TIME;
    loop {
        let token = hub.wait_token(&peer.device_id)?;
        if q.after.as_deref() != Some(token.as_str()) || Instant::now() >= deadline {
            hub.saw(&peer.device_id);
            return Ok(Json(json!({ "token": token })));
        }
        tokio::time::sleep(WAIT_POLL).await;
    }
}

async fn missing(State(hub): State<Shared>, headers: HeaderMap) -> Result<Json<serde_json::Value>, ApiError> {
    auth(&hub, &headers)?;
    let ids = hub.db.lock().unwrap().missing_track_ids().map_err(internal)?;
    Ok(Json(json!({ "track_ids": ids })))
}

async fn get_file(State(hub): State<Shared>, Path(id): Path<String>, req: Request) -> Result<Response, ApiError> {
    auth(&hub, req.headers())?;
    let path = hub
        .db
        .lock()
        .unwrap()
        .track(&id)
        .map_err(internal)?
        .filter(|r| !r.track.deleted)
        .and_then(|r| r.path)
        .filter(|p| std::path::Path::new(p).exists())
        .ok_or_else(|| err(StatusCode::NOT_FOUND, "no file for this track"))?;
    let res = ServeFile::new(path).oneshot(req).await.map_err(internal)?;
    Ok(res.map(Body::new))
}

async fn put_file(
    State(hub): State<Shared>,
    Path(id): Path<String>,
    headers: HeaderMap,
    body: Body,
) -> Result<Json<serde_json::Value>, ApiError> {
    auth(&hub, &headers)?;
    let row = hub
        .db
        .lock()
        .unwrap()
        .track(&id)
        .map_err(internal)?
        .filter(|r| !r.track.deleted)
        .ok_or_else(|| err(StatusCode::NOT_FOUND, "unknown track, push its record first"))?;
    if row.path.as_deref().is_some_and(|p| std::path::Path::new(p).exists()) {
        return Ok(Json(json!({ "stored": false, "reason": "already here" })));
    }
    let root = hub.root.read().unwrap().clone();
    tokio::fs::create_dir_all(&root).await.map_err(internal)?;
    let tmp = root.join(format!(".sg-upload-{}.part", uuid::Uuid::new_v4().simple()));
    let result = async {
        let mut file = tokio::fs::File::create(&tmp).await.map_err(internal)?;
        let mut hasher = Sha256::new();
        let mut stream = body.into_data_stream();
        while let Some(chunk) = stream.next().await {
            let chunk = chunk.map_err(|e| err(StatusCode::BAD_REQUEST, &e.to_string()))?;
            hasher.update(&chunk);
            file.write_all(&chunk).await.map_err(internal)?;
        }
        file.flush().await.map_err(internal)?;
        drop(file);
        if hex::encode(hasher.finalize()) != id {
            return Err(err(StatusCode::BAD_REQUEST, "sha256 does not match the track id"));
        }
        let dest = unique_path(&root, &row.track.file_name);
        tokio::fs::rename(&tmp, &dest).await.map_err(internal)?;
        Ok(dest)
    }
    .await;
    let dest = match result {
        Ok(d) => d,
        Err(e) => {
            let _ = tokio::fs::remove_file(&tmp).await;
            return Err(e);
        }
    };
    hub.db.lock().unwrap().set_track_path(&id, Some(&dest.to_string_lossy())).map_err(internal)?;
    hub.changed();
    Ok(Json(json!({ "stored": true, "at": now_ms() })))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::model::Track;

    async fn start() -> (Shared, String, tempfile::TempDir) {
        let dir = tempfile::tempdir().unwrap();
        let db = Arc::new(Mutex::new(Db::open_in_memory().unwrap()));
        let hub = Arc::new(Hub::new(db, Arc::new(RwLock::new(dir.path().to_path_buf())), || {}));
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let base = format!("http://{}", listener.local_addr().unwrap());
        tokio::spawn(serve(hub.clone(), listener));
        (hub, base, dir)
    }

    #[tokio::test]
    async fn pair_then_sync_records_and_files() {
        let (hub, base, dir) = start().await;
        let c = reqwest::Client::new();

        let info: serde_json::Value = c.get(format!("{base}/info")).send().await.unwrap().json().await.unwrap();
        assert_eq!(info["protocol"], 1);

        assert_eq!(c.get(format!("{base}/changes")).send().await.unwrap().status(), 401);
        let bad = c
            .post(format!("{base}/pair"))
            .json(&json!({"code": "nope", "device_id": "phone", "device_name": "Phone"}))
            .send()
            .await
            .unwrap();
        assert_eq!(bad.status(), 403);

        let code = hub.pair_code().0;
        let paired: serde_json::Value = c
            .post(format!("{base}/pair"))
            .json(&json!({"code": code, "device_id": "phone", "device_name": "Phone"}))
            .send()
            .await
            .unwrap()
            .json()
            .await
            .unwrap();
        let token = paired["token"].as_str().unwrap().to_string();
        assert_eq!(token.len(), 64);
        assert_ne!(hub.pair_code().0, code, "code changes after use");

        // the hub has a track with a file
        let hub_file = dir.path().join("hub.mp3");
        std::fs::write(&hub_file, b"hub bytes").unwrap();
        let hub_id = crate::library::hash_file(&hub_file).unwrap().0;
        hub.db
            .lock()
            .unwrap()
            .add_local_track(
                Track { id: hub_id.clone(), file_name: "hub.mp3".into(), title: "Hub".into(), ..Default::default() },
                &hub_file.to_string_lossy(),
            )
            .unwrap();

        let ch: ChangesResponse = c
            .get(format!("{base}/changes?since=0"))
            .bearer_auth(&token)
            .send()
            .await
            .unwrap()
            .json()
            .await
            .unwrap();
        assert_eq!(ch.tracks.len(), 1);
        assert!(ch.cursor > 0);

        // download with a range
        let part = c
            .get(format!("{base}/files/{hub_id}"))
            .bearer_auth(&token)
            .header("Range", "bytes=4-")
            .send()
            .await
            .unwrap();
        assert_eq!(part.status(), 206);
        assert_eq!(part.bytes().await.unwrap().as_ref(), b"bytes");

        // the phone pushes a track record, then its file
        let bytes = b"phone bytes".to_vec();
        let phone_id = hex::encode(Sha256::digest(&bytes));
        let t = Track {
            id: phone_id.clone(),
            file_name: "phone.m4a".into(),
            title: "Phone".into(),
            updated_at: 10,
            updated_by: "phone".into(),
            ..Default::default()
        };
        let res: serde_json::Value = c
            .post(format!("{base}/changes"))
            .bearer_auth(&token)
            .json(&ChangeSet { tracks: vec![t], playlists: vec![] })
            .send()
            .await
            .unwrap()
            .json()
            .await
            .unwrap();
        assert_eq!(res["applied"], 1);
        let missing: serde_json::Value =
            c.get(format!("{base}/missing")).bearer_auth(&token).send().await.unwrap().json().await.unwrap();
        assert_eq!(missing["track_ids"][0], phone_id.as_str());

        let wrong = c
            .put(format!("{base}/files/{phone_id}"))
            .bearer_auth(&token)
            .body(b"tampered".to_vec())
            .send()
            .await
            .unwrap();
        assert_eq!(wrong.status(), 400);
        let ok = c.put(format!("{base}/files/{phone_id}")).bearer_auth(&token).body(bytes).send().await.unwrap();
        assert_eq!(ok.status(), 200);
        assert_eq!(std::fs::read(dir.path().join("phone.m4a")).unwrap(), b"phone bytes");
        assert!(hub.db.lock().unwrap().missing_track_ids().unwrap().is_empty());

        // the phone's own version is not sent back to it
        let ch: ChangesResponse = c
            .get(format!("{base}/changes?since={}", ch.cursor))
            .bearer_auth(&token)
            .send()
            .await
            .unwrap()
            .json()
            .await
            .unwrap();
        assert!(ch.tracks.is_empty());
    }

    #[tokio::test]
    async fn wait_answers_on_sync_now_and_hub_changes() {
        let (hub, base, _dir) = start().await;
        let c = reqwest::Client::new();
        let code = hub.pair_code().0;
        let paired: serde_json::Value = c
            .post(format!("{base}/pair"))
            .json(&json!({"code": code, "device_id": "phone", "device_name": "Phone"}))
            .send()
            .await
            .unwrap()
            .json()
            .await
            .unwrap();
        let token = paired["token"].as_str().unwrap().to_string();
        let wait = |after: Option<String>| {
            let (c, base, token) = (c.clone(), base.clone(), token.clone());
            tokio::spawn(async move {
                let url = match after {
                    Some(a) => format!("{base}/wait?after={a}"),
                    None => format!("{base}/wait"),
                };
                let v: serde_json::Value = c.get(url).bearer_auth(token).send().await.unwrap().json().await.unwrap();
                v["token"].as_str().unwrap().to_string()
            })
        };

        let t0 = wait(None).await.unwrap();
        assert_eq!(hub.online(), vec!["phone".to_string()]);

        let pending = wait(Some(t0.clone()));
        tokio::time::sleep(Duration::from_millis(700)).await;
        assert!(!pending.is_finished(), "nothing changed yet");
        hub.request_sync();
        let t1 = tokio::time::timeout(Duration::from_secs(3), pending).await.unwrap().unwrap();
        assert_ne!(t1, t0);

        // a change on the PC wakes it too, a change pushed by the phone itself doesn't
        let phone_track = Track { id: "p".into(), file_name: "p.m4a".into(), updated_at: 5, updated_by: "phone".into(), ..Default::default() };
        hub.db.lock().unwrap().apply_remote(&ChangeSet { tracks: vec![phone_track], playlists: vec![] }, SeqMode::Bump).unwrap();
        let pending = wait(Some(t1.clone()));
        tokio::time::sleep(Duration::from_millis(1200)).await;
        assert!(!pending.is_finished(), "the phone's own change");
        hub.db.lock().unwrap().create_playlist("From the PC", "").unwrap();
        let t2 = tokio::time::timeout(Duration::from_secs(3), pending).await.unwrap().unwrap();
        assert_ne!(t2, t1);
    }

    #[test]
    fn lan_ranges() {
        for ok in ["127.0.0.1", "10.1.2.3", "192.168.1.5", "172.20.0.1", "169.254.1.1", "::1", "fe80::1", "fd00::1"] {
            assert!(is_lan(ok.parse().unwrap()), "{ok}");
        }
        for bad in ["8.8.8.8", "172.32.0.1", "2001:4860::8888"] {
            assert!(!is_lan(bad.parse().unwrap()), "{bad}");
        }
    }
}
