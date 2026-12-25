"""Ubah SVG Lucide menjadi vector drawable. Pakai: python3 alat/ikon.py <folder-svg> [nama ...]
Tanpa nama: semua yang ada di alat/ikon.txt. Sumber SVG: npm pack lucide-static (folder package/icons)."""
import pathlib, sys, xml.etree.ElementTree as ET

AKAR = pathlib.Path(__file__).resolve().parent.parent
HASIL = AKAR / "reel/src/main/res/drawable"


def f(x):
    return f"{float(x):.4f}".rstrip("0").rstrip(".")


def lingkar(cx, cy, rx, ry):
    return f"M{f(cx - rx)},{f(cy)}a{f(rx)},{f(ry)} 0 1,0 {f(2 * rx)},0a{f(rx)},{f(ry)} 0 1,0 {f(-2 * rx)},0Z"


def jalur(e):
    t, a = e.tag.split("}")[-1], e.attrib
    g = lambda k, d=0: float(a.get(k, d))
    if t == "path":
        return a["d"]
    if t == "circle":
        return lingkar(g("cx"), g("cy"), g("r"), g("r"))
    if t == "ellipse":
        return lingkar(g("cx"), g("cy"), g("rx"), g("ry"))
    if t == "line":
        return f"M{a['x1']},{a['y1']}L{a['x2']},{a['y2']}"
    if t in ("polyline", "polygon"):
        p = a["points"].replace(",", " ").split()
        return "M" + "L".join(f"{p[i]},{p[i + 1]}" for i in range(0, len(p), 2)) + ("Z" if t == "polygon" else "")
    if t == "rect":
        x, y, w, h = g("x"), g("y"), g("width"), g("height")
        r = min(g("rx", a.get("ry", 0)), w / 2, h / 2)
        if not r:
            return f"M{f(x)},{f(y)}h{f(w)}v{f(h)}h{f(-w)}Z"
        q = lambda dx, dy: f"a{f(r)},{f(r)} 0 0,1 {f(dx)},{f(dy)}"
        return (f"M{f(x + r)},{f(y)}h{f(w - 2 * r)}{q(r, r)}v{f(h - 2 * r)}{q(-r, r)}"
                f"h{f(2 * r - w)}{q(-r, -r)}v{f(2 * r - h)}{q(r, -r)}Z")
    raise SystemExit(f"elemen tidak didukung: {t}")


def ubah(svg, nama):
    isi = []
    for e in ET.parse(svg).getroot().iter():
        if e.tag.split("}")[-1] in ("svg", "g"):
            continue
        isi.append(f'    <path android:pathData="{jalur(e)}" android:strokeColor="#FF000000" android:strokeWidth="2"\n'
                   f'        android:strokeLineCap="round" android:strokeLineJoin="round"/>')
    HASIL.mkdir(parents=True, exist_ok=True)
    (HASIL / f"lucide_{nama.replace('-', '_')}.xml").write_text(
        '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp"\n'
        '    android:viewportWidth="24" android:viewportHeight="24">\n' + "\n".join(isi) + "\n</vector>\n")


folder = pathlib.Path(sys.argv[1])
for n in sys.argv[2:] or (AKAR / "alat/ikon.txt").read_text().split():
    ubah(folder / f"{n}.svg", n)
