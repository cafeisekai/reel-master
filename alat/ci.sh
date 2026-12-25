#!/usr/bin/env bash
# Semua langkah CI. Dipanggil .github/workflows/bangun.yml; bisa juga dijalankan sendiri.
set -euo pipefail
cd "$(dirname "$0")/.."
VERSI=$(tr -d '[:space:]' < versi)
PAKET=io.github.cafeisekai.reelmaster
AKHIRAN= # pra-rilis: nama versi berakhiran -uji dan kodenya satu di bawah versi stabil
[ "${GITHUB_REF_NAME:-main}" = main ] || AKHIRAN=-uji
# Sidik sertifikat penanda tangan ReelOFF; diisi setelah build pertama dibandingkan.
SERTIFIKAT=$(cat alat/sertifikat.sha256 2>/dev/null || true)
mkdir -p catatan keluaran/rilis keluaran/layar
G=(./gradlew --no-daemon --console=plain)

catat() { local n=$1; shift; "$@" 2>&1 | tee "catatan/$n.log"; }
bt() { ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1; }

siapkan() {
  local sm; sm=$(ls "$ANDROID_HOME"/cmdline-tools/*/bin/sdkmanager | tail -1)
  yes | "$sm" --licenses >/dev/null 2>&1 || true
  "$sm" --install 'platforms;android-37.2' 'build-tools;37.0.0' 'ndk;28.2.13676358' >/dev/null
  echo "ANDROID_NDK_HOME=$ANDROID_HOME/ndk/28.2.13676358" >> "$GITHUB_ENV"
  local t; t=$(grep -E '^\s*channel' rust/rust-toolchain.toml | cut -d'"' -f2)
  rustup toolchain install "$t" --profile minimal
  rustup target add --toolchain "$t" aarch64-linux-android x86_64-linux-android
  if [ -e /dev/kvm ] && [ ! -w /dev/kvm ]; then # emulator tanpa KVM tidak pernah selesai menyala
    echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm4all.rules >/dev/null
    sudo udevadm control --reload-rules; sudo udevadm trigger --name-match=kvm
  fi
  command -v cargo-ndk >/dev/null || cargo install cargo-ndk --version 4.1.2 --locked
}

uji() {
  catat ikon python3 tests/test_icons.py
  catat python python3 -m unittest discover -s tests -p 'test_*.py'
  (cd rust && cargo test --locked -- --skip benchmark_all_core_formats) 2>&1 | tee catatan/rust.log
  catat jvm "${G[@]}" testDebugUnitTest -x cargoBuild --continue
}

bangun() {
  [ -n "${KEYSTORE_B64:-}" ] && [ -n "${KEYSTORE_PASSWORD:-}" ] || { echo 'Secret kunci tanda tangan belum ada'; exit 1; }
  base64 -d <<<"$KEYSTORE_B64" > "$RUNNER_TEMP/kunci.jks"
  export KARCHIVER_KEYSTORE=$RUNNER_TEMP/kunci.jks KARCHIVER_STORE_PASSWORD=$KEYSTORE_PASSWORD \
    KARCHIVER_KEY_ALIAS=reeloff KARCHIVER_KEY_PASSWORD=$KEYSTORE_PASSWORD
  [ -z "$AKHIRAN" ] || export REEL_PRARILIS=1
  catat apk "${G[@]}" :app:assembleRelease -Preel.abi=arm64-v8a
  rm -f "$RUNNER_TEMP/kunci.jks"
  local apk=keluaran/rilis/Reel-Master-v$VERSI$AKHIRAN.apk
  cp app/build/outputs/apk/release/app-release.apk "$apk"
  periksa "$apk"
  python3 alat/latest_json.py "$apk" "$VERSI" "$KODE" "$PAKET" > keluaran/rilis/latest.json
  cat keluaran/rilis/latest.json
}

periksa() { # tanda tangan, paket, versi, ABI
  local b; b=$(bt)
  "$b/apksigner" verify --print-certs "$1" | tee catatan/sertifikat.txt
  IFS=. read -r a m t <<<"$VERSI"; KODE=$((a * 10000 + m * 100 + t)); [ -z "$AKHIRAN" ] || KODE=$((KODE - 1))
  "$b/aapt2" dump badging "$1" > catatan/badging.txt
  grep -E "^package|targetSdk|native-code" catatan/badging.txt
  grep -q "name='$PAKET' versionCode='$KODE' versionName='$VERSI$AKHIRAN'" catatan/badging.txt
  if [ -n "$SERTIFIKAT" ]; then grep -qi "$SERTIFIKAT" catatan/sertifikat.txt || { echo 'Tanda tangan berbeda dari ReelOFF'; exit 1; }; fi
}

bangun_debug() { # APK uji, lalu APK yang sama dengan versi lebih baru untuk menguji pembaruan
  catat debug "${G[@]}" :app:assembleDebug :app:assembleDebugAndroidTest -Preel.abi=x86_64
  catat rilisuji "${G[@]}" :app:assembleRilisuji -Preel.abi=x86_64
  mkdir -p keluaran/uji; cp app/build/outputs/apk/rilisuji/app-rilisuji.apk keluaran/uji/rilisuji.apk
  cp app/build/outputs/apk/debug/app-debug.apk keluaran/uji/lama.apk
  echo 99.0.0 > versi
  catat debug2 "${G[@]}" :app:assembleDebug -Preel.abi=x86_64
  cp app/build/outputs/apk/debug/app-debug.apk keluaran/uji/baru.apk
  echo "$VERSI" > versi
}

layar() { catat layar bash alat/layar.sh; }

terbit() {
  local apk=keluaran/rilis/Reel-Master-v$VERSI$AKHIRAN.apk sha
  sha=$(sha256sum "$apk" | cut -d' ' -f1)
  grep -q "$sha" keluaran/rilis/latest.json
  if [ "$GITHUB_REF_NAME" != main ]; then
    gh release delete uji --yes --cleanup-tag 2>/dev/null || true
    buat() { gh release create uji "$apk" --prerelease --latest=false --title "Reel Master uji ($VERSI$AKHIRAN)" \
      --notes "APK uji dari commit ${GITHUB_SHA::7}, ditimpa setiap ada perubahan. SHA-256: \`$sha\`" "$@"; }
    buat --target "$GITHUB_SHA" || { gh release delete uji --yes 2>/dev/null || true; buat; }
  elif gh release view "v$VERSI" >/dev/null 2>&1; then
    echo "v$VERSI sudah terbit"
  else
    [ -f "docs/rilis/v$VERSI.md" ] || { echo "docs/rilis/v$VERSI.md belum ada"; exit 1; }
    printf '\nSHA-256 APK: `%s`\n' "$sha" | cat "docs/rilis/v$VERSI.md" - > catatan/rilis.md
    gh release create "v$VERSI" "$apk" keluaran/rilis/latest.json --latest --target "$GITHUB_SHA" \
      --title "Reel Master v$VERSI" --notes-file catatan/rilis.md
  fi
}

lapor() { # kirim 200 baris terakhir ke PR, rahasia disamarkan
  local pr; pr=$(gh api "repos/$GITHUB_REPOSITORY/pulls?head=${GITHUB_REPOSITORY%/*}:$GITHUB_REF_NAME&state=open" -q '.[0].number // empty')
  [ -n "$pr" ] || exit 0
  local f; f=$(ls -t catatan/*.log 2>/dev/null | head -1)
  { echo "Gagal di **$1** (${GITHUB_SHA::7}), \`${f:-tanpa catatan}\`"; echo '```'
    tail -200 "${f:-/dev/null}" | sed -E 's/(Bearer|LOW|password|token|key)[ =:]+[^ ]+/\1 ***/Ig; s/gh[pousr]_[A-Za-z0-9]+/***/g; s/\b([0-9]{1,3}\.){3}[0-9]{1,3}\b/x.x.x.x/g' | tail -c 60000
    echo '```'; } > catatan/lapor.md
  gh pr comment "$pr" --body-file catatan/lapor.md
}

case "$1" in
  siapkan) siapkan ;; uji) uji ;; bangun) bangun ;; bangun-debug) bangun_debug ;;
  layar) layar ;; terbit) terbit ;; lapor) lapor "$2" ;; *) echo "perintah tidak dikenal: $1"; exit 1 ;;
esac
