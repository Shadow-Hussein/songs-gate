//! The light or dark look: the user's choice, kept on this PC, and whether Windows apps are set to dark.

use std::sync::atomic::{AtomicBool, Ordering};

use windows::Foundation::TypedEventHandler;
use windows::UI::ViewManagement::{UIColorType, UISettings};
use windows::Win32::Foundation::HWND;
use windows::Win32::Graphics::Dwm::{DWMWA_USE_IMMERSIVE_DARK_MODE, DwmSetWindowAttribute};
use wry::raw_window_handle::{HasWindowHandle as _, RawWindowHandle};

/// The `Theme.mode` for the "theme" meta value: 0 follows Windows, 1 light, 2 dark.
pub fn mode_from_meta(value: Option<&str>) -> i32 {
    match value {
        Some("light") => 1,
        Some("dark") => 2,
        _ => 0,
    }
}

pub fn mode_to_meta(mode: i32) -> &'static str {
    match mode {
        1 => "light",
        2 => "dark",
        _ => "system",
    }
}

/// Dark apps draw light text, so a light foreground means dark mode.
fn is_dark(s: &UISettings) -> bool {
    s.GetColorValue(UIColorType::Foreground).is_ok_and(|c| u32::from(c.R) + u32::from(c.G) + u32::from(c.B) > 384)
}

pub fn system_dark() -> bool {
    UISettings::new().is_ok_and(|s| is_dark(&s))
}

/// Calls `changed` (on another thread) whenever Windows switches between light and dark apps.
pub fn watch(changed: impl Fn(bool) + Send + Sync + 'static) {
    let Ok(settings) = UISettings::new() else { return };
    let last = AtomicBool::new(is_dark(&settings));
    let handler = TypedEventHandler::new(move |s: windows_core::Ref<UISettings>, _| {
        // The event also fires for accent and other colour changes.
        if let Some(s) = s.as_ref() {
            let dark = is_dark(s);
            if last.swap(dark, Ordering::Relaxed) != dark {
                changed(dark);
            }
        }
        Ok(())
    });
    if settings.ColorValuesChanged(&handler).is_ok() {
        // The handler lives as long as the settings object, so keep it for the app's lifetime.
        std::mem::forget(settings);
    }
}

/// Draws the window's title bar light or dark to match the app; Windows otherwise follows its own
/// setting. `false` while the native window isn't made yet.
pub fn title_bar(window: &slint::Window, dark: bool) -> bool {
    let handle = window.window_handle();
    let Ok(h) = handle.window_handle() else { return false };
    let RawWindowHandle::Win32(w) = h.as_raw() else { return false };
    let value = windows::core::BOOL::from(dark);
    unsafe {
        DwmSetWindowAttribute(
            HWND(w.hwnd.get() as _),
            DWMWA_USE_IMMERSIVE_DARK_MODE,
            (&raw const value).cast(),
            size_of_val(&value) as u32,
        )
    }
    .is_ok()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn meta_round_trips() {
        for mode in 0..3 {
            assert_eq!(mode_from_meta(Some(mode_to_meta(mode))), mode);
        }
        assert_eq!(mode_from_meta(None), 0);
        assert_eq!(mode_from_meta(Some("blue")), 0);
    }
}
