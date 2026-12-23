// Fungsi murni untuk folder dan balasan server, diuji dengan Node.
const byName = (a, b) => a.name.localeCompare(b.name, 'id', { numeric: true });

/**
 * Semua tujuan pindah, berurutan seperti pohon: { id, name, depth }. `exclude` membuang satu
 * folder beserta isinya, karena folder tidak bisa dipindah ke dalam dirinya sendiri.
 */
export function folderTree(db, exclude) {
  const all = Object.values(db.folders).sort(byName);
  const out = [{ id: '', name: 'File (paling atas)', depth: 0 }];
  const walk = (parent, depth) => {
    for (const f of all) {
      if (f.parent_id !== parent || f.id === exclude) continue;
      out.push({ id: f.id, name: f.name, depth });
      walk(f.id, depth + 1);
    }
  };
  walk('', 1);
  return out;
}

export const mediaIn = (db, folderId) =>
  Object.values(db.media)
    .filter((m) => m.folder_id === folderId)
    .map((m) => m.id);

export function errorText(status, data) {
  if (status === 401) return 'Kunci Admin salah. Periksa di pengaturan.';
  const names = data?.conflicts?.length ? `: ${data.conflicts.slice(0, 5).join(', ')}` : '';
  return data?.error ? `${data.error}${names}` : `Server menjawab ${status}`;
}
