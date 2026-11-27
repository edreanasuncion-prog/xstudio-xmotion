#!/bin/sh
#
# X Studio Gradle wrapper launcher (Gradle 8.9).
#
# gradle/wrapper/gradle-wrapper.jar is NOT committed. The first time this script runs it
#   1. downloads the official Gradle 8.9 distribution (cached in ~/.gradle/bootstrap),
#   2. uses it to generate the OFFICIAL gradle-wrapper.jar in a throwaway directory
#      (an empty directory, so no project configuration is needed) and installs it, and
#   3. runs your command with that Gradle.
# Every later run uses the official wrapper jar exactly like a normal gradlew.

set -e

APP_HOME=$( cd "$(dirname "$0")" > /dev/null && pwd -P ) || exit 1
JAR="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"
GRADLE_VERSION="8.9"

if [ -n "$JAVA_HOME" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    JAVACMD="$JAVA_HOME/bin/java"
else
    JAVACMD="java"
fi

# A jar is "official" only if it contains the real WrapperExecutor class.
is_official_wrapper() {
    [ -f "$JAR" ] || return 1
    if command -v unzip >/dev/null 2>&1; then
        unzip -l "$JAR" 2>/dev/null | grep -q "org/gradle/wrapper/WrapperExecutor.class"
    elif command -v python3 >/dev/null 2>&1; then
        python3 -c 'import sys, zipfile; sys.exit(0 if "org/gradle/wrapper/WrapperExecutor.class" in zipfile.ZipFile(sys.argv[1]).namelist() else 1)' "$JAR" 2>/dev/null
    else
        [ "$(wc -c < "$JAR")" -gt 20000 ]
    fi
}

if ! is_official_wrapper; then
    echo "gradle-wrapper.jar is missing or not the official one; bootstrapping Gradle $GRADLE_VERSION ..." >&2
    GRADLE_USER_HOME="${GRADLE_USER_HOME:-$HOME/.gradle}"
    BOOTSTRAP_DIR="$GRADLE_USER_HOME/bootstrap/gradle-$GRADLE_VERSION"
    GRADLE_BIN="$BOOTSTRAP_DIR/gradle-$GRADLE_VERSION/bin/gradle"

    if [ ! -x "$GRADLE_BIN" ]; then
        mkdir -p "$BOOTSTRAP_DIR"
        DIST_ZIP="$BOOTSTRAP_DIR/gradle-$GRADLE_VERSION-bin.zip"
        DIST_URL="https://services.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip"
        if [ ! -f "$DIST_ZIP" ]; then
            echo "Downloading $DIST_URL ..." >&2
            if command -v curl >/dev/null 2>&1; then
                curl -fsSL "$DIST_URL" -o "$DIST_ZIP.part" && mv "$DIST_ZIP.part" "$DIST_ZIP"
            elif command -v wget >/dev/null 2>&1; then
                wget -q "$DIST_URL" -O "$DIST_ZIP.part" && mv "$DIST_ZIP.part" "$DIST_ZIP"
            else
                echo "ERROR: neither curl nor wget is available to download $DIST_URL" >&2
                exit 1
            fi
        fi
        if command -v unzip >/dev/null 2>&1; then
            unzip -q -o "$DIST_ZIP" -d "$BOOTSTRAP_DIR"
        elif command -v python3 >/dev/null 2>&1; then
            python3 -c 'import sys, zipfile; zipfile.ZipFile(sys.argv[1]).extractall(sys.argv[2])' "$DIST_ZIP" "$BOOTSTRAP_DIR"
        else
            echo "ERROR: cannot extract $DIST_ZIP (unzip and python3 are both missing)" >&2
            exit 1
        fi
        chmod +x "$GRADLE_BIN"
    fi

    # Generate the official wrapper jar in an EMPTY temp dir (never touches this project's build files).
    TMP_DIR=$(mktemp -d 2>/dev/null || mktemp -d -t xswrapper)
    ( cd "$TMP_DIR" && "$GRADLE_BIN" wrapper --gradle-version "$GRADLE_VERSION" --distribution-type bin --no-daemon -q ) >&2 || true
    if [ -f "$TMP_DIR/gradle/wrapper/gradle-wrapper.jar" ]; then
        mkdir -p "$APP_HOME/gradle/wrapper"
        cp "$TMP_DIR/gradle/wrapper/gradle-wrapper.jar" "$JAR"
        echo "Installed the official gradle-wrapper.jar." >&2
    else
        echo "WARNING: could not generate gradle-wrapper.jar; continuing with the bootstrapped Gradle." >&2
    fi
    rm -rf "$TMP_DIR"

    # Run the requested command with the Gradle we just unpacked (no second download this time).
    exec "$GRADLE_BIN" -p "$APP_HOME" "$@"
fi

exec "$JAVACMD" -Xmx64m -Xms64m "-Dorg.gradle.appname=gradlew" -classpath "$JAR" \
    org.gradle.wrapper.GradleWrapperMain "$@"
