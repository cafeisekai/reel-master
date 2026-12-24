import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';

const source = readFileSync(new URL('../src/rename.js', import.meta.url), 'utf8');
const { previewRename } = await import(`data:text/javascript,${encodeURIComponent(source)}`);

test('urutan alami, nomor, ekstensi, dan nama bentrok', () => {
  const m = (id, name) => ({ id, name, file: `${id}.mp4` });
  const db = { media: { a: m('a', 'klip 10'), b: m('b', 'klip 2'), c: m('c', 'Baru.Part-02.mp4') } };
  assert.deepEqual(previewRename(db, ['a', 'b'], ' baru ', 'part'), [
    { id: 'b', from: 'klip 2', to: 'baru.Part-01.mp4', taken: false },
    { id: 'a', from: 'klip 10', to: 'baru.Part-02.mp4', taken: true },
  ]);
  assert.equal(previewRename(db, ['a'], 'X', 'number')[0].to, 'X.001.mp4');
});
