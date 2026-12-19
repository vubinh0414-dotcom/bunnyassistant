#!/bin/bash
# Dựng BunnyAssistant.ipa trên Mac chỉ bằng 1 thao tác. Đặt file này trong thư mục project (cạnh project.yml).
#   Cách 1: bấm đúp file này.
#   Cách 2 (nếu Mac chặn): mở Terminal, gõ  bash  rồi một dấu cách, KÉO file này vào cửa sổ Terminal, bấm Enter.
cd "$(dirname "$0")" || exit 1

pause() { echo; read -n 1 -s -r -p "Bấm phím bất kỳ để đóng..."; echo; }
fail() { echo; echo "$1"; pause; exit 1; }

[ -d App ] && [ -d Web ] && [ -f project.yml ] || fail "Thiếu file. Để Build-iOS.command cạnh project.yml, thư mục App và Web (giải nén cả file zip)."
command -v xcodebuild >/dev/null 2>&1 || fail "Máy này chưa có Xcode."
if xcodebuild -version 2>&1 | grep -qi "license"; then
  fail "Xcode chưa được đồng ý điều khoản. Mở app Xcode một lần, bấm Agree, rồi chạy lại file này."
fi

# Tự tải xcodegen nếu máy chưa có (tải bằng curl nên không bị Mac chặn)
if ! command -v xcodegen >/dev/null 2>&1; then
  T="$HOME/.xcodegen-tool"
  if [ ! -x "$T/xcodegen/bin/xcodegen" ]; then
    echo "Đang tải xcodegen..."
    mkdir -p "$T" \
      && curl -fsSL -o "$T/xcodegen.zip" "https://github.com/yonaskolb/XcodeGen/releases/latest/download/xcodegen.zip" \
      && unzip -q -o "$T/xcodegen.zip" -d "$T" \
      && xattr -dr com.apple.quarantine "$T" 2>/dev/null
    [ -x "$T/xcodegen/bin/xcodegen" ] || fail "Tải xcodegen lỗi (kiểm tra mạng của máy ảo)."
  fi
  export PATH="$PATH:$T/xcodegen/bin"
fi

echo "Đang tạo project..."
xcodegen generate || fail "xcodegen báo lỗi (có phải đang đứng trong thư mục có project.yml không?)."

echo "Đang build, mất vài phút..."
rm -rf build Payload BunnyAssistant.ipa
set -o pipefail
if xcodebuild -project BunnyAssistant.xcodeproj -scheme BunnyAssistant \
     -configuration Release -sdk iphoneos -destination 'generic/platform=iOS' -derivedDataPath build \
     CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY="" 2>&1 | tee build.log | tail -n 25
then
  APP="build/Build/Products/Release-iphoneos/BunnyAssistant.app"
  [ -d "$APP" ] || fail "Build xong nhưng không thấy BunnyAssistant.app. Chụp màn hình gửi Claude."
  mkdir Payload && cp -R "$APP" Payload/ && zip -qry BunnyAssistant.ipa Payload && rm -rf Payload
  echo
  echo "XONG. File BunnyAssistant.ipa nằm trong thư mục này."
  open -R BunnyAssistant.ipa 2>/dev/null || open .
else
  echo
  if grep -qi "is not installed" build.log; then
    echo "Thiếu nền tảng iOS cho Xcode. Gõ lệnh này (tải vài GB, cần mạng và chỗ trống), xong chạy lại file này:"
    echo "    xcodebuild -downloadPlatform iOS"
  else
    echo "Build lỗi. Chụp màn hình các dòng báo lỗi ở trên gửi cho Claude."
  fi
fi
pause
