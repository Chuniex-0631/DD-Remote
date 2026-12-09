// SPDX-License-Identifier: Apache-2.0
import http from 'node:http';
import https from 'node:https';
import { isIPv4 } from 'node:net';
import { randomBytes, timingSafeEqual } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { parseArgs } from 'node:util';
import { Phone, phoneError, probe } from './phone.mjs';

const hex = () => randomBytes(32).toString('hex');
const asset = path => readFileSync(new URL(path, import.meta.url));
const staticFiles = new Map([
  ['/', ['text/html', asset('index.html')]],
  ['/gateway.js', ['text/javascript', asset('gateway.js')]],
  ['/gateway.css', ['text/css', asset('gateway.css')]],
  ['/ui.css', ['text/css', asset('../../design/ui.css')]],
  ['/logo.svg', ['image/svg+xml', asset('../../design/logo-controller.svg')]],
  ['/app.js', ['text/javascript', asset('../web/app.js')]],
  ['/style.css', ['text/css', asset('../web/style.css')]],
  ['/audio-worklet.js', ['text/javascript', asset('../web/audio-worklet.js')]],
]);
const controller = asset('../web/index.html').toString();
const devicePath = /^\/device\/([0-9.]+)\/([a-f0-9]{64})(\/.*)$/;
const apiPath = /^\/api\/(?:[a-z-]+|tasks\/[a-z-]+|icon\/[A-Za-z0-9_.]+|wallpaper\/[A-Za-z0-9-]+(?:\/full)?)$/;
const idleLimit = 12 * 60 * 60 * 1000;

function json(res, status, body) {
  res.writeHead(status, { 'Content-Type': 'application/json' });
  res.end(JSON.stringify(body));
}

async function readBody(req, limit) {
  const chunks = [];
  let size = 0;
  if (Number(req.headers['content-length']) > limit) throw new Error('body_too_large');
  for await (const chunk of req) {
    size += chunk.length;
    if (size > limit) throw new Error('body_too_large');
    chunks.push(chunk);
  }
  return Buffer.concat(chunks, size);
}

// The gateway operator selects addresses at startup. Browser requests can only select from this list.
export function phoneAddress(value) {
  if (!isIPv4(value)) return false;
  const [a, b] = value.split('.').map(Number);
  return a === 10 || (a === 172 && b >= 16 && b <= 31) || (a === 192 && b === 168) ||
    (a === 100 && b >= 64 && b <= 127);
}

export function createGateway({ addresses, origin, tls, phonePort = 47820 }) {
  const url = new URL(origin);
  const launchKey = hex();
  const sessions = new Map();
  const wsOrigin = origin.replace(/^http/, 'ws');
  const csp = `default-src 'self'; img-src 'self' data: blob:; media-src 'self' blob:; connect-src 'self' ${wsOrigin}; frame-ancestors 'none'; object-src 'none'; base-uri 'none'; form-action 'none'`;

  function sessionFor(id) {
    const session = sessions.get(id);
    if (session) session.lastUse = Date.now();
    return session;
  }

  function revoke(id, session) {
    sessions.delete(id);
    session.closed = true;
    for (const device of session.devices.values()) device.close();
  }

  function target(session, match) {
    if (!session || !match) return null;
    const device = session.devices.get(match[1]);
    return device?.pin === match[2] ? device : null;
  }

  async function handle(req, res) {
    res.setHeader('Content-Security-Policy', csp);
    res.setHeader('Referrer-Policy', 'no-referrer');
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('Cache-Control', 'no-store');
    res.setHeader('Cross-Origin-Resource-Policy', 'same-origin');
    const path = req.url.split('?')[0];
    if (req.headers.host !== url.host || (req.headers.origin && req.headers.origin !== origin) ||
        (req.method !== 'GET' && req.headers.origin !== origin)) {
      return json(res, 403, { error: 'forbidden' });
    }
    const file = staticFiles.get(path);
    if (req.method === 'GET' && file) {
      res.writeHead(200, { 'Content-Type': file[0] + '; charset=utf-8' });
      return res.end(file[1]);
    }
    const match = devicePath.exec(path);
    if (req.method === 'GET' && match?.[3] === '/') {
      // Public, bundled markup. The page checks /ready before using phone credentials.
      // Each data request carries a tab-scoped key, including the WebSocket upgrade.
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      return res.end(controller.replace('</head>', `<meta name="dd-gateway-pin" content="${match[2]}">\n</head>`));
    }
    const session = sessionFor(req.headers['x-dd-gateway']);
    if (req.method === 'POST' && path === '/gateway/login') {
      const bearer = req.headers.authorization?.slice(7) || '';
      if (!req.headers.authorization?.startsWith('Bearer ') || !/^[0-9a-f]{64}$/.test(bearer) ||
          !timingSafeEqual(Buffer.from(bearer), Buffer.from(launchKey))) {
        return json(res, 403, { error: 'access_required' });
      }
      if (session) return json(res, 200, { session: session.id });
      const id = hex();
      sessions.set(id, { id, lastUse: Date.now(), devices: new Map(), closed: false });
      return json(res, 200, { session: id });
    }
    if (!session) {
      res.setHeader('X-DD-Gateway-Error', 'access_required');
      return json(res, 403, { error: 'access_required' });
    }
    if (req.method === 'GET' && path === '/gateway/devices') {
      return json(res, 200, { addresses });
    }
    if (req.method === 'POST' && path === '/gateway/logout') {
      revoke(session.id, session);
      return json(res, 200, { ok: true });
    }
    if (req.method === 'POST' && (path === '/gateway/probe' || path === '/gateway/connect')) {
      const { address, pin } = JSON.parse((await readBody(req, 512)).toString()) || {};
      if (!addresses.includes(address)) return json(res, 400, { error: 'unknown_phone' });
      const current = await probe(address, phonePort);
      if (session.closed || res.destroyed) return json(res, 403, { error: 'access_required' });
      if (path === '/gateway/probe') return json(res, 200, { pin: current });
      if (pin !== current) return phoneError(res, new Error('key_changed'));
      const previous = session.devices.get(address);
      if (previous?.pin !== pin) {
        previous?.close();
        session.devices.set(address, new Phone(address, phonePort, pin));
      }
      return json(res, 200, { path: `/device/${address}/${pin}/` });
    }
    const device = target(session, match);
    if (!device) {
      if (match) res.setHeader('X-DD-Gateway-Error', 'choose_device');
      return json(res, 404, { error: 'not_found' });
    }
    const suffix = match[3];
    if (req.method === 'GET' && suffix === '/ready') return json(res, 200, { ok: true });
    if (!['GET', 'POST'].includes(req.method) || !apiPath.test(suffix)) return json(res, 404, { error: 'not_found' });
    const body = req.method === 'POST' ? await readBody(req, suffix === '/api/wallpaper' ? 6 * 1024 * 1024 : 16_384) : undefined;
    if (!device.closed) device.forward(suffix, req, res, body);
    else json(res, 403, { error: 'choose_device' });
  }

  const listener = (req, res) => {
    handle(req, res).catch(error => {
      if (res.destroyed || res.headersSent) return;
      if (error instanceof SyntaxError) json(res, 400, { error: 'invalid_json' });
      else if (error.message === 'body_too_large') json(res, 413, { error: 'body_too_large' });
      else phoneError(res, error);
    });
  };
  const server = tls ? https.createServer(tls, listener) : http.createServer(listener);
  server.on('upgrade', (req, socket, head) => {
    const match = devicePath.exec(req.url);
    if (req.headers.host !== url.host || req.headers.origin !== origin ||
        (match?.[3] !== '/ws' && match?.[3] !== '/ws/video')) return socket.destroy();
    // Browsers cannot set custom headers on a WebSocket. Consume the subprotocol
    // here so the gateway key never goes into a URL, a cookie or a phone request.
    const protocol = req.headers['sec-websocket-protocol'] || '';
    const sessionId = /^ddremote\.([a-f0-9]{64})$/.exec(protocol)?.[1];
    const device = target(sessionFor(sessionId), match);
    if (!device) return socket.destroy();
    device.upgrade(match[3], req, socket, head, protocol);
  });
  const sweep = setInterval(() => {
    for (const [id, session] of sessions) {
      if ([...session.devices.values()].some(phone => phone.streams.size)) session.lastUse = Date.now();
      else if (Date.now() - session.lastUse > idleLimit) revoke(id, session);
    }
  }, 60_000).unref();
  server.once('close', () => {
    clearInterval(sweep);
    for (const [id, session] of sessions) revoke(id, session);
  });
  return { server, launchKey };
}

function main() {
  const { values } = parseArgs({ options: {
    phone: { type: 'string', multiple: true }, listen: { type: 'string', default: '127.0.0.1' },
    port: { type: 'string', default: '47830' }, origin: { type: 'string' },
    cert: { type: 'string' }, key: { type: 'string' }, help: { type: 'boolean', short: 'h' },
  } });
  if (values.help) {
    console.log('node controller/browser/server.mjs --phone <Android IPv4> [--phone <IPv4> ...] [--port 47830]\nLAN browser access: --listen <IPv4> --origin https://<name>:<port> --cert <chain.pem> --key <key.pem>');
    return;
  }
  const addresses = [...new Set(values.phone)];
  if (!addresses.length || !addresses.every(phoneAddress)) throw new Error('Specify --phone with a private LAN or Tailscale IPv4 address.');
  const port = Number(values.port);
  if (!Number.isInteger(port) || port < 1 || port > 65535 || !isIPv4(values.listen)) throw new Error('Invalid listening address or port.');
  const tls = values.cert && values.key ? { cert: readFileSync(values.cert), key: readFileSync(values.key), minVersion: 'TLSv1.2' } : null;
  const local = values.listen === '127.0.0.1';
  if ((!local || values.cert || values.key || values.origin) && !(tls && values.origin)) {
    throw new Error('LAN access requires --origin, --cert and --key. For local use, keep the default loopback listener.');
  }
  const url = new URL(values.origin || `http://127.0.0.1:${port}`);
  if (url.protocol !== (tls ? 'https:' : 'http:') || url.href !== url.origin + '/' ||
      Number(url.port || (tls ? 443 : 80)) !== port) throw new Error('The origin must match the scheme and listening port.');
  const { server, launchKey } = createGateway({ addresses, origin: url.origin, tls });
  server.on('error', error => { console.error(error.message); process.exitCode = 1; });
  server.listen(port, values.listen, () => console.log(`DD-Remote Web\n${url.origin}/#access=${launchKey}\nCtrl+C to stop.`));
}

if (process.argv[1] && fileURLToPath(import.meta.url) === resolve(process.argv[1])) {
  try { main(); } catch (error) { console.error(error.message); process.exitCode = 1; }
}
