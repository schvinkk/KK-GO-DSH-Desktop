import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import net from 'node:net';

import { classifyInterface, collectInterfacesDetailed } from '../lib/network.js';
import { makeQrSvg } from '../lib/qr.js';
import { MobileBridge } from '../lib/bridge.js';

function listen(server, host = '127.0.0.1', port = 0) {
  return new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen({ host, port }, () => resolve(server.address().port));
  });
}

function closeServer(server) {
  return new Promise((resolve) => {
    try {
      server.closeAllConnections?.();
      server.close(() => resolve());
    } catch {
      resolve();
    }
  });
}

function getFreePort(host = '127.0.0.1') {
  return new Promise((resolve, reject) => {
    const s = net.createServer();
    s.once('error', reject);
    s.listen({ host, port: 0 }, () => {
      const p = s.address().port;
      s.close(() => resolve(p));
    });
  });
}

function httpRequest(url, options = {}) {
  return new Promise((resolve, reject) => {
    const req = http.request(url, { method: options.method || 'GET', headers: options.headers || {} }, (res) => {
      const chunks = [];
      res.on('data', (c) => chunks.push(c));
      res.on('end', () => {
        resolve({
          status: res.statusCode,
          headers: res.headers,
          body: Buffer.concat(chunks).toString('utf8'),
        });
      });
    });
    req.on('error', reject);
    if (options.body) req.write(options.body);
    req.end();
  });
}

test('network classification ranks Wi-Fi LAN above virtual adapters', () => {
  const list = collectInterfacesDetailed({
    'Wi-Fi': [{ address: '192.168.1.23', family: 'IPv4', internal: false }],
    'vEthernet (WSL)': [{ address: '172.25.160.1', family: 'IPv4', internal: false }],
    'docker0': [{ address: '172.17.0.1', family: 'IPv4', internal: false }],
    'tailscale0': [{ address: '100.88.1.9', family: 'IPv4', internal: false }],
    '公网网卡': [{ address: '8.8.8.8', family: 'IPv4', internal: false }],
    'lo': [{ address: '127.0.0.1', family: 'IPv4', internal: true }],
    'link': [{ address: '169.254.3.4', family: 'IPv4', internal: false }],
  });
  assert.deepEqual(list.map((x) => x.ip), ['192.168.1.23', '100.88.1.9', '172.25.160.1', '172.17.0.1']);
  assert.equal(list[0].kind, 'lan');
  assert.equal(list[1].kind, 'overlay');
  assert.equal(list[2].label, '虚拟网卡');
});

test('network collector falls back to loopback when no LAN exists', () => {
  const list = collectInterfacesDetailed({ lo: [{ address: '127.0.0.1', family: 'IPv4', internal: true }] });
  assert.equal(list.length, 1);
  assert.equal(list[0].ip, '127.0.0.1');
  assert.equal(list[0].kind, 'loopback');
});

test('network classifier handles CGNAT and RFC1918 boundaries', () => {
  assert.equal(classifyInterface('eth0', '10.0.0.3').kind, 'lan');
  assert.equal(classifyInterface('eth0', '172.31.255.1').kind, 'lan');
  assert.equal(classifyInterface('eth0', '172.32.0.1').kind, 'other');
  assert.equal(classifyInterface('eth0', '100.64.0.2').kind, 'overlay');
  assert.equal(classifyInterface('eth0', '100.128.0.2').kind, 'other');
});

test('QR SVG renders modules and stays compact', () => {
  const svg = makeQrSvg('http://192.168.1.5:18633/?token=test-token_123');
  assert.match(svg, /^<svg /);
  assert.match(svg, /shape-rendering="crispEdges"/);
  assert.match(svg, /<path d="M/);
  assert.ok(svg.length > 1000 && svg.length < 20000);
});

test('bridge proxies HTTP, rewrites origin headers and responses, and scans busy ports', async () => {
  const target = http.createServer((req, res) => {
    if (req.url === '/redirect') {
      res.writeHead(302, {
        Location: `http://127.0.0.1:${target.address().port}/after`,
        'Set-Cookie': ['dsh_session=abc; Path=/; HttpOnly; Domain=127.0.0.1; SameSite=Lax'],
      });
      res.end();
      return;
    }
    if (req.url === '/echo' && req.method === 'POST') {
      const chunks = [];
      req.on('data', (c) => chunks.push(c));
      req.on('end', () => {
        res.writeHead(200, { 'content-type': 'application/json' });
        res.end(JSON.stringify({ method: req.method, body: Buffer.concat(chunks).toString('utf8'), headers: req.headers }));
      });
      return;
    }
    res.writeHead(200, { 'content-type': 'application/json' });
    res.end(JSON.stringify({ url: req.url, headers: req.headers }));
  });
  const targetPort = await listen(target);

  // Occupy the preferred port on loopback to verify automatic port scanning.
  const blocker = net.createServer();
  const blockedPort = await listen(blocker);

  const bridge = new MobileBridge({
    targetOrigin: `http://127.0.0.1:${targetPort}`,
    port: blockedPort,
    bindHosts: ['127.0.0.1'],
    portRange: 10,
  });
  const started = await bridge.start();
  assert.equal(started.running, true);
  assert.equal(started.port, blockedPort + 1);
  assert.deepEqual(started.hosts, ['127.0.0.1']);

  const base = `http://127.0.0.1:${started.port}`;
  const echo = await httpRequest(`${base}/echo`, {
    method: 'POST',
    headers: {
      host: '192.168.50.8:18633',
      origin: 'http://192.168.50.8:18633',
      referer: 'http://192.168.50.8:18633/chat/1?x=2',
      'content-type': 'text/plain',
    },
    body: 'hello-dsh',
  });
  assert.equal(echo.status, 200);
  const payload = JSON.parse(echo.body);
  assert.equal(payload.body, 'hello-dsh');
  assert.equal(payload.headers.host, `127.0.0.1:${targetPort}`);
  assert.equal(payload.headers.origin, `http://127.0.0.1:${targetPort}`);
  assert.equal(payload.headers.referer, `http://127.0.0.1:${targetPort}/chat/1?x=2`);
  assert.equal(payload.headers['x-kkgo-mobile-link'], '1');

  const redirect = await httpRequest(`${base}/redirect`, { headers: { host: '192.168.50.8:18633' } });
  assert.equal(redirect.status, 302);
  assert.equal(redirect.headers.location, 'http://192.168.50.8:18633/after');
  assert.equal(redirect.headers['set-cookie'][0].includes('Domain='), false);
  assert.equal(redirect.headers['set-cookie'][0].includes('dsh_session=abc'), true);

  await bridge.stop();
  assert.equal(bridge.running, false);
  await closeServer(blocker);
  await closeServer(target);
});

test('bridge proxies WebSocket upgrade and tracks connected clients', async () => {
  const target = http.createServer((req, res) => res.end('ok'));
  const seen = {};
  target.on('upgrade', (req, socket) => {
    seen.host = req.headers.host;
    seen.origin = req.headers.origin;
    seen.referer = req.headers.referer;
    socket.write('HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n\r\n');
    socket.on('data', (d) => socket.write(Buffer.concat([Buffer.from('echo:'), d])));
    socket.on('end', () => socket.destroy());
    socket.on('error', () => socket.destroy());
  });
  const targetPort = await listen(target);
  const bridgePort = await getFreePort();
  const bridge = new MobileBridge({
    targetOrigin: `http://127.0.0.1:${targetPort}`,
    port: bridgePort,
    bindHosts: ['127.0.0.1'],
    portRange: 3,
  });
  const started = await bridge.start();
  assert.equal(started.running, true);
  assert.equal(started.port, bridgePort);

  const client = net.connect({ host: '127.0.0.1', port: started.port });
  await new Promise((resolve, reject) => {
    client.once('connect', resolve);
    client.once('error', reject);
  });
  client.write(
    'GET /ws/chat HTTP/1.1\r\n' +
    'Host: 192.168.50.8:18633\r\n' +
    'Origin: http://192.168.50.8:18633\r\n' +
    'Referer: http://192.168.50.8:18633/chat\r\n' +
    'Upgrade: websocket\r\n' +
    'Connection: Upgrade\r\n' +
    'Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n' +
    'Sec-WebSocket-Version: 13\r\n\r\n',
  );
  let received = Buffer.alloc(0);
  await new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error('timeout waiting 101')), 3000);
    client.on('data', (d) => {
      received = Buffer.concat([received, d]);
      if (received.includes('\r\n\r\n')) {
        clearTimeout(timer);
        resolve();
      }
    });
  });
  assert.match(received.toString('utf8'), /^HTTP\/1\.1 101/);
  assert.equal(seen.host, `127.0.0.1:${targetPort}`);
  assert.equal(seen.origin, `http://127.0.0.1:${targetPort}`);
  assert.equal(seen.referer, `http://127.0.0.1:${targetPort}/chat`);
  assert.equal(bridge.status().clients, 1);

  client.write('ping');
  await new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error('timeout waiting echo')), 3000);
    const check = () => {
      if (received.includes('echo:ping')) {
        clearTimeout(timer);
        resolve();
      }
    };
    client.on('data', check);
    check();
  });
  client.destroy();
  await new Promise((r) => setTimeout(r, 100));
  assert.equal(bridge.status().clients, 0);

  await bridge.stop();
  await closeServer(target);
});
