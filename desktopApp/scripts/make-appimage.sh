#!/bin/sh
# Настоящий .AppImage из портативного образа приложения, который собирает
# `./gradlew :desktopApp:createDistributable`.
#
# Под именем TargetFormat.AppImage Compose отдаёт только папку app-image от jpackage —
# форматом .AppImage (один исполняемый файл со squashfs) занимается appimagetool.
#
# Нужен appimagetool (https://github.com/AppImage/appimagetool, сборка continuous):
# либо в PATH, либо путь к нему в переменной APPIMAGETOOL.
#
# Использование:
#   desktopApp/scripts/make-appimage.sh                 — собрать .AppImage в build/compose/binaries/main/appimage
#   desktopApp/scripts/make-appimage.sh <каталог>       — туда же, но в другой каталог
#   desktopApp/scripts/make-appimage.sh --appdir-only   — только собрать AppDir без appimagetool (проверка сборки)
set -eu

ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/../.." && pwd)
IMAGE="$ROOT/desktopApp/build/compose/binaries/main/app/BakaBacker"
OUT="$ROOT/desktopApp/build/compose/binaries/main/appimage"

[ -x "$IMAGE/bin/BakaBacker" ] || {
    echo "нет $IMAGE/bin/BakaBacker — сначала ./gradlew :desktopApp:createDistributable" >&2
    exit 2
}

case "${1:-}" in
    --appdir-only) APPDIR_ONLY=1 ;;
    "") APPDIR_ONLY= ;;
    -*) echo "неизвестный аргумент: $1" >&2; exit 64 ;;
    *) OUT=$1; APPDIR_ONLY= ;;
esac

VERSION=$(sed -n 's/^[[:space:]]*packageVersion[[:space:]]*=[[:space:]]*"\([^"]*\)".*/\1/p' "$ROOT/desktopApp/build.gradle.kts" | head -n 1)
[ -n "$VERSION" ] || { echo "не нашёл packageVersion в desktopApp/build.gradle.kts" >&2; exit 2; }

TOOL=${APPIMAGETOOL:-appimagetool}
if [ -z "$APPDIR_ONLY" ] && ! command -v "$TOOL" >/dev/null 2>&1; then
    echo "нет appimagetool: установите его или задайте APPIMAGETOOL=/путь/к/appimagetool" >&2
    exit 3
fi

if [ -n "$APPDIR_ONLY" ]; then
    STAGE=$OUT
else
    STAGE=$(mktemp -d)
    trap 'rm -rf "$STAGE"' EXIT
fi
APPDIR="$STAGE/BakaBacker.AppDir"
rm -rf "$APPDIR"
mkdir -p "$APPDIR" "$OUT"

# образ приложения переносится целиком: лаунчер ищет lib/ рядом с собой
cp -a "$IMAGE/." "$APPDIR/"
cp "$IMAGE/lib/BakaBacker.png" "$APPDIR/bakabacker.png"

cat > "$APPDIR/bakabacker.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=Baka Backer
Comment=Быстрый локальный музыкальный плеер с 64-bit DSP и Baka Arcade
Exec=bakabacker
Icon=bakabacker
Categories=AudioVideo;Audio;Player;
StartupWMClass=BakaBacker
EOF

cat > "$APPDIR/AppRun" <<'EOF'
#!/bin/sh
# точка входа AppImage: запускает штатный лаунчер jpackage из смонтированного образа
HERE=$(dirname "$(readlink -f "$0")")
exec "$HERE/bin/BakaBacker" "$@"
EOF
chmod +x "$APPDIR/AppRun"

if [ -n "$APPDIR_ONLY" ]; then
    echo "AppDir собран: $APPDIR"
    exit 0
fi

# образ собирается под архитектуру машины сборки: jlink-рантайм в нём только родной
ARCH=$(uname -m)
TARGET="$OUT/BakaBacker-$VERSION-$ARCH.AppImage"
"$TOOL" "$APPDIR" "$TARGET"
echo "AppImage собран: $TARGET"
