"""Draws RewardClaim's icons in the same style as ClientTag and Clientmetics.

- assets/rewardclaim/icon.png: 640x640 mod-list icon (dark rounded tile, violet gradient art).
- assets/rewardclaim/oneconfig_icon.svg: white 24x24 outline for the OneConfig mod list.

The art is a medal with a loop coming out of the top and a star in the middle.
Run from the project root: python tools/make_icon.py
"""
import math
import os

from PIL import Image, ImageDraw

OUT = os.path.join("src", "main", "resources", "assets", "rewardclaim")

# Art geometry, in the 24x24 units both icons use.
MEDAL_C = (12.0, 14.2)
MEDAL_R = 5.6
LOOP_C = (12.0, 6.2)  # a ring resting on top of the medal's rim
LOOP_R = 2.2
STAR_C = (12.0, 14.45)
STAR_OUTER = 3.1
STAR_INNER = 1.45


def star_points():
    pts = []
    for i in range(10):
        r = STAR_OUTER if i % 2 == 0 else STAR_INNER
        a = -math.pi / 2 + i * math.pi / 5
        pts.append((STAR_C[0] + r * math.cos(a), STAR_C[1] + r * math.sin(a)))
    return pts


def loop_points(steps=80):
    return [(LOOP_C[0] + LOOP_R * math.cos(2 * math.pi * i / steps),
             LOOP_C[1] + LOOP_R * math.sin(2 * math.pi * i / steps)) for i in range(steps + 1)]


def circle_points(steps=120):
    return [(MEDAL_C[0] + MEDAL_R * math.cos(2 * math.pi * i / steps),
             MEDAL_C[1] + MEDAL_R * math.sin(2 * math.pi * i / steps)) for i in range(steps + 1)]


def write_svg():
    f = lambda v: f"{v:.2f}".rstrip("0").rstrip(".")
    star = " ".join(f"{'M' if i == 0 else 'L'}{f(x)} {f(y)}" for i, (x, y) in enumerate(star_points())) + " Z"
    svg = f"""<svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="#FFFFFF" stroke-linecap="round" stroke-linejoin="round">
  <!-- Loop -->
  <circle cx="{f(LOOP_C[0])}" cy="{f(LOOP_C[1])}" r="{f(LOOP_R)}" stroke-width="2"/>
  <!-- Medal -->
  <circle cx="{f(MEDAL_C[0])}" cy="{f(MEDAL_C[1])}" r="{f(MEDAL_R)}" stroke-width="2"/>
  <!-- Star -->
  <path d="{star}" stroke-width="1.3"/>
</svg>
"""
    with open(os.path.join(OUT, "oneconfig_icon.svg"), "w", newline="\n") as fh:
        fh.write(svg)


def stroke_mask(size, polylines, to_px):
    """A white-on-black mask of round-capped, round-joined strokes; widths are in art units."""
    mask = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(mask)
    for pts, wu in polylines:
        px = [to_px(x, y) for x, y in pts]
        wpx = wu * SCALE * SS
        d.line(px, fill=255, width=int(round(wpx)))
        r = wpx / 2
        for x, y in px:
            d.ellipse((x - r, y - r, x + r, y + r), fill=255)
    return mask


SIZE = 640
SS = 4  # supersampling
SCALE = 16.5  # px per art unit (matches ClientTag / Clientmetics)
OFFSET = (SIZE - 24 * SCALE) / 2


def write_png():
    big = SIZE * SS
    to_px = lambda x, y: ((OFFSET + x * SCALE) * SS, (OFFSET + y * SCALE) * SS)

    # Tile: vertical gradient #1E182C -> #100D1A, 3px #3A2C56 border, radius 96, inset 2px.
    grad = Image.new("RGBA", (1, big))
    top, bot = (30, 24, 44), (16, 13, 26)
    for y in range(big):
        t = y / (big - 1)
        grad.putpixel((0, y), tuple(int(round(top[i] + (bot[i] - top[i]) * t)) for i in range(3)) + (255,))
    grad = grad.resize((big, big))
    tile = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    outer = Image.new("L", (big, big), 0)
    ImageDraw.Draw(outer).rounded_rectangle((2 * SS, 2 * SS, big - 2 * SS - 1, big - 2 * SS - 1), 96 * SS, fill=255)
    inner = Image.new("L", (big, big), 0)
    ImageDraw.Draw(inner).rounded_rectangle((5 * SS, 5 * SS, big - 5 * SS - 1, big - 5 * SS - 1), 93 * SS, fill=255)
    tile.paste((58, 44, 86, 255), (0, 0), outer)
    tile.paste(grad, (0, 0), inner)

    # Outer art: diagonal gradient #8B5CF6 (bottom-left) -> #C084FC (top-right).
    c0, c1 = (139, 92, 246), (192, 132, 252)
    small = Image.new("RGBA", (64, 64))
    for y in range(64):
        for x in range(64):
            t = (x + (63 - y)) / 126
            small.putpixel((x, y), tuple(int(round(c0[i] + (c1[i] - c0[i]) * t)) for i in range(3)) + (255,))
    diag = small.resize((big, big), Image.BILINEAR)
    outer_art = stroke_mask(big, [(loop_points(), 2), (circle_points(), 2)], to_px)
    tile.paste(diag, (0, 0), outer_art)

    # Inner art: solid #D8B4FE.
    star = star_points()
    inner_art = stroke_mask(big, [(star + [star[0], star[1]], 1.3)], to_px)
    tile.paste((216, 180, 254, 255), (0, 0), inner_art)

    tile.resize((SIZE, SIZE), Image.LANCZOS).save(os.path.join(OUT, "icon.png"))


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    write_svg()
    write_png()
    print("wrote", OUT)
