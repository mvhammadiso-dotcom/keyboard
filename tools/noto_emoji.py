#!/usr/bin/env python3
"""
Google Noto 3D emoji (googlefonts/noto-emoji, 3D/png) rasmlarini klaviatura uchun kichik WebP fayllarga aylantiradi.
Ishlatish:  python3 tools/noto_emoji.py <noto-emoji/3D/png/128> <chiqish papkasi> [o'lcham]
Fayl nomi: emoji kod nuqtalari (FE0F'siz, boshidagi nollarsiz) pastki chiziq bilan, masalan 1f44b_1f3fd.webp
"""
import os
import sys

from PIL import Image


def main():
    src, dst = sys.argv[1], sys.argv[2]
    size = int(sys.argv[3]) if len(sys.argv) > 3 else 96
    os.makedirs(dst, exist_ok=True)
    for old in os.listdir(dst):
        if old.endswith('.webp'):
            os.remove(os.path.join(dst, old))
    done = 0
    for name in sorted(os.listdir(src)):
        if not (name.startswith('emoji_u') and name.endswith('.png')):
            continue
        cps = [c.lstrip('0') or '0' for c in name[7:-4].lower().split('_') if c and c != 'fe0f']
        if not cps:
            continue
        out = os.path.join(dst, '_'.join(cps) + '.webp')
        try:
            im = Image.open(os.path.join(src, name)).convert('RGBA')
            if im.size != (size, size):
                im = im.resize((size, size), Image.LANCZOS)
            im.save(out, 'WEBP', quality=82, method=4)
            done += 1
        except Exception as e:
            print('xato:', name, e)
    print(f'tayyor: {done} ta rasm')


if __name__ == '__main__':
    main()
