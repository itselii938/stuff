#!/usr/bin/env python3
"""
Generates the Stuff launcher icon raster fallbacks (mipmap densities) from the
same geometry used in res/drawable/ic_launcher_foreground.xml.

Design space is 108 x 108 units (matches the adaptive icon layer viewport):
  - 2x2 tile grid, tile 26, gap 4, corner radius 5.2, centred at 54,54
  - accent diamond in the top-right slot, half-diagonal 15

Run from the project root:  python3 scripts/gen_app_icon.py
"""

import os
import math
from PIL import Image, ImageDraw

# --- geometry (108-unit design space) -------------------------------------
BG = (30, 18, 64, 255)          # #1E1240
LAVENDER = (133, 116, 196, 255)  # #8574C4
CORAL = (255, 106, 61, 255)      # #FF6A3D
WHITE = (255, 255, 255, 255)

TILE = 26.0
GAP = 4.0
RADIUS = 8.0
GRID = TILE * 2 + GAP            # 56
ORIGIN = (108 - GRID) / 2        # 26
DIAMOND_D = 15.0
DIAMOND_RADIUS = 8.0

SS = 8                           # supersample factor

DENSITIES = {
    "mdpi": 48,
    "hdpi": 72,
    "xhdpi": 96,
    "xxhdpi": 144,
    "xxxhdpi": 192,
}


def _scale(v, k):
    return v * k


def draw_mark(draw, k, dx=0.0, dy=0.0, mono=False, offset=(0, 0)):
    """Draw the tile grid + diamond. k = pixels per design unit."""
    ox, oy = offset
    tile_color = WHITE if mono else LAVENDER
    accent = WHITE if mono else CORAL

    for gx, gy in ((0, 0), (0, 1), (1, 1)):   # TR slot is the diamond
        x = ORIGIN + gx * (TILE + GAP) + dx
        y = ORIGIN + gy * (TILE + GAP) + dy
        draw.rounded_rectangle(
            [
                ox + _scale(x, k),
                oy + _scale(y, k),
                ox + _scale(x + TILE, k),
                oy + _scale(y + TILE, k),
            ],
            radius=_scale(RADIUS, k),
            fill=tile_color,
        )

    cx = ORIGIN + (TILE + GAP) + TILE / 2 + dx
    cy = ORIGIN + TILE / 2 + dy
    ccx, ccy = ox + _scale(cx, k), oy + _scale(cy, k)
    # rounded-corner diamond: filleted square rotated 45 deg.
    # k_off keeps the tips at the original +-DIAMOND_D extent after filleting.
    r = DIAMOND_RADIUS
    k_off = r * (1 - 1 / math.sqrt(2))
    half_diag = DIAMOND_D + k_off
    half_side = _scale(half_diag / math.sqrt(2), k)
    base = draw._image
    patch = int(math.ceil(half_side * 1.6)) + 4
    rot = Image.new("RGBA", (patch * 2, patch * 2), (0, 0, 0, 0))
    ImageDraw.Draw(rot).rounded_rectangle(
        [patch - half_side, patch - half_side, patch + half_side, patch + half_side],
        radius=_scale(r, k),
        fill=accent,
    )
    rot = rot.rotate(45, resample=Image.BICUBIC, center=(patch, patch))
    base.alpha_composite(rot, (int(round(ccx)) - patch, int(round(ccy)) - patch))


def render(size, shape="squircle", mono=False):
    """shape: squircle (legacy square-ish), circle (legacy round), full (square)."""
    w = size * SS
    img = Image.new("RGBA", (w, w), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    if shape == "full":
        d.rectangle([0, 0, w, w], fill=BG)
    elif shape == "circle":
        d.ellipse([0, 0, w, w], fill=BG)
    else:  # squircle / legacy square with baked rounded corners
        d.rounded_rectangle([0, 0, w, w], radius=w * 0.22, fill=BG)

    k = w / 108.0
    draw_mark(d, k, mono=mono)

    # clip to the mask so the mark never bleeds past the icon shape
    if shape == "circle":
        mask = Image.new("L", (w, w), 0)
        ImageDraw.Draw(mask).ellipse([0, 0, w, w], fill=255)
    elif shape == "squircle":
        mask = Image.new("L", (w, w), 0)
        ImageDraw.Draw(mask).rounded_rectangle([0, 0, w, w], radius=w * 0.22, fill=255)
    else:
        mask = Image.new("L", (w, w), 255)
    img.putalpha(Image.composite(img.getchannel("A"), Image.new("L", (w, w), 0), mask))

    return img.resize((size, size), Image.LANCZOS)


def mask_shape(img, shape, radius_ratio=0.0):
    """Apply a launcher-style mask to a flat adaptive-icon rendering."""
    w, h = img.size
    mask = Image.new("L", (w, h), 0)
    md = ImageDraw.Draw(mask)
    if shape == "circle":
        md.ellipse([0, 0, w, h], fill=255)
    else:  # One UI style squircle
        md.rounded_rectangle([0, 0, w, h], radius=int(w * radius_ratio), fill=255)
    out = img.copy()
    out.putalpha(Image.composite(img.getchannel("A"), Image.new("L", (w, h), 0), mask))
    return out


def render_adaptive_preview(size, shape, mono=False):
    """What an adaptive icon looks like: 108 layer scaled so the 72dp safe
    zone fills the mask, exactly like the platform does it."""
    w = size * SS
    layer = Image.new("RGBA", (w, w), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    d.rectangle([0, 0, w, w], fill=BG)
    k = w / 108.0
    draw_mark(d, k, mono=mono)

    # crop the central 72 units, then scale to fill the target size
    inset = 18 * k
    safe = layer.crop((inset, inset, w - inset, w - inset))
    scaled = safe.resize((size, size), Image.LANCZOS)
    return mask_shape(scaled, shape, 0.22)


def main():
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    for density, size in DENSITIES.items():
        out_dir = os.path.join(root, "app/src/main/res", f"mipmap-{density}")
        render(size, "squircle").save(os.path.join(out_dir, "ic_launcher.png"), "PNG")
        render(size, "circle").save(os.path.join(out_dir, "ic_launcher_round.png"), "PNG")
        print(f"{density:8} {size:4}px  ic_launcher + ic_launcher_round")

    # preview sheet: squircle / circle / true 48dp size
    pad = 40
    big = 360
    small_src = render_adaptive_preview(48, "squircle")
    small = small_src.resize((192, 192), Image.NEAREST)
    sheet_w = pad * 2 + big * 3 + 60
    sheet_h = pad * 2 + big + 60
    sheet = Image.new("RGBA", (sheet_w, sheet_h), (22, 22, 26, 255))
    sheet.alpha_composite(render_adaptive_preview(big, "squircle"), (pad, pad + 30))
    sheet.alpha_composite(render_adaptive_preview(big, "circle"), (pad + big + 30, pad + 30))
    sheet.alpha_composite(small, (pad + (big + 30) * 2, pad + 30 + (big - 192) // 2))

    dd = ImageDraw.Draw(sheet)
    labels = ["squircle (One UI)", "circle mask", "real 48dp, 4x zoom"]
    for i, label in enumerate(labels):
        dd.text((pad + (big + 30) * i + 4, pad + 8), label, fill=(200, 200, 210, 255))

    out = os.path.join(root, "scripts/icon_preview.png")
    sheet.save(out, "PNG")
    print(f"preview  {out}")


if __name__ == "__main__":
    main()
