#!/bin/bash
# Creates the key that signs the release APK, once. It asks you for a password.
# The key and its settings go in ~/.thesis-capsule, outside this repo. Set
# THESIS_CAPSULE_SIGNING to use another folder.
# Back up that folder: without this key you cannot release an update to the app.
set -euo pipefail
umask 077

dir="${THESIS_CAPSULE_SIGNING:-$HOME/.thesis-capsule}"
key="$dir/release.jks"
settings="$dir/signing.properties"

if [ -e "$key" ] || [ -e "$settings" ]; then
  echo "Stopped: there is already a signing key in $dir. Nothing was changed."
  exit 1
fi

keytool="${JAVA_HOME:+$JAVA_HOME/bin/}keytool"
# On a Mac, /usr/bin/keytool is there even without Java, so run it to find out.
if ! "$keytool" -help >/dev/null 2>&1; then keytool=/opt/homebrew/opt/openjdk@21/bin/keytool; fi
if ! "$keytool" -help >/dev/null 2>&1; then
  echo "Stopped: keytool was not found. Set JAVA_HOME to JDK 21 and try again."
  exit 1
fi

read -rsp "Choose a password, 12 characters or more (hidden as you type): " password
echo
allowed='^[A-Za-z0-9.,_@%+=:/!?*#-]{12,}$'
if [[ ! "$password" =~ $allowed ]]; then
  echo "Stopped: use at least 12 letters, numbers or . , _ @ % + = : / ! ? * # - with no spaces."
  exit 1
fi
read -rsp "Type it again: " again
echo
if [ "$password" != "$again" ]; then
  echo "Stopped: the two passwords are different. Nothing was changed."
  exit 1
fi

mkdir -p "$dir"
# Made under another name first, so that a second run at the same time can't touch a finished key.
new="$dir/new-$$.jks"
trap 'rm -f "$new"' EXIT
# The password goes to keytool through the environment, not as an argument.
# The name below is public: anyone can read it from the APK.
if ! SIGNING_PASSWORD="$password" "$keytool" -genkeypair -keystore "$new" -storetype PKCS12 \
  -alias thesis-capsule -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=Thesis Capsule" -storepass:env SIGNING_PASSWORD >/dev/null 2>&1; then
  echo "Stopped: the key could not be created."
  exit 1
fi
# Unlike mv, ln never replaces a file.
if ! ln "$new" "$key" 2>/dev/null; then
  echo "Stopped: there is already a signing key in $dir. Nothing was changed."
  exit 1
fi
printf 'password=%s\n' "$password" > "$settings"

echo "Ready. The signing key is in $dir"
echo "Back up that folder now, somewhere safe and private."
