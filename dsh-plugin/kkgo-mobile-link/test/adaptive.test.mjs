import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import http from 'node:http';
import os from 'node:os';
import path from 'node:path';

import { MobileLinkService } from '../lib/service.js';
import { apply } from '../lib/index.js';

function listen(server, host = '127.0.0.1', port = 0) {
  return new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen({ host, port }, () => resolve(server.address().port));
  });
}

function close(server) {
  return new Promise((resolve) => {
    try {
      server.closeAllConnections?.();
      server.close(() => resolve());
    } catch {
      resolve();
    }
  });
}

function freePort() {
  return new Promise((resolve, reject) => {
    const s = http.createServer();
    s.once('error', reject);
    s.listen(0, '127.0.0.1', () => {
      const p = s.address().port;
      s.close(() => resolve(p));
    });
  });
}

function tempConfig(content) {
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'kkgo-mlink-adaptive-'));
  const configPath = path.join(tmp, 'config.json');
  fs.writeFileSync(configPath, JSON.stringify(content), 'utf8');
  process.env.KKGO_MOBILE_LINK_CONFIG = configPath;
  return { tmp, configPath };
}

test('service resolves token through webserver/entry-url on DSH 0.3+/0.4 layout (no authenticatedUrl)', async () => {
  const { tmp } = tempConfig({ enabled: false, port: await freePort(), allowPublic: false });
  const target = http.createServer((req, res) => res.end('ok'));
  const targetPort = await listen(target);
  const webServer = { getOrigin: () => `http://127.0.0.1:${targetPort}` };
  const ctx = {
    webServer,
    get(name) {
      if (name === 'webServer') return webServer;
      return undefined;
    },
    emit(...args) {
      if (args.length === 4 && args[1] === 'webserver/entry-url') {
        args[3].push({ label: 'Web', url: `${args[2]}?token=new-kernel-token` });
      }
    },
  };
  const service = new MobileLinkService({
    ctx,
    pluginVersion: '1.1.0',
    interfacesProvider: () => [{ ip: '127.0.0.1', name: 'Loopback', label: '本机回环', kind: 'loopback', kindLabel: '本机' }],
  });
  try {
    await service.start();
    const status = service.getStatus();
    assert.equal(status.running, false, 'disabled config should not start bridge');
    assert.equal(status.targetOrigin, `http://127.0.0.1:${targetPort}`);
    assert.equal(status.compat.tokenSource, 'webserver/entry-url');
    assert.equal(status.compat.mode, 'adaptive');
    const targetResolved = service._tryResolveTarget();
    assert.equal(targetResolved.token, 'new-kernel-token');
    assert.equal(targetResolved.authSource, 'webserver/entry-url');
  } finally {
    await service.dispose();
    await close(target);
    fs.rmSync(tmp, { recursive: true, force: true });
    delete process.env.KKGO_MOBILE_LINK_CONFIG;
  }
});

test('service falls back to an observed entry URL when on-demand emit returns no entries', async () => {
  const { tmp } = tempConfig({ enabled: false, port: await freePort(), allowPublic: false });
  const target = http.createServer((req, res) => res.end('ok'));
  const targetPort = await listen(target);
  const webServer = { getOrigin: () => `http://127.0.0.1:${targetPort}` };
  const ctx = {
    webServer,
    get: (name) => (name === 'webServer' ? webServer : undefined),
    emit() {},
  };
  const service = new MobileLinkService({
    ctx,
    pluginVersion: '1.1.0',
    interfacesProvider: () => [{ ip: '127.0.0.1', name: 'Loopback', label: '本机回环', kind: 'loopback', kindLabel: '本机' }],
  });
  try {
    service.observeEntryUrls([{ label: 'Web', url: 'http://127.0.0.1:3080/?token=observed-token' }]);
    await service.start();
    const status = service.getStatus();
    assert.equal(status.targetOrigin, `http://127.0.0.1:${targetPort}`);
    assert.equal(status.compat.tokenSource, 'webserver/entry-url (observed)');
    assert.equal(service._tryResolveTarget().token, 'observed-token');
  } finally {
    await service.dispose();
    await close(target);
    fs.rmSync(tmp, { recursive: true, force: true });
    delete process.env.KKGO_MOBILE_LINK_CONFIG;
  }
});

test('plugin activation registers owner-only routes through connection.fetch when available', async () => {
  const { tmp } = tempConfig({ enabled: false, port: await freePort(), allowPublic: false });
  const registered = [];
  const cleanup = [];
  const connection = {
    fetch: {
      register(route) {
        registered.push(route);
        return () => {};
      },
    },
  };
  const ctx = {
    logger() {},
    on() {},
    effect(fn) {
      const d = fn();
      if (typeof d === 'function') cleanup.push(d);
    },
    webServer: { getOrigin: () => 'http://127.0.0.1:3000' },
    get: (name) => (name === 'connection' ? connection : undefined),
    emit() { throw new Error('no entry listeners in this mock'); },
  };
  apply(ctx);
  assert.equal(registered.length, 5);
  assert.deepEqual(registered.map((r) => r.path), [
    '/api/kkgo-mobile/status',
    '/api/kkgo-mobile/qr.svg',
    '/api/kkgo-mobile/config',
    '/api/kkgo-mobile/refresh',
    '/api/kkgo-mobile/restart',
  ]);
  assert.equal(registered[0].requestBody, 'buffered');
  assert.equal(typeof registered[0].fetch, 'function');
  for (const d of cleanup) d();
  fs.rmSync(tmp, { recursive: true, force: true });
  delete process.env.KKGO_MOBILE_LINK_CONFIG;
});

test('plugin activation falls back to WebServer routes when connection service is gone', async () => {
  const { tmp } = tempConfig({ enabled: false, port: await freePort(), allowPublic: false });
  const registered = [];
  const cleanup = [];
  const ctx = {
    logger() {},
    on() {},
    effect(fn) {
      const d = fn();
      if (typeof d === 'function') cleanup.push(d);
    },
    webServer: {
      getOrigin: () => 'http://127.0.0.1:3000',
      register(route) {
        registered.push(route);
        return () => {};
      },
    },
    get: (name) => (name === 'webServer' ? ctx.webServer : undefined),
    emit() { throw new Error('no entry listeners in this mock'); },
  };
  apply(ctx);
  // The fallback waits 2.5s for an optional connection service before taking over.
  await new Promise((resolve) => setTimeout(resolve, 2700));
  assert.equal(registered.length, 5);
  assert.ok(registered.every((r) => r.kind === 'exact' && r.auth === 'required' && typeof r.handler === 'function'));
  assert.deepEqual(registered.map((r) => r.path).sort(), [
    '/api/kkgo-mobile/config',
    '/api/kkgo-mobile/qr.svg',
    '/api/kkgo-mobile/refresh',
    '/api/kkgo-mobile/restart',
    '/api/kkgo-mobile/status',
  ]);
  // Exercise the Node adapter's owner guard: a non-owner authenticated peer gets 403.
  const route = registered.find((r) => r.path === '/api/kkgo-mobile/status');
  let statusCode = 0;
  let body = '';
  const res = {
    headersSent: false,
    writeHead(code) { statusCode = code; this.headersSent = true; },
    end(data) { body = data ? String(data) : ''; },
  };
  await route.handler({ method: 'GET', headers: {}, url: '/api/kkgo-mobile/status' }, res, { principal: { kind: 'guest' } });
  assert.equal(statusCode, 403);
  assert.equal(body, 'forbidden');
  // A request with no admitted Peer must not reach the management handler.
  let statusCode2 = 0;
  let body2 = '';
  const res2 = {
    headersSent: false,
    writeHead(code) { statusCode2 = code; this.headersSent = true; },
    end(data) { body2 = data ? String(data) : ''; },
  };
  await route.handler({ method: 'GET', headers: {}, url: '/api/kkgo-mobile/status' }, res2);
  assert.equal(statusCode2, 401);
  assert.equal(body2, 'unauthorized');
  for (const d of cleanup) d();
  fs.rmSync(tmp, { recursive: true, force: true });
  delete process.env.KKGO_MOBILE_LINK_CONFIG;
});

test('browser client bundle parses as valid JavaScript (regression: stray paren in guide card)', async () => {
  const { spawnSync } = await import('node:child_process');
  const { fileURLToPath } = await import('node:url');
  const clientPath = fileURLToPath(new URL('../lib/client.js', import.meta.url));
  const result = spawnSync(process.execPath, ['--check', clientPath], { encoding: 'utf8' });
  assert.equal(result.status, 0, result.stderr || 'client.js failed syntax check');
});
