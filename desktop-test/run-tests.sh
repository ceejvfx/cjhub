#!/bin/sh
# Desktop proof for the Hub catalogue parser. Compiles the same
# pure-Java classes the app uses (MiniJson + Catalog + CatalogApp)
# and runs CatalogTestMain against the real bundled catalogue.
set -e
cd "$(dirname "$0")/.."
JDK="$HOME/workspace/toolchain/jdk17/bin"
OUT=desktop-test/classes
rm -rf "$OUT"
mkdir -p "$OUT"
"$JDK/javac" -encoding UTF-8 -d "$OUT" \
    app/src/main/java/com/cjd/ziijhayhub/MiniJson.java \
    app/src/main/java/com/cjd/ziijhayhub/CatalogApp.java \
    app/src/main/java/com/cjd/ziijhayhub/Catalog.java \
    app/src/main/java/com/cjd/ziijhayhub/SeenApps.java \
    app/src/main/java/com/cjd/ziijhayhub/StartGuide.java \
    app/src/main/java/com/cjd/ziijhayhub/BackLogic.java \
    desktop-test/CatalogTestMain.java
"$JDK/java" -cp "$OUT" CatalogTestMain | tee desktop-test.log
