#!/data/data/com.termux/files/usr/bin/bash
# MROS Keyboard — Termux orqali GitHub'ga yangilanishni yuklash.
#
# 1) mros-keyboard.zip faylini telefonning Download papkasiga saqlang.
# 2) Termux'da:  bash yangilash.sh
#
# Kerak bo'ladi: GitHub login va token (github.com → Settings → Developer settings →
# Personal access tokens → Tokens (classic) → Generate → "repo" belgisini qo'ying).
set -e

REPO="mvhammadiso-dotcom/keyboard"
BRANCH="main"
ZIP_NAME="mros-keyboard.zip"

echo "== Kerakli dasturlar o'rnatilmoqda =="
pkg install -y git unzip >/dev/null 2>&1 || { pkg update -y && pkg install -y git unzip; }

# Download papkasiga ruxsat
if [ ! -d "$HOME/storage/downloads" ]; then
    echo "Fayllarga ruxsat so'raladi — 'Ruxsat berish'ni bosing."
    termux-setup-storage
    sleep 4
fi

ZIP=""
for p in "$HOME/storage/downloads/$ZIP_NAME" "$HOME/storage/shared/Download/$ZIP_NAME" "/sdcard/Download/$ZIP_NAME" "./$ZIP_NAME"; do
    if [ -f "$p" ]; then ZIP="$p"; break; fi
done
if [ -z "$ZIP" ]; then
    echo "XATO: $ZIP_NAME topilmadi. Uni Download papkasiga saqlang va qayta ishga tushiring."
    exit 1
fi
echo "ZIP: $ZIP"

read -r -p "GitHub login: " GH_USER
read -r -s -p "GitHub token (ko'rinmaydi): " GH_TOKEN
echo
[ -z "$GH_USER" ] || [ -z "$GH_TOKEN" ] && { echo "Login va token kerak."; exit 1; }

WORK="$HOME/mros-update"
rm -rf "$WORK"
mkdir -p "$WORK"
cd "$WORK"

URL="https://${GH_USER}:${GH_TOKEN}@github.com/${REPO}.git"

echo "== Repo yuklanmoqda =="
git clone --depth 1 -b "$BRANCH" "$URL" repo
unzip -q "$ZIP" -d src
SRC="src/mros-keyboard"
[ -f "$SRC/settings.gradle.kts" ] || { echo "XATO: ZIP ichida mros-keyboard papkasi yo'q."; exit 1; }

echo "== Fayllar yangilanmoqda =="
cd repo
git rm -rq --ignore-unmatch . >/dev/null
cp -a "../$SRC"/. .
git add -A

git config user.name "$GH_USER"
git config user.email "${GH_USER}@users.noreply.github.com"

if git diff --cached --quiet; then
    echo "O'zgarish yo'q — repo allaqachon yangi."
    exit 0
fi

git commit -q -m "MROS Keyboard 10.5: 14 til, AMOLED/oq mavzu, 3D shisha ikonka"

echo "== GitHub'ga yuborilmoqda =="
git push "$URL" "HEAD:$BRANCH"

# token diskda qolmasin
cd "$HOME"
rm -rf "$WORK"

echo
echo "✓ Tayyor! GitHub → Actions bo'limida APK yig'ilishini kuting (5–8 daqiqa)."
echo "  Keyin Releases'dan yuklab oling yoki ilova o'zi yangilanadi."
