#!/usr/bin/env bash
# Run ONCE in Termux from the repo folder. Creates your signing key and stores it as GitHub Actions secrets.
set -euo pipefail
pkg install -y openjdk-17 gh
KEY="$HOME/bloomcode.jks"
[ -e "$KEY" ] && { echo "$KEY already exists. Not overwriting it."; exit 1; }
read -rsp "Choose a key password (6+ characters): " PW; echo
keytool -genkeypair -keystore "$KEY" -alias bloom -keyalg RSA -keysize 2048 -validity 10000 -storepass "$PW" -keypass "$PW" -dname "CN=guyincrown"
gh auth status >/dev/null 2>&1 || gh auth login
base64 -w0 "$KEY" | gh secret set BLOOM_KEYSTORE_BASE64
gh secret set BLOOM_KEYSTORE_PASSWORD --body "$PW"
gh secret set BLOOM_KEY_PASSWORD --body "$PW"
gh secret set BLOOM_KEY_ALIAS --body bloom
cp "$KEY" "$HOME/storage/downloads/bloomcode-key-BACKUP.jks" 2>/dev/null || true
echo "Done. Keep $KEY and the password safe: without them you can never update the app."
