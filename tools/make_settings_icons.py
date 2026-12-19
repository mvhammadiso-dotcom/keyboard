"""Sozlamalar oynasi uchun 3D "shisha" ikonkalar.

Har bir ikonka: rangli yaltiroq plastinka (yuqorida shisha yaltirashi, pastda nur sinishi),
oq qirra, ostida yumshoq rangli soya va ustida oq Material Symbols belgisi (bo'rtma soya bilan).

Ishlatish:
    python3 tools/make_settings_icons.py <MaterialSymbolsRounded.ttf> app/src/main/res/drawable-nodpi
Shrift: github.com/google/material-design-icons (variablefont/, Apache 2.0) — repoga qo'shilmaydi.
"""
import os
import sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageChops

OUT = 168              # tayyor rasm (42dp * 4)
SS = 4                 # supersampling
W = OUT * SS
T = int(W * 0.80)      # plastinka o'lchami
X0 = (W - T) // 2
Y0 = int(W * 0.07)
R = int(T * 0.30)

COLORS = {
    "blue": (10, 132, 255), "indigo": (94, 92, 230), "purple": (175, 82, 222), "pink": (255, 45, 85),
    "red": (255, 59, 48), "orange": (255, 149, 0), "amber": (255, 176, 0), "green": (52, 199, 89),
    "teal": (48, 176, 199), "mint": (0, 190, 170), "gray": (142, 142, 147),
}

ICONS = [
    ("sync", 0xe627, "green"), ("download", 0xf090, "blue"), ("bell", 0xe7f5, "red"),
    ("guide", 0xea19, "orange"), ("palette", 0xe40a, "indigo"), ("liquid", 0xe798, "teal"),
    ("popup", 0xe262, "orange"), ("numbers", 0xf045, "gray"), ("emoji", 0xea22, "amber"),
    ("blur", 0xe3a5, "blue"), ("wallpaper", 0xe1bc, "purple"), ("dim", 0xeb37, "indigo"),
    ("delete", 0xe92e, "red"), ("font", 0xe167, "indigo"), ("height", 0xea16, "green"),
    ("keyboard", 0xe312, "blue"), ("offset", 0xe258, "green"), ("autocap", 0xf6f1, "purple"),
    ("space", 0xe256, "purple"), ("bulb", 0xe90f, "amber"), ("brain", 0xea4a, "pink"),
    ("quote", 0xe244, "purple"), ("vibrate", 0xf2cb, "red"), ("strength", 0xe1b8, "red"),
    ("sound", 0xe050, "pink"), ("clipboard", 0xe14f, "orange"), ("clipstrip", 0xea8e, "orange"),
    ("history", 0xe8b3, "red"), ("send", 0xe163, "blue"), ("person", 0xf0d3, "teal"),
    ("verified", 0xef76, "blue"), ("game", 0xea28, "purple"), ("compact", 0xea10, "purple"),
    ("apps", 0xe5c3, "gray"), ("floating", 0xe8aa, "mint"), ("size", 0xe85b, "mint"),
    ("reset", 0xf053, "gray"), ("mic", 0xe31d, "red"), ("voice", 0xe91f, "pink"),
    ("translate", 0xe8e2, "blue"), ("language", 0xea07, "blue"), ("sparkle", 0xe65f, "indigo"),
    ("search", 0xef7a, "gray"), ("shield", 0xe9e0, "green"), ("info", 0xe88e, "blue"),
    ("tune", 0xe429, "gray"), ("move", 0xe89f, "mint"), ("touch", 0xe913, "orange"),
    ("onehand", 0xe764, "orange"), ("incognito", 0xf5e4, "gray"),
    ("rgb", 0xe997, "purple"), ("fancy", 0xf4f1, "indigo"),
    ("calc", 0xea5f, "orange"), ("kaomoji", 0xe815, "amber"), ("backup", 0xe864, "teal"),
    ("restore", 0xe8ba, "green"),
]
TILES = ["blue", "teal", "red", "indigo", "orange", "gray", "green", "purple", "pink"]


def mix(c, t, k):
    return tuple(int(c[i] + (t[i] - c[i]) * k) for i in range(3))


def lin_grad(c0, c1, a0=255, a1=255, diagonal=False):
    """Plastinka ichidagi gradient (yuqori-chapdan pastki-o'ngga)."""
    # tezroq: 1 px kenglikdagi gradientni cho'zamiz, diagonal bo'lsa — aylantiramiz
    strip = Image.new("RGBA", (1, W))
    sp = strip.load()
    for y in range(W):
        t = min(1.0, max(0.0, (y - Y0) / float(T)))
        sp[0, y] = (int(c0[0] + (c1[0] - c0[0]) * t), int(c0[1] + (c1[1] - c0[1]) * t),
                    int(c0[2] + (c1[2] - c0[2]) * t), int(a0 + (a1 - a0) * t))
    g = strip.resize((W, W))
    if diagonal:
        g = g.rotate(18, resample=Image.BICUBIC, center=(W / 2, W / 2), fillcolor=sp[0, W - 1])
    return g


def tile_mask(inset=0):
    m = Image.new("L", (W, W), 0)
    ImageDraw.Draw(m).rounded_rectangle([X0 + inset, Y0 + inset, X0 + T - inset, Y0 + T - inset],
                                        radius=max(1, R - inset), fill=255)
    return m


def glyph_mask(code, scale=0.56, font=None):
    m = Image.new("L", (W, W), 0)
    size = int(T * scale)
    f = ImageFont.truetype(font, size)
    f.set_variation_by_axes([1, 0, 48, 500])
    ch = chr(code)
    d = ImageDraw.Draw(m)
    bb = d.textbbox((0, 0), ch, font=f)
    gw, gh = bb[2] - bb[0], bb[3] - bb[1]
    cx = X0 + T / 2
    cy = Y0 + T / 2
    d.text((cx - gw / 2 - bb[0], cy - gh / 2 - bb[1]), ch, font=f, fill=255)
    return m


def render(color, code=None, font=None, frost=False):
    base = COLORS.get(color, (255, 255, 255))
    img = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    tm = tile_mask()

    # 1) yumshoq rangli soya
    sh = Image.new("RGBA", (W, W), mix(base, (0, 0, 0), 0.35) + (0,))
    sm = tm.copy().transform((W, W), Image.AFFINE, (1, 0, 0, 0, 1, -int(T * 0.06)))
    sm = sm.filter(ImageFilter.GaussianBlur(T * 0.06))
    sh.putalpha(sm.point(lambda v: int(v * (0.30 if frost else 0.42))))
    img = Image.alpha_composite(img, sh)

    # 2) plastinka tanasi
    if frost:
        body = lin_grad((255, 255, 255), (255, 255, 255), 92, 40)
    else:
        body = lin_grad(mix(base, (255, 255, 255), 0.30), mix(base, (0, 0, 0), 0.16), diagonal=True)
    layer = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    layer.paste(body, (0, 0), tm)
    img = Image.alpha_composite(img, layer)

    # 3) pastdagi nur sinishi (shisha ichidan yorug'lik)
    glow = Image.new("L", (W, W), 0)
    ImageDraw.Draw(glow).ellipse([X0 + T * 0.12, Y0 + T * 0.62, X0 + T * 0.88, Y0 + T * 1.18], fill=255)
    glow = glow.filter(ImageFilter.GaussianBlur(T * 0.10))
    glow = ImageChops.multiply(glow, tm)
    gl = Image.new("RGBA", (W, W), mix(base, (255, 255, 255), 0.55) + (0,))
    gl.putalpha(glow.point(lambda v: int(v * (0.35 if frost else 0.55))))
    img = Image.alpha_composite(img, gl)

    # 4) belgi: bo'rtma soya + oq (pastga qarab biroz rangga moyil) gradient
    if code is not None:
        gm = glyph_mask(code, font=font)
        gs = Image.new("RGBA", (W, W), mix(base, (0, 0, 0), 0.5) + (0,))
        gsm = gm.transform((W, W), Image.AFFINE, (1, 0, 0, 0, 1, -int(T * 0.03))).filter(ImageFilter.GaussianBlur(T * 0.03))
        gsm = ImageChops.multiply(gsm, tm)
        gs.putalpha(gsm.point(lambda v: int(v * 0.45)))
        img = Image.alpha_composite(img, gs)
        gfill = lin_grad((255, 255, 255), mix(base, (255, 255, 255), 0.80) if not frost else (235, 240, 255))
        gl2 = Image.new("RGBA", (W, W), (0, 0, 0, 0))
        gl2.paste(gfill, (0, 0), gm)
        img = Image.alpha_composite(img, gl2)

    # 5) yuqoridagi shisha yaltirashi (ellips, pastga qarab so'nadi)
    hm = Image.new("L", (W, W), 0)
    ImageDraw.Draw(hm).rounded_rectangle([X0 + T * 0.05, Y0 + T * 0.03, X0 + T * 0.95, Y0 + T * 0.52],
                                         radius=int(R * 0.85), fill=255)
    fade = Image.new("L", (1, W))
    fp = fade.load()
    for y in range(W):
        t = (y - (Y0 + T * 0.03)) / (T * 0.49)
        fp[0, y] = int(255 * max(0.0, min(1.0, 1.0 - t)) ** 1.6) if t >= 0 else 0
    hm = ImageChops.multiply(hm, fade.resize((W, W)))
    hm = ImageChops.multiply(hm, tm)
    hl = Image.new("RGBA", (W, W), (255, 255, 255, 0))
    hl.putalpha(hm.point(lambda v: int(v * (0.38 if frost else 0.34))))
    img = Image.alpha_composite(img, hl)

    # 6) qirra: tepada yorqin oq, pastda nozik
    rim_w = max(2, int(T * 0.022))
    ring = ImageChops.subtract(tm, tile_mask(rim_w))
    rfade = Image.new("L", (1, W))
    rp = rfade.load()
    for y in range(W):
        t = min(1.0, max(0.0, (y - Y0) / float(T)))
        rp[0, y] = int(255 * (0.95 - 0.75 * t if t < 0.55 else 0.25 + 0.25 * (t - 0.55) / 0.45))
    ring = ImageChops.multiply(ring, rfade.resize((W, W)))
    rl = Image.new("RGBA", (W, W), (255, 255, 255, 0))
    rl.putalpha(ring)
    img = Image.alpha_composite(img, rl)
    # tashqi juda nozik to'q chiziq (oq fonda ham chegarasi ko'rinsin)
    outer = ImageChops.subtract(tile_mask(-max(1, SS // 2)), tm)
    ol = Image.new("RGBA", (W, W), mix(base, (0, 0, 0), 0.45) + (0,))
    ol.putalpha(outer.point(lambda v: int(v * 0.18)))
    img = Image.alpha_composite(img, ol)

    return img.resize((OUT, OUT), Image.LANCZOS)


def main():
    font, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    for name, code, color in ICONS:
        render(color, code, font).save(os.path.join(out, "gi_%s.webp" % name), "WEBP", quality=92, method=6)
    for c in TILES:
        render(c).save(os.path.join(out, "gi_tile_%s.webp" % c), "WEBP", quality=92, method=6)
    render("white", 0xe312, font, frost=True).save(os.path.join(out, "gi_frost_keyboard.webp"), "WEBP", quality=92, method=6)
    print("ok", len(ICONS) + len(TILES) + 1)


if __name__ == "__main__":
    main()
