#!/bin/sh
# Builds the next setup to publish. "sh packaging/release.sh" adds one to the last number,
# "sh packaging/release.sh 1.2.0" sets the version.
set -e
cd "$(dirname "$0")/.."
FILE=src/main/resources/version.txt
OLD=$(tr -d '\r\n ' < "$FILE")
NEW="${1:-${OLD%.*}.$((${OLD##*.} + 1))}"
echo "$NEW" | grep -Eq '^[0-9]+\.[0-9]+\.[0-9]+$' || { echo "Version must look like 1.2.0"; exit 1; }
echo "$NEW" > "$FILE"
# A failed build must not use up the version number.
trap 'echo "$OLD" > "$FILE"' EXIT
sh packaging/build.sh exe
trap - EXIT

echo
echo "Built version $NEW: $(ls dist/*.exe)"
echo "Publish it:"
echo "  1. Open https://github.com/ayyub-humeid/Dabagh-Market-releases/releases/new"
echo "  2. Tag: v$NEW   (create it there)"
echo "  3. Write what changed, in Arabic. The owner sees this text."
echo "  4. Attach the .exe from dist/ and press Publish release."
echo "Then commit $FILE."
