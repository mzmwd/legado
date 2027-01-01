#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${LEGADO_SIGNING_KEY:?Set LEGADO_SIGNING_KEY to the signing keystore path}"
: "${LEGADO_SIGNING_STORE_PASSWORD:?Set LEGADO_SIGNING_STORE_PASSWORD}"
: "${LEGADO_SIGNING_KEY_PASSWORD:?Set LEGADO_SIGNING_KEY_PASSWORD}"
: "${APP_VERSION:?Set APP_VERSION to the APK version name}"
test -f "$LEGADO_SIGNING_KEY"
[[ "$APP_VERSION" =~ ^[0-9A-Za-z.-]+$ ]]
export ORG_GRADLE_PROJECT_RELEASE_STORE_FILE="$LEGADO_SIGNING_KEY"
export ORG_GRADLE_PROJECT_RELEASE_STORE_PASSWORD="$LEGADO_SIGNING_STORE_PASSWORD"
export ORG_GRADLE_PROJECT_RELEASE_KEY_ALIAS="${LEGADO_SIGNING_KEY_ALIAS:-legado-personal}"
export ORG_GRADLE_PROJECT_RELEASE_KEY_PASSWORD="$LEGADO_SIGNING_KEY_PASSWORD"
GRADLE_JVMARGS="${LEGADO_GRADLE_JVMARGS:--XX:+UseG1GC -Xmx4g -Xms256m -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8}"
KOTLIN_EXECUTION_STRATEGY="${LEGADO_KOTLIN_EXECUTION_STRATEGY:-in-process}"
GRADLE_MAX_WORKERS="${LEGADO_GRADLE_MAX_WORKERS:-2}"
bash ./gradlew :app:lintAppRelease :app:testAppReleaseUnitTest \
  --tests 'io.legado.app.model.localBook.DeviceBookScannerTest' \
  --tests 'io.legado.app.model.localBook.UnifiedTxtTocNormalizerTest' \
  --tests 'io.legado.app.ui.book.import.local.ImportBookPathMigrationTest' \
  --tests 'io.legado.app.model.AutoTaskCoreTest' \
  --tests 'io.legado.app.ui.main.bookshelf.style2.BookshelfGroupItemTest' \
  --tests 'io.legado.app.ui.book.toc.PdfOutlineListStateTest' \
  --tests 'io.legado.app.help.book.BookCoverPersistenceTest' \
  :app:assembleAppRelease \
  --no-daemon --build-cache --max-workers="$GRADLE_MAX_WORKERS" \
  -Dorg.gradle.jvmargs="$GRADLE_JVMARGS" \
  -Pkotlin.compiler.execution.strategy="$KOTLIN_EXECUTION_STRATEGY" \
  -PappVersionName="$APP_VERSION"
mkdir -p dist
mapfile -d '' apks < <(find app/build/outputs/apk/app/release -maxdepth 1 -name '*.apk' -print0)
test "${#apks[@]}" -eq 1
cp "${apks[0]}" "dist/legado-${APP_VERSION}.apk"
"${ANDROID_HOME:?}/build-tools/36.0.0/apksigner" verify --verbose "dist/legado-${APP_VERSION}.apk"
python3 - "dist/legado-${APP_VERSION}.apk" <<'PY'
import os
from pathlib import Path
import subprocess
import sys
import zipfile
apk = Path(sys.argv[1])
with zipfile.ZipFile(apk) as archive:
    abis = {name.split('/')[1] for name in archive.namelist() if name.startswith('lib/') and name.endswith('.so')}
if abis != {'arm64-v8a'}:
    raise SystemExit(f'Unexpected APK architectures: {sorted(abis)}')
aapt = Path(os.environ['ANDROID_HOME']) / 'build-tools/36.0.0/aapt'
metadata = subprocess.check_output([str(aapt), 'dump', 'badging', str(apk)], text=True)
if "sdkVersion:'36'" not in metadata or "targetSdkVersion:'36'" not in metadata:
    raise SystemExit('APK must target Android 16 with minimum API 36')
print('Verified Android 16 / ARM64 APK')
PY
(
  cd dist
  sha256sum "legado-${APP_VERSION}.apk" > SHA256SUMS
)
