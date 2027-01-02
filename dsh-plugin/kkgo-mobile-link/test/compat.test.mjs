import test from 'node:test';
import assert from 'node:assert/strict';
import {
  collectEntryUrls,
  resolveAuthToken,
  resolveWebOrigin,
  serviceOf,
  tokenDiagnostic,
  tokenFromUrl,
} from '../lib/compat.js';

test('resolveWebOrigin prefers getOrigin and falls back to protocol/host/port', () => {
  assert.equal(resolveWebOrigin({ getOrigin: () => 'http://127.0.0.1:3080/' }), 'http://127.0.0.1:3080');
  assert.equal(resolveWebOrigin({ protocol: 'http', host: '127.0.0.1', port: 4123 }), 'http://127.0.0.1:4123');
  assert.equal(resolveWebOrigin({ protocol: 'http:', hostname: '0.0.0.0', port: 8080 }), 'http://0.0.0.0:8080');
  assert.equal(resolveWebOrigin({ protocol: 'http', config: { host: '127.0.0.1', port: 9000 } }), 'http://127.0.0.1:9000');
  assert.equal(resolveWebOrigin({ protocol: 'http', host: '::1', port: 9000 }), 'http://[::1]:9000');
  assert.throws(() => resolveWebOrigin({}), /尚未就绪/);
});

test('tokenFromUrl reads token query param case-sensitively and tolerates a single legacy value', () => {
  assert.equal(tokenFromUrl('http://127.0.0.1:3080/?token=abc123'), 'abc123');
  assert.equal(tokenFromUrl('http://127.0.0.1:3080/?foo=onlyvalue'), 'onlyvalue');
  assert.equal(tokenFromUrl('http://127.0.0.1:3080/?a=1&b=2'), '');
  assert.equal(tokenFromUrl('not a url'), '');
});

test('DSH 0.2.x token source: connection.authenticatedUrl', () => {
  const result = resolveAuthToken({
    ctx: {},
    connection: { authenticatedUrl: (base) => `${base}?token=legacy-token` },
    webServer: { getOrigin: () => 'http://127.0.0.1:3080' },
    origin: 'http://127.0.0.1:3080',
  });
  assert.equal(result.token, 'legacy-token');
  assert.equal(result.source, 'connection.authenticatedUrl');
});

test('DSH 0.3+ token source: webserver/entry-url emitted with Cordis 0.4 signature', () => {
  let seenThisArg = null;
  let seenBase = '';
  const ctx = {
    emit(...args) {
      if (args.length === 4) {
        const [thisArg, event, baseUrl, entries] = args;
        assert.equal(event, 'webserver/entry-url');
        seenThisArg = thisArg;
        seenBase = baseUrl;
        entries.push({ label: 'Web', url: `${baseUrl}?token=entry-token` });
      } else if (args.length === 3) {
        throw new Error('legacy signature should not be used when 0.4 signature works');
      }
    },
  };
  const webServer = { getOrigin: () => 'http://127.0.0.1:3080' };
  const result = resolveAuthToken({ ctx, connection: {}, webServer, origin: 'http://127.0.0.1:3080' });
  assert.equal(result.token, 'entry-token');
  assert.equal(result.source, 'webserver/entry-url');
  assert.equal(seenThisArg, webServer);
  assert.equal(seenBase, 'http://127.0.0.1:3080/');
});

test('DSH 0.3+ token source also works when emit uses legacy (event, ...args) signature', () => {
  const ctx = {
    emit(...args) {
      if (typeof args[0] === 'string' && args[0] === 'webserver/entry-url') {
        const [, baseUrl, entries] = args;
        entries.push({ url: `${baseUrl}?token=legacy-emit-signature` });
        return;
      }
      // Cordis 0.4 signature with a non-array 4th arg? Simulate no listener.
    },
  };
  const webServer = { getOrigin: () => 'http://127.0.0.1:3080' };
  const result = resolveAuthToken({ ctx, connection: {}, webServer, origin: 'http://127.0.0.1:3080' });
  assert.equal(result.token, 'legacy-emit-signature');
  assert.equal(result.source, 'webserver/entry-url');
});

test('entry-url event whose entries use string or object entries is normalized', () => {
  const ctx = { emit: (...args) => {
    const entries = args[3] || args[2];
    entries.push(`http://127.0.0.1:3080/?token=string-entry`);
  } };
  const got = collectEntryUrls(ctx, {}, 'http://127.0.0.1:3080/');
  assert.ok(got.entries.includes('http://127.0.0.1:3080/?token=string-entry'));
});

test('token fallback chain: remoteConnection.loginUrl when no connection/entry-url', () => {
  const result = resolveAuthToken({
    ctx: {
      get(name) {
        if (name === 'remoteConnection') return { loginUrl: () => 'http://127.0.0.1:3080/?token=remote-token' };
        return undefined;
      },
    },
    connection: {},
    webServer: { getOrigin: () => 'http://127.0.0.1:3080' },
    origin: 'http://127.0.0.1:3080',
  });
  assert.equal(result.token, 'remote-token');
  assert.equal(result.source, 'remoteConnection.loginUrl');
});

test('resolveAuthToken returns empty token and diagnostic when every source fails', () => {
  const ctx = { get: () => undefined, emit: () => { throw new Error('no listener'); } };
  const result = resolveAuthToken({
    ctx,
    connection: {},
    webServer: {},
    origin: 'http://127.0.0.1:3080',
  });
  assert.equal(result.token, '');
  assert.equal(result.source, '');
  const message = tokenDiagnostic(result.errors);
  assert.match(message, /connection\.authenticatedUrl/);
  assert.match(message, /webserver\/entry-url/);
  assert.match(message, /remoteConnection\.loginUrl/);
  assert.match(message, /host-authentication-token/);
});

test('serviceOf reads ctx.get first and tolerates throwing getters', () => {
  assert.equal(serviceOf({ get: (n) => (n === 'webServer' ? { ok: true } : undefined) }, 'webServer').ok, true);
  assert.equal(serviceOf({ get() { throw new Error('not ready'); }, webServer: { fallback: true } }, 'webServer').fallback, true);
  assert.equal(serviceOf(null, 'webServer'), undefined);
});
