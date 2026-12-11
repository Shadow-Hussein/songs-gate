//! Small square thumbnails of cover art, for song lists.

use std::path::{Path, PathBuf};

pub use image::RgbaImage;
use image::imageops::FilterType;

/// Thumbnails are this many pixels square: sharp at 36 px on a 2x display.
pub const THUMB_SIZE: u32 = 96;

/// What the thumbnail cache knows about a track.
pub enum Cached {
    Image(RgbaImage),
    /// The track has no cover art.
    NoArt,
    Unknown,
}

fn image_path(dir: &Path, id: &str) -> PathBuf {
    dir.join(format!("{id}.png"))
}

fn none_path(dir: &Path, id: &str) -> PathBuf {
    dir.join(format!("{id}.none"))
}

/// The cached thumbnail of track `id` in `dir`. Ids are file hashes, so an entry never goes stale.
pub fn cached(dir: &Path, id: &str) -> Cached {
    if let Ok(img) = image::open(image_path(dir, id)) {
        return Cached::Image(img.to_rgba8());
    }
    if none_path(dir, id).exists() { Cached::NoArt } else { Cached::Unknown }
}

/// Makes the thumbnail of track `id` from its cover art and caches it. Without art, or with
/// art that can't be read, it remembers that the track has none.
pub fn store(dir: &Path, id: &str, cover: Option<&[u8]>) -> Option<RgbaImage> {
    let thumb = cover.and_then(|c| thumbnail(c, THUMB_SIZE));
    match &thumb {
        Some(t) => {
            let _ = t.save(image_path(dir, id));
        }
        None => {
            let _ = std::fs::write(none_path(dir, id), b"");
        }
    }
    thumb
}

/// Decodes cover art and scales it to a `size` square, cropping the longer side.
pub fn thumbnail(bytes: &[u8], size: u32) -> Option<RgbaImage> {
    let img = image::load_from_memory(bytes).ok()?;
    let side = img.width().min(img.height());
    if side == 0 {
        return None;
    }
    let x = (img.width() - side) / 2;
    let y = (img.height() - side) / 2;
    Some(img.crop_imm(x, y, side, side).resize_exact(size, size, FilterType::Triangle).to_rgba8())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn png(w: u32, h: u32) -> Vec<u8> {
        let mut out = std::io::Cursor::new(vec![]);
        RgbaImage::new(w, h).write_to(&mut out, image::ImageFormat::Png).unwrap();
        out.into_inner()
    }

    #[test]
    fn caches_thumbnails_and_missing_art() {
        let dir = tempfile::tempdir().unwrap();
        assert!(matches!(cached(dir.path(), "a"), Cached::Unknown));
        assert_eq!(store(dir.path(), "a", Some(&png(300, 200))).unwrap().dimensions(), (THUMB_SIZE, THUMB_SIZE));
        assert!(matches!(cached(dir.path(), "a"), Cached::Image(i) if i.width() == THUMB_SIZE));
        assert!(store(dir.path(), "b", None).is_none());
        assert!(matches!(cached(dir.path(), "b"), Cached::NoArt));
        assert!(store(dir.path(), "c", Some(b"broken")).is_none());
        assert!(matches!(cached(dir.path(), "c"), Cached::NoArt));
    }

    #[test]
    fn crops_to_a_square() {
        let mut src = RgbaImage::new(40, 20);
        // Left and right quarters red, middle blue: the crop keeps only the blue.
        for (x, _, p) in src.enumerate_pixels_mut() {
            *p = if (10..30).contains(&x) { image::Rgba([0, 0, 255, 255]) } else { image::Rgba([255, 0, 0, 255]) };
        }
        let mut png = std::io::Cursor::new(vec![]);
        src.write_to(&mut png, image::ImageFormat::Png).unwrap();
        let t = thumbnail(png.get_ref(), 8).unwrap();
        assert_eq!(t.dimensions(), (8, 8));
        assert!(t.pixels().all(|p| p[2] > 200 && p[0] < 50));
        assert!(thumbnail(b"not an image", 8).is_none());
    }
}
