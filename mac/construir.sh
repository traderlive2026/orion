#!/bin/bash
# Compila o Órion para Mac (Apple Silicon e Intel). Precisa do Xcode. Uso: construir.sh <pasta de saída>
set -e; cd "$(dirname "$0")"; S=${1:-saida}; mkdir -p "$S" .vlc
VERSAO=$(sed -n 1p versao.txt); CODIGO=$(sed -n 2p versao.txt); PAINEL=$(cat ../painel/endereco.txt 2>/dev/null || true)
if [ ! -d .vlc/VLCKit.framework ]; then
  U=https://download.videolan.org/pub/cocoapods/prod
  curl -fsSL $U/ | grep -oE 'href="VLCKit-3[^"]*\.tar\.xz"' | cut -d'"' -f2 | sort -uV > .vlc/lista.txt; cat .vlc/lista.txt
  # O espelho às vezes não tem o arquivo mais novo: tenta do mais novo para o mais antigo
  for A in $(tail -6 .vlc/lista.txt | sed '1!G;h;$!d'); do echo "VLC: $A"; curl -fsSL --retry 3 --retry-all-errors "$U/$A" -o .vlc/v.txz && tar xJf .vlc/v.txz -C .vlc && break; done
  F=$(find .vlc -type d -name VLCKit.framework -not -path '*dSYM*' | head -1); [ "$F" = .vlc/VLCKit.framework ] || cp -R "$F" .vlc/VLCKit.framework
fi
APP="$S/Orion.app"; rm -rf "$APP"; mkdir -p "$APP/Contents/"{MacOS,Resources,Frameworks}
for a in arm64 x86_64; do
  xcrun swiftc -O -parse-as-library -swift-version 5 -target $a-apple-macos13.0 -module-name Orion -F .vlc -framework VLCKit -framework AVFoundation -framework IOKit \
    -Xlinker -rpath -Xlinker @executable_path/../Frameworks Fontes/*.swift -o "$S/orion-$a"
done
lipo -create "$S"/orion-{arm64,x86_64} -output "$APP/Contents/MacOS/Orion"; rm "$S"/orion-*
cp -R .vlc/VLCKit.framework "$APP/Contents/Frameworks/"; rm -rf "$APP/Contents/Frameworks/VLCKit.framework/"{Headers,PrivateHeaders,Modules} "$APP/Contents/Frameworks/VLCKit.framework/Versions/A/"{Headers,PrivateHeaders,Modules}
I=$(mktemp -d)/Orion.iconset; mkdir -p "$I"
for t in 16 32 128 256 512; do sips -z $t $t icone.png --out "$I/icon_${t}x$t.png" >/dev/null; sips -z $((t*2)) $((t*2)) icone.png --out "$I/icon_${t}x$t@2x.png" >/dev/null; done
iconutil -c icns "$I" -o "$APP/Contents/Resources/Orion.icns"
cat > "$APP/Contents/Info.plist" <<P
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
<key>CFBundleName</key><string>Órion</string><key>CFBundleDisplayName</key><string>Órion</string>
<key>CFBundleIdentifier</key><string>com.traderlive.orion.mac</string><key>CFBundleExecutable</key><string>Orion</string>
<key>CFBundleIconFile</key><string>Orion</string><key>CFBundlePackageType</key><string>APPL</string>
<key>CFBundleShortVersionString</key><string>$VERSAO</string><key>CFBundleVersion</key><string>$CODIGO</string>
<key>LSMinimumSystemVersion</key><string>13.0</string><key>LSApplicationCategoryType</key><string>public.app-category.video</string>
<key>CFBundleDevelopmentRegion</key><string>pt_BR</string><key>NSHighResolutionCapable</key><true/>
<key>NSAppTransportSecurity</key><dict><key>NSAllowsArbitraryLoads</key><true/></dict>
<key>NSLocalNetworkUsageDescription</key><string>Para abrir listas e canais que estão na sua rede.</string>
<key>OrionPainel</key><string>$PAINEL</string>
</dict></plist>
P
codesign --force --sign - "$APP/Contents/Frameworks/VLCKit.framework"; codesign --force --sign - "$APP"; codesign --verify --deep --strict "$APP"
du -sh "$APP"
