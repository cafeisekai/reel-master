import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';

const source = readFileSync(new URL('../src/folders.js', import.meta.url), 'utf8');
const { errorText, folderTree, mediaIn } = await import(
  `data:text/javascript,${encodeURIComponent(source)}`
);

const db = {
  folders: {
    a: { id: 'a', parent_id: '', name: 'A' },
    b: { id: 'b', parent_id: 'a', name: 'B' },
    c: { id: 'c', parent_id: '', name: 'C' },
  },
  media: { m: { id: 'm', folder_id: 'b' }, n: { id: 'n', folder_id: '' } },
};

test('pohon folder, isi folder, dan pesan gagal', () => {
  const rows = (x) => folderTree(db, x).map((f) => `${f.depth}${f.id}`);
  assert.deepEqual(rows(), ['0', '1a', '2b', '1c']);
  assert.deepEqual(rows('a'), ['0', '1c']);
  assert.deepEqual(mediaIn(db, 'b'), ['m']);
  assert.equal(errorText(409, { error: 'Nama sudah digunakan', conflicts: ['X'] }), 'Nama sudah digunakan: X');
  assert.match(errorText(401, {}), /Kunci/);
});
