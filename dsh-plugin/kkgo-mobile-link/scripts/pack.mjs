#!/usr/bin/env node
/**
 * Pack kkgo-dsh-mobile-link into <repo>/dist/ and print its size + SHA-256
 * (used for GitHub Release assets). Set KKGO_PACK_OUT to override the folder.
 */
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const pkg = JSON.parse(fs.readFileSync(path.join(root, 'package.json'), 'utf8'));
const outDir = process.env.KKGO_PACK_OUT || path.join(root, 'dist');
fs.mkdirSync(outDir, { recursive: true });

const npmCommand = process.platform === 'win32' ? 'npm.cmd' : 'npm';
const args = ['pack', '--silent', '--pack-destination', outDir];
let name;
if (process.platform === 'win32') {
  name = execFileSync('cmd.exe', ['/d', '/s', '/c', 'npm', ...args], {
    cwd: root,
    encoding: 'utf8',
  }).trim().split(/\r?\n/).pop();
} else {
  name = execFileSync(npmCommand, args, { cwd: root, encoding: 'utf8' }).trim().split(/\r?\n/).pop();
}

const outPath = path.join(outDir, name);
if (!fs.existsSync(outPath)) {
  throw new Error('npm pack did not produce ' + outPath);
}
const buf = fs.readFileSync(outPath);
const sha = crypto.createHash('sha256').update(buf).digest('hex');
fs.writeFileSync(outPath + '.sha256', `${sha}  ${name}\n`, 'utf8');
console.log(`packed: ${outPath}`);
console.log(`size:   ${buf.length} bytes`);
console.log(`sha256: ${sha}`);
