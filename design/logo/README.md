# Songs;Gate logo

The semicolon is the mark: a small gear for the dot and an eighth note for the comma (the note head has a comma's tail). The style is worn black ink, a serif wordmark and a rough brush line underneath.

There are two themes, light (ink `#111111` on paper `#ffffff`) and dark (`#f2f2f2` on `#111111`).

| File | Use |
| --- | --- |
| `wordmark-{light,dark}.svg` | Full logo on its background |
| `wordmark-{light,dark}-transparent.svg` | Full logo to place over the app's own background |
| `icon-{light,dark}.svg` | App icon, 48 px and up (worn ink, brush line) |
| `icon-small-{light,dark}.svg` | App icon below 48 px: clean, bigger mark, thicker stem |
| `png/` | The same files as PNGs: wordmarks 1920 px wide, icons 1024/512/256 and small icons 48/32/24/16 |

The SVGs use SVG filters for the worn look. Where filters don't render (Android vector drawables), use the PNGs.

`make_logo.py` rebuilds the SVGs (needs `fontTools` and Bitstream Charter Bold), and `render_png.js` re-renders `png/` with Playwright. Edit the script, not the SVGs.
