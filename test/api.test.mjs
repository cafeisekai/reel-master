import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';

const source = readFileSync(new URL('../src/api.js', import.meta.url), 'utf8');
const { checkKey } = await import(`data:text/javascript,${encodeURIComponent(source)}`);
const reply = (status) => async () => ({ status, json: async () => ({}) });

test('kunci benar, salah, dan server rusak', async () => {
  assert.equal(await checkKey('x', reply(400)), true);
  assert.equal(await checkKey('x', reply(401)), false);
  await assert.rejects(checkKey('x', reply(500)), /500/);
});
