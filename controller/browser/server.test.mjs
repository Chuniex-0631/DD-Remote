// SPDX-License-Identifier: Apache-2.0
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { createHash, X509Certificate } from 'node:crypto';
import { once } from 'node:events';
import { mkdtempSync, readFileSync, rmSync } from 'node:fs';
import http from 'node:http';
import https from 'node:https';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import test from 'node:test';
import { createGateway, phoneAddress } from './server.mjs';

function identity(dir, name) {
  const key = join(dir, name + '.key'), cert = join(dir, name + '.crt');
  execFileSync('openssl', ['req', '-x509', '-newkey', 'ec', '-pkeyopt', 'ec_paramgen_curve:P-256',
    '-nodes', '-subj', '/CN=DD-Test', '-days', '1', '-keyout', key, '-out', cert], { stdio: 'ignore' });
  return { key: readFileSync(key), cert: readFileSync(cert) };
}

async function listen(server, port = 0) {
  server.listen(port, '127.0.0.1');
  await once(server, 'listening');
  return server.address().port;
}

test('the CLI accepts only explicit LAN and tailnet phone addresses', () => {
  for (const value of ['10.0.0.8', '192.168.1.9', '172.31.1.2', '100.64.1.8']) assert.ok(phoneAddress(value));
  for (const value of ['localhost', '::1', '127.0.0.1', '8.8.8.8', '172.32.0.1', '100.128.0.1']) assert.ok(!phoneAddress(value));
});

test('a verified phone keeps its HTTP and WebSocket identity across a browser session', async t => {
  const dir = mkdtempSync(join(tmpdir(), 'dd-browser-'));
  t.after(() => rmSync(dir, { recursive: true, force: true }));
  const phoneID = identity(dir, 'phone'), newID = identity(dir, 'replacement');
  const spki = new X509Certificate(phoneID.cert).publicKey.export({ type: 'spki', format: 'der' });
  const expected = createHash('sha256').update(spki).digest('hex');
  const requests = [];
  const phone = https.createServer(phoneID, async (req, res) => {
    const chunks = [];
    for await (const chunk of req) chunks.push(chunk);
    requests.push({ path: req.url, headers: req.headers, body: Buffer.concat(chunks).toString() });
    res.writeHead(200, { 'Content-Type': 'application/json', Connection: 'close' });
    res.end('{"ok":true}');
  });
  const streams = new Set();
  phone.on('upgrade', (req, socket) => {
    requests.push({ path: req.url, headers: req.headers });
    const accept = createHash('sha1').update(req.headers['sec-websocket-key'] + '258EAFA5-E914-47DA-95CA-C5AB0DC85B11').digest('base64');
    socket.write('HTTP/1.1 101 Switching Protocols\r\nConnection: Upgrade\r\nUpgrade: websocket\r\nSec-WebSocket-Accept: ' + accept + '\r\n\r\n');
    streams.add(socket);
    socket.on('close', () => streams.delete(socket));
    socket.on('data', data => socket.write(data));
    socket.on('error', () => socket.destroy());
  });
  const phonePort = await listen(phone);
  t.after(() => { for (const stream of streams) stream.destroy(); phone.closeAllConnections(); phone.close(); });
  const host = 'gateway.test', origin = 'http://' + host, address = '127.0.0.1';
  const { server, launchKey } = createGateway({ addresses: [address], origin, phonePort });
  const port = await listen(server);
  t.after(() => { server.closeAllConnections(); server.close(); });
  let session = '';
  const call = (path, method = 'GET', body, extra = {}) => new Promise((resolve, reject) => {
    const req = http.request({ hostname: address, port, path, method,
      headers: { host, origin, 'x-dd-gateway': session, 'content-type': 'application/json', ...extra } }, res => {
      let data = '';
      res.setEncoding('utf8').on('data', part => { data += part; });
      res.on('end', () => resolve({ status: res.statusCode, headers: res.headers, data }));
    });
    req.on('error', reject);
    req.end(body === undefined ? undefined : JSON.stringify(body));
  });

  await t.test('owner link and same origin are required before contacting configured phones', async () => {
    assert.equal((await call('/gateway/devices')).status, 403);
    assert.equal((await call('/gateway/login', 'POST', {}, { origin: 'http://elsewhere.test', authorization: 'Bearer ' + launchKey })).status, 403);
    const login = await call('/gateway/login', 'POST', {}, { authorization: 'Bearer ' + launchKey });
    assert.equal(login.status, 200);
    assert.equal(login.headers['set-cookie'], undefined);
    session = JSON.parse(login.data).session;
    assert.match(session, /^[a-f0-9]{64}$/);
    assert.deepEqual(JSON.parse((await call('/gateway/devices')).data).addresses, [address]);
    assert.equal((await call('/gateway/probe', 'POST', { address: '10.1.2.3' })).status, 400);
  });

  let base;
  await t.test('verification uses the actual TLS key before any HTTP reaches the phone', async () => {
    const observed = await call('/gateway/probe', 'POST', { address });
    assert.equal(JSON.parse(observed.data).pin, expected);
    assert.equal((await call('/gateway/connect', 'POST', { address, pin: '0'.repeat(64) })).status, 409);
    const connected = await call('/gateway/connect', 'POST', { address, pin: expected });
    base = JSON.parse(connected.data).path;
    assert.ok((await call(base)).data.includes(`name="dd-gateway-pin" content="${expected}"`));
    assert.equal(requests.length, 0);
  });

  await t.test('phone credentials and paths are forwarded while the tab session stays local', async () => {
    const body = { code: '123456', expectedKey: expected };
    assert.equal((await call(base + 'api/pair', 'POST', body)).status, 200);
    assert.deepEqual(JSON.parse(requests.at(-1).body), body);
    assert.equal((await call(base + 'api/tasks', 'GET', undefined, { authorization: 'Bearer synthetic-pair', 'x-dd-unlock': 'synthetic-grant' })).status, 200);
    const { path, headers } = requests.at(-1);
    assert.equal(path, '/api/tasks');
    assert.equal(headers.cookie, undefined);
    assert.equal(headers['x-dd-gateway'], undefined);
    assert.equal(headers.authorization, 'Bearer synthetic-pair');
    assert.equal(headers['x-dd-unlock'], 'synthetic-grant');
    assert.equal(headers.origin, `https://${address}:${phonePort}`);
    assert.equal((await call(base + 'api/tasks', 'GET', undefined, { 'x-dd-gateway': '' })).status, 403);
  });

  const clients = [];
  await t.test('control and video upgrades pass bidirectional bytes on their own sockets', async () => {
    for (const path of ['ws', 'ws/video']) {
      const request = http.request({ hostname: address, port, path: base + path, headers: {
        host, origin, connection: 'Upgrade', upgrade: 'websocket', 'sec-websocket-protocol': 'ddremote.' + session,
        'sec-websocket-version': '13', 'sec-websocket-key': 'MDEyMzQ1Njc4OWFiY2RlZg==',
      } });
      const upgraded = once(request, 'upgrade');
      request.end();
      const [response, socket] = await upgraded;
      assert.equal(response.headers['sec-websocket-protocol'], 'ddremote.' + session);
      clients.push(socket);
      t.after(() => socket.destroy());
      const echoed = once(socket, 'data');
      socket.write(Buffer.from([0x89, 0x80, 0, 0, 0, 0]));
      assert.deepEqual((await echoed)[0], Buffer.from([0x89, 0x80, 0, 0, 0, 0]));
      assert.equal(requests.at(-1).path, '/' + path);
      assert.equal(requests.at(-1).headers.cookie, undefined);
      assert.equal(requests.at(-1).headers['sec-websocket-protocol'], undefined);
    }
  });

  await t.test('a replacement key receives no requests or credentials', async () => {
    phone.setSecureContext(newID);
    const count = requests.length;
    const blocked = await call(base + 'api/unlock', 'POST', { password: 'synthetic-password' });
    assert.equal(blocked.status, 409);
    assert.equal(blocked.headers['x-dd-gateway-error'], 'key_changed');
    assert.equal(requests.length, count);
  });
  await t.test('signing out closes both tunnels and invalidates the tab session', async () => {
    const closed = clients.map(socket => once(socket, 'close'));
    assert.equal((await call('/gateway/logout', 'POST')).status, 200);
    await Promise.all(closed);
    assert.equal((await call(base + 'api/lock')).status, 403);
  });
});
