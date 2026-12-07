#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MODULE_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"

cd "$SCRIPT_DIR"
cargo build --release

OS_NAME="$(uname -s | tr '[:upper:]' '[:lower:]')"
ARCH_NAME="$(uname -m)"
case "$ARCH_NAME" in
  arm64|aarch64) ARCH="aarch64" ;;
  x86_64|amd64) ARCH="x86_64" ;;
  *) ARCH="$ARCH_NAME" ;;
esac

case "$OS_NAME" in
  darwin*)
    PLATFORM_DIR="macos-$ARCH"
    LIB_FILE="libservo_webview_jni.dylib"
    ;;
  linux*)
    PLATFORM_DIR="linux-$ARCH"
    LIB_FILE="libservo_webview_jni.so"
    ;;
  *)
    echo "Unsupported OS for build-native.sh: $OS_NAME" >&2
    exit 1
    ;;
esac

DEST_DIR="$MODULE_DIR/src/jvmMain/resources/native/$PLATFORM_DIR"
mkdir -p "$DEST_DIR"
cp "$SCRIPT_DIR/target/release/$LIB_FILE" "$DEST_DIR/$LIB_FILE"
echo "Copied $LIB_FILE to $DEST_DIR"
