#!/usr/bin/env bash
# Run ONCE in Termux from the repo folder. Creates your signing key and stores it as GitHub Actions secrets.
set -euo pipefail
REPO="${REPO:-guyincrown/BloomCode}"   # GitHub repo that receives the secrets; works from any folder
# Any JDK works here (only keytool is needed). Package names change over time, so try a few.
pkg update -y || true
if ! command -v keytool >/dev/null 2>&1; then
  for jdk in openjdk-17 openjdk-21 openjdk-25; do
    pkg install -y "$jdk" && break
  done
fi
command -v keytool >/dev/null 2>&1 || { echo "No JDK installed. Run: pkg search openjdk   then: pkg install <name>"; exit 1; }
command -v gh >/dev/null 2>&1 || pkg install -y gh
KEY="$HOME/bloomcode.jks"
[ -e "$KEY" ] && { echo "$KEY already exists. Not overwriting it."; exit 1; }
read -rsp "Choose a key password (6+ characters): " PW; echo
keytool -genkeypair -keystore "$KEY" -alias bloom -keyalg RSA -keysize 2048 -validity 10000 -storepass "$PW" -keypass "$PW" -dname "CN=guyincrown"
gh auth status >/dev/null 2>&1 || gh auth login
base64 -w0 "$KEY" | gh secret set BLOOM_KEYSTORE_BASE64 --repo "$REPO"
gh secret set BLOOM_KEYSTORE_PASSWORD --repo "$REPO" --body "$PW"
gh secret set BLOOM_KEY_PASSWORD --repo "$REPO" --body "$PW"
gh secret set BLOOM_KEY_ALIAS --repo "$REPO" --body bloom
cp "$KEY" "$HOME/storage/downloads/bloomcode-key-BACKUP.jks" 2>/dev/null || true
echo "Done. Keep $KEY and the password safe: without them you can never update the app."
