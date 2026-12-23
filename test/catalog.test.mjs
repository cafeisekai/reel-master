import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';

const source = readFileSync(new URL('../src/catalog.js', import.meta.url), 'utf8');
const { emptyDb, entries, syncDb } = await import(
  `data:text/javascript,${encodeURIComponent(source)}`
);

const media = (id, name, folder_id, size) => ({
  t: 'media', id, name, folder_id, size, item: 'i', file: `${id}.mp4`, created_at: 1, labels: [1],
});
const pages = [
  { head: 2, more: true, next: { rev: 1, id: 'm:a' }, items: [
    { t: 'folder', id: 'f', parent_id: '', name: 'Liburan' },
    { t: 'label', id: 1, type: 'tag', name: 'pantai' },
    media('a', 'Klip 10', '', 1), media('b', 'Klip 2', '', 5), media('c', 'Dalam', 'f', 2),
  ] },
  { head: 2, more: false, next: { rev: 2, id: 'd:media:a' }, items: [] },
];

test('sinkron, isi folder, urutan, dan cari', async () => {
  let i = 0;
  const db = await syncDb(emptyDb(), async () => pages[i++]);
  const names = (...args) => entries(db, ...args).map((e) => e.name);
  assert.deepEqual(names(''), ['Liburan', 'Klip 2', 'Klip 10']);
  assert.deepEqual(names('', { sort: 'size' }), ['Liburan', 'Klip 2', 'Klip 10']);
  assert.deepEqual(names('f'), ['Dalam']);
  assert.deepEqual(names('', { query: 'PANTAI' }), ['Dalam', 'Klip 2', 'Klip 10']);

  const after = await syncDb(db, async () => ({
    head: 3, more: false, next: { rev: 3, id: 'd:media:b' },
    items: [{ t: 'deleted', kind: 'media', id: 'b' }],
  }));
  assert.equal(after.media.b, undefined);
  assert.ok(db.media.b, 'db lama tidak diubah');
});
