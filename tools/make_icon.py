"""MROS Keyboard ilova ikonkasi: 3D shisha klaviatura (yorugʻ va qorongʻi variant).

Ishlatish: python3 tools/make_icon.py app/src/main/res
Natija: mipmap-<dpi>/ic_launcher_{background,foreground}.webp (yorugʻ)
        mipmap-night-<dpi>/...                                (qorongʻi, tizim mavzusiga qarab)
"""
import os
import sys
from PIL import Image, ImageDraw, ImageFilter, ImageChops

SS = 1728            # 108dp * 16 (supersampling)
U = SS / 108.0       # 1dp
DPIS = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}


def d(v):
    return int(round(v * U))


def rrect_mask(box, r, size=SS):
    m = Image.new("L", (size, size), 0)
    ImageDraw.Draw(m).rounded_rectangle([d(box[0]), d(box[1]), d(box[2]), d(box[3])], radius=d(r), fill=255)
    return m


def vgrad(top, bottom, y0=0, y1=108):
    """Vertikal gradient (RGBA) butun kanvasda."""
    g = Image.new("RGBA", (1, SS))
    a, b = d(y0), d(y1)
    for y in range(SS):
        t = min(1.0, max(0.0, (y - a) / max(1, b - a)))
        g.putpixel((0, y), tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(4)))
    return g.resize((SS, SS))


def radial(cx, cy, r, color, size=SS):
    layer = Image.new("RGBA", (size, size), color[:3] + (0,))
    m = Image.new("L", (size, size), 0)
    ImageDraw.Draw(m).ellipse([d(cx - r), d(cy - r), d(cx + r), d(cy + r)], fill=color[3])
    m = m.filter(ImageFilter.GaussianBlur(d(r * 0.45)))
    layer.putalpha(m)
    return layer


def with_alpha(img, mask):
    out = img.copy()
    a = ImageChops.multiply(out.getchannel("A"), mask)
    out.putalpha(a)
    return out


def background(dark):
    if dark:
        bg = vgrad((10, 10, 13, 255), (0, 0, 0, 255))
        bg.alpha_composite(radial(54, 34, 40, (70, 110, 255, 38)))
        bg.alpha_composite(radial(80, 92, 34, (150, 90, 255, 22)))
    else:
        bg = vgrad((255, 255, 255, 255), (226, 230, 238, 255))
        bg.alpha_composite(radial(54, 26, 50, (255, 255, 255, 255)))
        bg.alpha_composite(radial(84, 92, 40, (120, 150, 255, 40)))
    return bg


def foreground(dark):
    fg = Image.new("RGBA", (SS, SS), (0, 0, 0, 0))
    # shisha korpus: 3D qalinlik bilan
    body = (25, 37, 83, 71)
    depth = 3.2
    radius = 11

    # 1) soya
    sh = rrect_mask((body[0] + 1, body[1] + depth + 3, body[2] - 1, body[3] + depth + 3), radius)
    sh = sh.filter(ImageFilter.GaussianBlur(d(4.5)))
    shc = (0, 0, 0, 200) if dark else (30, 45, 90, 110)
    s_layer = Image.new("RGBA", (SS, SS), shc[:3] + (0,))
    s_layer.putalpha(sh.point(lambda v: v * shc[3] // 255))
    fg.alpha_composite(s_layer)
    if dark:  # orqa yorugʻlik (neon)
        fg.alpha_composite(radial(54, 58, 32, (60, 140, 255, 95)))

    # 2) orqadagi rangli yorugʻlik — shisha orqali sinib koʻrinadi
    orb = Image.new("RGBA", (SS, SS), (0, 0, 0, 0))
    orb.alpha_composite(radial(38, 46, 22, (40, 170, 255, 255)))
    orb.alpha_composite(radial(70, 66, 22, (140, 90, 255, 255)))
    orb.alpha_composite(radial(62, 40, 14, (90, 220, 255, 200)))

    # 3) qalinlik (pastki yon tomoni)
    side_m = rrect_mask((body[0], body[1] + depth, body[2], body[3] + depth), radius)
    side = vgrad((120, 150, 230, 255), (60, 70, 170, 255), body[3] - 6, body[3] + depth) if not dark \
        else vgrad((70, 90, 200, 255), (25, 25, 80, 255), body[3] - 6, body[3] + depth)
    fg.alpha_composite(with_alpha(side, side_m))

    # 4) shisha yuzasi
    face_m = rrect_mask(body, radius)
    glass = Image.new("RGBA", (SS, SS), (255, 255, 255, 0))
    blurred = orb.filter(ImageFilter.GaussianBlur(d(3)))
    base = Image.new("RGBA", (SS, SS), (120, 170, 255, 255) if not dark else (40, 60, 160, 255))
    base.alpha_composite(blurred)
    glass.alpha_composite(base)
    frost = vgrad((255, 255, 255, 150), (255, 255, 255, 40), body[1], body[3]) if not dark \
        else vgrad((255, 255, 255, 95), (255, 255, 255, 18), body[1], body[3])
    glass.alpha_composite(frost)
    fg.alpha_composite(with_alpha(glass, face_m))

    # diagonal yaltirash
    glare_m = Image.new("L", (SS, SS), 0)
    ImageDraw.Draw(glare_m).polygon([(d(25), d(37)), (d(58), d(37)), (d(40), d(71)), (d(25), d(71))], fill=70)
    glare_m = ImageChops.multiply(glare_m.filter(ImageFilter.GaussianBlur(d(2))), face_m)
    gl = Image.new("RGBA", (SS, SS), (255, 255, 255, 0))
    gl.putalpha(glare_m)
    fg.alpha_composite(gl)

    # qirra: tepasi yorqin, pasti yumshoq
    rim = Image.new("L", (SS, SS), 0)
    dr = ImageDraw.Draw(rim)
    dr.rounded_rectangle([d(body[0]), d(body[1]), d(body[2]), d(body[3])], radius=d(radius), outline=255, width=d(1.1))
    rim_grad = vgrad((255, 255, 255, 255), (255, 255, 255, 70), body[1], body[3])
    fg.alpha_composite(with_alpha(rim_grad, rim))

    # 5) tugmalar — yaltiroq shisha "pill"lar
    keys = []
    kw, kh, gap = 5.6, 5.8, 1.75
    row1 = 7
    x0 = 54 - (row1 * kw + (row1 - 1) * gap) / 2
    for i in range(row1):
        keys.append((x0 + i * (kw + gap), 43, kw, kh))
    row2 = 6
    x0 = 54 - (row2 * kw + (row2 - 1) * gap) / 2
    for i in range(row2):
        keys.append((x0 + i * (kw + gap), 51.2, kw, kh))
    keys.append((39, 59.4, 30, kh))
    for (x, y, w, h) in keys:
        km = rrect_mask((x, y, x + w, y + h), 1.9)
        ks = rrect_mask((x, y + 0.9, x + w, y + h + 0.9), 1.9).filter(ImageFilter.GaussianBlur(d(0.6)))
        sl = Image.new("RGBA", (SS, SS), (20, 30, 90, 0))
        sl.putalpha(ks.point(lambda v: v * (90 if not dark else 140) // 255))
        fg.alpha_composite(sl)
        kg = vgrad((255, 255, 255, 250), (232, 238, 255, 225), y, y + h) if not dark \
            else vgrad((255, 255, 255, 240), (205, 215, 255, 200), y, y + h)
        fg.alpha_composite(with_alpha(kg, km))
    # shift / enter urgʻusi: spacebar ostidagi kichik nuqta yoʻq — toza dizayn
    return fg


def save(img, path, px):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.resize((px, px), Image.LANCZOS).save(path, "WEBP", quality=95, method=6)


def main(res):
    for dark in (False, True):
        bg = background(dark)
        fg = foreground(dark)
        for dpi, px in DPIS.items():
            folder = f"mipmap-night-{dpi}" if dark else f"mipmap-{dpi}"
            save(bg, os.path.join(res, folder, "ic_launcher_background.webp"), px)
            save(fg, os.path.join(res, folder, "ic_launcher_foreground.webp"), px)
        # koʻrib chiqish uchun (aylana niqob)
        prev = bg.copy()
        prev.alpha_composite(fg)
        if len(sys.argv) > 2:
            m = Image.new("L", (SS, SS), 0)
            ImageDraw.Draw(m).rounded_rectangle([d(9), d(9), d(99), d(99)], radius=d(26), fill=255)
            prev.putalpha(m)
            prev.crop((d(9), d(9), d(99), d(99))).resize((360, 360), Image.LANCZOS).save(
                os.path.join(sys.argv[2], f"icon_{'dark' if dark else 'light'}.png"))


if __name__ == "__main__":
    main(sys.argv[1])
