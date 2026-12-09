// SPDX-License-Identifier: Apache-2.0
import https from 'node:https';
import tls from 'node:tls';
import { createHash } from 'node:crypto';

// Android uses a self-signed certificate. Only the probe may observe an untrusted
// key. The agent hands a socket to HTTP (including Upgrade) after checking its SPKI.
function dial(address, port, expectedPin, done) {
  const socket = tls.connect({ host: address, port, rejectUnauthorized: false, minVersion: 'TLSv1.2' });
  const timer = setTimeout(() => socket.destroy(new Error('phone_unreachable')), 6000);
  const fail = error => {
    clearTimeout(timer);
    socket.destroy();
    done(error);
  };
  socket.once('error', fail);
  socket.once('secureConnect', () => {
    clearTimeout(timer);
    const cert = socket.getPeerX509Certificate();
    if (!cert || Date.parse(cert.validFrom) > Date.now() || Date.parse(cert.validTo) < Date.now()) {
      socket.destroy(new Error('certificate_invalid'));
      return;
    }
    const spki = cert.publicKey.export({ type: 'spki', format: 'der' });
    const pin = createHash('sha256').update(spki).digest('hex');
    if (expectedPin && pin !== expectedPin) {
      socket.destroy(new Error('key_changed'));
      return;
    }
    socket.removeListener('error', fail);
    done(null, socket, pin);
  });
}

export function probe(address, port) {
  return new Promise((resolve, reject) => {
    dial(address, port, null, (error, socket, pin) => {
      if (error) return reject(error);
      socket.destroy();
      resolve(pin);
    });
  });
}

class PhoneAgent extends https.Agent {
  constructor(address, port, pin) {
    super({ keepAlive: true, maxSockets: 8, maxFreeSockets: 2 });
    this.address = address;
    this.port = port;
    this.pin = pin;
  }
  createConnection(_options, callback) {
    dial(this.address, this.port, this.pin, callback);
  }
}

export class Phone {
  constructor(address, port, pin) {
    this.pin = pin;
    this.base = new URL(`https://${address}:${port}`);
    this.agent = new PhoneAgent(address, port, pin);
    this.requests = new Set();
    this.streams = new Set();
    this.closed = false;
  }

  close() {
    this.closed = true;
    for (const request of this.requests) request.destroy();
    this.agent.destroy();
    for (const stream of this.streams) stream.destroy();
  }

  request(path, method, headers) {
    const request = https.request(new URL(path, this.base), {
      agent: this.agent, method, headers: { ...headers, origin: this.base.origin },
      timeout: 20_000,
    }).on('timeout', function () { this.destroy(new Error('phone_timeout')); });
    this.requests.add(request);
    request.once('close', () => this.requests.delete(request));
    return request;
  }

  forward(path, req, res, body) {
    const headers = {};
    for (const name of ['authorization', 'x-dd-unlock', 'content-type']) {
      if (req.headers[name]) headers[name] = req.headers[name];
    }
    if (req.method === 'POST') headers['content-length'] = body.length;
    const upstream = this.request(path, req.method, headers);
    res.on('close', () => upstream.destroy());
    upstream.once('error', error => phoneError(res, error));
    upstream.once('response', reply => {
      // Only data crosses this boundary. All executable assets come from this checkout.
      const mime = reply.headers['content-type']?.split(';')[0];
      res.writeHead(reply.statusCode, {
        'Content-Type': ['image/jpeg', 'image/png'].includes(mime) ? mime : 'application/json',
        'Content-Security-Policy': "default-src 'none'; sandbox",
      });
      reply.on('error', () => res.destroy());
      reply.pipe(res);
    });
    upstream.end(body);
  }

  upgrade(path, req, client, head, protocol) {
    const key = req.headers['sec-websocket-key'];
    if (req.method !== 'GET' || req.headers.upgrade?.toLowerCase() !== 'websocket' ||
        req.headers['sec-websocket-version'] !== '13' || !/^[A-Za-z0-9+/]{22}==$/.test(key || '')) {
      client.destroy();
      return;
    }
    const upstream = this.request(path, 'GET', {
      connection: 'Upgrade', upgrade: 'websocket', 'sec-websocket-version': '13', 'sec-websocket-key': key,
    });
    const abort = () => upstream.destroy();
    client.once('close', abort);
    client.on('error', () => client.destroy());
    upstream.once('error', () => client.destroy());
    upstream.once('response', reply => { reply.destroy(); client.destroy(); });
    upstream.once('upgrade', (reply, remote, first) => {
      client.removeListener('close', abort);
      const accept = createHash('sha1').update(key + '258EAFA5-E914-47DA-95CA-C5AB0DC85B11').digest('base64');
      if (this.closed || client.destroyed || reply.headers['sec-websocket-accept'] !== accept) {
        remote.destroy();
        client.destroy();
        return;
      }
      remote.setTimeout(0);
      this.streams.add(client);
      client.once('close', () => { this.streams.delete(client); remote.destroy(); });
      remote.on('error', () => remote.destroy());
      remote.once('close', () => { if (!remote.readableEnded) client.destroy(); });
      client.write(`HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ${accept}\r\nSec-WebSocket-Protocol: ${protocol}\r\n\r\n`);
      if (first.length) client.write(first);
      if (head.length) remote.write(head);
      client.pipe(remote).pipe(client);
    });
    upstream.end();
  }
}

export function phoneError(res, error) {
  if (res.destroyed || res.headersSent) return;
  const reason = ['key_changed', 'certificate_invalid'].includes(error.message) ? error.message : 'phone_unreachable';
  res.writeHead(reason === 'key_changed' ? 409 : 503, {
    'Content-Type': 'application/json', 'X-DD-Gateway-Error': reason,
  });
  res.end(JSON.stringify({ error: reason }));
}
