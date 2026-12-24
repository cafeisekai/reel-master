import assert from 'node:assert/strict';
import { test } from 'node:test';

import { call, describe, labelsFrom, parseLinks, watchJobs } from '../src/vps.js';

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
