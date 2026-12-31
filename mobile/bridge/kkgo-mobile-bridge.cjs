#!/usr/bin/env node
// KK Go 手机访问桥：只监听局域网，把请求转发给本机 KK Go 的 DSH 服务（127.0.0.1:target）。
// 作用：让手机 App 不需要改 DSH 监听地址就能连上电脑端 KK Go（含 WebSocket 事件流）。
// 用法：node kkgo-mobile-bridge.cjs <listenPort> <targetPort> [bindHost]
'use strict';

const http = require('node:http');
const net = require('node:net');

const listenPort = parseInt(process.argv[2] || '18633', 10);
const targetPort = parseInt(process.argv[3] || '18632', 10);
const bindArg = (process.argv[4] || '127.0.0.1').trim();
const bindHost = (net.isIP(bindArg) || bindArg === 'localhost') ? bindArg : '127.0.0.1';
const targetHost = '127.0.0.1';
const upstreamAuthority = `${targetHost}:${targetPort}`;

function rewriteHeaderValue(name, value) {
    const lower = String(name).toLowerCase();
    if (lower === 'host') return upstreamAuthority;
    if (lower === 'origin' || lower === 'referer') {
        try {
            const u = new URL(String(value));
            u.host = upstreamAuthority;
            return u.toString();
        } catch {
            return value;
        }
    }
    return value;
}

function rewriteHeaders(headers) {
    const out = {};
    for (const [k, v] of Object.entries(headers)) {
        if (v === undefined) continue;
        out[k] = rewriteHeaderValue(k, v);
    }
    return out;
}

const server = http.createServer((req, res) => {
    const headers = rewriteHeaders(req.headers);
    const up = http.request({
        host: targetHost,
        port: targetPort,
        method: req.method,
        path: req.url,
        headers,
    }, (upRes) => {
        const outHeaders = { ...upRes.headers };
        if (outHeaders.location) {
            const publicHost = req.headers.host || '';
            outHeaders.location = String(outHeaders.location).split(`http://${upstreamAuthority}`).join(`http://${publicHost}`);
        }
        try {
            res.writeHead(upRes.statusCode || 502, upRes.statusMessage, outHeaders);
        } catch {
            res.writeHead(upRes.statusCode || 502);
        }
        upRes.pipe(res);
    });
    up.on('error', () => {
        try {
            res.writeHead(502, { 'content-type': 'text/plain; charset=utf-8' });
            res.end('KK Go 手机访问桥：电脑端服务暂不可达');
        } catch { /* ignore */ }
    });
    req.on('aborted', () => up.destroy());
    req.pipe(up);
});

server.on('upgrade', (req, socket, head) => {
    let raw = `${req.method} ${req.url} HTTP/1.1\r\n`;
    const pairs = req.rawHeaders || [];
    for (let i = 0; i + 1 < pairs.length; i += 2) {
        const k = pairs[i];
        const v = rewriteHeaderValue(k, pairs[i + 1]);
        raw += `${k}: ${v}\r\n`;
    }
    raw += '\r\n';
    const up = net.connect(targetPort, targetHost, () => {
        up.write(raw);
        if (head && head.length) up.write(head);
        up.pipe(socket);
        socket.pipe(up);
    });
    up.on('error', () => socket.destroy());
    socket.on('error', () => up.destroy());
});

server.on('error', (err) => {
    console.error('BRIDGE_ERROR ' + (err && err.message ? err.message : err));
    process.exit(2);
});

server.listen(listenPort, bindHost, () => {
    console.log('READY ' + bindHost + ':' + listenPort);
});