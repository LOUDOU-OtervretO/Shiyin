"""Generate white-background launcher icons for Abu Music from assets/icon_master_abu.png."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "assets" / "icon_master_abu.png"
RES = ROOT / "app" / "src" / "main" / "res"

img = Image.open(SRC).convert("RGB")
w, h = img.size
print("master:", img.size)

# Trim 3% from each edge to drop the generated card's outer shadow line, keep the artwork.
m = int(w * 0.03)
art = img.crop((m, m, w - m, h - m))

WHITE = (255, 255, 255, 255)

# --- Adaptive icon background: pure white canvas, artwork centered inside the safe zone ---
size = 1024
canvas = Image.new("RGBA", (size, size), WHITE)
inner_px = 780
inner = art.resize((inner_px, inner_px), Image.LANCZOS).convert("RGBA")
canvas.alpha_composite(inner, ((size - inner_px) // 2, (size - inner_px) // 2))
nodpi = RES / "drawable-nodpi"
nodpi.mkdir(parents=True, exist_ok=True)
canvas.convert("RGB").save(nodpi / "ic_launcher_bg.png", optimize=True)

# --- Legacy PNG launcher icons ---
sizes = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
for density, px in sizes.items():
    folder = RES / f"mipmap-{density}"
    folder.mkdir(parents=True, exist_ok=True)
    base = Image.new("RGBA", (px, px), WHITE)
    a = art.resize((int(px * 0.94), int(px * 0.94)), Image.LANCZOS).convert("RGBA")
    base.alpha_composite(a, ((px - a.size[0]) // 2, (px - a.size[1]) // 2))
    base.convert("RGB").save(folder / "ic_launcher.png", optimize=True)

    scale = 4
    big = Image.new("RGBA", (px * scale, px * scale), WHITE)
    a = art.resize((int(px * scale * 0.94), int(px * scale * 0.94)), Image.LANCZOS).convert("RGBA")
    full = Image.new("RGBA", (px * scale, px * scale), WHITE)
    full.alpha_composite(a, ((px * scale - a.size[0]) // 2, (px * scale - a.size[1]) // 2))
    mask = Image.new("L", (px * scale, px * scale), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, px * scale - 1, px * scale - 1), fill=255)
    out = Image.new("RGBA", (px * scale, px * scale), (0, 0, 0, 0))
    out.paste(full, (0, 0), mask)
    out.resize((px, px), Image.LANCZOS).save(folder / "ic_launcher_round.png", optimize=True)

print("icons generated")
