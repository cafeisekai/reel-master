// Daftar kreator dan ukuran foto. Fungsi murni, diuji dengan Node.
// Server menerima sampai 61.440 byte. Dibatasi lebih kecil karena ekspor D1 menulis foto sebagai
// heksadesimal dalam satu perintah SQL, dan D1 hanya bisa memulihkan perintah sampai 100.000 byte.
export const MAX_BYTES = 48000;
export const SIZE = 256;
const QUALITIES = [0.9, 0.8, 0.7, 0.6, 0.5, 0.4, 0.3, 0.2, 0.1];

export const base64Bytes = (text) =>
  Math.floor((text.length * 3) / 4) - (text.endsWith('==') ? 2 : text.endsWith('=') ? 1 : 0);

/** Persegi terbesar di tengah gambar. */
export function squareCrop(width, height) {
  const size = Math.min(width, height);
  return {
    originX: Math.floor((width - size) / 2),
    originY: Math.floor((height - size) / 2),
    width: size,
    height: size,
  };
}

/** Kualitas diturunkan sampai muat. `encode(quality)` mengembalikan JPEG dalam base64. */
export async function shrink(encode, max = MAX_BYTES) {
  for (const quality of QUALITIES) {
    const base64 = (await encode(quality)).replace(/\s/g, '');
    if (base64Bytes(base64) < max) return { base64, quality };
  }
  throw new Error('Gambar terlalu besar. Pilih gambar lain.');
}

const key = (text) => text.normalize('NFKC').toLowerCase().trim();

/** Kreator (label `actor`) urut nama, beserta jumlah medianya. */
export function creatorRows(db, query = '') {
  const count = new Map();
  for (const m of Object.values(db.media)) {
    for (const id of m.labels || []) count.set(id, (count.get(id) || 0) + 1);
  }
  const wanted = key(query);
  return Object.values(db.labels)
    .filter((l) => l.type === 'actor' && key(l.name).includes(wanted))
    .map((l) => ({ id: l.id, name: l.name, avatar: l.avatar || null, count: count.get(l.id) || 0 }))
    .sort((a, b) => a.name.localeCompare(b.name, 'id', { numeric: true }));
}
