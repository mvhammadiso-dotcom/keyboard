"""Android 17 emulatorida klaviaturada yozish sinovi: so'z takliflari, kalkulyator, xatolar.

sinov.yml ishga tushiradi. Avval telefonlardagi versiya (eski.apk), keyin shu tarmoqdagi yangi yig'ilish
(yangi.apk, eskisining ustiga o'rnatiladi). Natija .github/sinov/natija/ ga yoziladi: ekran rasmlari,
maydondagi matn, xatoliklar hisoboti, logcat.
"""
import io
import re
import os
import sys
import time

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'rasmlar'))
import telefon  # noqa: E402
from telefon import adb, nodes, scroll_to, sh, start, tap  # noqa: E402

OUT = '.github/sinov/natija'
telefon.OUT = OUT
PKG = 'uz.mros.keyboard'
IME = PKG + '/.MrosKeyboardService'
SET = PKG + '/.SettingsActivity'
LOG = []

# Tugmalar markazi (Pixel 7, 1080x2400, standart balandlik) — ekranning ulushlarida
TOOLBAR_Y = 1672 / 2400
ROWS = {1: 1816 / 2400, 2: 1956 / 2400, 3: 2100 / 2400, 4: 2240 / 2400}
R1, R2, R3 = 'qwertyuiop', 'asdfghjklʻ', 'zxcvbnm'
SPACE = (590 / 1080, ROWS[4])
SYM = (80 / 1080, ROWS[4])
BACKSPACE = (1000 / 1080, ROWS[3])


def note(*a):
    s = ' '.join(str(x) for x in a)
    print(s, flush=True)
    LOG.append(s)


def xy(fx, fy):
    return int(telefon.W * fx), int(telefon.H * fy)


def tap_at(p, wait=0.4):
    sh('input', 'tap', *xy(*p))
    time.sleep(wait)


def key(c):
    if c in R1:
        return (60 + 106.7 * R1.index(c)) / 1080, ROWS[1]
    if c in R2:
        return (60 + 106.7 * R2.index(c)) / 1080, ROWS[2]
    if c in R3:
        return (220 + 106.3 * R3.index(c)) / 1080, ROWS[3]
    if c == ' ':
        return SPACE
    raise ValueError(c)


def type_keys(s):
    for c in s:
        tap_at(key(c), wait=0.45)


def pic(name):
    """Butun ekran, kichraytirilgan (repoga yengil bo'lsin)."""
    from PIL import Image
    os.makedirs(OUT, exist_ok=True)
    im = Image.open(io.BytesIO(telefon.screen())).convert('RGB')
    im = im.resize((im.width * 2 // 5, im.height * 2 // 5))
    im.save(f'{OUT}/{name}.png', optimize=True)
    note('rasm:', name)


def strip():
    """Taklif qatori (kulrang, kichik) — taklif chiqdimi, bilish uchun"""
    from PIL import Image
    im = Image.open(io.BytesIO(telefon.screen())).convert('L')
    y = int(telefon.H * TOOLBAR_Y)
    band = im.crop((0, y - 45, telefon.W, y + 45)).resize((216, 18))
    return list(band.getdata())


def changed(a, b):
    d = sum(abs(x - y) for x, y in zip(a, b)) / max(1, len(a))
    return d, d > 4.0


def pick(tag, base, what):
    """Taklif qatori ikonkalardan farq qilsa (taklif chiqqan) — o'rtadagi (eng yaxshi) taklifni bosamiz"""
    d, ok = changed(base, strip())
    note(tag, f'{what}: taklif qatori ' + ('OʻZGARDI (taklif bor)' if ok else 'OʻZGARMADI (taklif YOʻQ)') + f' farq={d:.1f}')
    if ok:
        tap_at((0.42, TOOLBAR_Y), wait=1.2)
    return ok


def field_text():
    """Yozilayotgan maydon matni (ko'rinmasa — None: klaviatura ostida qolgan)"""
    ns = nodes()
    for n in ns:
        if n.get('focused') == 'true' and 'EditText' in (n.get('class') or ''):
            return n.get('text')
    for n in ns:
        if 'EditText' in (n.get('class') or ''):
            return n.get('text')
    return None


def dismiss_dialogs():
    """Yangilanish kartasi, yangiliklar yoki qo'llanma oynasi — hammasini yopamiz"""
    for _ in range(8):
        texts = [(n.get('text') or '').strip().lower() for n in nodes()]
        hit = next((t for t in ('davom etish', 'tushunarli') if t in texts), None)
        if not hit:
            return
        tap(hit, wait=2.5, tries=2)


def write(name, text):
    os.makedirs(OUT, exist_ok=True)
    with open(f'{OUT}/{name}', 'w', encoding='utf-8') as f:
        f.write(text)


def logs(tag):
    pid = sh('pidof', PKG).split()
    note(tag, 'jarayon:', pid or 'YOʻQ (yopilib qolgan)')
    out = []
    if pid:
        out.append(adb('logcat', '-d', '-v', 'threadtime', '--pid=' + pid[0], timeout=60)[-30000:])
    out.append('\n===== crash =====\n' + adb('logcat', '-d', '-b', 'crash', timeout=60)[-10000:])
    out.append('\n===== IME tizimi =====\n' + adb('logcat', '-d', '-v', 'threadtime', '-s',
                                                   'InputMethodManagerService:*', 'ImeTracker:*',
                                                   'InputMethodManager:*', 'RemoteInputConnectionImpl:*',
                                                   'InputConnection:*', timeout=60)[-15000:])
    out.append('\n===== dumpsys input_method =====\n' + sh('dumpsys', 'input_method', timeout=60)[:12000])
    write(f'logcat-{tag}.txt', '\n'.join(out))


def anr(tag):
    """ANR bo'lgan bo'lsa — Android yozib qo'ygan oqimlar holati: asosiy oqim nimani kutib qolgan"""
    files = [f for f in rootsh('ls -t /data/anr').split() if f.startswith('anr_')]
    out = ['ANR fayllari: ' + (', '.join(files) or 'yoʻq'),
           '\n===== exit-info =====\n' + sh('dumpsys', 'activity', 'exit-info', PKG, timeout=60)[:6000]]
    for f in files[:2]:
        txt = rootsh('cat /data/anr/' + f)
        if PKG not in txt:
            continue
        out.append(f'\n===== {f} =====')
        out.extend(l for l in txt.splitlines()[:12] if l.strip())
        # asosiy oqim va AssetManager / qulf bilan bog'liq oqimlar
        for block in txt.split('\n\n'):
            head = block.strip().splitlines()[0] if block.strip() else ''
            if head.startswith('"main"') or 'AssetManager' in block or 'waiting to lock' in block:
                out.append(block.strip()[:4000])
        if len(out) > 60:
            break
    note(tag, 'ANR:', files[:2] or 'yoʻq')
    write(f'anr-{tag}.txt', '\n'.join(out))


def rootsh(cmd):
    """google_apis emulatorida su bor: /data/anr faqat root/system uchun o'qiladi"""
    return sh('su', '0', 'sh', '-c', cmd, timeout=60)


def sample(tag):
    """Sozlamalar sovuq ochilayotganda (yangilanishdan keyingidek) asosiy oqim nima bilan band:
    4 marta SIGQUIT — Android har safar hamma oqimlar holatini /data/anr/trace_* ga yozadi."""
    rootsh('rm -f /data/anr/trace_*')
    sh('am', 'force-stop', PKG)
    time.sleep(3)
    t0 = time.time()
    sh('am', 'start', '-n', SET)
    pid = None
    for _ in range(40):
        p = sh('pidof', PKG).split()
        if p:
            pid = p[0]
            break
        time.sleep(0.1)
    note(tag, 'namuna: jarayon', pid, f'{time.time() - t0:.1f}s')
    for _ in range(4):
        time.sleep(1.0)
        if pid:
            sh('kill', '-3', pid)
    time.sleep(4)
    files = sorted(f for f in rootsh('ls /data/anr').split() if f.startswith('trace_'))
    out = []
    for f in files:
        txt = rootsh('cat /data/anr/' + f)
        main = next((b for b in txt.split('\n\n') if b.strip().startswith('"main"')), '')
        out.append(f'===== {f} =====\n' + main.strip()[:6000])
    write(f'namuna-{tag}.txt', '\n\n'.join(out) or 'trace yoʻq: ' + rootsh('ls -la /data/anr'))
    note(tag, 'namuna:', len(files), 'ta')
    # force-stop tanlangan klaviaturani tizimnikiga (Gboard) almashtiradi — qaytaramiz
    note(tag, sh('ime', 'set', IME))
    time.sleep(6)


def open_field(tag):
    start(SET, wait=9)
    # yangilangandan keyin: "Android 17 uchun yangilanish" kartasi, yangiliklar yoki qo'llanma oynasi
    time.sleep(3)
    dismiss_dialogs()
    pic(f'{tag}-0-sozlamalar')
    if not scroll_to('Shu yerga yozib', n=45):
        note(tag, 'sinov maydoni topilmadi')
    tap('Shu yerga yozib', wait=5, must=True)


def run(tag):
    note(f'===== {tag} =====')
    try:
        sample(tag)
    except BaseException as e:  # noqa: BLE001
        note(tag, 'namuna olinmadi:', repr(e))
    open_field(tag)
    time.sleep(4)  # bayram effekti 6 soniyada to'xtaydi
    pic(f'{tag}-1-klaviatura')
    base = strip()
    type_keys('sal')
    time.sleep(1.5)
    pic(f'{tag}-2-sal')
    note(tag, 'maydon (sal):', repr(field_text()))
    pick(tag, base, 'sal')
    note(tag, 'taklif bosilgandan keyin:', repr(field_text()))
    pic(f'{tag}-3-taklif-bosildi')

    # kalkulyator: tashqaridan yozilgan "5+7=" (ilova matnni o'qish yo'li)
    sh('input', 'text', '5+7=')
    time.sleep(2)
    note(tag, 'maydon (5+7=):', repr(field_text()))
    pic(f'{tag}-4-kalkulyator')
    pick(tag, base, '5+7=')
    note(tag, 'javob bosilgandan keyin:', repr(field_text()))
    pic(f'{tag}-5-javob-bosildi')

    # kalkulyator: klaviaturaning o'zida yozish (?123 paneli)
    tap_at(SYM, wait=1.2)
    pic(f'{tag}-6-123-panel')
    tap_at(SYM, wait=1)
    type_keys(' salom')
    time.sleep(1.5)
    pic(f'{tag}-7-salom')
    note(tag, 'maydon (salom):', repr(field_text()))

    # "Kamchilik yozish" oynasi: klaviatura ochilganda yozish joyi va "Yuborish" ko'rinadimi
    sh('input', 'keyevent', 'BACK')
    time.sleep(1.5)
    for _ in range(40):
        if telefon.find('Kamchilik yozish'):
            break
        telefon.swipe(0.5, 0.35, 0.5, 0.85)
    if tap('Kamchilik yozish', wait=3, tries=2):
        for n in nodes():
            if 'EditText' in (n.get('class') or ''):
                x1, y1, x2, y2 = map(int, re.findall(r'-?\d+', n.get('bounds')))
                sh('input', 'tap', (x1 + x2) // 2, (y1 + y2) // 2)
                break
        time.sleep(3)
        type_keys('salom')
        time.sleep(1.5)
        vis = [(n.get('text') or '') for n in nodes()]
        note(tag, 'kamchilik oynasi:', 'Yuborish koʻrinadi' if 'Yuborish' in vis else 'Yuborish KOʻRINMAYDI', '| maydon:', repr(field_text()))
        pic(f'{tag}-9-kamchilik')
        sh('input', 'keyevent', 'BACK')
        time.sleep(1.5)
        sh('input', 'keyevent', 'BACK')
        time.sleep(1.5)
        dismiss_dialogs()

    # xatoliklar hisoboti (faqat yangi versiyada bor)
    for _ in range(40):
        if telefon.find('Xatoliklar hisoboti'):
            break
        telefon.swipe(0.5, 0.35, 0.5, 0.85)
    if tap('Xatoliklar hisoboti', wait=3, tries=2):
        texts = [n.get('text') or '' for n in nodes()]
        rep = next((t for t in texts if t.startswith('MROS Keyboard')), None)
        write(f'hisobot-{tag}.txt', rep or ('Hisobot matni topilmadi. Ekranda: ' + ' | '.join(texts)))
        pic(f'{tag}-8-hisobot')
        sh('input', 'keyevent', 'BACK')
        time.sleep(1)
    else:
        note(tag, 'xatoliklar hisoboti qatori yoʻq (eski versiya)')
    logs(tag)
    anr(tag)


def main():
    telefon.begin(PKG, 'eski.apk')
    note('Android', sh('getprop', 'ro.build.version.release'), 'API', sh('getprop', 'ro.build.version.sdk'),
         telefon.W, telefon.H)
    note(sh('ime', 'enable', IME), sh('ime', 'set', IME))
    try:
        run('eski')
    except BaseException as e:  # noqa: BLE001 — sinov davom etsin
        note('eski: XATO', repr(e))
        logs('eski-xato')
        anr('eski-xato')

    adb('logcat', '-c')
    rootsh('rm -f /data/anr/anr_*')
    note(adb('install', '-r', '-g', 'yangi.apk', timeout=300))
    note(sh('ime', 'enable', IME), sh('ime', 'set', IME))
    try:
        run('yangi')
    except BaseException as e:  # noqa: BLE001
        note('yangi: XATO', repr(e))
        logs('yangi-xato')
        anr('yangi-xato')
    write('sinov.txt', '\n'.join(LOG) + '\n')


if __name__ == '__main__':
    try:
        main()
    finally:
        write('sinov.txt', '\n'.join(LOG) + '\n')
