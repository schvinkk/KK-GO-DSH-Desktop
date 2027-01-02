/**
 * KK Go Mobile Link service: owns the bridge lifecycle, persisted settings,
 * DSH launch-token discovery, network refresh and owner-only JSON status.
 */
import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import crypto from 'node:crypto';
import { MobileBridge, DEFAULT_PORT } from './bridge.js';
import { classifyInterface, collectInterfaces } from './network.js';
import { makeQrSvg } from './qr.js';
import { entryUrls, resolveAuthToken, resolveWebOrigin, serviceOf, tokenDiagnostic, tokenFromUrl } from './compat.js';

const CONFIG_VERSION = 1;

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

function resolveDshHome() {
  if (process.env.DSH_HOME && process.env.DSH_HOME.trim()) return process.env.DSH_HOME.trim();
  return path.join(os.homedir(), '.dsh');
}

function defaultConfig() {
  return {
    version: CONFIG_VERSION,
    enabled: true,
    port: DEFAULT_PORT,
    allowPublic: false,
  };
}

function sanitizePort(value) {
  const n = typeof value === 'string' && value.trim() !== '' ? Number(value) : value;
  if (!Number.isInteger(n) || n < 1024 || n > 65535) {
    throw new Error('端口必须是 1024–65535 之间的整数');
  }
  return n;
}

function normalizeConfig(raw) {
  const base = defaultConfig();
  if (!raw || typeof raw !== 'object') return base;
  const out = { ...base };
  if (typeof raw.enabled === 'boolean') out.enabled = raw.enabled;
  if (Number.isInteger(raw.port) && raw.port >= 1024 && raw.port <= 65535) out.port = raw.port;
  if (typeof raw.allowPublic === 'boolean') out.allowPublic = raw.allowPublic;
  out.version = CONFIG_VERSION;
  return out;
}

export function buildConnectUrl(ip, port, token) {
  const host = String(ip).includes(':') && !String(ip).startsWith('[') ? `[${ip}]` : ip;
  const url = new URL(`http://${host}:${port}/`);
  if (token) url.searchParams.set('token', token);
  return url.href;
}

export class MobileLinkService {
  constructor(options = {}) {
    this.ctx = options.ctx;
    this.pluginVersion = options.pluginVersion || '0.0.0';
    this._interfacesProvider = options.interfacesProvider || ((allowPublic) => collectInterfaces({ allowPublic }));
    this.configPath = process.env.KKGO_MOBILE_LINK_CONFIG || path.join(resolveDshHome(), 'kkgo-mobile-link.json');
    this.config = this._readConfig();
    this.bridge = new MobileBridge({
      targetOrigin: '',
      port: this.config.port,
      bindHosts: ['127.0.0.1'],
      token: '',
      logger: options.logger || ((msg) => this._log(msg)),
      onChange: () => {
        this._dirty = true;
      },
    });
    this.target = null;
    this.targetError = '';
    this._lastTargetError = '';
    this._capturedAuth = null;
    this._routeMode = options.routeMode || 'connection.fetch';
    this.disposed = false;
    this._bootPromise = null;
    this._timers = new Set();
    this._queue = Promise.resolve();
    this._lastStartedAt = 0;
  }

  _log(msg) {
    try {
      if (this.ctx && typeof this.ctx.logger === 'function') this.ctx.logger(msg);
      else console.log(msg);
    } catch {
      /* logging must never fail the service */
    }
  }

  _readConfig() {
    const defaults = defaultConfig();
    try {
      const raw = fs.readFileSync(this.configPath, 'utf8');
      return normalizeConfig(JSON.parse(raw));
    } catch {
      return defaults;
    }
  }

  _writeConfig() {
    try {
      fs.mkdirSync(path.dirname(this.configPath), { recursive: true });
      const tmp = this.configPath + '.tmp-' + process.pid;
      fs.writeFileSync(tmp, JSON.stringify(this.config, null, 2) + '\n', 'utf8');
      fs.renameSync(tmp, this.configPath);
    } catch (err) {
      this._log(`[kkgo-mobile-link] 保存配置失败：${err.message}`);
    }
  }

  _enqueue(task) {
    const run = this._queue.then(task, task);
    this._queue = run.catch(() => {});
    return run;
  }

  _schedule(fn, ms) {
    const timer = setTimeout(() => {
      this._timers.delete(timer);
      if (!this.disposed) fn();
    }, ms);
    if (typeof timer.unref === 'function') timer.unref();
    this._timers.add(timer);
    return timer;
  }

  start() {
    if (this._bootPromise) return this._bootPromise;
    this._bootPromise = this._enqueue(() => this._boot());
    return this._bootPromise;
  }

  async _boot() {
    if (this.disposed) return;
    // The plugin row may be activated before the web server has bound its port.
    let target = null;
    for (let i = 0; i < 120 && !this.disposed; i += 1) {
      target = this._tryResolveTarget();
      if (target) break;
      await sleep(150);
    }
    if (this.disposed) return;
    if (!target) {
      this.targetError = this._lastTargetError || '等待 DSH Web 服务启动超时';
      return;
    }
    this.target = target;
    this.targetError = '';
    if (!this.config.enabled) return;
    await this._startBridge(target);
  }

  /**
   * Remember an authenticated URL observed from a real `webserver/entry-url`
   * emission. It is only a fallback for kernels where an on-demand emit does
   * not reach the Token listener.
   */
  observeEntryUrls(entries) {
    for (const url of entryUrls(entries)) {
      const token = tokenFromUrl(url);
      if (token) {
        this._capturedAuth = { token, source: 'webserver/entry-url (observed)' };
        return;
      }
    }
  }

  _tryResolveTarget() {
    try {
      this.targetError = '';
      this._lastTargetError = '';
      const webServer = serviceOf(this.ctx, 'webServer');
      const connection = serviceOf(this.ctx, 'connection');
      const origin = resolveWebOrigin(webServer);
      if (!origin) throw new Error('DSH Web 服务尚未就绪');
      const resolved = resolveAuthToken({ ctx: this.ctx, connection, webServer, origin });
      let token = resolved.token;
      let source = resolved.source;
      if (!token && this._capturedAuth) {
        token = this._capturedAuth.token;
        source = this._capturedAuth.source;
      }
      if (!token) throw new Error(tokenDiagnostic(resolved.errors));
      const u = new URL(origin);
      return {
        origin: u.origin,
        host: u.hostname.replace(/^\[|\]$/g, ''),
        port: Number(u.port || (u.protocol === 'https:' ? 443 : 80)),
        secure: u.protocol === 'https:',
        token,
        authSource: source,
      };
    } catch (err) {
      this._lastTargetError = err?.message || String(err);
      this.targetError = this._lastTargetError;
      return null;
    }
  }

  _detectedInterfaces() {
    return this._interfacesProvider(this.config.allowPublic);
  }

  async _startBridge(target) {
    const detected = this._detectedInterfaces();
    const hosts = detected.map((h) => h.ip);
    this.bridge.targetOrigin = target.origin;
    this.bridge.preferredPort = this.config.port;
    this.bridge.bindHosts = hosts.length ? hosts : ['127.0.0.1'];
    this.bridge.setToken(target.token);
    const result = await this.bridge.start();
    if (result.running) {
      this._lastStartedAt = result.startedAt || Date.now();
      this._log(`[kkgo-mobile-link] 已启动：${result.hosts.map((h) => `${h}:${result.port}`).join(', ')}`);
    } else if (result.lastError) {
      this._log(`[kkgo-mobile-link] 启动失败：${result.lastError}`);
    }
    return result;
  }

  async _stopBridge() {
    await this.bridge.stop();
  }

  async _refreshTargetToken() {
    const fresh = this._tryResolveTarget();
    if (fresh) {
      this.target = fresh;
      this.targetError = '';
      this.bridge.setToken(fresh.token);
      if (fresh.origin !== this.bridge.targetOrigin) {
        // DSH web server moved while plugin stayed loaded — restart against the new origin.
        this.bridge.targetOrigin = fresh.origin;
        if (this.config.enabled && this.bridge.running) await this.bridge.restart();
      }
    } else if (!this.target) {
      this.targetError = this._lastTargetError || '等待 DSH Web 服务启动';
    }
    return this.target;
  }

  _buildStatus() {
    const detected = this._detectedInterfaces().map((h) => ({
      ip: h.ip,
      name: h.name,
      label: h.label,
      kind: h.kind,
      kindLabel: h.kindLabel,
    }));
    const target = this.target || this._tryResolveTarget();
    if (target) {
      this.target = target;
      this.targetError = '';
      this.bridge.setToken(target.token);
    }
    const bridgeStatus = this.bridge.status();
    const byIp = new Map(detected.map((h) => [h.ip, h]));
    const hosts = [];
    if (bridgeStatus.running) {
      for (const ip of bridgeStatus.hosts) {
        const info = byIp.get(ip) || classifyInterface('网卡', ip);
        hosts.push({
          ip,
          name: info.name || '网卡',
          label: info.label || info.name || '网络',
          kind: info.kind || 'lan',
          kindLabel: info.kindLabel || '局域网',
          port: bridgeStatus.port,
          url: buildConnectUrl(ip, bridgeStatus.port, this.target?.token || ''),
          primary: false,
        });
      }
      // Keep the highest-ranked interface first (matches detected ordering).
      const rank = new Map(detected.map((h, i) => [h.ip, i]));
      hosts.sort((a, b) => (rank.get(a.ip) ?? 999) - (rank.get(b.ip) ?? 999));
      if (hosts.length > 0) hosts[0].primary = true;
    }
    const boundSet = new Set(bridgeStatus.hosts || []);
    const detectedSet = new Set(detected.map((h) => h.ip));
    const needsRefresh =
      bridgeStatus.running &&
      ([...detectedSet].some((ip) => !boundSet.has(ip)) || [...boundSet].some((ip) => !detectedSet.has(ip)));
    const primary = hosts.find((h) => h.primary) || null;
    const qrStamp = primary
      ? crypto.createHash('sha256').update(primary.url + '|' + bridgeStatus.port).digest('hex').slice(0, 12)
      : 'off';
    return {
      ok: true,
      pluginVersion: this.pluginVersion,
      enabled: this.config.enabled,
      running: bridgeStatus.running,
      starting: !bridgeStatus.running && this.config.enabled && !this.targetError && !bridgeStatus.lastError,
      port: bridgeStatus.port,
      preferredPort: this.config.port,
      hosts,
      networks: detected,
      primaryIp: primary ? primary.ip : null,
      clients: bridgeStatus.clients,
      activeRequests: bridgeStatus.activeRequests,
      requestsTotal: bridgeStatus.requestsTotal,
      startedAt: bridgeStatus.startedAt,
      lastActivityAt: bridgeStatus.lastActivityAt,
      lastError: bridgeStatus.lastError || this.targetError || '',
      warnings: bridgeStatus.warnings || [],
      needsRefresh,
      targetPort: this.target?.port || null,
      targetOrigin: this.target?.origin || null,
      compat: {
        mode: 'adaptive',
        route: this._routeMode,
        tokenSource: this.target?.authSource || '',
      },
      config: {
        enabled: this.config.enabled,
        port: this.config.port,
        allowPublic: this.config.allowPublic,
      },
      qrStamp,
      updatedAt: Date.now(),
    };
  }

  getStatus() {
    return this._buildStatus();
  }

  getQrSvg(hostIp) {
    const status = this._buildStatus();
    if (!status.running || !status.hosts.length) return null;
    let target = status.hosts.find((h) => h.ip === hostIp);
    if (!target) target = status.hosts.find((h) => h.primary) || status.hosts[0];
    if (!target || !target.url) return null;
    return makeQrSvg(target.url, { level: 'M', margin: 3 });
  }

  async updateConfig(patch) {
    return this._enqueue(async () => {
      if (this.disposed) throw new Error('插件已停止');
      const next = { ...this.config };
      let restartNeeded = false;
      if (patch && typeof patch === 'object') {
        if ('enabled' in patch) {
          if (typeof patch.enabled !== 'boolean') throw new Error('enabled 必须是布尔值');
          if (next.enabled !== patch.enabled) restartNeeded = true;
          next.enabled = patch.enabled;
        }
        if ('port' in patch) {
          const port = sanitizePort(patch.port);
          if (next.port !== port) restartNeeded = true;
          next.port = port;
        }
        if ('allowPublic' in patch) {
          if (typeof patch.allowPublic !== 'boolean') throw new Error('allowPublic 必须是布尔值');
          if (next.allowPublic !== patch.allowPublic) restartNeeded = true;
          next.allowPublic = patch.allowPublic;
        }
      }
      this.config = normalizeConfig(next);
      this._writeConfig();

      if (!restartNeeded) return this._buildStatus();
      const target = await this._refreshTargetToken();
      await this._stopBridge();
      if (this.config.enabled && target) {
        await this._startBridge(target);
      }
      return this._buildStatus();
    });
  }

  /** Re-detect network interfaces and bind to the current set (e.g. after Wi-Fi switch). */
  async refresh() {
    return this._enqueue(async () => {
      if (this.disposed) throw new Error('插件已停止');
      const target = await this._refreshTargetToken();
      if (!target) return this._buildStatus();
      await this._stopBridge();
      if (this.config.enabled) await this._startBridge(target);
      return this._buildStatus();
    });
  }

  /** Restart the bridge without changing persisted settings. */
  async restart() {
    return this.refresh();
  }

  dispose() {
    this.disposed = true;
    for (const timer of this._timers) clearTimeout(timer);
    this._timers.clear();
    return this._stopBridge().catch(() => {});
  }
}
