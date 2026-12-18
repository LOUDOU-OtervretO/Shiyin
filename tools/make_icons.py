"""Generate launcher icons for Shiyin from assets/icon_master.png."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter, ImageEnhance

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "assets" / "icon_master.png"
RES = ROOT / "app" / "src" / "main" / "res"

img = Image.open(SRC).convert("RGB")
print("master:", img.size)

# --- Adaptive icon background: blurred full-bleed art + safe-zone centered icon ---
size = 1024
bg = img.resize((size, size), Image.LANCZOS).filter(ImageFilter.GaussianBlur(64))
bg = ImageEnhance.Brightness(bg).enhance(0.72)
inner = img.resize((660, 660), Image.LANCZOS).filter(ImageFilter.GaussianBlur(1.2))
# Soft shadow behind the icon
shadow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
mask = Image.new("L", (size, size), 0)
d = ImageDraw.Draw(mask)
d.rounded_rectangle(((size - 660) // 2 - 10, (size - 660) // 2 - 2,
                     (size + 660) // 2 + 10, (size + 660) // 2 + 24), radius=150, fill=190)
mask = mask.filter(ImageFilter.GaussianBlur(34))
shadow.putalpha(mask)
canvas = Image.new("RGBA", (size, size), (10, 12, 26, 255))
canvas.alpha_composite(bg.convert("RGBA"))
canvas.alpha_composite(shadow)
# Rounded inner icon
inner_rgba = inner.convert("RGBA")
inner_mask = Image.new("L", inner_rgba.size, 0)
ImageDraw.Draw(inner_mask).rounded_rectangle((0, 0, 659, 659), radius=148, fill=255)
inner_rgba.putalpha(inner_mask)
canvas.alpha_composite(inner_rgba, ((size - 660) // 2, (size - 660) // 2))
nodpi = RES / "drawable-nodpi"
nodpi.mkdir(parents=True, exist_ok=True)
canvas.convert("RGB").save(nodpi / "ic_launcher_bg.png", optimize=True)

# --- Legacy PNG launcher icons ---
sizes = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
for density, px in sizes.items():
    folder = RES / f"mipmap-{density}"
    folder.mkdir(parents=True, exist_ok=True)
    base = img.resize((px, px), Image.LANCZOS).convert("RGBA")
    base.save(folder / "ic_launcher.png", optimize=True)

    # Round variant with anti-aliased circular mask
    scale = 4
    big = img.resize((px * scale, px * scale), Image.LANCZOS).convert("RGBA")
    mask = Image.new("L", (px * scale, px * scale), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, px * scale - 1, px * scale - 1), fill=255)
    big.putalpha(mask)
    big.resize((px, px), Image.LANCZOS).save(folder / "ic_launcher_round.png", optimize=True)

print("icons generated")