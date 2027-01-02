/**
 * KK Go Mobile Link — DeepSeek Harness host plugin entry.
 *
 * Exposes owner-only /api/kkgo-mobile/* routes for the sidebar panel and runs
 * a local LAN reverse proxy in front of this DSH instance so the KK Go Mobile
 * app can connect over Wi-Fi or a mesh VPN (Tailscale / ZeroTier) without
 * installing KK Go Desktop.
 */
import fs from 'node:fs';
import { MobileLinkService } from './service.js';

export const name = 'kkgo-mobile-link';
export const inject = ['webServer', 'connection'];

const PACKAGE_JSON = new URL('../package.json', import.meta.url);

function readPluginVersion() {
  try {
    const pkg = JSON.parse(fs.readFileSync(PACKAGE_JSON, 'utf8'));
    return pkg.version || '0.0.0';
  } catch {
    return '0.0.0';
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

export function apply(ctx) {
  const service = new MobileLinkService({
    ctx,
    pluginVersion: readPluginVersion(),
  });

  ctx.effect(() => {
    service.start().catch((err) => {
      const message = '[kkgo-mobile-link] 初始化失败：' + (err?.message || err);
      try {
        if (typeof ctx.logger === 'function') ctx.logger(message);
        else if (ctx.logger && typeof ctx.logger.warn === 'function') ctx.logger.warn(message);
        else console.warn(message);
      } catch {
        console.warn(message);
      }
    });
    return () => service.dispose();
  }, 'kkgo-mobile-link: bridge lifecycle');

  const register = (route, label) =>
    ctx.effect(() => ctx.connection.fetch.register(route), `kkgo-mobile-link: ${label}`);

  register(
    {
      path: '/api/kkgo-mobile/status',
      methods: ['GET'],
      requestBody: 'buffered',
      fetch: () => Promise.resolve(json(service.getStatus())),
    },
    '/api/kkgo-mobile/status',
  );

  register(
    {
      path: '/api/kkgo-mobile/qr.svg',
      methods: ['GET'],
      requestBody: 'buffered',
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
          return Promise.resolve(
            json({ ok: false, error: err?.message || '无法生成二维码' }, { status: 500 }),
          );
        }
      },
    },
    '/api/kkgo-mobile/qr.svg',
  );

  register(
    {
      path: '/api/kkgo-mobile/config',
      methods: ['POST'],
      requestBody: 'buffered',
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
    '/api/kkgo-mobile/config',
  );

  register(
    {
      path: '/api/kkgo-mobile/refresh',
      methods: ['POST'],
      requestBody: 'buffered',
      fetch: async () => {
        try {
          return json(await service.refresh());
        } catch (err) {
          return json({ ok: false, error: err?.message || '刷新网络失败' }, { status: 500 });
        }
      },
    },
    '/api/kkgo-mobile/refresh',
  );

  register(
    {
      path: '/api/kkgo-mobile/restart',
      methods: ['POST'],
      requestBody: 'buffered',
      fetch: async () => {
        try {
          return json(await service.restart());
        } catch (err) {
          return json({ ok: false, error: err?.message || '重启桥接失败' }, { status: 500 });
        }
      },
    },
    '/api/kkgo-mobile/restart',
  );
}
