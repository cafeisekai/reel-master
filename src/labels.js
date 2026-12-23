// Label untuk banyak media sekaligus. Fungsi murni, diuji dengan Node.
// Di layar: character = "Pemeran", actor = "Kreator".
export const GROUPS = [
  { type: 'character', title: 'Pemeran' },
  { type: 'actor', title: 'Kreator' },
  { type: 'country', title: 'Negara' },
  { type: 'tag', title: 'Tag' },
];

export const labelKey = (type, name) => `${type}:${name.normalize('NFKC').toLowerCase().trim()}`;

/**
 * Semua label beserta keadaannya pada media terpilih: 'all' (semua punya), 'some'
 * (sebagian), atau 'none'.
 */
export function labelRows(db, ids) {
  const count = new Map();
  for (const id of ids) {
    for (const l of db.media[id]?.labels || []) count.set(l, (count.get(l) || 0) + 1);
  }
  return Object.values(db.labels)
    .map((l) => {
      const n = count.get(l.id) || 0;
      const state = n === 0 ? 'none' : n === ids.length ? 'all' : 'some';
      return { key: labelKey(l.type, l.name), type: l.type, name: l.name, state };
    })
    .sort((a, b) => a.name.localeCompare(b.name, 'id', { numeric: true }));
}

/** Ketukan: sebagian -> semua -> kosong -> kembali ke sebagian (bila awalnya sebagian). */
export function nextState(current, original) {
  if (current === 'some') return 'all';
  if (current === 'all') return 'none';
  return original === 'some' ? 'some' : 'all';
}

/** Hanya yang diubah yang dikirim; 'some' yang dibiarkan tidak tersentuh. */
export function labelChanges(rows, picked) {
  const add = [];
  const remove = [];
  for (const r of rows) {
    const state = picked[r.key] ?? r.state;
    if (state === r.state) continue;
    if (state === 'all') add.push({ type: r.type, name: r.name });
    if (state === 'none') remove.push({ type: r.type, name: r.name });
  }
  return { add, remove };
}
