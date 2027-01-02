#!/usr/bin/env node
/**
 * End-to-end verification for the kkgo-mobile-link DSH plugin.
 *
 * Two modes:
 *   1) Existing DSH web instance (already started with the plugin installed):
 *        node scripts/verify_dsh_mobile_link.mjs --url "http://127.0.0.1:39082/?token=..."
 *   2) Spawn a fresh DSH web host (cold start can take 1-3 minutes):
 *        node scripts/verify_dsh_mobile_link.mjs --dsh-bin <path-to-dsh/lib/bin.js> \
 *             --dsh-home <DSH_HOME> --port 39082
 *
 * It drives the exact path a phone uses: opens the tokenized bridge URL, takes
 * the auth cookie, loads the DSH page through the LAN bridge, and calls the
 * owner-only plugin status / QR endpoints through the same bridge.
 */
import { spawn } from 'node:child_process';
import process from 'node:process';

function parseArgs(argv) {
  const out = {};
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (!a.startsWith('--')) continue;
    const key = a.slice(2);
    const next = argv[i + 1];
    if (next && !next.startsWith('--')) {
      out[key] = next;
      i++;
    } else {
      out[key] = true;
    }
  }
  return out;
}

function fail(message) {
  console.error('FAIL: ' + message);
  process.exitCode = 1;
}

function check(condition, message) {
  if (!condition) throw new Error(message);
}

function cookieHeaderFrom(res) {
  const list = typeof res.headers.getSetCookie === 'function' ? res.headers.getSetCookie() : [];
  const single = res.headers.get('set-cookie');
  const all = list.length ? list : single ? [single] : [];
  return all.map((c) => c.split(';')[0].trim()).filter(Boolean).join('; ');
}

async function fetchWithTimeout(url, init = {}, ms = 15000) {
  const ctl = new AbortController();
  const timer = setTimeout(() => ctl.abort(), ms);
  try {
    return await fetch(url, { ...init, signal: ctl.signal });
  } finally {
    clearTimeout(timer);
  }
}

function waitForDshUrl(child, timeoutMs) {
  return new Promise((resolve, reject) => {
    let buffer = '';
    const timer = setTimeout(() => reject(new Error(`DSH web did not print its URL within ${Math.round(timeoutMs / 1000)}s`)), timeoutMs);
    const onData = (chunk) => {
      buffer += chunk.toString();
      const m = buffer.match(/dsh web:\s*(https?:\/\/\S+)/);
      if (m) {
        clearTimeout(timer);
        resolve(m[1]);
      }
    };
    child.stdout?.on('data', onData);
    child.stderr?.on('data', onData);
    child.once('exit', (code) => {
      clearTimeout(timer);
      reject(new Error(`DSH web exited before startup (code ${code})\n${buffer.slice(-1500)}`));
    });
  });
}

async function runChecks(dshUrl) {
  const u = new URL(dshUrl);
  const token = u.searchParams.get('token') || '';
  check(token, 'DSH URL 里没有 token 参数');
  const dshOrigin = u.origin;

  // 1) Discover the bridge through DSH's own authenticated connection first.
  const dshTokenized = await fetchWithTimeout(`${dshOrigin}/?token=${encodeURIComponent(token)}`, { redirect: 'manual' });
  check([301, 302, 303, 307, 308].includes(dshTokenized.status), `DSH token 入口应 30x 跳转，实际 ${dshTokenized.status}`);
  const dshCookie = cookieHeaderFrom(dshTokenized);
  check(dshCookie.includes('dsh-auth'), 'DSH token 入口没有返回 dsh-auth Cookie');

  const statusRes = await fetchWithTimeout(`${dshOrigin}/api/kkgo-mobile/status`, { headers: { cookie: dshCookie } });
  check(statusRes.ok, `插件状态接口 HTTP ${statusRes.status}`);
  const status = await statusRes.json();
  check(status.ok === true, '插件状态接口 ok !== true');
  check(status.pluginVersion, '插件状态缺少 pluginVersion');
  check(status.running === true, `桥接未运行：${status.lastError || 'unknown'}`);
  check(Array.isArray(status.hosts) && status.hosts.length > 0, '桥接没有任何监听地址');
  check(status.targetOrigin === dshOrigin, `桥接目标 ${status.targetOrigin} 与 DSH ${dshOrigin} 不一致`);

  const host = status.hosts.find((h) => h.primary) || status.hosts[0];
  const bridgeOrigin = new URL(host.url).origin;
  console.log(`bridge ready: ${bridgeOrigin} -> ${status.targetOrigin} (${status.hosts.length} host(s), plugin v${status.pluginVersion})`);

  // 2) Same path as the phone: open the tokenized bridge URL and capture the cookie it sets.
  const bridgeTokenized = await fetchWithTimeout(host.url, { redirect: 'manual' });
  check([301, 302, 303, 307, 308].includes(bridgeTokenized.status), `经桥接的 token 入口应 30x 跳转，实际 ${bridgeTokenized.status}`);
  const bridgeCookie = cookieHeaderFrom(bridgeTokenized);
  check(bridgeCookie.includes('dsh-auth'), '经桥接登录没有返回 dsh-auth Cookie');

  // 3) The DSH web app HTML is served through the bridge with that cookie.
  const page = await fetchWithTimeout(`${bridgeOrigin}/`, { headers: { cookie: bridgeCookie }, redirect: 'manual' });
  check(page.status === 200, `经桥接打开首页 HTTP ${page.status}`);
  check((page.headers.get('content-type') || '').includes('text/html'), '经桥接首页不是 HTML');
  const html = await page.text();
  check(html.includes('<!doctype html>') || html.includes('<!DOCTYPE html>'), '经桥接首页缺少 HTML 文档');
  check(html.includes('__ModuleLoader__'), '经桥接首页缺少 DSH 客户端模块加载器');

  // 4) Plugin APIs through the bridge, with the bridge-issued cookie.
  const bridgeStatusRes = await fetchWithTimeout(`${bridgeOrigin}/api/kkgo-mobile/status`, { headers: { cookie: bridgeCookie } });
  check(bridgeStatusRes.ok, `经桥接访问插件状态 HTTP ${bridgeStatusRes.status}`);
  const bridgeStatus = await bridgeStatusRes.json();
  check(bridgeStatus.ok === true && bridgeStatus.running === true, '经桥接读取的状态不是运行中');
  check(bridgeStatus.port === status.port, '经桥接读取的端口与直连不一致');

  const qr = await fetchWithTimeout(`${bridgeOrigin}/api/kkgo-mobile/qr.svg?host=${encodeURIComponent(host.ip)}`, { headers: { cookie: bridgeCookie } });
  check(qr.status === 200, `二维码接口 HTTP ${qr.status}`);
  check((qr.headers.get('content-type') || '').includes('image/svg+xml'), '二维码接口 Content-Type 不是 SVG');
  const svg = await qr.text();
  check(svg.startsWith('<svg') && svg.includes('<path'), '二维码 SVG 内容无效');

  // 5) Owner-only guard: no cookie means no status leak.
  const anon = await fetchWithTimeout(`${bridgeOrigin}/api/kkgo-mobile/status`, { redirect: 'manual' });
  check([401, 403].includes(anon.status), `匿名访问插件状态应被拒绝，实际 ${anon.status}`);

  console.log(JSON.stringify({
    ok: true,
    pluginVersion: status.pluginVersion,
    port: status.port,
    hosts: status.hosts.map((h) => ({ ip: h.ip, kind: h.kind, label: h.label })),
    pageBytes: html.length,
    qrBytes: svg.length,
    checks: ['dsh-auth', 'bridge-proxy', 'plugin-status', 'qr-svg', 'owner-only-guard'],
  }, null, 2));
}

const args = parseArgs(process.argv.slice(2));
let child = null;
try {
  let dshUrl = args.url;
  if (!dshUrl) {
    if (!args['dsh-bin']) {
      fail('缺少 --url <已运行的 DSH Web 地址> 或 --dsh-bin <dsh/lib/bin.js 路径>');
      process.exit(1);
    }
    const port = String(args.port || 39082);
    const cwd = args['dsh-cwd'] || process.cwd();
    const env = {
      ...process.env,
      ...(args['dsh-home'] ? { DSH_HOME: args['dsh-home'] } : {}),
      PATH: `${process.execPath.replace(/[\\/][^\\/]+$/, '')}${process.platform === 'win32' ? ';' : ':'}${process.env.PATH || ''}`,
    };
    const cliArgs = [args['dsh-bin'], 'web', '--no-open', '--host', '127.0.0.1', '--port', port];
    console.log('spawning DSH web:', process.execPath, cliArgs.join(' '));
    child = spawn(process.execPath, cliArgs, { cwd, env, stdio: ['ignore', 'pipe', 'pipe'] });
    dshUrl = await waitForDshUrl(child, Number(args['timeout'] || 240000));
    console.log('DSH web ready');
  }
  await runChecks(dshUrl);
  console.log('PASS: kkgo-mobile-link end-to-end verification');
} catch (err) {
  fail(err?.message || String(err));
} finally {
  if (child) {
    try { child.kill('SIGTERM'); } catch { /* ignore */ }
  }
}
