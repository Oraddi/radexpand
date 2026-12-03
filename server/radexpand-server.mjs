#!/usr/bin/env node
// RadExpand sync server — a minimal, dependency-free reference server (Node.js 18+).
// RadExpand eşitleme sunucusu — bağımlılıksız, küçük örnek sunucu (Node.js 18+).
//
// Keeps ONE file (radexpand-sync.json: shortcuts + learned words) that every RadExpand computer reads and writes.
// Tek bir dosya tutar (radexpand-sync.json: kısayollar + öğrenilen kelimeler); bütün RadExpand bilgisayarları okur/yazar.
//
//   node radexpand-server.mjs key-add <name>     create a key for one computer (shown ONCE) / bir bilgisayar için anahtar
//   node radexpand-server.mjs key-list           list keys / anahtarları listele
//   node radexpand-server.mjs key-del <name>     revoke a key / anahtarı iptal et
//   node radexpand-server.mjs serve              start (default 127.0.0.1:8779) / başlat
//
// Environment: RX_DIR (data folder, default ./radexpand-data), RX_HOST (default 127.0.0.1), RX_PORT (default 8779).
// Put it behind HTTPS (Caddy, nginx, Tailscale Funnel, …). In RadExpand: Import → "Sync with a server" →
// paste  https://<your-server>/<path>#<key>
//
// Protocol / Protokol (every request needs header X-RadExpand-Anahtar: <key>):
//   GET  → 200 file + ETag | 304 if If-None-Match matches
//   PUT  → If-Match: <etag> required; 200 {etag} | 412 (someone else wrote in between: GET, merge, retry)
// Keys are stored only as SHA-256 hashes. The folder may also be shared with Syncthing (Android: choose the file
// as the sync file); temporary files use the ".syncthing.*.tmp" name so half-written files are never synced.
import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';

const DIR = path.resolve(process.env.RX_DIR || './radexpand-data');
const FILE = path.join(DIR, 'radexpand-sync.json');
const TMP = path.join(DIR, '.syncthing.radexpand-sync.json.tmp');
const KEYS = path.join(DIR, '.radexpand-keys.json');
const HISTORY = path.join(DIR, '.radexpand-history');
const MAX = 8 * 1024 * 1024;
const EMPTY = JSON.stringify({ format: 'radexpand', version: 1, shortcuts: [], words: [], wordsClearedAt: 0 });

const sha = (b) => crypto.createHash('sha256').update(b).digest('hex');
const etagOf = (b) => '"' + sha(b).slice(0, 24) + '"';
const read = () => { try { return fs.readFileSync(FILE); } catch { return Buffer.from(EMPTY); } };
const keys = () => { try { return JSON.parse(fs.readFileSync(KEYS, 'utf8')); } catch { return []; } };
const saveKeys = (l) => { fs.writeFileSync(KEYS + '.new', JSON.stringify(l, null, 1)); fs.renameSync(KEYS + '.new', KEYS); };

function send(res, code, body, headers = {}) {
  const b = body === undefined ? undefined : Buffer.isBuffer(body) ? body : Buffer.from(typeof body === 'string' ? body : JSON.stringify(body));
  res.writeHead(code, { 'Cache-Control': 'no-store', ...(b ? { 'Content-Type': 'application/json; charset=utf-8', 'Content-Length': b.length } : {}), ...headers });
  res.end(b);
}

function valid(b) {
  let d; try { d = JSON.parse(b.toString('utf8')); } catch { return 'not JSON'; }
  if (!d || d.format !== 'radexpand' || !Array.isArray(d.shortcuts)) return 'not a RadExpand file';
  for (const s of d.shortcuts) if (!s || typeof s.id !== 'string' || typeof s.trigger !== 'string' || typeof s.replacement !== 'string') return 'broken shortcut';
  if (d.words !== undefined && !Array.isArray(d.words)) return 'broken word list';
  return null;
}

function authorized(req) {
  const k = String(req.headers['x-radexpand-anahtar'] || '');
  if (!/^rx_[A-Za-z0-9_-]{43}$/.test(k)) return false;
  const h = Buffer.from(sha(k), 'hex');
  return keys().some((x) => crypto.timingSafeEqual(Buffer.from(x.hash, 'hex'), h));
}

let lastSnapshot = 0;
function snapshot(old) {
  if (Date.now() - lastSnapshot < 30 * 60 * 1000 || old.length <= EMPTY.length) return;
  lastSnapshot = Date.now();
  fs.mkdirSync(HISTORY, { recursive: true });
  fs.writeFileSync(path.join(HISTORY, `rx-${new Date().toISOString().replace(/[-:]/g, '').slice(0, 15)}.json`), old);
  const l = fs.readdirSync(HISTORY).sort();
  for (const f of l.slice(0, Math.max(0, l.length - 120))) fs.unlinkSync(path.join(HISTORY, f));
}

function serve() {
  fs.mkdirSync(DIR, { recursive: true });
  const host = process.env.RX_HOST || '127.0.0.1', port = Number(process.env.RX_PORT || 8779);
  http.createServer((req, res) => {
    if (!authorized(req)) return send(res, 401, { error: 'invalid or revoked key' });
    if (req.method === 'GET') {
      const b = read(), e = etagOf(b);
      if (req.headers['if-none-match'] === e) return send(res, 304, undefined, { ETag: e });
      return send(res, 200, b, { ETag: e });
    }
    if (req.method !== 'PUT') return send(res, 405, { error: 'method' });
    if (!req.headers['if-match']) return send(res, 428, { error: 'If-Match required' });
    const parts = []; let n = 0;
    req.on('data', (c) => { n += c.length; if (n > MAX) { send(res, 413, { error: 'too large' }); req.destroy(); } else parts.push(c); });
    req.on('end', () => {
      if (res.writableEnded) return;
      const b = Buffer.concat(parts), err = valid(b);
      if (err) return send(res, 400, { error: err });
      const old = read(), cur = etagOf(old);
      if (req.headers['if-match'] !== cur) return send(res, 412, { etag: cur }, { ETag: cur });
      try { snapshot(old); } catch (e) { console.error('history:', e.message); }
      fs.writeFileSync(TMP, b);
      fs.renameSync(TMP, FILE);
      const e = etagOf(b);
      send(res, 200, { etag: e }, { ETag: e });
    });
  }).listen(port, host, () => console.log(`RadExpand sync server: http://${host}:${port}  (data: ${FILE})`));
}

const [cmd, name] = process.argv.slice(2);
fs.mkdirSync(DIR, { recursive: true });
if (cmd === 'serve') serve();
else if (cmd === 'key-add' && name) {
  const key = 'rx_' + crypto.randomBytes(32).toString('base64url');
  const l = keys().filter((x) => x.name !== name);
  saveKeys([...l, { name, hash: sha(key), created: new Date().toISOString() }]);
  console.log(`Key for "${name}" (shown only once / yalnız bir kez gösterilir):\n${key}\n` +
    `In RadExpand paste: https://<your-server>/<path>#${key}`);
} else if (cmd === 'key-list') {
  for (const k of keys()) console.log(`${k.name}\t${k.created}`);
} else if (cmd === 'key-del' && name) {
  const l = keys(); saveKeys(l.filter((x) => x.name !== name));
  console.log(l.some((x) => x.name === name) ? `revoked: ${name}` : `no such key: ${name}`);
} else {
  console.log('usage: node radexpand-server.mjs serve | key-add <name> | key-list | key-del <name>');
  process.exit(1);
}
