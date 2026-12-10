import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { runInNewContext } from 'node:vm';

const source = readFileSync(new URL('../public/widget.js', import.meta.url), 'utf8');

test('agent takeover hides widget progress and blocks late AI events', async () => {
  let socket;
  let indicator;
  const label = { textContent: '' };
  const list = { appendChild: (node) => { indicator = node; } };
  const context = {
    URL,
    window: { location: { href: 'https://example.test' }, addEventListener() {} },
    document: {
      currentScript: {
        src: 'https://widget.example.test/widget.js',
        getAttribute: (name) => name === 'data-channel-id' ? 'channel' : '',
      },
      getElementById: (id) => id === 'nh-msg-list' ? list : indicator,
      createElement: () => ({
        querySelector: () => label,
        remove: () => { indicator = undefined; },
      }),
    },
    localStorage: { getItem: () => 'stored-value' },
    fetch: (url) => url.includes('/socket-ticket/')
      ? Promise.resolve({ ok: true, json: async () => ({ ticket: 'ticket' }) })
      : new Promise(() => {}),
    WebSocket: class {
      constructor() { socket = this; }
    },
    console,
    setTimeout: () => 1,
    clearTimeout() {},
  };
  runInNewContext(source.replace(/\}\)\(\);\s*$/, 'globalThis.connect = initWebSocket;\n})();'), context);
  await context.connect('room');
  const emit = (type, data, scopeId = 'room') => socket.onmessage({
    data: JSON.stringify({ type, data, scopeId }),
  });
  const progress = (type) => emit('ai.process', { type });
  const availability = (botHandling, scopeId) => emit('conversation.ai_availability', { botHandling }, scopeId);

  assert.equal(indicator, undefined);
  progress('agent.started');
  assert.ok(indicator);
  availability(false, 'other-room');
  assert.ok(indicator);
  availability(false);
  assert.equal(indicator, undefined);
  progress('agent.processing.step');
  progress('agent.started');
  assert.equal(indicator, undefined);
  availability(true);
  progress('agent.processing.step');
  assert.equal(indicator, undefined);
  progress('agent.started');
  assert.ok(indicator);
  progress('agent.completed');
  assert.equal(indicator, undefined);
});

test('first turn shows processing step when agent.started arrived before socket connected', async () => {
  let socket;
  let indicator;
  const label = { textContent: '' };
  const list = { appendChild: (node) => { indicator = node; } };
  const context = {
    URL,
    window: { location: { href: 'https://example.test' }, addEventListener() {} },
    document: {
      currentScript: {
        src: 'https://widget.example.test/widget.js',
        getAttribute: (name) => name === 'data-channel-id' ? 'channel' : '',
      },
      getElementById: (id) => id === 'nh-msg-list' ? list : indicator,
      createElement: () => ({
        querySelector: () => label,
        remove: () => { indicator = undefined; },
      }),
    },
    localStorage: { getItem: () => 'stored-value' },
    fetch: (url) => url.includes('/socket-ticket/')
      ? Promise.resolve({ ok: true, json: async () => ({ ticket: 'ticket' }) })
      : new Promise(() => {}),
    WebSocket: class {
      constructor() { socket = this; }
    },
    console,
    setTimeout: () => 1,
    clearTimeout() {},
  };
  runInNewContext(source.replace(/\}\)\(\);\s*$/, 'globalThis.connect = initWebSocket;\n})();'), context);
  await context.connect('new-room');
  const emit = (type, data, scopeId = 'new-room') => socket.onmessage({
    data: JSON.stringify({ type, data, scopeId }),
  });

  // agent.started was missed while opening socket on turn 1; first step still renders.
  emit('ai.process', { type: 'agent.processing.step', step: 'AI đang tìm kiếm tài liệu...' });
  assert.ok(indicator);
  assert.equal(label.textContent, 'AI đang tìm kiếm tài liệu...');

  // Takeover still hides immediately and blocks subsequent late steps.
  emit('conversation.ai_availability', { botHandling: false });
  assert.equal(indicator, undefined);
  emit('ai.process', { type: 'agent.processing.step', step: 'Late step' });
  assert.equal(indicator, undefined);
});
