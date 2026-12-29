#!/usr/bin/env bash
# Package the Linux x86_64 image produced by Compose. Run from the repository root.
set -euo pipefail
version=$(sed -n 's/^[[:space:]]*packageVersion = "\([^"]*\)".*/\1/p' desktopApp/build.gradle.kts | head -n1)
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]
image="$PWD/desktopApp/build/compose/binaries/main/app/BakaBacker"
out="$PWD/desktopApp/build/arch"
mkdir -p "$out"
test -x "$image/bin/BakaBacker"
test -r "$image/lib/BakaBacker.png"
file "$image/bin/BakaBacker" | grep 'ELF 64-bit.*x86-64'
test -f "$image/lib/runtime/lib/server/libjvm.so"
docker run --rm -i -v "$image:/image:ro" -v "$out:/output" -e VERSION="$version" archlinux:base-devel bash -se <<'ARCH'
set -eu
useradd -m builder
cd /home/builder
cat > PKGBUILD <<'PKG'
pkgname=bakabacker
pkgver=$VERSION
pkgrel=1
pkgdesc='Baka Backer desktop music player with Baka Arcade'
arch=('x86_64')
url='https://github.com/MeKot2007/BakaBacker-Releases'
depends=('alsa-lib' 'fontconfig' 'freetype2' 'gcc-libs' 'glibc' 'libgl' 'libx11' 'libxext' 'libxi' 'libxrender' 'libxtst' 'zlib')
optdepends=('xdg-utils: open external links' 'ttf-dejavu: interface fonts')
options=('!strip' '!debug')
package() {
    install -d "$pkgdir/opt/bakabacker" "$pkgdir/usr/bin" "$pkgdir/usr/share/applications"
    cp -a /image/. "$pkgdir/opt/bakabacker/"
    ln -s /opt/bakabacker/bin/BakaBacker "$pkgdir/usr/bin/bakabacker"
    install -Dm644 /image/lib/BakaBacker.png "$pkgdir/usr/share/pixmaps/bakabacker.png"
    cat > "$pkgdir/usr/share/applications/bakabacker.desktop" <<'ENTRY'
[Desktop Entry]
Type=Application
Name=Baka Backer
Comment=Music player and Baka Arcade
Exec=/usr/bin/bakabacker
Icon=bakabacker
Terminal=false
Categories=AudioVideo;Audio;Player;
StartupWMClass=BakaBacker
ENTRY
}
PKG
chown builder:builder PKGBUILD
runuser -u builder -- env VERSION="$VERSION" makepkg --nodeps --noconfirm
pkg="bakabacker-$VERSION-1-x86_64.pkg.tar.zst"
pacman -Qip "$pkg"
pacman -Qlp "$pkg" > contents
grep -F '/opt/bakabacker/bin/BakaBacker' contents
grep -F '/usr/share/applications/bakabacker.desktop' contents
grep -F '/usr/bin/bakabacker' contents
install -m644 "$pkg" "/output/$pkg"
ARCH
sha256sum "$out"/*.pkg.tar.zst
