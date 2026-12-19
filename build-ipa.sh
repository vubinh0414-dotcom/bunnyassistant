#!/bin/bash
# Chạy trên Mac: ./build-ipa.sh  -> tạo file BunnyAssistant.ipa ngay trong thư mục này
set -e
set -o pipefail
cd "$(dirname "$0")"
command -v xcodegen >/dev/null || { echo "Chưa có xcodegen. Chạy: brew install xcodegen"; exit 1; }
xcodegen generate
rm -rf build Payload BunnyAssistant.ipa
xcodebuild -project BunnyAssistant.xcodeproj -scheme BunnyAssistant \
  -configuration Release -sdk iphoneos -destination 'generic/platform=iOS' -derivedDataPath build \
  CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY="" 2>&1 | tee build.log | tail -n 25
mkdir Payload
cp -R build/Build/Products/Release-iphoneos/BunnyAssistant.app Payload/
zip -qry BunnyAssistant.ipa Payload
rm -rf Payload
echo "Xong: $(pwd)/BunnyAssistant.ipa"
