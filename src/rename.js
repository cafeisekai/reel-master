// Pratinjau bulk rename. Aturannya sama dengan server (src/media.js), diuji dengan Node.
const natural = new Intl.Collator('en', { numeric: true, sensitivity: 'base' });
const nameKey = (s) => s.normalize('NFKC').toLowerCase().trim();

export const STYLES = [
  { key: 'part', label: '.Part-01' },
  { key: 'number', label: '.001' },
];

/** Daftar { id, from, to, taken } berurutan seperti nomor part yang akan diberikan. */
export function previewRename(db, ids, title, style) {
  const rows = ids
    .map((id) => db.media[id])
    .filter(Boolean)
    .sort((a, b) => natural.compare(a.name, b.name));
  const part = style === 'part';
  const width = Math.max(part ? 2 : 3, String(rows.length).length);
  const chosen = new Set(ids);
  const used = new Set(
    Object.values(db.media)
      .filter((m) => !chosen.has(m.id))
      .map((m) => nameKey(m.name))
  );
  return rows.map((m, i) => {
    const ext = /\.[A-Za-z0-9]{1,5}$/.exec(m.file)?.[0] ?? '';
    const no = String(i + 1).padStart(width, '0');
    const to = `${title.trim()}.${part ? 'Part-' : ''}${no}${ext}`;
    return { id: m.id, from: m.name, to, taken: used.has(nameKey(to)) };
  });
}
