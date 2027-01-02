/**
 * KK Go Mobile Link — LAN HTTP/WebSocket reverse proxy.
 *
 * Listens on concrete LAN / mesh-VPN interface addresses (never 0.0.0.0 by
 * default), forwards to the local DeepSeek Harness web server, rewrites
 * Host / Origin / Referer / Location / Set-Cookie so the DSH browser trust
 * fence accepts requests arriving through the phone's LAN address, and proxies
 * WebSocket upgrades for streaming sessions.
 */
import http from 'node:http';
import https from 'node:https';
import net from 'node:net';
import tls from 'node:tls';

const DEFAULT_PORT = 18633;
const PORT_SCAN_RANGE = 20;

function cleanPath(url) {
  const raw = typeof url === 'string' ? url : '/';
  if (raw.startsWith('/') && !raw.startsWith('//')) return raw;
  return '/' + raw.replace(/^\/+/, '');
}

function stripHopByHop(headers) {
  for (const name of [
    'connection',
    'keep-alive',
    'proxy-authenticate',
    'proxy-authorization',
    'proxy-connection',
    'te',
    'trailer',
    'transfer-encoding',
    'upgrade',
  ]) {
    delete headers[name];
  }
}

function rewriteSetCookie(value) {
  const list = Array.isArray(value) ? value : [value];
  return list.map((cookie) => {
    if (typeof cookie !== 'string') return cookie;
    return cookie
      .split(';')
      .map((part) => part.trim())
      .filter((part) => part && !/^domain=/i.test(part))
      .join('; ');
  });
}

function rewriteReferer(referer, targetOrigin) {
  if (!referer || typeof referer !== 'string') return referer;
  try {
    const u = new URL(referer);
    return targetOrigin + u.pathname + u.search;
  } catch {
    return targetOrigin + '/';
  }
}

function normalizeTokenUrl(origin, pathname) {
  const base = new URL(origin);
  const p = cleanPath(pathname);
  return {
    path: p,
    hostname: base.hostname.replace(/^\[|\]$/g, ''),
    port: base.port ? Number(base.port) : base.protocol === 'https:' ? 443 : 80,
    secure: base.protocol === 'https:',
    origin: base.origin,
    host: base.host,
  };
}

export class MobileBridge {
  constructor(options = {}) {
    this.targetOrigin = String(options.targetOrigin || '').replace(/\/+$/, '');
    this.preferredPort = Number.isInteger(options.port) && options.port > 0 ? options.port : DEFAULT_PORT;
    this.bindHosts = Array.isArray(options.bindHosts) && options.bindHosts.length > 0
      ? options.bindHosts.map(String)
      : ['127.0.0.1'];
    this.portRange = Number.isInteger(options.portRange) && options.portRange > 0 ? options.portRange : PORT_SCAN_RANGE;
    this.logger = options.logger || (() => {});
    this.events = options.onChange || (() => {});

    this.token = String(options.token || '');
    this.running = false;
    this.port = null;
    this.servers = [];
    this.connections = new Set();
    this.upgradePairs = new Set();
    this.requestsTotal = 0;
    this.activeRequests = 0;
    this.startedAt = null;
    this.lastActivityAt = null;
    this.lastError = '';
    this.warnings = [];
    this._starting = null;
    this._stopping = null;
    this._generation = 0;
  }

  setToken(token) {
    if (typeof token === 'string' && token !== this.token) {
      this.token = token;
      this._emit();
    }
  }

  _emit() {
    try {
      this.events();
    } catch {
      /* UI refresh callback must never break the bridge */
    }
  }

  status() {
    return {
      running: this.running,
      port: this.port,
      hosts: this.servers.map((s) => s.host),
      requestsTotal: this.requestsTotal,
      activeRequests: this.activeRequests,
      clients: this.upgradePairs.size,
      startedAt: this.startedAt,
      lastActivityAt: this.lastActivityAt,
      lastError: this.lastError,
      warnings: [...this.warnings],
    };
  }

  _target() {
    if (!this.targetOrigin) throw new Error('未设置 DSH Web 目标地址');
    const base = new URL(this.targetOrigin);
    return {
      origin: base.origin,
      hostname: base.hostname.replace(/^\[|\]$/g, ''),
      port: base.port ? Number(base.port) : base.protocol === 'https:' ? 443 : 80,
      secure: base.protocol === 'https:',
      host: base.host,
    };
  }

  _rewriteRequestHeaders(req, base) {
    const headers = { ...req.headers };
    headers.host = base.host;
    if (headers.origin) headers.origin = base.origin;
    if (headers.referer) headers.referer = rewriteReferer(headers.referer, base.origin);
    // Prevent upstream compression proxies / caches from mangling SSE streams.
    headers['x-forwarded-proto'] = 'http';
    headers['x-kkgo-mobile-link'] = '1';
    return headers;
  }

  _makeHandler() {
    return (req, res) => {
      const base = this._target();
      const path = cleanPath(req.url);
      this.requestsTotal += 1;
      this.activeRequests += 1;
      this.lastActivityAt = Date.now();
      this._emit();

      let finished = false;
      const done = () => {
        if (finished) return;
        finished = true;
        this.activeRequests = Math.max(0, this.activeRequests - 1);
        this._emit();
      };

      let headers;
      try {
        headers = this._rewriteRequestHeaders(req, base);
      } catch (err) {
        res.writeHead(400, { 'content-type': 'application/json; charset=utf-8' });
        res.end(JSON.stringify({ ok: false, error: 'bad request headers: ' + err.message }));
        done();
        return;
      }

      const transport = base.secure ? https : http;
      const upstream = transport.request(
        {
          hostname: base.hostname,
          port: base.port,
          path,
          method: req.method,
          headers,
          rejectUnauthorized: false,
        },
        (upRes) => {
          const outHeaders = { ...upRes.headers };
          const peerHost = req.headers.host || `${this.servers[0]?.host || '127.0.0.1'}:${this.port}`;
          const publicOrigin = `http://${peerHost}`;
          if (outHeaders.location && typeof outHeaders.location === 'string' && outHeaders.location.startsWith(base.origin)) {
            outHeaders.location = publicOrigin + outHeaders.location.slice(base.origin.length);
          }
          if (outHeaders['set-cookie']) {
            outHeaders['set-cookie'] = rewriteSetCookie(outHeaders['set-cookie']);
          }
          stripHopByHop(outHeaders);
          res.writeHead(upRes.statusCode || 502, outHeaders);
          upRes.on('error', () => {
            try {
              res.destroy();
            } catch {
              /* ignore */
            }
          });
          upRes.pipe(res);
        },
      );

      upstream.on('error', (err) => {
        if (!res.headersSent) {
          res.writeHead(502, { 'content-type': 'application/json; charset=utf-8' });
          res.end(JSON.stringify({ ok: false, error: 'KK Go Mobile Link 无法连接本机 DSH：' + (err.code || err.message) }));
        } else {
          try {
            res.destroy();
          } catch {
            /* ignore */
          }
        }
        done();
      });

      res.on('finish', done);
      res.on('close', () => {
        done();
        try {
          upstream.destroy();
        } catch {
          /* ignore */
        }
      });
      req.on('error', () => {
        try {
          upstream.destroy();
        } catch {
          /* ignore */
        }
      });
      req.pipe(upstream);
    };
  }

  _rawUpgradeRequest(req, base) {
    const path = cleanPath(req.url);
    const lines = [`${req.method || 'GET'} ${path} HTTP/1.1`];
    const raw = req.rawHeaders || [];
    let hasHost = false;
    let hasOrigin = false;
    let hasReferer = false;
    for (let i = 0; i + 1 < raw.length; i += 2) {
      const name = raw[i];
      let value = raw[i + 1];
      const lower = String(name).toLowerCase();
      if (lower === 'host') {
        value = base.host;
        hasHost = true;
      } else if (lower === 'origin') {
        value = base.origin;
        hasOrigin = true;
      } else if (lower === 'referer') {
        value = rewriteReferer(value, base.origin);
        hasReferer = true;
      }
      lines.push(`${name}: ${value}`);
    }
    if (!hasHost) lines.push(`Host: ${base.host}`);
    if (!hasOrigin && req.headers.origin) lines.push(`Origin: ${base.origin}`);
    if (!hasReferer && req.headers.referer) lines.push(`Referer: ${rewriteReferer(req.headers.referer, base.origin)}`);
    lines.push('X-Forwarded-Proto: http');
    lines.push('X-Kkgo-Mobile-Link: 1');
    lines.push('', '');
    return { path, raw: lines.join('\r\n') };
  }

  _handleUpgrade(req, socket, head) {
    let base;
    try {
      base = this._target();
    } catch {
      socket.destroy();
      return;
    }
    this.requestsTotal += 1;
    this.lastActivityAt = Date.now();
    const { raw } = this._rawUpgradeRequest(req, base);

    const onFail = () => {
      try {
        socket.write('HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\nContent-Length: 0\r\n\r\n');
      } catch {
        /* ignore */
      }
      try {
        socket.destroy();
      } catch {
        /* ignore */
      }
      this._emit();
    };

    const upstream = base.secure
      ? tls.connect({ host: base.hostname, port: base.port, servername: base.hostname, rejectUnauthorized: false })
      : net.connect({ host: base.hostname, port: base.port });

    const pair = { client: socket, upstream, closed: false };
    this.upgradePairs.add(pair);
    this._emit();

    const closePair = () => {
      if (pair.closed) return;
      pair.closed = true;
      this.upgradePairs.delete(pair);
      try {
        socket.destroy();
      } catch {
        /* ignore */
      }
      try {
        upstream.destroy();
      } catch {
        /* ignore */
      }
      this._emit();
    };

    upstream.setNoDelay?.(true);
    socket.setNoDelay?.(true);

    let connected = false;
    upstream.once('connect', () => {
      connected = true;
      try {
        upstream.write(raw);
        if (head && head.length > 0) upstream.write(head);
        upstream.pipe(socket);
        socket.pipe(upstream);
      } catch {
        onFail();
        closePair();
      }
    });
    upstream.on('error', () => {
      if (!connected) onFail();
      closePair();
    });
    socket.on('error', () => closePair());
    socket.on('end', () => closePair());
    socket.on('close', () => closePair());
    upstream.on('end', () => closePair());
    upstream.on('close', () => closePair());
  }

  async _bindCandidate(hosts, port, allowPartial) {
    const bound = [];
    const warnings = [];
    for (const host of hosts) {
      const server = http.createServer(this._makeHandler());
      server.on('connection', (socket) => {
        this.connections.add(socket);
        socket.on('close', () => this.connections.delete(socket));
      });
      server.on('upgrade', (req, socket, head) => this._handleUpgrade(req, socket, head));
      try {
        await new Promise((resolve, reject) => {
          const onError = (err) => {
            server.removeListener('listening', onListening);
            reject(err);
          };
          const onListening = () => {
            server.removeListener('error', onError);
            resolve();
          };
          server.once('error', onError);
          server.once('listening', onListening);
          server.listen({ port, host, exclusive: true });
        });
        bound.push({ host, server });
      } catch (err) {
        warnings.push(`${host}:${port} 监听失败（${err.code || err.message}）`);
        try {
          server.close();
        } catch {
          /* ignore */
        }
        if (!allowPartial) {
          await Promise.all(bound.map((b) => new Promise((resolve) => b.server.close(() => resolve()))));
          return { ok: false, code: err.code || 'EUNKNOWN', message: err.message, warnings };
        }
      }
    }
    if (bound.length === 0) {
      return { ok: false, code: 'EADDRINUSE', message: `端口 ${port} 无法在任何网卡上监听`, warnings };
    }
    return { ok: true, bound, warnings };
  }

  async start() {
    if (this.running) return this.status();
    if (this._starting) return this._starting;
    this._starting = this._doStart().finally(() => {
      this._starting = null;
    });
    return this._starting;
  }

  async _doStart() {
    this.lastError = '';
    this.warnings = [];
    const base = this._target(); // throws if target invalid
    const generation = ++this._generation;
    const hosts = [...new Set(this.bindHosts.filter(Boolean))];
    const startPort = this.preferredPort;
    let chosen = null;
    const failures = [];

    for (let offset = 0; offset < this.portRange; offset += 1) {
      const port = startPort + offset;
      if (port > 65535) break;
      const attempt = await this._bindCandidate(hosts, port, false);
      if (generation !== this._generation) {
        if (attempt.ok) await this._closeBound(attempt.bound);
        return this.status();
      }
      if (attempt.ok) {
        chosen = attempt;
        break;
      }
      failures.push(attempt.message || String(attempt.code));
    }

    if (!chosen) {
      // Last resort: bind at least one host on the preferred port.
      const partial = await this._bindCandidate(hosts, startPort, true);
      if (partial.ok) chosen = partial;
    }

    if (!chosen) {
      this.running = false;
      this.lastError = `无法监听 ${startPort}-${startPort + this.portRange - 1} 端口：${failures.slice(-1)[0] || '全部被占用'}`;
      this._emit();
      return this.status();
    }

    this.servers = chosen.bound;
    this.warnings = chosen.warnings || [];
    this.port = Number(chosen.bound[0].server.address().port);
    this.running = true;
    this.startedAt = Date.now();
    this.lastActivityAt = Date.now();
    this.requestsTotal = 0;
    this.lastError = '';
    this.logger(`[kkgo-mobile-link] bridge listening on ${this.servers.map((s) => `${s.host}:${this.port}`).join(', ')} -> ${base.origin}`);
    this._emit();
    return this.status();
  }

  async _closeBound(bound, options = {}) {
    const graceMs = Number.isInteger(options.graceMs) ? options.graceMs : 1500;
    await Promise.all(
      bound.map(
        (b) =>
          new Promise((resolve) => {
            let settled = false;
            const done = () => {
              if (settled) return;
              settled = true;
              resolve();
            };
            const forceTimer = setTimeout(() => {
              try {
                b.server.closeAllConnections?.();
              } catch {
                /* ignore */
              }
            }, graceMs);
            forceTimer.unref?.();
            const waitTimer = setTimeout(done, 80);
            waitTimer.unref?.();
            try {
              b.server.closeIdleConnections?.();
              b.server.close(done);
            } catch {
              done();
            }
          }),
      ),
    );
  }

  async stop() {
    if (this._stopping) return this._stopping;
    this._stopping = this._doStop().finally(() => {
      this._stopping = null;
    });
    return this._stopping;
  }

  async _doStop() {
    this._generation += 1;
    const bound = this.servers;
    this.servers = [];
    this.running = false;
    this.port = null;
    for (const pair of [...this.upgradePairs]) {
      try {
        pair.client.destroy();
      } catch {
        /* ignore */
      }
      try {
        pair.upstream.destroy();
      } catch {
        /* ignore */
      }
    }
    this.upgradePairs.clear();
    // HTTP requests that are currently in flight (for example the config POST
    // that triggers this restart, served through this very bridge) are allowed
    // to finish on their existing keep-alive socket; only idle sockets are cut
    // immediately and stragglers are force-closed after the grace period.
    await this._closeBound(bound);
    this._emit();
    return this.status();
  }

  async restart() {
    await this.stop();
    return this.start();
  }
}

export { DEFAULT_PORT, PORT_SCAN_RANGE };
