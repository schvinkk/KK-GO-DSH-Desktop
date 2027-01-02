/**
 * Runtime compatibility helpers for DeepSeek Harness (DSH) kernel changes.
 *
 * The plugin deliberately avoids a hard `engines.dsh` ceiling: DSH is a fast
 * moving Cordis composition and its auth/token plumbing has already moved once
 * (0.2.x exposed `connection.authenticatedUrl()`, 0.3+ publishes the signed
 * entry URL through the public `webserver/entry-url` event). These helpers
 * probe the live kernel for the capabilities it has instead of binding to one
 * exact version, so a newer kernel keeps working without republishing.
 */

/** Read a Cordis service without assuming the service exists yet. */
export function serviceOf(ctx, name) {
  if (!ctx) return undefined;
  try {
    if (typeof ctx.get === 'function') {
      const value = ctx.get(name);
      if (value !== undefined && value !== null) return value;
    }
  } catch {
    /* service getters may throw while the service is not ready */
  }
  try {
    const value = ctx[name];
    return value === undefined ? undefined : value;
  } catch {
    return undefined;
  }
}

function normalizeOrigin(value) {
  if (typeof value !== 'string' || !value.trim()) return '';
  try {
    const url = new URL(value.trim());
    if (url.protocol !== 'http:' && url.protocol !== 'https:') return '';
    return url.origin;
  } catch {
    return '';
  }
}

/**
 * Resolve the local WebServer origin across DSH versions.
 * - 0.2.x .. 0.4.x: `webServer.getOrigin()`
 * - fallback: `webServer.origin` / `protocol` + `host` + `port`
 */
export function resolveWebOrigin(webServer) {
  if (!webServer) throw new Error('DSH Web 服务尚未就绪');
  const errors = [];
  if (typeof webServer.getOrigin === 'function') {
    try {
      const origin = normalizeOrigin(webServer.getOrigin());
      if (origin) return origin;
    } catch (err) {
      errors.push(String(err?.message || err));
    }
  }
  for (const key of ['origin', 'url', 'baseUrl']) {
    const origin = normalizeOrigin(webServer[key]);
    if (origin) return origin;
  }
  let protocol = '';
  try {
    protocol = typeof webServer.protocol === 'string' ? webServer.protocol : '';
  } catch {
    protocol = '';
  }
  if (protocol && !protocol.endsWith(':')) protocol += ':';
  if (protocol !== 'http:' && protocol !== 'https:') protocol = 'http:';
  let host = '';
  try {
    host = webServer.host || webServer.hostname || '';
  } catch {
    host = '';
  }
  if (!host && webServer.config && typeof webServer.config === 'object') host = webServer.config.host || '';
  if (typeof host !== 'string' || !host.trim()) host = '127.0.0.1';
  host = host.trim();
  if (host.includes(':') && !host.startsWith('[')) host = `[${host}]`;
  let port = null;
  try {
    port = webServer.port ?? (webServer.config && webServer.config.port);
  } catch {
    port = null;
  }
  if (!Number.isInteger(port) || port <= 0) {
    throw new Error('DSH Web 服务尚未就绪' + (errors.length ? '：' + errors.join('；') : ''));
  }
  return normalizeOrigin(`${protocol}//${host}:${port}`);
}

/** Extract the launch token from a DSH entry URL. */
export function tokenFromUrl(value) {
  if (typeof value !== 'string' || !value.trim()) return '';
  try {
    const url = new URL(value.trim());
    const token = url.searchParams.get('token');
    if (token) return token;
    // A few 0.2.x builds used a single unnamed launch token query parameter.
    const values = [...url.searchParams.values()].filter(Boolean);
    return values.length === 1 ? values[0] : '';
  } catch {
    return '';
  }
}

/** Normalize the `webserver/entry-url` entry list into candidate URLs. */
export function entryUrls(entries) {
  if (!Array.isArray(entries)) return [];
  const out = [];
  for (const entry of entries) {
    if (typeof entry === 'string') out.push(entry);
    else if (entry && typeof entry.url === 'string') out.push(entry.url);
  }
  return out;
}

/**
 * Ask the kernel for its authenticated entry URLs via the public
 * `webserver/entry-url` event. Cordis changed the emit signature in 0.4
 * (`emit(thisArg, event, ...args)`), so both calling conventions are tried.
 */
export function collectEntryUrls(ctx, webServer, baseUrl) {
  const entries = [];
  const errors = [];
  if (!ctx || typeof ctx.emit !== 'function') return { entries, errors };
  try {
    ctx.emit(webServer, 'webserver/entry-url', baseUrl, entries);
  } catch (err) {
    errors.push(String(err?.message || err));
  }
  if (entries.length === 0) {
    try {
      ctx.emit('webserver/entry-url', baseUrl, entries);
    } catch (err) {
      errors.push(String(err?.message || err));
    }
  }
  return { entries: entryUrls(entries), errors };
}

function pickEntryToken(urls) {
  for (const url of urls) {
    const token = tokenFromUrl(url);
    if (token) return { token, url };
  }
  return null;
}

/**
 * Resolve the current DSH launch token using whatever capability this kernel
 * exposes. Returns `{ token, source, errors }`; an empty token means every
 * known mechanism failed and the caller should report the diagnostic.
 */
export function resolveAuthToken({ ctx, connection, webServer, origin }) {
  const errors = [];
  const base = origin.replace(/\/+$/, '') + '/';

  // DSH 0.2.x: Connection owned BrowserAuth and exposed the signed URL.
  if (connection && typeof connection.authenticatedUrl === 'function') {
    try {
      const url = connection.authenticatedUrl(base);
      const token = tokenFromUrl(url);
      if (token) return { token, source: 'connection.authenticatedUrl', errors };
    } catch (err) {
      errors.push('connection.authenticatedUrl: ' + String(err?.message || err));
    }
  }

  // DSH 0.3+: Token plugin contributes the signed URL to this public event.
  const emitted = collectEntryUrls(ctx, webServer, base);
  const fromEvent = pickEntryToken(emitted.entries);
  if (fromEvent) {
    return { token: fromEvent.token, source: 'webserver/entry-url', errors: [...errors, ...emitted.errors] };
  }
  for (const message of emitted.errors) errors.push('webserver/entry-url: ' + message);

  // DSH 0.4+ exposes RemoteConnection.loginUrl() to owner invocations. It is
  // optional here because a direct host plugin call may not carry an owner
  // invocation, but if a build permits it we can reuse the result.
  const remote = serviceOf(ctx, 'remoteConnection');
  if (remote && typeof remote.loginUrl === 'function') {
    try {
      const token = tokenFromUrl(remote.loginUrl());
      if (token) return { token, source: 'remoteConnection.loginUrl', errors };
    } catch (err) {
      errors.push('remoteConnection.loginUrl: ' + String(err?.message || err));
    }
  }

  return { token: '', source: '', errors };
}

/** Human-readable diagnostic for the rare case every token source failed. */
export function tokenDiagnostic(errors) {
  const detail = Array.isArray(errors) && errors.length ? '（' + errors.slice(0, 3).join('；') + '）' : '';
  return (
    '无法从当前 DSH 获取访问 token：已自动尝试 connection.authenticatedUrl、webserver/entry-url、remoteConnection.loginUrl 三种接口' +
    detail +
    '。请确认 DSH 已启动并已安装官方 Web 登录插件（host-authentication-token）。'
  );
}
