#!/usr/bin/env bash
# Fetches the Node.js runtime BloomCode embeds. Run once before building (CI does this automatically).
#  - nodejs-mobile (libnode.so for Android) -> app/src/main/jniLibs/<abi>/libnode.so
#  - npm (packed from the npm registry)      -> app/src/main/assets/runtime/npm.zip
# The app builds without these; Node features then report "not bundled" instead of pretending to work.
set -euo pipefail
cd "$(dirname "$0")/.."
NODE_MOBILE_VERSION="${NODE_MOBILE_VERSION:-v18.20.4}"
NPM_VERSION="${NPM_VERSION:-10.8.2}"
WORK="$(mktemp -d)"; trap 'rm -rf "$WORK"' EXIT

echo "==> nodejs-mobile $NODE_MOBILE_VERSION"
URL="https://github.com/nodejs-mobile/nodejs-mobile/releases/download/${NODE_MOBILE_VERSION}/nodejs-mobile-${NODE_MOBILE_VERSION}-android.zip"
curl -fL --retry 3 -o "$WORK/node.zip" "$URL"
unzip -q "$WORK/node.zip" -d "$WORK/node"
for abi in arm64-v8a armeabi-v7a x86_64; do
  so="$(find "$WORK/node" -path "*/bin/$abi/libnode.so" | head -n1)"
  if [ -n "$so" ]; then mkdir -p "app/src/main/jniLibs/$abi"; cp "$so" "app/src/main/jniLibs/$abi/libnode.so"; echo "   $abi ok"
  else echo "   $abi: libnode.so not found in the release (skipped)"; fi
done

echo "==> npm $NPM_VERSION"
mkdir -p "$WORK/npm" && (cd "$WORK/npm" && npm pack "npm@${NPM_VERSION}" --silent >/dev/null && tar xzf npm-*.tgz)
mkdir -p app/src/main/assets/runtime
( cd "$WORK/npm/package" && zip -qr "$OLDPWD/app/src/main/assets/runtime/npm.zip" . )
echo "Done. npm.zip: $(du -h app/src/main/assets/runtime/npm.zip | cut -f1)"
