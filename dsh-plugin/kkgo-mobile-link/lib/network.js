/**
 * Network interface discovery for KK Go Mobile Link.
 * Zero dependencies: uses Node's os.networkInterfaces() and classifies IPv4
 * addresses so the UI can recommend a reachable Wi-Fi / Ethernet / mesh VPN one.
 */
import os from 'node:os';

export function isIPv4(ip) {
  if (typeof ip !== 'string') return false;
  const parts = ip.split('.');
  if (parts.length !== 4) return false;
  for (const part of parts) {
    if (!/^\d{1,3}$/.test(part)) return false;
    const n = Number(part);
    if (n < 0 || n > 255) return false;
  }
  return true;
}

export function isLinkLocalIPv4(ip) {
  return typeof ip === 'string' && ip.startsWith('169.254.');
}

export function isCgnatIPv4(ip) {
  if (!isIPv4(ip)) return false;
  const p = ip.split('.').map(Number);
  return p[0] === 100 && p[1] >= 64 && p[1] <= 127;
}

export function isPrivateIPv4(ip) {
  if (!isIPv4(ip)) return false;
  const p = ip.split('.').map(Number);
  if (p[0] === 10) return true;
  if (p[0] === 192 && p[1] === 168) return true;
  if (p[0] === 172 && p[1] >= 16 && p[1] <= 31) return true;
  return false;
}

export function isLoopbackIPv4(ip) {
  return typeof ip === 'string' && ip.startsWith('127.');
}

/**
 * Classify a single interface record.
 * kind: 'lan' (RFC1918), 'overlay' (CGNAT 100.64/10, typically Tailscale/ZeroTier),
 *       'other' (public / unusual), 'loopback'
 */
export function classifyInterface(name, ip) {
  const rawName = String(name || '网络');
  let kind = 'other';
  if (isLoopbackIPv4(ip)) kind = 'loopback';
  else if (isCgnatIPv4(ip)) kind = 'overlay';
  else if (isPrivateIPv4(ip)) kind = 'lan';

  let label = rawName;
  let score = kind === 'lan' ? 100 : kind === 'overlay' ? 84 : kind === 'loopback' ? 10 : 40;

  const virtualRe = /(docker|veth|^br-|virbr|vmnet|vboxnet|virtualbox|wsl|hyper-v|vethernet|loopback)/i;
  const wifiRe = /(wi-?fi|wlan|无线|wireless)/i;
  const ethRe = /(ethernet|以太网|^eth\d|^en\d|^enp|^eno|^ens|^lan\d)/i;
  const meshRe = /(tailscale|zerotier|^zt|^utun|^wg\d|wireguard)/i;

  if (meshRe.test(rawName) || kind === 'overlay') {
    label = '组网 / 虚拟专网';
    score += 4;
  } else if (wifiRe.test(rawName)) {
    label = 'Wi-Fi 局域网';
    score += 12;
  } else if (ethRe.test(rawName)) {
    label = '有线局域网';
    score += 10;
  } else if (kind === 'lan') {
    label = '局域网';
  } else if (kind === 'other') {
    label = '其他网卡';
  }

  if (virtualRe.test(rawName) && !meshRe.test(rawName) && kind !== 'overlay') {
    if (kind === 'lan') label = '虚拟网卡';
    score -= 55;
  }

  return {
    ip,
    name: rawName,
    label,
    kind,
    kindLabel: kind === 'lan' ? '局域网' : kind === 'overlay' ? '组网' : kind === 'other' ? '其他' : '本机',
    score,
    private: kind === 'lan' || kind === 'overlay' || kind === 'loopback',
  };
}

/**
 * Collect candidate IPv4 interfaces from an os.networkInterfaces()-shaped map.
 * Public addresses are excluded unless allowPublic is true so installing the
 * plugin never exposes the bridge on a public NIC by accident. Loopback is
 * returned only when nothing else is available (local tests / single host).
 */
export function collectInterfacesDetailed(interfaces, options = {}) {
  const allowPublic = options.allowPublic === true;
  const out = [];
  const seen = new Set();
  for (const [name, list] of Object.entries(interfaces || {})) {
    if (!Array.isArray(list)) continue;
    for (const info of list) {
      if (!info || typeof info.address !== 'string') continue;
      const family = info.family === 4 || info.family === 'IPv4' || info.family === 'ipv4';
      if (!family) continue;
      const ip = info.address;
      if (info.internal || isLoopbackIPv4(ip)) continue;
      if (!isIPv4(ip) || isLinkLocalIPv4(ip)) continue;
      if (seen.has(ip)) continue;
      const cls = classifyInterface(name, ip);
      if (!allowPublic && cls.kind === 'other') continue;
      seen.add(ip);
      out.push(cls);
    }
  }
  out.sort((a, b) => b.score - a.score || a.ip.localeCompare(b.ip));
  if (out.length === 0) {
    out.push({
      ip: '127.0.0.1',
      name: 'Loopback',
      label: '本机回环',
      kind: 'loopback',
      kindLabel: '本机',
      score: 10,
      private: true,
    });
  }
  return out;
}

/** Collect candidate IPv4 interfaces from the current machine. */
export function collectInterfaces(options = {}) {
  return collectInterfacesDetailed(options.interfaces || os.networkInterfaces(), options);
}

/** Return a compact public view used by the status endpoint. */
export function publicInterfaceView(item) {
  return {
    ip: item.ip,
    name: item.name,
    label: item.label,
    kind: item.kind,
    kindLabel: item.kindLabel,
  };
}
