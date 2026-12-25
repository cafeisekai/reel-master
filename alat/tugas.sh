#!/usr/bin/env bash
# Dijalankan .github/workflows/tugas.yml. Setiap tugas aman diulang.
set -euo pipefail
R=$GITHUB_REPOSITORY

sha_aset() { # tag nama -> sha256 dari berkas yang benar-benar diunduh
  local d; d=$(mktemp -d)
  gh release download "$1" -R "$R" -p "$2" -D "$d"
  sha256sum "$d/$2" | cut -d' ' -f1
}

arsip_beta() {
  local d n=ReelOFF-Admin-build17.apk
  d=$(mktemp -d)
  gh release download admin-build-17 -R "$R" -p "$n" -D "$d"
  if ! gh release view v0.1-beta -R "$R" >/dev/null 2>&1; then
    gh release create v0.1-beta "$d/$n" -R "$R" --prerelease --latest=false --target "$(git rev-parse origin/arsip/beta)" \
      --title 'Reel Master vbeta 0.1 (ReelOFF Admin 0.13.0)' \
      --notes "ReelOFF Admin 0.13.0, versi terakhir sebelum ditulis ulang menjadi Reel Master. APK ini sama persis dengan admin-build-17, jadi nama di dalamnya masih \"ReelOFF Admin\". Kodenya ada di cabang \`arsip/beta\`.

SHA-256: \`$(sha256sum "$d/$n" | cut -d' ' -f1)\`"
  fi
  [ "$(sha_aset v0.1-beta "$n")" = "$(sha256sum "$d/$n" | cut -d' ' -f1)" ] && echo "SAMA: v0.1-beta = admin-build-17"
}

hapus_rilis_lama() {
  local n=ReelOFF-Admin-build17.apk
  if gh release view admin-build-17 -R "$R" >/dev/null 2>&1; then
    [ "$(sha_aset v0.1-beta "$n")" = "$(sha_aset admin-build-17 "$n")" ] || { echo 'SHA berbeda, tidak ada yang dihapus'; exit 1; }
  fi
  gh api --paginate "repos/$R/releases?per_page=100" -q '.[].tag_name' | grep -E '^admin-build-[0-9]+$' | while read -r t; do
    gh release delete "$t" -R "$R" --yes --cleanup-tag; echo "dihapus $t"
  done
}

hapus_cabang_uji() {
  for b in uji-izin uji-izin-dasar; do
    git push origin --delete "$b" 2>/dev/null && echo "dihapus $b" || echo "$b sudah tidak ada"
  done
}

# Cabang baru tidak punya commit pembanding: jalankan semua pemicu yang ada.
daftar() {
  if git cat-file -e "$SEBELUM" 2>/dev/null; then git diff --name-only --diff-filter=AM "$SEBELUM" "$GITHUB_SHA" -- alat/pemicu
  else git ls-files alat/pemicu; fi
}
daftar | while read -r f; do
  t=$(basename "$f"); echo "== $t"
  case "$t" in
    arsip-beta) arsip_beta ;;
    hapus-rilis-lama) hapus_rilis_lama ;;
    hapus-cabang-uji) hapus_cabang_uji ;;
    *) echo "tugas tidak dikenal: $t"; exit 1 ;;
  esac
done
