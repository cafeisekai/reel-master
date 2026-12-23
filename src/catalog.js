// Daftar media dari D1 (lewat Worker) dan cara menyusunnya. Fungsi murni, diuji dengan Node.
export const emptyDb = () => ({ rev: 0, id: '', base: '', media: {}, folders: {}, labels: {} });

const TABLE = { media: 'media', folder: 'folders', label: 'labels' };

/** Mengambil semua perubahan sejak kursor terakhir. `db` yang diberikan tidak diubah. */
export async function syncDb(previous, fetchPage) {
  let db = {
    ...previous,
    media: { ...previous.media },
    folders: { ...previous.folders },
    labels: { ...previous.labels },
  };
  for (;;) {
    const page = await fetchPage(db.rev, db.id);
    // Database di server dibuat ulang: nomor revisinya mundur, jadi mulai dari nol.
    if (page.head < db.rev) {
      db = emptyDb();
      continue;
    }
    db.base = page.base || db.base;
    for (const it of page.items) {
      if (it.t === 'deleted') delete db[TABLE[it.kind]]?.[it.id];
      else if (TABLE[it.t]) db[TABLE[it.t]][it.id] = it;
    }
    db.rev = page.next.rev;
    db.id = page.next.id;
    if (!page.more) return db;
  }
}

export const fileUrl = (db, m, file = m.file) =>
  `${db.base}/${encodeURIComponent(m.item)}/${encodeURIComponent(file)}`;

const stem = (file) => file.replace(/\.[^.]+$/, '');
export const thumbUrl = (db, m) => fileUrl(db, m, `${stem(m.file)}_t.webp`);
export const posterUrl = (db, m) => fileUrl(db, m, `${stem(m.file)}_p.webp`);

const byName = (a, b) => a.name.localeCompare(b.name, 'id', { numeric: true });

export const SORTS = [
  { key: 'name', label: 'Nama', compare: byName },
  { key: 'new', label: 'Terbaru', compare: (a, b) => b.created_at - a.created_at || byName(a, b) },
  { key: 'size', label: 'Ukuran', compare: (a, b) => (b.size || 0) - (a.size || 0) || byName(a, b) },
];

/**
 * Isi satu folder: subfolder dulu (selalu urut nama), lalu media. Bila ada kata cari, yang
 * dicari seluruh media (nama, folder, label), tidak hanya folder yang sedang dibuka.
 */
export function entries(db, folderId, { query = '', sort = 'name' } = {}) {
  const words = query.toLowerCase().split(/\s+/).filter(Boolean);
  const compare = SORTS.find((x) => x.key === sort).compare;
  const has = (text) => words.every((w) => text.toLowerCase().includes(w));
  const folders = Object.values(db.folders)
    .filter((f) => (words.length ? has(f.name) : f.parent_id === folderId))
    .sort(byName);
  const media = Object.values(db.media)
    .filter((m) => {
      if (!words.length) return m.folder_id === folderId;
      const labels = (m.labels || []).map((id) => db.labels[id]?.name);
      return has([m.name, db.folders[m.folder_id]?.name, ...labels].join(' '));
    })
    .sort(compare);
  return [
    ...folders.map((f) => ({ type: 'folder', key: `f:${f.id}`, ...f })),
    ...media.map((m) => ({ type: 'media', key: `m:${m.id}`, ...m })),
  ];
}

export function sizeText(bytes) {
  if (!bytes) return '';
  if (bytes < 1024 * 1024) return `${Math.max(1, Math.round(bytes / 1024))} KB`;
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`;
}
