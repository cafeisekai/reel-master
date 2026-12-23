import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';

const source = readFileSync(new URL('../src/labels.js', import.meta.url), 'utf8');
const { labelChanges, labelRows, nextState } = await import(
  `data:text/javascript,${encodeURIComponent(source)}`
);

test('label sebagian tidak tersentuh kecuali diketuk', () => {
  const db = {
    labels: { 1: { id: 1, type: 'tag', name: 'a' }, 2: { id: 2, type: 'tag', name: 'b' }, 3: { id: 3, type: 'actor', name: 'c' } },
    media: { x: { labels: [1, 2] }, y: { labels: [1] } },
  };
  const rows = labelRows(db, ['x', 'y']);
  assert.deepEqual(rows.map((r) => r.state), ['all', 'some', 'none']);
  assert.deepEqual(labelChanges(rows, {}), { add: [], remove: [] });
  assert.deepEqual(labelChanges(rows, { 'tag:a': 'none', 'actor:c': 'all' }), {
    add: [{ type: 'actor', name: 'c' }],
    remove: [{ type: 'tag', name: 'a' }],
  });
  assert.equal(nextState('some', 'some'), 'all');
  assert.equal(nextState('all', 'some'), 'none');
  assert.equal(nextState('none', 'some'), 'some');
});
