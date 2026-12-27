#!/usr/bin/env python3
"""Today Sign VPN icon v1.12: approved preview C1 (dark navy space,
Earth from space below, bold white T, VPN tight under T).
Source artwork: approved-c1.webp (1600x1600, rounded-square inset)."""
import os
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "app", "src", "main", "res")
SRC = os.path.join(HERE, "approved-c1.webp")
NAVY = (7, 18, 38, 255)  # matches artwork background

def artwork():
    img = Image.open(SRC).convert("RGB")
    w, h = img.size
    # Crop away the dark margin around the rounded-square inset (~5%),
    # keeping a hair of navy so edges stay clean after launcher masking.
    m = int(w * 0.045)
    return img.crop((m, m, w - m, h - m))

def main():
    art = artwork()
    # Legacy launcher icons, all densities (full-bleed artwork)
    for folder, size in [("mipmap-mdpi", 48), ("mipmap-hdpi", 72),
                         ("mipmap-xhdpi", 96), ("mipmap-xxhdpi", 144),
                         ("mipmap-xxxhdpi", 192)]:
        out = os.path.join(RES, folder, "ic_launcher.png")
        art.resize((size, size), Image.LANCZOS).save(out)
        print(out, size)
    # Adaptive foreground: artwork scaled to 80% centered on transparency,
    # so circular/squircle masks never cut the T or VPN; navy background
    # layer (ic_launcher_background.xml) fills the rest seamlessly.
    fg = Image.new("RGBA", (432, 432), (0, 0, 0, 0))
    inner = art.resize((346, 346), Image.LANCZOS).convert("RGBA")
    fg.paste(inner, ((432 - 346) // 2, (432 - 346) // 2))
    fg.save(os.path.join(RES, "drawable-nodpi", "ic_launcher_foreground.png"))
    print("foreground 432 (artwork 346 centered)")
    # Widget logo
    art.resize((256, 256), Image.LANCZOS).save(
        os.path.join(RES, "drawable-nodpi", "widget_logo.png"))
    print("widget_logo 256")
    # 1024 master + small-size readability sheet
    art.resize((1024, 1024), Image.LANCZOS).save(
        os.path.join(HERE, "ic_launcher-1024.png"))
    sheet = Image.new("RGB", (48 + 72 + 96 + 144 + 50, 164), (40, 40, 40))
    x = 10
    for size in (48, 72, 96, 144):
        sheet.paste(art.resize((size, size), Image.LANCZOS), (x, 10))
        x += size + 10
    sheet.save(os.path.join(HERE, "icon-small-check.png"))
    print("master 1024 + small-check sheet")

if __name__ == "__main__":
    main()
