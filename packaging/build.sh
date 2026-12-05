#!/bin/sh
# Builds the Windows program into dist/. Pass "exe" to build the installer (needs WiX Toolset).
set -e
cd "$(dirname "$0")/.."
TYPE="${1:-app-image}"
NAME="AlDabbagh Market"
mvn -q clean package dependency:copy-dependencies -DoutputDirectory=target/mods
# The JavaFX jars without a platform name are empty and must not be on the module path.
find target/mods -name 'javafx-*.jar' ! -name '*-win.jar' -delete
cp target/supermarket-pos-*.jar target/mods/
rm -rf dist
VERSION=$(tr -d '
 ' < src/main/resources/version.txt)
EXTRA=""
if [ "$TYPE" = "exe" ]; then
    EXTRA="--win-menu --win-menu-group AlDabbagh --win-shortcut --win-dir-chooser --resource-dir packaging/wix --win-upgrade-uuid 7b6f3c1e-9a52-4d0e-8f3a-2c6d1e4b5a90"
fi
jpackage --type "$TYPE" --dest dist --name "$NAME" --app-version "$VERSION" --vendor "Ayoub Humeid" \
    --icon packaging/icon.ico --module-path target/mods --module com.supermarket/com.supermarket.App \
    --java-options "--enable-native-access=javafx.graphics,org.xerial.sqlitejdbc" $EXTRA
