"""latest.json untuk pembaruan dalam aplikasi. Butir "Yang baru" diambil dari docs/rilis/v<versi>.md."""
import hashlib, json, os, pathlib, re, sys

apk, versi, kode, paket = sys.argv[1:5]
data = pathlib.Path(apk).read_bytes()
md = pathlib.Path(f"docs/rilis/v{versi}.md")
teks = md.read_text(encoding="utf-8") if md.is_file() else ""
bagian = re.split(r"^## ", (re.split(r"^## Yang baru\s*$", teks, flags=re.M) + [""])[1], flags=re.M)[0]
repo = os.environ.get("GITHUB_REPOSITORY", "cafeisekai/reel-master")
print(json.dumps({
    "version": versi,
    "versionCode": int(kode),
    "package": paket,
    "apk": f"https://github.com/{repo}/releases/download/v{versi}/{os.path.basename(apk)}",
    "size": len(data),
    "sha256": hashlib.sha256(data).hexdigest(),
    "notes": [re.sub(r"[*`]", "", b).strip() for b in re.findall(r"^- (.+)$", bagian, flags=re.M)],
}, ensure_ascii=False))
