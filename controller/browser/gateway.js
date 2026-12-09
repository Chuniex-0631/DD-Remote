// SPDX-License-Identifier: Apache-2.0
'use strict';
(() => {
  const words = {
    'zh-CN': {
      brand: 'DD远程', title: 'DD远程 · 网页控制端', accessTitle: '打开网页控制端',
      accessHint: '打开网关启动时显示的完整链接，也可以将链接粘贴到下方。',
      accessLabel: '启动链接或访问密钥', enter: '进入', chooseTitle: '连接 Android 设备',
      chooseHint: '在手机上开启远程控制，进入「添加设备 → 局域网连接 → 配对码」。',
      tailnetHint: '让网关和手机登录同一 Tailscale 账号，在手机上开启远程控制，进入「添加设备 → Tailscale 账号」。',
      devicesLabel: '网关中的设备', readKey: '读取安全校验码', verifyTitle: '核对设备身份',
      verifyHint: '请将下方三组字符与 Android 设备配对页面上的安全校验码逐组核对。',
      confirm: '校验码一致，继续', back: '返回设备列表', logout: '退出网关',
      checking: '正在连接设备…', access_required: '请使用当前网关的启动链接。',
      storage_unavailable: '请允许此网页使用会话存储后重试。',
      phone_unreachable: '网关连不上手机。请检查手机的 IP 地址、远程控制开关和所选网络。',
      key_changed: '手机公钥已变化，连接已阻止。请在手机上重新核对设备身份。',
      certificate_invalid: '手机证书无效。请检查设备日期和时间，再重新连接。',
      choose_device: '请重新选择设备并核对校验码。', unknown_phone: '此地址未列入网关的设备列表。', failed: '请求未完成，请重试。',
    },
    en: {
      brand: 'DD-Remote', title: 'DD-Remote · Web controller', accessTitle: 'Open the gateway',
      accessHint: 'Open the full link printed by the gateway, or paste it here.',
      accessLabel: 'Startup link or access key', enter: 'Continue', chooseTitle: 'Connect an Android device',
      chooseHint: 'On the phone, turn on Remote control and open Add device → Local network → Pairing code.',
      tailnetHint: 'Sign the gateway and phone into the same Tailscale account. On the phone turn on Remote control, then open Add device → Tailscale account.',
      devicesLabel: 'Gateway devices', readKey: 'Read verification code', verifyTitle: 'Verify the phone',
      verifyHint: 'Compare these three groups with the verification code on the Android device.',
      confirm: 'Codes match · Continue', back: 'Back to devices', logout: 'Sign out of gateway',
      checking: 'Contacting the device…', access_required: 'Use the startup link from the current gateway.',
      storage_unavailable: 'Allow session storage for this page and try again.',
      phone_unreachable: 'The gateway could not reach the phone. Check its IP address, Remote control switch and network.',
      key_changed: 'The phone’s public key changed. The connection was blocked. Verify the device again.',
      certificate_invalid: 'The phone’s certificate is invalid. Check the device clocks and try again.',
      choose_device: 'Select the device and verify its code again.', unknown_phone: 'This address is not in the gateway device list.', failed: 'The request did not complete. Try again.',
    },
  };
  const $ = id => document.getElementById(id);
  let lang = navigator.language?.startsWith('zh') ? 'zh-CN' : 'en';
  try { lang = localStorage.getItem('dd-remote-lang') || lang; } catch (_) {}
  if (!Object.hasOwn(words, lang)) lang = 'en';
  let notice = '', selection = null, busy = false;
  let session = '';
  try { session = sessionStorage.getItem('dd-web-session') || ''; } catch (_) {}
  function translate() {
    document.documentElement.lang = lang;
    document.title = words[lang].title;
    $('language').value = lang;
    document.querySelectorAll('[data-word]').forEach(el => { el.textContent = words[lang][el.dataset.word]; });
    $('message').textContent = notice ? words[lang][notice] || words[lang].failed : '';
  }
  $('language').onchange = () => {
    lang = $('language').value;
    try { localStorage.setItem('dd-remote-lang', lang); } catch (_) {}
    translate();
  };
  function message(code = '', error = false) {
    notice = code;
    $('message').toggleAttribute('data-error', error);
    translate();
  }
  function show(page) {
    for (const id of ['access', 'choose', 'verify']) $(id).hidden = id !== page;
    $('logout').hidden = page === 'access';
    if (page !== 'verify') selection = null;
  }
  async function api(path, options) {
    const response = await fetch('/gateway/' + path, {
      cache: 'no-store', ...options, headers: { 'X-DD-Gateway': session, ...options?.headers },
    });
    const body = await response.json();
    if (!response.ok) throw Error(body.error || 'failed');
    return body;
  }
  const post = (path, data) => api(path, {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(data),
  });
  function networkHint() {
    const address = $('devices').querySelector(':checked')?.value || '';
    $('network-hint').dataset.word = address.startsWith('100.') ? 'tailnetHint' : 'chooseHint';
    translate();
  }
  $('devices').onchange = networkHint;
  async function run(action) {
    if (busy) return;
    busy = true;
    document.querySelectorAll('main button, footer button, fieldset').forEach(el => { el.disabled = true; });
    message('checking');
    try { await action(); message(); } catch (error) {
      if (error.message === 'access_required') show('access');
      if (error.message === 'key_changed') show('choose');
      message(error.message, true);
    } finally {
      busy = false;
      document.querySelectorAll('main button, footer button, fieldset').forEach(el => { el.disabled = false; });
    }
  }
  async function list() {
    const { addresses } = await api('devices');
    $('devices').replaceChildren(...addresses.map((address, i) => {
      const label = document.createElement('label'), radio = document.createElement('input');
      radio.type = 'radio'; radio.name = 'address'; radio.value = address; radio.checked = i === 0;
      label.className = 'device';
      label.append(radio, document.createTextNode(address));
      return label;
    }));
    networkHint();
    show('choose');
  }
  async function login(key) {
    if (!/^[0-9a-f]{64}$/.test(key)) throw Error('access_required');
    const result = await api('login', { method: 'POST', headers: { Authorization: 'Bearer ' + key } });
    session = result.session;
    try { sessionStorage.setItem('dd-web-session', session); } catch (_) { throw Error('storage_unavailable'); }
    await list();
  }
  $('login').onsubmit = event => {
    event.preventDefault();
    const raw = $('secret').value.trim();
    $('secret').value = '';
    run(() => {
      if (!raw.includes('#')) return login(raw);
      const url = new URL(raw);
      if (url.origin !== location.origin) throw Error('access_required');
      return login(new URLSearchParams(url.hash.slice(1)).get('access'));
    });
  };
  $('select-device').onsubmit = event => {
    event.preventDefault();
    const address = new FormData(event.currentTarget).get('address');
    run(async () => {
      const { pin } = await post('probe', { address });
      selection = { address, pin };
      $('address').textContent = address;
      $('fingerprint').textContent = pin.slice(0, 12).toUpperCase().match(/.{4}/g).join('-');
      show('verify');
      $('verify-title').tabIndex = -1;
      $('verify-title').focus();
    });
  };
  $('confirm').onclick = () => run(async () => {
    const { path } = await post('connect', selection);
    location.assign(path);
  });
  $('back').onclick = () => { message(); show('choose'); };
  $('logout').onclick = () => run(async () => {
    await post('logout', {});
    session = '';
    sessionStorage.removeItem('dd-web-session');
    show('access');
  });

  const key = new URLSearchParams(location.hash.slice(1)).get('access');
  const problem = new URLSearchParams(location.search).get('error');
  history.replaceState(null, '', '/');
  show('access');
  run(async () => {
    if (key) await login(key); else await list();
    if (problem && problem !== 'access_required') throw Error(problem);
  });
})();
