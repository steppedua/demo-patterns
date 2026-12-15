// Checks the offline reference page; live behavior is covered by Java/API tests.
import {readFileSync} from 'node:fs';
import assert from 'node:assert/strict';
import {test} from 'node:test';

const html = readFileSync(new URL('../docs/index.html', import.meta.url), 'utf8');

test('reference page is self-contained and has no clickable controls', () => {
  assert.match(html, /<html lang="ru">/);
  assert.doesNotMatch(html, /<script\b|<link\b[^>]*rel="stylesheet"|https?:\/\/[^"']+\.(?:js|css)/);
  assert.doesNotMatch(html, /<(?:a|button|input|select)\b|\bhref=/);
  assert.match(html, /один Spring Boot процесс/);
  assert.match(html, /Живые отказы показываются через Java API и Docker Compose/);
});

test('sections appear once and in the overview order', () => {
  const ids = [...html.matchAll(/\bid="([^"]+)"/g)].map(match => match[1]);
  assert.equal(new Set(ids).size, ids.length);
  assert.deepEqual(ids.filter(id => ['start', 'choice', 'model', 'map', 'story', 'cases', 'pitfalls', 'limits', 'more-patterns', 'sources'].includes(id)),
    ['start', 'choice', 'model', 'map', 'story', 'cases', 'pitfalls', 'limits', 'more-patterns', 'sources']);
});

test('two implemented cases and their limits are stated', () => {
  for (const phrase of ['Order + Outbox', 'Inbox + Shipment', 'Retry(CircuitBreaker(HTTP))',
    'Сквозного exactly-once', 'Durable saga', 'одна транзакция']) {
    assert.ok(html.includes(phrase), phrase);
  }
});
