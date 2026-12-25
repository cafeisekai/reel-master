"""Ikon aplikasi dari satu gambar persegi. Pakai: python3 alat/ikon_aplikasi.py <gambar>"""
import pathlib, sys
import cv2, numpy as np

RES = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/res"
asal = cv2.imread(sys.argv[1])
C = 864  # kanvas adaptif 108 dp pada 8x
SKALA = 0.74  # wajah (mata kiri sampai kanan) masuk zona aman 66%
PUSAT = (0.53, 0.47)  # titik tengah wajah pada gambar asal

n = int(C * SKALA)
kecil = cv2.resize(asal, (n, n), interpolation=cv2.INTER_AREA)
x0, y0 = int(C / 2 - PUSAT[0] * n), int(C / 2 - PUSAT[1] * n)
depan = cv2.copyMakeBorder(kecil, y0, C - n - y0, x0, C - n - x0, cv2.BORDER_REFLECT_101)

abu = cv2.cvtColor(depan, cv2.COLOR_BGR2GRAY)
garis = cv2.dilate(cv2.inRange(abu, 215, 255), np.ones((3, 3), np.uint8))
garis = cv2.GaussianBlur(garis, (3, 3), 0)
mono = np.dstack([np.full((C, C, 3), 255, np.uint8), garis])


def tulis(nama, gambar, sisi, dpi):
    d = RES / f"mipmap-{dpi}"
    d.mkdir(parents=True, exist_ok=True)
    cv2.imwrite(str(d / f"{nama}.webp"), cv2.resize(gambar, (sisi, sisi), interpolation=cv2.INTER_AREA), [cv2.IMWRITE_WEBP_QUALITY, 90])


tengah = depan[C // 6:C - C // 6, C // 6:C - C // 6]  # 72 dp yang terlihat
m = tengah.shape[0]
bulat = np.zeros((m, m), np.uint8)
cv2.circle(bulat, (m // 2, m // 2), m // 2 - 1, 255, -1, cv2.LINE_AA)
sudut = np.zeros((m, m), np.uint8)
r = m // 5
cv2.rectangle(sudut, (r, 0), (m - r, m), 255, -1)
cv2.rectangle(sudut, (0, r), (m, m - r), 255, -1)
for p in ((r, r), (m - r, r), (r, m - r), (m - r, m - r)):
    cv2.circle(sudut, p, r, 255, -1, cv2.LINE_AA)
for dpi, k in (("mdpi", 1), ("hdpi", 1.5), ("xhdpi", 2), ("xxhdpi", 3), ("xxxhdpi", 4)):
    tulis("ic_launcher_depan", depan, int(108 * k), dpi)
    tulis("ic_launcher_mono", mono, int(108 * k), dpi)
    tulis("ic_launcher", np.dstack([tengah, sudut]), int(48 * k), dpi)
    tulis("ic_launcher_round", np.dstack([tengah, bulat]), int(48 * k), dpi)
