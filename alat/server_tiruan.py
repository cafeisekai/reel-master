"""Worker dan mesin VPS tiruan untuk tangkapan layar di emulator (docs/kontrak-api.md). Semua datanya karangan.
Pakai: python3 alat/server_tiruan.py [port]"""
import base64, hashlib, json, pathlib, re, struct, sys, time, zlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit

KUNCI = "kunci-tiruan-" + "x" * 30
KREATOR = ["Studio Langit", "Ruang Gambar", "Awan Biru", "Kebun Piksel", "Tinta Malam", "Pabrik Sketsa"]
ORANG = {"bio": "Suka laut dan kereta malam.", "alias": ["Rere"], "photos": [{"id": f"{n:016x}", "w": 200, "h": 280, "size": 1_200_000 * n, "type": "image/png"} for n in (1, 2)]}
SERI = {0: "seri-video", 2: "seri-gambar"}  # Daftar Putar dan album
NAMA = ["Perjalanan Senja", "Kota di Awan", "Hutan Lumut", "Kereta Malam", "Pelabuhan Tua", "Taman Kaca"]


def png(benih, w=200, h=280):
    a = hashlib.md5(str(benih).encode()).digest()
    baris = b"".join(b"\0" + b"".join(bytes(((a[0] * (h - y) + a[3] * y) // h, (a[1] * (h - y) + a[4] * y) // h, (a[2] * (w - x) + a[5] * x) // w)) for x in range(w)) for y in range(h))
    k = lambda t, d: struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d))
    return b"\x89PNG\r\n\x1a\n" + k(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + k(b"IDAT", zlib.compress(baris, 1)) + k(b"IEND", b"")


def sinkron(alamat):
    it = [{"t": "folder", "id": f"f{i}", "parent_id": "", "name": n, "rev": 1} for i, n in enumerate(["Koleksi 2D", "Koleksi 3D", "Belum dirapikan"])]
    it += [{"t": "label", "id": i + 1, "type": "actor", "name": n, "avatar": f"{i:016x}" if i % 3 else None, "rev": 1} for i, n in enumerate(KREATOR)]
    it += [{"t": "label", "id": 20 + i, "type": t, "name": n, "avatar": None, "rev": 1, "person": ORANG if n == "Rara" else None} for i, (t, n) in enumerate([("country", "Indonesia"), ("country", "Jepang"), ("character", "Rara"), ("character", "Bima"), ("tag", "pemandangan"), ("tag", "malam")])]
    for i in range(36):
        v = i % 3 != 2
        it.append({"t": "media", "id": f"m{i}", "folder_id": "" if i < 14 else f"f{i % 3}", "name": f"{NAMA[i % 6]}.Part-{i // 6 + 1:02d}.{'mp4' if v else 'jpg'}",
                   "kind": "video" if v else "image", "dim": ["2D", "3D", "Real"][i % 3], "store": "ia", "item": "tiruan", "file": f"{i:03d}.{'mp4' if v else 'jpg'}",
                   "series_id": SERI.get(i % 6), "part_no": i // 6 + 1 if i % 6 in SERI else None, "animated": 0, "width": 1080, "height": 1512, "duration_ms": 65000 + i * 7000 if v else None,
                   "size": 2_400_000 + i * 310_000, "vcodec": "av1" if v else None, "acodec": "aac" if v else None, "created_at": 1766600000 + i * 3600, "rev": 2,
                   "labels": [i % 6 + 1, 20 + i % 2, 22 + i % 2, 24 + i % 2]})
    return {"head": 2, "base": alamat + "/ia", "more": False, "next": {"rev": 2, "id": "m:m9"}, "items": it}


SITUS = """<!doctype html><html lang="id"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Situs uji</title>
<style>body{font:18px sans-serif;margin:0;background:#20242c;color:#eee}a,select{display:block;margin:16px;padding:28px;border-radius:12px;background:#3b5bdb;color:#fff;text-align:center;font-size:20px;width:calc(100% - 88px)}select{width:calc(100% - 32px)}</style>
<a href="/unduhan/7">Unduh file</a><select aria-label="Pilih mutu" onchange="p.textContent=confirm('Pakai mutu ini?')?'Mutu '+this.value:'Batal'"><option>1080p</option><option>720p</option></select><a href="/situs/baru" target="_blank">Buka jendela baru</a><a href="/unduhan/8" target="_blank">Unduh di tab baru</a><a href="https://gofile.io/d/ujiTiruan">Buka Gofile</a><a href="https://mega.nz/file/AbCdEfGh#kkkkkkkkkkkkkkkkkkkkkkkkkkkkkkkkkkkkkkkkkkk" target="_blank">Buka Mega</a>
<p id="p" style="margin:16px"></p><script src="https://a.exoclick.com/ads.js" onload="p.textContent='IKLAN TERMUAT'" onerror="p.textContent='Iklan diblokir'"></script></html>""".encode()


MASUK = SITUS.split(b"<a href", 1)[0].replace(b"a,select{", b"a,select,input,button{box-sizing:border-box;border:0;") + b"""<form method="post" action="/situs/selamat">
<input name="nama" autocomplete="username" style="width:calc(100% - 32px)"><input name="sandi" type="password" autocomplete="current-password" style="width:calc(100% - 32px)"><button style="width:calc(100% - 32px)">Masuk</button></form></html>"""


def job(i, stage, status, note, batch=None, files=(), **k):
    return {"id": i, "stage": stage, "status": status, "note": note, "batch": batch, "size": 734_003_200, "src": [f"https://contoh.com/berkas-{i}.mp4"],
            "timer": False, "files": [{"name": n, "state": s} for n, s in files], "opsi": {"alat": "otomatis", "preset": None, "hardsub": None}, **k}


BERKAS = [(f"video/{i:02d}.mkv", "video") for i in range(1, 5)] + [("foto/a.jpg", "image"), ("foto/b.jpg", "image"), ("gerak.gif", "image")]
TRANSFER = [
    {"id": 41, "stage": "awan", "status": "jalan", "note": "kirim 45%  6532/14500 MB  5.0 MB/s  sisa 26 menit", "size": 1, "src": ["https://contoh.test/Film.mkv"], "timer": False, "tujuan": "gdrive:Film/2026"},
    {"id": 40, "stage": "selesai", "status": "selesai", "note": "3 file, 1.20 GB sudah di gdrive:Film/2026", "size": 1, "src": ["pikpak:Album"], "timer": False, "tujuan": "gdrive:Film/2026"},
]
JOBS = [
    {**job(9, "unduh", "jalan", "unduh 42%  0.31 GB", "senja-2026"), "formulir_awal": True},
    job(8, "formulir", "menunggu", "Isi formulir: reelctl isi 8"),
    job(7, "olah", "antre", "", "kota-awan", [("Kota di Awan.001.mp4", "siap"), ("Kota di Awan.002.mp4", "menunggu")]),
    job(6, "unduh", "gagal", "aria2c gagal (22): alamat tidak menjawab", "hutan-lumut"),
    job(5, "selesai", "selesai", "", "kereta-malam"),
]
PRESET = [{"id": d, "nama": d, "bawaan": True, "diubah": False, "crf": c, "mbr": m, "kecepatan": 8, "tinggi": 1080, "keyframe": 5, "audio": 160,
           "hardsub": True, "font": "Noto Sans", "ukuran_font": 0, "garis_tepi": -1} for d, c, m in (("2D", 36, 4000), ("3D", 36, 4000), ("Real", 32, 5000))]


def vps():
    t = int(time.time())
    r = [[t - 60 * (360 - i), round(30 + 25 * abs((i % 90) / 45 - 1) + (i * 7 % 11), 1)] for i in range(360)]
    return {"waktu": t, "cpu": {"persen": 46.5 + t % 7, "inti": [61.0, 58.2, 63.4, 3.1], "rata6jam": 48.2, "cakupan": 21600, "riwayat": r},
            "ram": {"pakai": 3_300_000_000, "total": 8_000_000_000, "swap_pakai": 120_000_000, "swap_total": 2_000_000_000},
            "disk": {"pakai": 61_000_000_000, "total": 100_000_000_000, "sisa": 39_000_000_000, "kerja": 9_400_000_000, "jatah": 25_000_000_000},
            "jaringan": {"unduh": 12_400_000 + t % 9 * 100000, "unggah": 830_000},
            "layanan": {"mesin": "active", "commit": "abc1234", "menyala": 187_200, "job": [{"id": 9, "stage": "unduh", "note": "unduh 42%  0.31 GB", "batch": "senja-2026"}]}}


VPS = {
    "/api/versi": lambda: {"commit": "abc1234" + "0" * 33},
    "/api/vps": vps,
    "/api/status": lambda: {"engine": "active", "disk_free": 39_000_000_000, "disk_total": 100_000_000_000},
    "/api/jobs": lambda: {"jobs": JOBS},
    "/api/transfer": lambda: {"transfer": TRANSFER},
    "/api/ruang": lambda: {"jatah": 25_000_000_000, "terpakai": 9_400_000_000, "sisa_disk": 39_000_000_000, "folder": [
        {"nama": "j9", "job": 9, "ukuran": 8_100_000_000, "asal": "senja-2026", "status": "jalan", "stage": "unduh", "bisa_hapus": False, "alasan": "Job sedang jalan"},
        {"nama": "j6", "job": 6, "ukuran": 1_200_000_000, "asal": "hutan-lumut", "status": "gagal", "stage": "unduh", "bisa_hapus": True, "alasan": ""},
        {"nama": "j2", "job": None, "ukuran": 100_000_000, "asal": "", "status": "tanpa_job", "stage": "", "bisa_hapus": True, "alasan": ""}]},
    "/api/rincian": lambda: {"berjalan": False, "selesai": 5, "total": 5, "galat": None, "waktu": int(time.time()) - 3600, "gagal": [],
        "akun": [{"id": "a1", "last4": "k3Pq", "urutan": 1, "item": 4, "video": {"n": 6, "byte": 6_400_000_000}, "gambar": {"n": 3, "byte": 41_000_000}, "poster": {"n": 9, "byte": 1_100_000}, "thumbnail": {"n": 9, "byte": 60_000},
                  "lepas": {"n": 2, "byte": 70_000_000}, "sementara": {"n": 3, "byte": 900_000_000}, "sistem": {"n": 12, "byte": 90_000}},
                 {"id": "a2", "last4": "9sZt", "urutan": 2, "item": 0}],
        "lepas": [{"item": "contoh-item", "file": "012.mp4", "byte": 61_000_000}]},
    "/api/accounts": lambda: {"blocked": None, "accounts": [{"id": "a1", "name": "akun-utama", "last4": "k3Pq"}, {"id": "a2", "name": "akun-cadangan", "last4": "9sZt"}]},
    "/api/sources": lambda: {"sources": [{"id": "s1", "name": "Contoh", "domain": "contoh.com", "tool": "aria2", "connections": 8, "headers": ["Referer"], "cookie": True}]},
    "/api/profiles": lambda: {"profiles": [{"dim": p["id"], "crf": p["crf"], "mbr": p["mbr"], "default": True} for p in PRESET]},
    "/api/rclone": lambda: {"ada": True, "versi": "v1.70.0", "remotes": [{"nama": "gdrive", "jenis": "drive", "isian": {"scope": "drive"}, "tersimpan": ["token"]}],
                            "jenis": [{"id": "drive", "nama": "Google Drive", "cli": 'rclone authorize "drive"', "isian": [{"id": "token", "nama": "Token", "rahasia": True, "wajib": True, "pilihan": None}]}]},
    "/api/ytdlp": lambda: {"versi": "2026.12.01", "tinggi_maks": 1080, "format": "mp4", "potongan": 4, "kuki": ["contoh.com"]},
    "/api/presets": lambda: {"sibuk": True, "presets": PRESET},
    "/api/fonts": lambda: {"fonts": [{"nama": "Noto Sans", "berkas": None}, {"nama": "DejaVu Sans", "berkas": None}]},
    "/api/jalur": lambda: {"upload": 2, "maks": 4, "titip": "pikpak:reel-titipan"},
    "/api/jobs/9/form": lambda: {"awal": True, "intip": {"status": "selesai", "lengkap": True, "catatan": [], "files": [{"path": p, "kind": k, "kelompok": "foto" if p.endswith("jpg") else "video", "ukuran": 240_000_000} for p, k in BERKAS]}, "batch": "senja-2026", "files": [], "playlist": True, "pisah": True, "urutan": True,
        "kecepatan": {"pilihan": [8, 10], "preset": {"2D": 8, "3D": 8, "Real": 8}, "detik": {}, "terukur": {}, "saran_di_atas": 10800},
        "isian": {"batch": "senja-2026", "folder_id": "", "dim": "2D", "base": "Senja", "pisah": True, "playlist": True, "labels": [{"type": "tag", "name": "malam"}]}},
    "/api/jobs/8/form": lambda: {"batch": "", "playlist": True, "pisah": True, "kecepatan": {"pilihan": [8, 10], "preset": {"2D": 8, "3D": 8, "Real": 8}, "detik": {d: {"8": 14700, "10": 10890} for d in ("2D", "3D", "Real")}, "terukur": {"2D": True, "3D": False, "Real": True}, "saran_di_atas": 10800}, "urutan": True, "buang": True, "files": [{"path": p, "kind": k, "ukuran": 240_000_000, **({"kembar": 1} if p in ("video/02.mkv", "video/03.mkv") else {}), "kelompok": "foto" if p.endswith("jpg") else "video", "subs": ["ind Indonesia (ass)", "eng (subrip)"] if p == "video/01.mkv" else []} for p, k in BERKAS]},
}


class Tangani(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, f, *a):
        print(self.command, self.path.split("?")[0], *a[1:2], flush=True)

    def kirim(self, kode, isi, jenis="application/json"):
        b = isi if isinstance(isi, bytes) else json.dumps(isi).encode()
        self.send_response(kode)
        self.send_header("Content-Type", jenis)
        self.send_header("Content-Length", str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    def sah(self):
        return self.headers.get("Authorization") == "Bearer " + KUNCI

    def do_GET(self):
        j = urlsplit(self.path).path
        if j == "/v1/sync":
            return self.kirim(200, sinkron("http://" + self.headers["Host"]))
        if j.startswith("/situs"):
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Set-Cookie", "sesi=kue-tiruan-77; HttpOnly; Path=/")
            isi = MASUK if j == "/situs/masuk" else SITUS
            self.send_header("Content-Length", str(len(isi)))
            self.end_headers()
            return self.wfile.write(isi)
        if j in ("/unduhan/7", "/unduhan/8"):
            self.send_response(200)
            self.send_header("Content-Type", "application/octet-stream")
            self.send_header("Content-Disposition", "attachment; filename=\"Perjalanan Senja.mp4\"")
            self.send_header("Content-Length", "900000000")
            self.end_headers()
            n, sebab = 0, "habis dibaca"
            self.connection.settimeout(5)
            try:
                while n < 900_000_000:
                    self.wfile.write(b"x" * 100_000)
                    n += 100_000
                    time.sleep(0.01)  # sekitar 10 MB per detik
            except TimeoutError:
                sebab = "tidak dibaca lagi"
            except OSError:
                sebab = "diputus HP"
            print(f"UNDUHAN BERHENTI DI {n // 1_000_000} MB, {sebab}", flush=True)
            self.close_connection = True
            return None
        if j.endswith(".mp4"):
            return self.berkas(pathlib.Path(__file__).parent / "contoh/uji.mp4", "video/mp4")
        apk = pathlib.Path(__file__).parent.parent / "keluaran/uji/baru.apk"
        if j == "/latest.json":
            isi = apk.read_bytes()
            return self.kirim(200, {"version": "99.0.0", "versionCode": 990000, "package": "io.github.cafeisekai.reelmaster", "apk": f"http://{self.headers['Host']}/baru.apk",
                                    "size": len(isi), "sha256": hashlib.sha256(isi).hexdigest(), "notes": ["Versi uji pembaruan"]})
        if j == "/baru.apk":
            return self.berkas(apk, "application/vnd.android.package-archive")
        if j.startswith(("/ia/", "/v1/avatar/", "/v1/photo/")):
            return self.kirim(200, png(re.sub(r"_[tp]\.webp$|\.\w+$|/(kecil|sedang|asli)$", "", j)), "image/png")
        if j == "/api/ws":
            return self.ws()
        if j != "/api/versi" and not self.sah():
            return self.kirim(401, {"detail": "Kunci salah"})
        return self.kirim(200, VPS[j]()) if j in VPS else self.kirim(404, {"detail": "Not Found"})

    def do_POST(self):
        mentah = self.rfile.read(int(self.headers.get("Content-Length") or 0))
        j = urlsplit(self.path).path
        if j == "/situs/selamat":
            print("MASUK", mentah.decode(), flush=True)
            return self.do_GET()
        badan = json.loads(mentah or b"null")
        if not self.sah():
            return self.kirim(401, {"error": "Kunci salah", "detail": "Kunci salah"})
        if j in ("/v1/creator", "/v1/labels"):
            return self.kirim(200, {"id": 1, "deleted": 1, "media": 6, "name": badan.get("name"), "dry": badan.get("dry", False)})
        if j == "/v1/playlist":
            if badan["action"] == "remove":
                return self.kirim(200, {"removed": len(badan["ids"])})
            if badan["action"] == "order":
                print("URUTAN", ",".join(badan["ids"]), flush=True)
                return self.kirim(200, {"ordered": len(badan["ids"])})
            s = {v: k for k, v in SERI.items()}[badan["series_id"]]
            it = [{"id": x, "name": f"{NAMA[s]}.Part-{7 + n:02d}.{'jpg' if int(x[1:]) % 3 == 2 else 'mp4'}", "part_no": 7 + n} for n, x in enumerate(badan["ids"])]
            return self.kirim(200, {"dry": badan.get("dry", False), "added": len(it), "title": NAMA[s], "items": it, "conflicts": []})
        if j == "/v1/avatar":
            return self.kirim(200, {"label_id": badan["label_id"], "avatar": "0" * 16})
        if j == "/v1/person":
            ORANG.update({k: badan[k] for k in ("bio", "alias")})
            return self.kirim(200, {"id": badan["id"], "person": ORANG})
        if j in ("/v1/move", "/v1/folders"):
            print("PINDAH", j, badan.get("ids") or badan.get("id"), badan.get("folder_id") or badan.get("parent_id"), flush=True)
            return self.kirim(200, {"moved": 1})
        if j.startswith("/v1/"):
            return self.kirim(400, {"error": "Tidak ada label"})
        if j == "/api/jobs":
            a = (badan.get("akses") or {}).get(badan["links"][0]) or {}
            print("JOB BARU", badan["links"], "kuki", "sesi=kue-tiruan-77" in a.get("kuki", ""), "ua", "Firefox/" in a.get("ua", ""), "rujukan", a.get("rujukan"), "berkas", a.get("berkas"), flush=True)
            return self.kirim(200, {"id": 10, "akses": bool(badan.get("akses"))})
        if j == "/api/transfer":
            print("TRANSFER", badan["links"], "ke", badan["tujuan"], "akses", len(badan.get("akses") or {}), "ekstrak", badan.get("ekstrak", False), flush=True)
            return self.kirim(200, {"id": 42, "tujuan": badan["tujuan"]})
        if j == "/api/rclone/telusuri":
            return self.kirim(200, {"isi": [] if badan["jalur"] else [{"nama": n, "folder": True, "ukuran": 0} for n in ("Film", "Musik")]})
        if j.endswith("/names"):
            no, isi = {}, []
            for p in badan.get("urutan") or [p for p, _ in BERKAS]:
                if p in badan.get("buang", []):
                    continue
                k = ("foto" if p.endswith("jpg") else "video") if badan.get("pisah") else ""
                no[k] = no.get(k, 0) + 1
                b, ext = badan.get("base_foto" if k == "foto" else "base") or "", p.rsplit(".", 1)[1].replace("mkv", "mp4")
                isi.append({"path": p, "name": f"{b}.{no[k]:03d}.{ext}" if b else p.split("/")[-1], **({"kelompok": k} if k else {})})
            return self.kirim(200, {"files": isi, "clash": []})
        return self.kirim(200, VPS[j]() if j in VPS else {})

    def berkas(self, jalur, jenis):
        isi = jalur.read_bytes()
        m = re.match(r"bytes=(\d+)-(\d*)", self.headers.get("Range") or "")
        a = int(m[1]) if m else 0
        b = min(int(m[2]) if m and m[2] else len(isi) - 1, len(isi) - 1)
        self.send_response(206 if m else 200)
        self.send_header("Content-Type", jenis)
        self.send_header("Accept-Ranges", "bytes")
        if m:
            self.send_header("Content-Range", f"bytes {a}-{b}/{len(isi)}")
        self.send_header("Content-Length", str(b - a + 1))
        self.end_headers()
        self.wfile.write(isi[a:b + 1])

    def ws(self):
        k = base64.b64encode(hashlib.sha1((self.headers["Sec-WebSocket-Key"] + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encode()).digest()).decode()
        self.send_response(101)
        for n, v in (("Upgrade", "websocket"), ("Connection", "Upgrade"), ("Sec-WebSocket-Accept", k)):
            self.send_header(n, v)
        self.end_headers()
        self.close_connection = True
        try:
            while True:
                b = json.dumps({"jobs": JOBS, "transfer": TRANSFER}).encode()
                self.wfile.write(b"\x81" + (bytes([len(b)]) if len(b) < 126 else b"\x7e" + struct.pack(">H", len(b))) + b)
                self.wfile.flush()
                time.sleep(3)
        except OSError:
            pass


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", int(sys.argv[1]) if len(sys.argv) > 1 else 8088), Tangani).serve_forever()
