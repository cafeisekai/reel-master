import assert from 'node:assert/strict';
import { test } from 'node:test';

import { buttons, call, cleanBase, describe, labelsFrom, parseLinks, progress, VPS, watchJobs } from '../src/vps.js';

test('satu link per baris tanpa kembar', () => {
  assert.deepEqual(parseLinks(' https://a/1 \n\nhttps://a/1\nyt:https://b/2'), ['https://a/1', 'yt:https://b/2']);
});

test('alasan gagal dari VPS diteruskan', async () => {
  const fake = async () => ({ ok: false, status: 400, json: async () => ({ detail: 'ID sudah dipakai' }) });
  await assert.rejects(call('k', '/api/jobs', {}, fake), /ID sudah dipakai/);
});

test('putus lalu sambung lagi, kunci salah berhenti', async () => {
  const made = [];
  class Fake {
    constructor() { made.push(this); }
    send() {}
    close() {}
  }
  const states = [];
  const stop = watchJobs('k', () => {}, (s) => states.push(s), Fake, 'https://x', 1);
  made[0].onclose({ code: 1006 });
  await new Promise((r) => setTimeout(r, 20));
  assert.equal(made.length, 2);
  made[1].onclose({ code: 4401 });
  await new Promise((r) => setTimeout(r, 20));
  assert.equal(made.length, 2);
  assert.match(states.at(-1), /Kunci salah/);
  stop();
});

test('job formulir', () => {
  const d = describe({ id: 4, stage: 'formulir', status: 'menunggu', note: 'x', batch: null, src: ['https://a/b/set.rar?t=1'] });
  assert.deepEqual(d, { title: '#4 set.rar', state: 'Formulir · menunggu', note: 'Ketuk untuk mengisi formulir', action: 'form' });
});

test('sandi dan label', () => {
  const d = describe({ id: 1, stage: 'ekstrak', status: 'menunggu', note: 'Sandi arsip diperlukan: x', src: ['https://a/b.rar'] });
  assert.equal(d.action, 'password');
  assert.deepEqual(labelsFrom({ tag: ' a, ,b ', actor: '' }), [{ type: 'tag', name: 'a' }, { type: 'tag', name: 'b' }]);
});

test('tombol sesuai keadaan job', () => {
  const names = (j) => buttons({ note: '', src: ['u'], ...j }).map((b) => b.action);
  assert.deepEqual(names({ stage: 'unduh', status: 'jalan' }), ['jeda', 'batal']);
  assert.deepEqual(names({ stage: 'olah', status: 'jeda' }), ['lanjut', 'batal']);
  assert.deepEqual(names({ stage: 'upload', status: 'menunggu', timer: true }), ['jeda', 'ulang', 'batal']);
  assert.deepEqual(names({ stage: 'formulir', status: 'menunggu' }), ['batal']);
  assert.deepEqual(names({ stage: 'periksa', status: 'gagal' }), ['ulang', 'batal']);
  assert.deepEqual(names({ stage: 'selesai', status: 'selesai' }), ['batal']);
});

test('bar progress', () => {
  assert.equal(progress({ stage: 'unduh', note: 'unduh 40%  1 GB' }), 0.4);
  assert.equal(progress({ stage: 'formulir', note: '' }), null);
  const files = [{ state: 'siap' }, { state: 'menunggu' }];
  assert.equal(progress({ stage: 'olah', note: 'file 2/2  50%  30.0 fps', files }), 0.75);
  assert.equal(progress({ stage: 'upload', note: '', files: [{ state: 'terupload' }, { state: 'siap' }] }), 0.5);
});

test('alamat VPS hanya https', () => {
  assert.equal(cleanBase(''), VPS);
  assert.equal(cleanBase(' https://a.example.com/ '), 'https://a.example.com');
  assert.throws(() => cleanBase('http://a.example.com'));
  assert.throws(() => cleanBase('https://a@jahat.test'));
});
