#!/usr/bin/env bash
# Re-vendor VacuumTube from upstream into ../upstream.
#
#   js/scripts/sync-upstream.sh [git-ref]     (default: main)
#
# Upstream files are copied verbatim and never edited in this repo. Every
# Android change lives in js/ (build-time transforms and shims) or app/.
# After syncing, run `npm run build` in js/: the build checks every transform
# still matches and that every upstream preload module is either kept or
# excluded on purpose, and fails loudly if upstream moved something.
set -euo pipefail

REF="${1:-main}"
REPO_URL="https://github.com/shy1132/VacuumTube.git"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
DEST="$ROOT/upstream"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

git clone --quiet --depth 1 --branch "$REF" "$REPO_URL" "$TMP/src" 2>/dev/null \
  || { git clone --quiet "$REPO_URL" "$TMP/src" && git -C "$TMP/src" checkout --quiet "$REF"; }

COMMIT="$(git -C "$TMP/src" rev-parse HEAD)"

rm -rf "$DEST"
mkdir -p "$DEST/assets"
cp -r "$TMP/src/LICENSE" "$TMP/src/README.md" "$TMP/src/package.json" "$TMP/src/src" "$TMP/src/locale" "$DEST/"
cp "$TMP/src/assets/icon.png" "$TMP/src/assets/icon.svg" "$DEST/assets/"
echo "$COMMIT" > "$DEST/.upstream-commit"

echo "Vendored VacuumTube $COMMIT into upstream/"
echo "Next: cd js && npm run build"
