import time
from telefon import *

IME = 'uz.mros.keyboard/.MrosKeyboardService'
SET = 'uz.mros.keyboard/.SettingsActivity'
PKG = begin('uz.mros.keyboard', 'ilova.apk')
print(sh('ime', 'enable', IME), sh('ime', 'set', IME))


def yozish(name):
    """"Sinab ko'ring" maydonida klaviaturaning o'zi ko'rinadi."""
    scroll_to('Shu yerga yozib', n=45)
    tap('Shu yerga yozib', wait=4, must=True)
    shot(name)


start(SET, wait=6)
tap('Tushunarli', wait=2, must=True)
shot('02-sozlamalar')
if scroll_to('Kamchilik yozish'):
    tap('Kamchilik yozish', wait=3)
    shot('05-kamchilik-yozish')
    tap('Bekor qilish', wait=2)
yozish('01-klaviatura')
dark(True)
sh('am', 'force-stop', PKG)
print(sh('ime', 'enable', IME), sh('ime', 'set', IME))
start(SET, wait=6)
shot('04-qora-sozlamalar')
yozish('03-qora-klaviatura')
