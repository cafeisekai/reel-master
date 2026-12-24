import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';

const load = (path) =>
  import(`data:text/javascript,${encodeURIComponent(readFileSync(new URL(path, import.meta.url), 'utf8'))}`);
const { base64Bytes, creatorRows, MAX_BYTES, shrink, squareCrop } = await load('../src/avatar.js');
const { isHeld, keepOpen } = await load('../src/keepOpen.js');
const { avatarUrl } = await load('../src/api.js');

const b64 = (n) => Buffer.alloc(n).toString('base64');

test('ukuran base64 dan potongan persegi', () => {
  for (const n of [0, 1, 2, 3, 4, 1000]) assert.equal(base64Bytes(b64(n)), n);
  assert.deepEqual(squareCrop(400, 300), { originX: 50, originY: 0, width: 300, height: 300 });
  assert.deepEqual(squareCrop(300, 401), { originX: 0, originY: 50, width: 300, height: 300 });
});

test('kualitas turun sampai muat, menyerah bila tetap besar', async () => {
  assert.ok(MAX_BYTES < 60 * 1024);
  const tried = [];
  const out = await shrink(async (q) => {
    tried.push(q);
    return b64(q > 0.65 ? MAX_BYTES : MAX_BYTES - 1);
  });
  assert.equal(out.quality, 0.6);
  assert.deepEqual(tried, [0.9, 0.8, 0.7, 0.6]);
  assert.equal((await shrink(async () => `${b64(3)}\n`)).base64, b64(3));
  await assert.rejects(shrink(async () => b64(MAX_BYTES)), /terlalu besar/);
});

test('daftar kreator: hanya actor, jumlah media, cari nama', () => {
  const db = {
    labels: {
      1: { id: 1, type: 'actor', name: 'Kreator 10', avatar: 'abc' },
      2: { id: 2, type: 'actor', name: 'Kreator 2' }, // tersimpan sebelum ada isian avatar
      3: { id: 3, type: 'tag', name: 'Kreator palsu' },
    },
    media: { a: { labels: [1, 3] }, b: { labels: [1] }, c: {} },
  };
  assert.deepEqual(creatorRows(db), [
    { id: 2, name: 'Kreator 2', avatar: null, count: 0 },
    { id: 1, name: 'Kreator 10', avatar: 'abc', count: 2 },
  ]);
  assert.deepEqual(creatorRows(db, ' TOR 10 ').map((r) => r.id), [1]);
  assert.equal(avatarUrl(1, 'abc'), 'https://api.cafeisekai.stream/v1/avatar/1/abc');
});

test('tidak terkunci selama memilih gambar, terkunci bila terlalu lama', async () => {
  let time = 1000;
  let locked = 0;
  const lock = () => locked++;
  const now = () => time;
  assert.equal(isHeld(time), false);
  await keepOpen(async () => assert.equal(isHeld(time + 1000), true), lock, now);
  assert.deepEqual([isHeld(time), locked], [false, 0]);
  await keepOpen(async () => (time += 3 * 60 * 1000), lock, now);
  assert.equal(locked, 1);
  await assert.rejects(keepOpen(async () => Promise.reject(new Error('x')), lock, now));
  assert.equal(isHeld(time), false);
});
