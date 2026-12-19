"""Builds the Songs;Gate logo files in this folder.

The wordmark's letters are written out as paths so the files look the same on every
device. Needs fontTools and Bitstream Charter Bold (Type 1), for example:
    python make_logo.py /usr/share/fonts/X11/Type1/c0632bt_.pfb
Then render PNGs from the SVGs (render_png.js does it with Playwright).
"""
import math, os, sys
from fontTools.t1Lib import T1Font
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.basePen import NullPen
from fontTools.pens.transformPen import TransformPen

OUT = os.path.dirname(os.path.abspath(__file__))
THEMES = {"light": ("#111111", "#ffffff"), "dark": ("#f2f2f2", "#111111")}

def teeth(cx, cy, ro, ri, n):
    pts = []
    for i in range(n * 4):
        a = 2 * math.pi * i / (n * 4) - math.pi / 2
        k = i % 4
        r = ro if k in (1, 2) else ri
        a += (math.pi / (n * 4)) * 0.3 * (1 if k == 1 else -1 if k == 2 else 0)
        pts.append(f"{cx + r * math.cos(a):.1f},{cy + r * math.sin(a):.1f}")
    return "M" + " L".join(pts) + "Z"

def circ(cx, cy, r, sweep=0):
    return f"M{cx + r:.1f},{cy} a{r},{r} 0 1 {sweep} {-2 * r:.1f},0 a{r},{r} 0 1 {sweep} {2 * r:.1f},0Z"

def head(x, y):
    return f'<ellipse cx="{x}" cy="{y}" rx="13" ry="9.5" transform="rotate(-24 {x} {y})"/>'

def mark(cx, top, s, fill, stem=5):
    """The semicolon: a gear for the dot, an eighth note for the comma (its head has a comma tail)."""
    x2 = 5.5 + stem
    return (f'<g transform="translate({cx},{top}) scale({s})" fill="{fill}">'
            f'<path fill-rule="evenodd" d="{teeth(-14, 2, 14, 10.5, 8)} {circ(-14, 2, 4.2, 1)}"/>'
            + head(-4, 50)
            + f'<path d="M5.5,48 L{x2},46 L{x2},-14 L5.5,-14 Z"/>'
            f'<path d="M5.5,-16 L{x2},-16 C{x2 + 1.5},-6 22,-2 27,8 C31,16 30,26 25,33 C27,24 24,16 18,12 C14,9 {x2},8 {x2},6 Z"/>'
            '<path d="M5,54 C5,66 -2,76 -13,82 C-6,74 -4,66 -5,58 Z"/></g>')

def brush(x1, x2, y, h):
    m = (x1 + x2) / 2
    return (f"M{x1},{y} C{x1 + 60},{y - h * .5} {m - 80},{y - h} {m},{y - h * .8} "
            f"C{m + 120},{y - h * .6} {x2 - 80},{y - h * .9} {x2},{y - 1} "
            f"C{x2 - 90},{y + h * .4} {m + 80},{y + h * .7} {m},{y + h * .5} "
            f"C{m - 140},{y + h * .3} {x1 + 90},{y + h * .6} {x1},{y}Z")

def text_path(font, text, x, baseline, size, spacing, anchor="start"):
    gs = font.getGlyphSet()
    for c in set(text):
        gs[c].draw(NullPen())  # a Type 1 glyph learns its width only when drawn
    k = size / 1000
    width = sum(gs[c].width * k + spacing for c in text) - spacing
    if anchor == "end":
        x -= width
    pen = SVGPathPen(gs)
    for c in text:
        gs[c].draw(TransformPen(pen, (k, 0, 0, -k, x, baseline)))
        x += gs[c].width * k + spacing
    return pen.getCommands()

# Worn ink: wobbly edges plus chipped-out flecks. Seeds are fixed so every export matches.
DEFS = '''<defs>
<filter id="worn" x="-5%" y="-5%" width="110%" height="110%">
 <feTurbulence type="fractalNoise" baseFrequency=".055 .5" numOctaves="3" seed="7" result="t"/>
 <feDisplacementMap in="SourceGraphic" in2="t" scale="2.5" result="d"/>
 <feTurbulence type="fractalNoise" baseFrequency=".1" numOctaves="4" seed="11" result="sp"/>
 <feColorMatrix in="sp" type="matrix" values="0 0 0 0 0  0 0 0 0 0  0 0 0 0 0  0 0 0 -16 11.6" result="holes"/>
 <feComposite in="d" in2="holes" operator="in"/></filter>
<filter id="rough" x="-2%" y="-50%" width="104%" height="200%"><feTurbulence type="fractalNoise" baseFrequency=".02 .4" numOctaves="3" seed="4"/><feDisplacementMap in="SourceGraphic" scale="6"/></filter>
</defs>'''

def wordmark(font, fg, bg):
    songs = text_path(font, "Songs", 455, 170, 140, -2, "end")
    gate = text_path(font, "Gate", 526, 170, 140, -2)
    bgrect = f'<rect width="960" height="240" fill="{bg}"/>' if bg else ""
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 960 240">{DEFS}{bgrect}'
            f'<g filter="url(#worn)" fill="{fg}"><path d="{songs}"/><path d="{gate}"/>'
            f'{mark(488, 108, .95, fg)}<path d="{brush(60, 900, 206, 9)}" filter="url(#rough)"/></g></svg>')

def icon(fg, bg):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 256 256">{DEFS}'
            f'<rect width="256" height="256" rx="56" fill="{bg}"/>'
            f'<g filter="url(#worn)" fill="{fg}">{mark(124, 70, 1.65, fg)}'
            f'<path d="{brush(44, 212, 222, 7)}" filter="url(#rough)"/></g></svg>')

def icon_small(fg, bg):
    # Below 48 px the wear turns to noise and the brush line to a smudge: clean, bigger, thicker stem.
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 256 256">'
            f'<rect width="256" height="256" rx="56" fill="{bg}"/>{mark(122, 64, 2.0, fg, stem=7)}</svg>')

def main():
    font = T1Font(sys.argv[1])
    for name, (fg, bg) in THEMES.items():
        files = {f"wordmark-{name}.svg": wordmark(font, fg, bg),
                 f"wordmark-{name}-transparent.svg": wordmark(font, fg, None),
                 f"icon-{name}.svg": icon(fg, bg),
                 f"icon-small-{name}.svg": icon_small(fg, bg)}
        for fn, svg in files.items():
            with open(os.path.join(OUT, fn), "w", encoding="utf-8") as f:
                f.write(svg + "\n")

if __name__ == "__main__":
    main()
