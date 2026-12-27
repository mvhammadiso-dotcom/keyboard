import time
from telefon import *

IME = 'uz.mros.keyboard/.MrosKeyboardService'
begin('uz.mros.keyboard', 'ilova.apk')
print(sh('ime', 'enable', IME), sh('ime', 'set', IME))
start('uz.mros.keyboard/.SettingsActivity', wait=6)
tap('Tushunarli', wait=2, tries=2)
shot('01-sozlamalar')
sh('am', 'start', '-n', 'com.android.settings/.Settings')
time.sleep(4)
tap('Search Settings', 'Search settings', 'Search', wait=5)
sh('input', 'text', 'Salom')
time.sleep(2)
shot('02-klaviatura')
tap('😊', 'Emoji', tries=1, wait=3)
shot('03-emoji')
dark(True)
start('uz.mros.keyboard/.SettingsActivity', wait=4)
shot('04-qora-rejim')
if scroll_to('Kamchilik yozish'):
    tap('Kamchilik yozish', wait=3)
    shot('05-kamchilik-yozish')
