import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

import { MobileLinkService } from '../lib/service.js';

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

function request(url) {
  return new Promise((resolve, reject) => {
    const req = http.get(url, (res) => {
      const chunks = [];
      res.on('data', (c) => chunks.push(c));
      res.on('end', () => resolve({ status: res.statusCode, body: Buffer.concat(chunks).toString('utf8'), headers: res.headers }));
    });
    req.on('error', reject);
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

test('service lifecycle: token discovery, config update during in-flight request, disable/enable, QR', async () => {
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'kkgo-mlink-'));
  const configPath = path.join(tmp, 'config.json');
  process.env.KKGO_MOBILE_LINK_CONFIG = configPath;
  const port = await freePort();
  fs.writeFileSync(configPath, JSON.stringify({ enabled: true, port, allowPublic: false }), 'utf8');

  const target = http.createServer((req, res) => {
    if (req.url === '/slow') {
      setTimeout(() => {
        res.writeHead(200, { 'content-type': 'text/plain' });
        res.end('slow-ok');
      }, 250);
      return;
    }
    res.writeHead(200, { 'content-type': 'text/plain' });
    res.end('target:' + req.url + ':' + req.headers.host);
  });
  const targetPort = await listen(target);

  const service = new MobileLinkService({
    ctx: {
      webServer: { getOrigin: () => `http://127.0.0.1:${targetPort}` },
      connection: { authenticatedUrl: (base) => base + '?token=test-token-xyz' },
    },
    pluginVersion: '9.9.9',
    interfacesProvider: () => [{ ip: '127.0.0.1', name: 'Loopback', label: '本机回环', kind: 'loopback', kindLabel: '本机' }],
  });

  try {
    await service.start();
    let status = service.getStatus();
    assert.equal(status.running, true);
    assert.equal(status.port, port);
    assert.equal(status.hosts.length, 1);
    assert.equal(status.hosts[0].url, `http://127.0.0.1:${port}/?token=test-token-xyz`);
    assert.equal(status.pluginVersion, '9.9.9');

    // Start an in-flight request through the bridge, then update the port while it is pending.
    const slowPromise = request(`http://127.0.0.1:${port}/slow`);
    await new Promise((r) => setTimeout(r, 30));
    const nextPort = await freePort();
    const updated = await service.updateConfig({ port: nextPort });
    assert.equal(updated.port, nextPort);
    const slow = await slowPromise;
    assert.equal(slow.status, 200);
    assert.equal(slow.body, 'slow-ok');

    const viaNew = await request(`http://127.0.0.1:${nextPort}/hello`);
    assert.equal(viaNew.body, `target:/hello:127.0.0.1:${targetPort}`);

    const svg = service.getQrSvg('127.0.0.1');
    assert.match(svg, /^<svg /);

    const disabled = await service.updateConfig({ enabled: false });
    assert.equal(disabled.enabled, false);
    assert.equal(disabled.running, false);
    await assert.rejects(() => request(`http://127.0.0.1:${nextPort}/hello`));

    const enabled = await service.updateConfig({ enabled: true });
    assert.equal(enabled.running, true);
    assert.equal(enabled.port, nextPort);

    await assert.rejects(() => service.updateConfig({ port: 80 }), /1024/);
    await assert.rejects(() => service.updateConfig({ enabled: 'yes' }), /布尔/);

    const saved = JSON.parse(fs.readFileSync(configPath, 'utf8'));
    assert.equal(saved.enabled, true);
    assert.equal(saved.port, nextPort);
  } finally {
    await service.dispose();
    await close(target);
    fs.rmSync(tmp, { recursive: true, force: true });
    delete process.env.KKGO_MOBILE_LINK_CONFIG;
  }
});
