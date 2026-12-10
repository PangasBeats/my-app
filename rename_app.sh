#!/bin/sh
# Rename home-screen app label from PANGAS to Shop Manager Pro
# Finds files via glob so you don't type the folder name
cd /sdcard/my-app || exit 1
echo "--- 1. capacitor config ---"
for F in capacitor.config.ts capacitor.config.json capacitor.config.js; do
  if [ -f "$F" ]; then
    sed -i 's/PANGAS/Shop Manager Pro/g' "$F"
    echo "Updated $F"
    grep -i "Shop Manager" "$F" | head -n 2
  fi
done
echo "--- 2. strings.xml (home screen label) ---"
F=$(ls /sdcard/my-app/*/app/src/main/res/values/strings.xml | head -n 1)
echo "Found: $F"
if grep -q "PANGAS" "$F"; then
  sed -i 's/PANGAS/Shop Manager Pro/g' "$F"
  echo "Updated strings.xml"
fi
cat "$F"
echo "--- Done ---"
echo "Now: git add, commit, push, rebuild"
