/**
 * KK Go Mobile Link — DeepSeek Harness host plugin entry.
 *
 * Exposes owner-only /api/kkgo-mobile/* routes for the sidebar panel and runs
 * a local LAN reverse proxy in front of this DSH instance so the KK Go Mobile
 * app can connect over Wi-Fi or a mesh VPN (Tailscale / ZeroTier) without
 * installing KK Go Desktop.
 *
 * Compatibility: only `webServer` is a hard dependency. `connection` is
 * resolved dynamically so kernels that rename or remove the Connection
 * service still activate this plugin; routes are registered through
 * `connection.fetch.register` when present and otherwise through the
 * WebServer route table. Token discovery lives in ./compat.js.
 */
import fs from 'node:fs';
import { MobileLinkService } from './service.js';
import { serviceOf } from './compat.js';

export const name = 'kkgo-mobile-link';
export const inject = ['webServer'];

const PACKAGE_JSON = new URL('../package.json', import.meta.url);

function readPluginVersion() {
  try {
    const pkg = JSON.parse(fs.readFileSync(PACKAGE_JSON, 'utf8'));
    return pkg.version || '0.0.0';
  } catch {
    return '0.0.0';
  }
}

function logLine(ctx, message) {
  try {
    if (typeof ctx.logger === 'function') ctx.logger(message);
    else if (ctx.logger && typeof ctx.logger.warn === 'function') ctx.logger.warn(message);
    else console.warn(message);
  } catch {
    console.warn(message);
  }
}

function json(data, init = {}) {
  return Response.json(data, {
    ...init,
    headers: {
      'cache-control': 'no-store',
      ...(init.headers || {}),
    },
  });
}

/**
 * Convert a Fetch-style handler into a Node http handler for the WebServer
 * route table fallback. Enforces the owner principal when the kernel passes
 * a PeerScope and the route admitted an authenticated non-owner peer.
 */
function nodeHandlerFor(fetchHandler, authorize) {
  return async function kkgoNodeRoute(req, res, peer) {
    try {
      const rejection = await authorize(req, peer);
      if (rejection) {
        res.writeHead(rejection, { 'content-type': 'text/plain; charset=utf-8', 'cache-control': 'no-store' });
        res.end(rejection === 403 ? 'forbidden' : 'unauthorized');
        return;
      }
      const method = (req.method || 'GET').toUpperCase();
      const headers = new Headers();
      for (const [key, value] of Object.entries(req.headers || {})) {
        if (value === undefined) continue;
        if (key === 'connection' || key === 'transfer-encoding' || key === 'content-length' || key === 'keep-alive') continue;
        if (Array.isArray(value)) {
          for (const item of value) headers.append(key, item);
        } else {
          headers.set(key, String(value));
        }
      }
      let body;
      if (method !== 'GET' && method !== 'HEAD') {
        const chunks = [];
        let total = 0;
        for await (const chunk of req) {
          const buf = Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk);
          total += buf.length;
          if (total > 1024 * 1024) {
            res.writeHead(413, { 'content-type': 'text/plain; charset=utf-8' });
            res.end('payload too large');
            return;
          }
          chunks.push(buf);
        }
        if (chunks.length) body = Buffer.concat(chunks);
      }
      const host = req.headers?.host || '127.0.0.1';
      const request = new Request(`http://${host}${req.url || '/'}`, { method, headers, body });
      const response = await fetchHandler(request);
      const outHeaders = {};
      response.headers.forEach((value, key) => {
        if (key !== 'set-cookie') outHeaders[key] = value;
      });
      res.writeHead(response.status, outHeaders);
      if (method === 'HEAD') {
        res.end();
        return;
      }
      const buffer = Buffer.from(await response.arrayBuffer());
      res.end(buffer);
    } catch (err) {
      if (!res.headersSent) {
        res.writeHead(500, { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' });
      }
      res.end(JSON.stringify({ ok: false, error: err?.message || '内部错误' }));
    }
  };
}

function buildRoutes(service) {
  return [
    {
      path: '/api/kkgo-mobile/status',
      methods: ['GET'],
      fetch: () => Promise.resolve(json(service.getStatus())),
    },
    {
      path: '/api/kkgo-mobile/qr.svg',
      methods: ['GET'],
      fetch: (request) => {
        try {
          const url = new URL(request.url);
          const svg = service.getQrSvg(url.searchParams.get('host') || '');
          if (!svg) {
            return Promise.resolve(
              new Response('QR code is available only while the bridge is running.', {
                status: 404,
                headers: { 'content-type': 'text/plain; charset=utf-8', 'cache-control': 'no-store' },
              }),
            );
          }
          return Promise.resolve(
            new Response(svg, {
              status: 200,
              headers: {
                'content-type': 'image/svg+xml; charset=utf-8',
                'cache-control': 'no-store',
              },
            }),
          );
        } catch (err) {
          return Promise.resolve(json({ ok: false, error: err?.message || '无法生成二维码' }, { status: 500 }));
        }
      },
    },
    {
      path: '/api/kkgo-mobile/config',
      methods: ['POST'],
      fetch: async (request) => {
        try {
          let body;
          try {
            body = await request.json();
          } catch {
            return json({ ok: false, error: '请求体必须是 JSON' }, { status: 400 });
          }
          if (!body || typeof body !== 'object' || Array.isArray(body)) {
            return json({ ok: false, error: '请求体必须是 JSON 对象' }, { status: 400 });
          }
          const status = await service.updateConfig(body);
          return json(status);
        } catch (err) {
          return json({ ok: false, error: err?.message || '更新配置失败' }, { status: 400 });
        }
      },
    },
    {
      path: '/api/kkgo-mobile/refresh',
      methods: ['POST'],
      fetch: async () => {
        try {
          return json(await service.refresh());
        } catch (err) {
          return json({ ok: false, error: err?.message || '刷新网络失败' }, { status: 500 });
        }
      },
    },
    {
      path: '/api/kkgo-mobile/restart',
      methods: ['POST'],
      fetch: async () => {
        try {
          return json(await service.restart());
        } catch (err) {
          return json({ ok: false, error: err?.message || '重启桥接失败' }, { status: 500 });
        }
      },
    },
  ];
}

export function apply(ctx) {
  const service = new MobileLinkService({
    ctx,
    pluginVersion: readPluginVersion(),
  });
  const routes = buildRoutes(service);

  // Capture signed URLs whenever the kernel advertises them (DSH 0.3+ Token
  // plugin listens to the same public event). This is a fallback for kernels
  // where on-demand emit does not run listeners synchronously.
  try {
    ctx.on('webserver/entry-url', (_baseUrl, entries) => {
      service.observeEntryUrls(entries);
    });
  } catch {
    /* older kernels have no such event */
  }

  ctx.effect(() => {
    service.start().catch((err) => {
      logLine(ctx, '[kkgo-mobile-link] 初始化失败：' + (err?.message || err));
    });
    return () => service.dispose();
  }, 'kkgo-mobile-link: bridge lifecycle');

  let routeRegistered = false;
  let fallbackRegistered = false;

  const registerFetchRoutes = (scope, connection) => {
    if (!connection || !connection.fetch || typeof connection.fetch.register !== 'function') return false;
    try {
      for (const route of routes) {
        scope.effect(
          () =>
            connection.fetch.register({
              path: route.path,
              methods: route.methods,
              requestBody: 'buffered',
              fetch: route.fetch,
            }),
          `kkgo-mobile-link: ${route.path}`,
        );
      }
      routeRegistered = true;
      service._routeMode = 'connection.fetch';
      return true;
    } catch (err) {
      logLine(ctx, '[kkgo-mobile-link] connection.fetch 路由注册失败，回退到 WebServer：' + (err?.message || err));
      return false;
    }
  };

  const authorizeFallback = async (req, peer) => {
    const liveConnection = serviceOf(ctx, 'connection');
    if (liveConnection && typeof liveConnection.requestRejection === 'function') {
      try {
        const result = liveConnection.requestRejection({ headers: req.headers || {} });
        if (result === 401 || result === 403) return result;
        return 0;
      } catch {
        return 401;
      }
    }
    // DSH 0.3+ performs admission in WebServer (`auth: 'required'`) and passes
    // the admitted Peer as the trailing handler argument. Only an owner Peer
    // may use the management routes; missing or non-owner principals are rejected.
    const principal = peer && peer.principal;
    if (principal && principal.kind === 'owner') return 0;
    if (principal && principal.kind) return 403;
    return 401;
  };

  const registerWebRoutes = (scope) => {
    if (fallbackRegistered || routeRegistered) return false;
    const webServer = serviceOf(scope, 'webServer');
    if (!webServer || typeof webServer.register !== 'function') return false;
    try {
      for (const route of routes) {
        scope.effect(() => {
          const handler = nodeHandlerFor(route.fetch, authorizeFallback);
          let dispose;
          try {
            dispose = webServer.register({ kind: 'exact', path: route.path, auth: 'required', handler });
          } catch (shapeError) {
            // Older WebServer route shape: { path, handler }.
            dispose = webServer.register({ path: route.path, handler });
          }
          return typeof dispose === 'function' ? dispose : () => {};
        }, `kkgo-mobile-link: web ${route.path}`);
      }
      fallbackRegistered = true;
      routeRegistered = true;
      service._routeMode = 'webServer.register';
      return true;
    } catch (err) {
      logLine(ctx, '[kkgo-mobile-link] WebServer 路由回退也失败：' + (err?.message || err));
      return false;
    }
  };

  const connection = serviceOf(ctx, 'connection');
  if (!registerFetchRoutes(ctx, connection)) {
    let injected = false;
    if (typeof ctx.inject === 'function') {
      try {
        ctx.inject(['connection'], (childCtx) => {
          if (fallbackRegistered) return;
          const childConnection = serviceOf(childCtx, 'connection');
          injected = registerFetchRoutes(childCtx, childConnection) || injected;
        });
      } catch (err) {
        logLine(ctx, '[kkgo-mobile-link] 等待 connection 服务失败：' + (err?.message || err));
      }
    }
    // A future kernel may no longer provide `connection` at all. Give it a
    // short grace period to appear, then fall back to the WebServer router.
    ctx.effect(() => {
      const timer = setTimeout(() => {
        if (!routeRegistered && !injected) registerWebRoutes(ctx);
      }, 2500);
      if (typeof timer.unref === 'function') timer.unref();
      return () => clearTimeout(timer);
    }, 'kkgo-mobile-link: route fallback');
  }
}
