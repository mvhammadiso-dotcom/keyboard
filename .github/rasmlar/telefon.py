"""Android emulatorida ilovani ochib, haqiqiy ekran rasmlarini oladi (rasmlar.yml ishga tushiradi)."""
import os, re, shlex, subprocess, sys, time
import xml.etree.ElementTree as ET

OUT = 'screenshots'


def adb(*a, check=False, binary=False, timeout=90):
    r = subprocess.run(['adb', *a], capture_output=True, timeout=timeout)
    if check and r.returncode:
        raise SystemExit(f"adb {' '.join(a)[:200]}: {(r.stdout + r.stderr).decode(errors='replace')}")
    return r.stdout if binary else (r.stdout + r.stderr).decode(errors='replace').strip()


def screen():
    """Ekran surati (PNG). Sekin mashinada javob kechiksa qayta so'raydi."""
    for i in range(5):
        try:
            png = adb('exec-out', 'screencap', '-p', binary=True, timeout=120)
            if png[:4] == b'\x89PNG':
                return png
        except subprocess.TimeoutExpired:
            pass
        print('ekran surati kechikdi, qayta')
        time.sleep(10)
    raise SystemExit('Ekran surati olinmadi')


def sh(*a, **k):
    return adb('shell', ' '.join(shlex.quote(str(x)) for x in a), **k)


def insert(uri, **vals):
    a = ['content', 'insert', '--uri', uri]
    for k, v in vals.items():
        a += ['--bind', f"{k}:{'i' if isinstance(v, int) and abs(v) < 2**31 else 'l' if isinstance(v, int) else 's'}:{v}"]
    out = sh(*a)
    if out:
        print('insert', uri, out[:300])


def nodes():
    for _ in range(4):
        sh('rm', '-f', '/sdcard/w.xml')  # eski ekran o'qilib qolmasin
        sh('uiautomator', 'dump', '/sdcard/w.xml')
        x = adb('exec-out', 'cat', '/sdcard/w.xml', binary=True)
        try:
            return list(ET.fromstring(x).iter('node'))
        except ET.ParseError:
            time.sleep(1)
    return []


def find(*texts):
    """Matni (yoki tavsifi) shu so'zlardan biriga teng, bo'lmasa shundan boshlangan element markazi."""
    ns = [(n, [n.get('text') or '', n.get('content-desc') or '']) for n in nodes()]
    for test in (lambda v, t: v.lower() == t.lower(), lambda v, t: v.lower().startswith(t.lower())):
        for t in texts:
            for n, vs in ns:
                if any(test(v, t) for v in vs):
                    x1, y1, x2, y2 = map(int, re.findall(r'-?\d+', n.get('bounds')))
                    if x2 > x1 and y2 > y1:
                        return (x1 + x2) // 2, (y1 + y2) // 2
    return None


def tap(*texts, wait=2, tries=3, must=False, hold=0):
    for i in range(tries):
        p = find(*texts)
        if p:
            sh('input', 'swipe', *p, *p, hold) if hold else sh('input', 'tap', *p)
            time.sleep(wait)
            return True
        time.sleep(1.5)
    if must:
        shot('xato')
        raise SystemExit(f'Topilmadi: {texts}. Ekranda: ' + ' | '.join((n.get('text') or n.get('content-desc') or '') for n in nodes())[:1500])
    print('topilmadi:', texts)
    return False


def scroll_to(*texts, n=8):
    for _ in range(n):
        p = find(*texts)
        if p and p[1] < H * 0.85:
            return True
        swipe(0.5, 0.75, 0.5, 0.4)
    return False


def size():
    m = re.findall(r'(\d+)x(\d+)', sh('wm', 'size'))[-1]
    return int(m[0]), int(m[1])


def at(x, y, wait=2):
    sh('input', 'tap', int(W * x), int(H * y))
    time.sleep(wait)


def swipe(x1, y1, x2, y2, ms=350):
    sh('input', 'swipe', int(W * x1), int(H * y1), int(W * x2), int(H * y2), ms)
    time.sleep(1.2)


def back(wait=1.5):
    sh('input', 'keyevent', 'BACK')
    time.sleep(wait)


def dark(on):
    sh('cmd', 'uimode', 'night', 'yes' if on else 'no')
    time.sleep(3)


def small():
    import io
    from PIL import Image
    im = Image.open(io.BytesIO(screen())).convert('L')
    return list(im.crop((0, int(H * .06), W, int(H * .97))).resize((54, 110)).getdata())


def settle(limit=60):
    """Sekin mashinada: ekran bo'sh bo'lmay, ikki marta ketma-ket bir xil chiqquncha kutadi."""
    end, old = time.time() + limit, None
    while time.time() < end:
        new = small()
        empty = sum(abs(x - new[0]) > 12 for x in new) < 40
        if old and not empty and sum(abs(a - b) for a, b in zip(old, new)) / len(new) < .6:
            return
        old = new
        time.sleep(2)
    print('ekran tinchimadi')


def close_anr():
    for _ in range(6):
        w = sh('dumpsys', 'window', 'windows')
        if "isn't responding" not in w and 'Application Not Responding' not in w:
            return
        print('tizim oynasi yopildi')
        tap('Wait', tries=1, wait=8)


def shot(name):
    if name != 'xato':
        close_anr()
        settle()
    if name != 'xato' and PKG and not sh('pidof', PKG):
        crash()
    if "isn't responding" in sh('dumpsys', 'window', 'windows') or 'Application Not Responding' in sh('dumpsys', 'window', 'windows'):
        tap('Wait', wait=4, tries=2)
    os.makedirs(OUT, exist_ok=True)
    png = screen()
    open(f'{OUT}/{name}.png', 'wb').write(png)
    print('rasm:', name)


def red_dot():
    """Ekrandagi qizil doira (kalendarda bugungi kun) markazi."""
    import io
    from PIL import Image
    im = Image.open(io.BytesIO(screen())).convert('RGB').resize((W // 6, H // 6))
    c = {}
    for y in range(int(im.height * .17), int(im.height * .86)):
        for x in range(im.width):
            r, g, b = im.getpixel((x, y))
            if r > 215 and g < 95 and b < 90:
                c.setdefault((x // 8, y // 8), []).append((x, y))
    if not c:
        return None
    p = max(c.values(), key=len)
    return sum(a for a, _ in p) / len(p) * 6 / W, sum(b for _, b in p) / len(p) * 6 / H


def crash():
    print(adb('logcat', '-d', '-b', 'crash')[-6000:])
    raise SystemExit('Ilova yopilib qoldi')


def start(activity=None, wait=6):
    if activity:
        print(sh('am', 'start', '-W', '-n', activity))
    else:
        sh('monkey', '-p', PKG, '-c', 'android.intent.category.LAUNCHER', '1')
    time.sleep(wait)


def put(local, path):
    """Namuna faylni ilova papkasiga qo'yadi (egasi va SELinux belgisi ilovaniki bo'lib)."""
    d = os.path.dirname(path)
    base = '/data/data/' + PKG
    own = sh('stat', '-c', '%u:%g', base).split()[0]
    ctx = sh('stat', '-c', '%C', base).split()[0]
    sh('mkdir', '-p', d)
    adb('push', local, path, check=True)
    for p in (d, path):
        sh('chown', own, p)
        sh('chcon', ctx, p)
    # ilova fonda qayta yongan bo'lsa, eski ma'lumotni xotirada ushlab turmasin
    sh('am', 'force-stop', PKG)
    print(sh('ls', '-la', d), sh('md5sum', path), subprocess.run(['md5sum', local], capture_output=True, text=True).stdout)


def status_bar():
    sh('settings', 'put', 'global', 'sysui_demo_allowed', '1')
    d = ['am', 'broadcast', '-a', 'com.android.systemui.demo', '-e', 'command']
    sh(*d, 'enter')
    sh(*d, 'clock', '-e', 'hhmm', '0941')
    sh(*d, 'battery', '-e', 'level', '100', '-e', 'plugged', 'false')
    sh(*d, 'network', '-e', 'wifi', 'show', '-e', 'level', '4', '-e', 'fully', 'true')
    sh(*d, 'network', '-e', 'mobile', 'hide')
    sh(*d, 'notifications', '-e', 'visible', 'false')


def begin(pkg, apk, perms=()):
    global PKG, W, H
    PKG = pkg
    adb('root')
    time.sleep(3)
    adb('wait-for-device')
    W, H = size()
    print('Android', sh('getprop', 'ro.build.version.release'), W, H)
    # eski rasmlar o'chib, faqat yangilari qoladi
    if os.path.isdir(OUT):
        for f in os.listdir(OUT):
            if f.endswith('.png'):
                os.remove(f'{OUT}/{f}')
    print(adb('install', '-r', '-g', apk, check=True, timeout=300))
    for p in perms:
        sh('pm', 'grant', pkg, p)
    sh('cmd', 'locale', 'set-app-locales', pkg, '--locales', 'uz-UZ')
    sh('settings', 'put', 'global', 'heads_up_notifications_enabled', '0')
    # sekin mashinada chiqadigan "javob bermayapti" oynalari ekranni to'smasin
    sh('settings', 'put', 'global', 'hide_error_dialogs', '1')
    sh('settings', 'put', 'secure', 'show_ime_with_hard_keyboard', '1')
    sh('dumpsys', 'deviceidle', 'whitelist', '+' + pkg)
    adb('logcat', '-b', 'crash', '-c')
    dark(False)
    status_bar()
    return pkg


PKG, W, H = '', 0, 0
