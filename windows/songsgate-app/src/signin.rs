//! Signing in to YouTube: Google's sign-in page in a WebView2 window. Once it reaches YouTube
//! signed in, its YouTube cookies are saved as a cookies file for yt-dlp.

use std::cell::Cell;
use std::path::Path;
use std::rc::Rc;

use anyhow::Result;
use slint::ComponentHandle;
use wry::raw_window_handle::HasWindowHandle as _;
use songsgate_core::youtube::{self, WebCookie};

use crate::SignInWindow;

pub struct SignIn {
    // Fields drop in order: the page before the window it sits in.
    webview: Option<wry::WebView>,
    context: wry::WebContext,
    pub window: SignInWindow,
    closed: Rc<Cell<bool>>,
}

impl SignIn {
    /// Shows the sign-in window; `attach` then puts the page in it. `on_close` runs when the user closes it.
    pub fn open(data_dir: &Path, on_close: impl Fn() + 'static) -> Result<SignIn> {
        let window = SignInWindow::new()?;
        let closed = Rc::new(Cell::new(false));
        let c = closed.clone();
        window.window().on_close_requested(move || {
            c.set(true);
            on_close();
            slint::CloseRequestResponse::HideWindow
        });
        window.show()?;
        Ok(SignIn { webview: None, context: wry::WebContext::new(Some(data_dir.to_path_buf())), window, closed })
    }

    pub fn closed(&self) -> bool {
        self.closed.get()
    }

    /// Puts Google's sign-in page in the window. `Ok(false)`: the native window isn't made yet,
    /// so try again shortly. `reached_youtube` gets each YouTube page that finishes loading.
    pub fn attach(&mut self, reached_youtube: impl Fn(String) + 'static) -> Result<bool> {
        let w = self.window.window();
        let handle = w.window_handle();
        if handle.window_handle().is_err() {
            return Ok(false);
        }
        let size = w.size().to_logical(w.scale_factor());
        let top = self.window.get_header_height();
        let webview = wry::WebViewBuilder::new_with_web_context(&mut self.context)
            // A private session: each sign-in starts fresh, and signing out leaves nothing behind.
            .with_incognito(true)
            .with_url(youtube::SIGN_IN_URL)
            .with_bounds(wry::Rect {
                position: wry::dpi::LogicalPosition::new(0.0, top as f64).into(),
                size: wry::dpi::LogicalSize::new(size.width as f64, (size.height - top).max(0.0) as f64).into(),
            })
            .with_on_page_load_handler(move |event, url| {
                if matches!(event, wry::PageLoadEvent::Finished) && youtube::is_youtube_page(&url) {
                    reached_youtube(url);
                }
            })
            .build_as_child(&handle)?;
        self.webview = Some(webview);
        Ok(true)
    }

    /// Goes to a YouTube page with no scripts, where the cookies stay put while they are saved.
    pub fn park(&self) {
        if let Some(w) = &self.webview {
            let _ = w.load_url(youtube::PARK_URL);
        }
    }

    /// The cookies file to save, once the page is signed in to YouTube.
    pub fn cookie_file(&self) -> Option<String> {
        let cookies = self.webview.as_ref()?.cookies_for_url("https://www.youtube.com").ok()?;
        let cookies: Vec<WebCookie> = cookies
            .iter()
            .map(|c| WebCookie {
                name: c.name().into(),
                value: c.value().into(),
                domain: c.domain().unwrap_or("youtube.com").trim_start_matches('.').into(),
                path: c.path().unwrap_or("/").into(),
                secure: c.secure().unwrap_or(false),
                expires: c.expires_datetime().map_or(0, |t| t.unix_timestamp()),
            })
            .collect();
        let file = youtube::cookie_file(&cookies);
        youtube::signed_in(&file).then_some(file)
    }
}
