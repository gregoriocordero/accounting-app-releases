#!/usr/bin/env bash
# Builds the signed release APK on this computer and publishes it to the public
# releases repository, where the app looks for updates.
#
#   scripts/release.sh X.Y.Z                build, tag vX.Y.Z and publish
#   scripts/release.sh X.Y.Z --build-only   build and check only; the APK is left in build/release/
#
# If the tag vX.Y.Z is already on GitHub, that tag is built. Otherwise the current main
# (clean and equal to origin/main) is built, and tagged only after a successful build.
# Needs gh logged in as the owner, JDK 21 (JAVA_HOME, default ~/.local/opt/jdk-21), the
# Android SDK (ANDROID_HOME, default ~/Android/Sdk), the signing key folder (RELEASE_KEY_DIR,
# default ~/Documents/accounting-app-release-key) and the release notes in
# docs/release-notes/X.Y.Z.md (public: no personal data).
set -euo pipefail

RELEASES_REPO=gregoriocordero/accounting-app-releases
fail() { echo "release: $*" >&2; exit 1; }

VERSION="${1:-}"
MODE="${2:-}"
[[ "$VERSION" =~ ^[0-9]+\.[0-9]{1,2}\.[0-9]{1,2}$ ]] && { [ -z "$MODE" ] || [ "$MODE" = --build-only ]; } \
  || fail "usage: scripts/release.sh X.Y.Z [--build-only] (minor and patch below 100)"
TAG="v$VERSION"

ROOT="$(git rev-parse --show-toplevel)"
cd "$ROOT"
KEY_DIR="${RELEASE_KEY_DIR:-$HOME/Documents/accounting-app-release-key}"
export JAVA_HOME="${JAVA_HOME:-$HOME/.local/opt/jdk-21}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export PATH="$JAVA_HOME/bin:$PATH"
NOTES="$ROOT/docs/release-notes/$VERSION.md"

[ -f "$KEY_DIR/accounting-release.p12" ] && [ -f "$KEY_DIR/password.txt" ] || fail "signing key not found in $KEY_DIR"
[ -f "$NOTES" ] || fail "release notes missing: docs/release-notes/$VERSION.md"
[ -x "$JAVA_HOME/bin/java" ] || fail "JDK not found in $JAVA_HOME"
BUILD_TOOLS="$(ls -d "$ANDROID_HOME"/build-tools/* 2>/dev/null | sort -V | tail -n 1 || true)"
[ -n "$BUILD_TOOLS" ] || fail "Android build-tools not found in $ANDROID_HOME"
EXPECTED="$(tr -d '[:space:]' < release-cert-sha256.txt | tr 'A-F' 'a-f')"
gh auth status >/dev/null 2>&1 || fail "gh is not logged in (run: gh auth login)"

# Highest version number of all published releases (not the one GitHub marks Latest).
PUBLISHED="$(gh release list --repo "$RELEASES_REPO" --exclude-drafts --limit 1000 --json tagName --jq '.[].tagName')"
HIGHEST_PUBLISHED="$(printf '%s\n' "$PUBLISHED" | sed 's/^v//' | grep -E '^[0-9]+\.[0-9]+\.[0-9]+$' | sort -V | tail -n 1 || true)"
[ "$(printf '%s\n%s\n' "$HIGHEST_PUBLISHED" "$VERSION" | sort -V | tail -n 1)" = "$VERSION" ] && [ "$HIGHEST_PUBLISHED" != "$VERSION" ] \
  || fail "$VERSION is not higher than the highest published release $HIGHEST_PUBLISHED"

git fetch -q origin main
if git ls-remote --exit-code --tags origin "refs/tags/$TAG" >/dev/null; then
  git fetch -q origin "+refs/tags/$TAG:refs/tags/$TAG"
  REF="refs/tags/$TAG"
  NEW_TAG=0
else
  [ "$(git rev-parse --abbrev-ref HEAD)" = main ] || fail "switch to main first"
  [ -z "$(git status --porcelain)" ] || fail "the working tree has uncommitted changes"
  [ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || fail "main is not equal to origin/main (pull or push first)"
  REF="$(git rev-parse HEAD)"
  NEW_TAG=1
fi

# Build from a clean checkout of the exact commit that is released.
WORK="$(mktemp -d "${TMPDIR:-/tmp}/accounting-release.XXXXXX")"
PUBLIC=""
cleanup() {
  git -C "$ROOT" worktree remove --force "$WORK" >/dev/null 2>&1 || { rm -rf "$WORK"; git -C "$ROOT" worktree prune; }
  [ -z "$PUBLIC" ] || rm -rf "$PUBLIC"
}
trap cleanup EXIT
git worktree add -q --detach "$WORK" "$REF"
# The version lives in app/build.gradle.kts as plain literals (F-Droid reads them too).
IFS=. read -r MAJOR MINOR PATCH <<< "$VERSION"
CODE=$((10#$MAJOR * 10000 + 10#$MINOR * 100 + 10#$PATCH))
grep -Fxq "        versionName = \"$VERSION\"" "$WORK/app/build.gradle.kts" || fail "app/build.gradle.kts versionName is not \"$VERSION\""
grep -Fxq "        versionCode = $CODE" "$WORK/app/build.gradle.kts" || fail "app/build.gradle.kts versionCode is not $CODE"
for LOCALE in en-US it-IT; do
  CHANGELOG="$WORK/fastlane/metadata/android/$LOCALE/changelogs/$CODE.txt"
  [ -s "$CHANGELOG" ] || fail "missing or empty changelog: fastlane/metadata/android/$LOCALE/changelogs/$CODE.txt"
  [ "$(LC_ALL=C.UTF-8 wc -m < "$CHANGELOG")" -le 500 ] || fail "changelog over 500 characters: fastlane/metadata/android/$LOCALE/changelogs/$CODE.txt"
done
PASSWORD="$(cat "$KEY_DIR/password.txt")"
(
  cd "$WORK"
  RELEASE_KEYSTORE_FILE="$KEY_DIR/accounting-release.p12" RELEASE_KEYSTORE_PASSWORD="$PASSWORD" \
  RELEASE_KEY_ALIAS=accounting RELEASE_KEY_PASSWORD="$PASSWORD" \
    ./gradlew --no-daemon testDebugUnitTest assembleRelease
)
unset PASSWORD
# A build that changes the Room schema needs a new database version first.
[ -z "$(git -C "$WORK" status --porcelain app/schemas)" ] || fail "the build changed app/schemas"

APK="$WORK/app/build/outputs/apk/release/app-release.apk"
"$BUILD_TOOLS/apksigner" verify --print-certs "$APK" > "$WORK/certs.txt"
ACTUAL="$(awk '/certificate SHA-256 digest/ && !d { d = $NF } END { print d }' "$WORK/certs.txt")"
[ "$ACTUAL" = "$EXPECTED" ] || fail "the APK is not signed with the release key (certificate $ACTUAL)"
"$BUILD_TOOLS/aapt2" dump badging "$APK" > "$WORK/badging.txt"
grep -F "package: name='io.github.gregoriocordero.accounting' " "$WORK/badging.txt" >/dev/null || fail "the APK package name is not io.github.gregoriocordero.accounting"
grep -F " versionCode='$CODE' " "$WORK/badging.txt" >/dev/null || fail "the APK versionCode is not $CODE"
grep -F " versionName='$VERSION'" "$WORK/badging.txt" >/dev/null || fail "the APK version is not $VERSION"

mkdir -p "$ROOT/build/release"
FINAL="$ROOT/build/release/accounting-$VERSION.apk"
cp "$APK" "$FINAL"
if [ "$MODE" = --build-only ]; then
  echo "Built and checked $FINAL (not published)."
  exit 0
fi

RULES_EXAMPLE="$WORK/docs/examples/rules-example.csv"
[ -f "$RULES_EXAMPLE" ] || fail "missing docs/examples/rules-example.csv"
WORKBOOK_EXAMPLE="$WORK/docs/examples/workbook-example.xlsx"
[ -f "$WORKBOOK_EXAMPLE" ] || fail "missing docs/examples/workbook-example.xlsx"
HOW_TO="$WORK/docs/how-to.pdf"
[ -f "$HOW_TO" ] || fail "missing docs/how-to.pdf"
APP_DOCS="$WORK/docs/app-documentation.pdf"
[ -f "$APP_DOCS" ] || fail "missing docs/app-documentation.pdf"
if [ "$NEW_TAG" = 1 ]; then
  git tag -a -F "$NOTES" "$TAG" "$REF"
  git push -q origin "$TAG"
fi

# Publish the source of the tag: a copy without git history, without the private notes
# (every CLAUDE.md, docs/PROJECT_MEMORY.md, scripts/private-name-scan.py). The env override is for local tests only.
RELEASES_GIT_URL="${RELEASES_GIT_URL:-https://github.com/$RELEASES_REPO.git}"
PUBLIC="$(mktemp -d "${TMPDIR:-/tmp}/accounting-source.XXXXXX")"
git clone -q "$RELEASES_GIT_URL" "$PUBLIC" || fail "cannot clone $RELEASES_GIT_URL"
[ "$(git -C "$PUBLIC" rev-parse --abbrev-ref HEAD)" = main ] || fail "the releases repository has no main branch checked out"
find "$PUBLIC" -mindepth 1 -maxdepth 1 ! -name .git -exec rm -rf {} +
git -C "$ROOT" archive "$REF" | tar -x -C "$PUBLIC"
EXCLUDED=(-name CLAUDE.md -o -path "$PUBLIC/docs/PROJECT_MEMORY.md" -o -path "$PUBLIC/scripts/private-name-scan.py")
find "$PUBLIC" -name .git -prune -o \( "${EXCLUDED[@]}" \) -exec rm -f {} +
[ -z "$(find "$PUBLIC" -name .git -prune -o \( "${EXCLUDED[@]}" \) -print -quit)" ] || fail "an excluded file is still in the source copy"
# Regex brackets keep this line from matching its own patterns.
HITS="$(grep -rIl --exclude-dir=.git -e '[/]home[/]' -e 'accounting-app[-]private' "$PUBLIC" || true)"
[ -z "$HITS" ] || fail "a private path is in the source copy: $(sed "s|^$PUBLIC/||" <<< "$HITS" | tr '\n' ' ')"
git -C "$PUBLIC" add -A
if ! git -C "$PUBLIC" diff --cached --quiet; then
  git -C "$PUBLIC" commit -q -m "Source of $TAG"
fi
git -C "$PUBLIC" push -q origin HEAD:main
SOURCE_SHA="$(git -C "$PUBLIC" rev-parse HEAD)"

# --latest=false: releases up to 2.5.1 read the release marked Latest and must find 2.5.2, the last one
# with the old application ID, which hands their data to the new app. From 2.5.2 on, the app looks for the highest version.
gh release create "$TAG" "$FINAL" "$RULES_EXAMPLE" "$WORKBOOK_EXAMPLE" "$HOW_TO" "$APP_DOCS" --repo "$RELEASES_REPO" --target "$SOURCE_SHA" --title "Accounting $VERSION" --notes-file "$NOTES" --latest=false
echo "Published https://github.com/$RELEASES_REPO/releases/tag/$TAG"
