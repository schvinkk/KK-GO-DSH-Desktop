/**
 * QR code helpers for KK Go Mobile Link.
 * Uses the vendored MIT-licensed qrcode-generator (Kazuhiko Arase) — see
 * THIRD_PARTY_NOTICES.md. Rendering is done as a compact single-path SVG so
 * the plugin UI can display it without any runtime network or image service.
 */
import qrcode from './vendor/qrcode.mjs';

export function makeQrSvg(text, options = {}) {
  const level = options.level || 'M';
  const margin = Number.isInteger(options.margin) ? options.margin : 4;
  const dark = options.dark || '#0f172a';
  const light = options.light || '#ffffff';
  const qr = qrcode(0, level);
  qr.addData(String(text));
  qr.make();
  const count = qr.getModuleCount();
  const size = count + margin * 2;
  let path = '';
  for (let row = 0; row < count; row += 1) {
    for (let col = 0; col < count; col += 1) {
      if (qr.isDark(row, col)) path += `M${col + margin} ${row + margin}h1v1h-1z`;
    }
  }
  return (
    `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${size} ${size}" ` +
    `shape-rendering="crispEdges" role="img" aria-label="QR code">` +
    `<rect width="${size}" height="${size}" fill="${light}"/>` +
    `<path d="${path}" fill="${dark}"/></svg>`
  );
}

export function makeQrDataUrl(text, options = {}) {
  const svg = makeQrSvg(text, options);
  return 'data:image/svg+xml;base64,' + Buffer.from(svg, 'utf8').toString('base64');
}
