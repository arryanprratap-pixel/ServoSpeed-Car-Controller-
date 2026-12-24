// ApexRC Web Controller (Vite) — Multi-touch, WASD/Arrows, Dual 0-255 PWM / 0-10 Speed, Web Bluetooth BLE UART

const BLE_UART_SERVICES = [
  '6e400001-b5a3-f393-e0a9-e50e24dcca9e', // Nordic UART (ESP32 BLE)
  '0000ffe0-0000-1000-8000-00805f9b34fb', // HM-10 / HM-11 / AT-09 / MLT-BT05 / CC2541
  '0000fff0-0000-1000-8000-00805f9b34fb', // JDY-08 / JDY-23 transparent UART
  '0000abf0-0000-1000-8000-00805f9b34fb', // ESP32 SPP-over-BLE demo
];
const BLE_TX_CHARS = [
  '6e400002-b5a3-f393-e0a9-e50e24dcca9e',
  '0000ffe1-0000-1000-8000-00805f9b34fb',
  '0000fff1-0000-1000-8000-00805f9b34fb',
  '0000abf1-0000-1000-8000-00805f9b34fb',
];
const BLE_RX_CHARS = [
  '6e400003-b5a3-f393-e0a9-e50e24dcca9e',
  '0000ffe1-0000-1000-8000-00805f9b34fb',
  '0000fff1-0000-1000-8000-00805f9b34fb',
  '0000abf2-0000-1000-8000-00805f9b34fb',
];
let wakeLock = null;

const I18N = {
  en: {
    mode: 'Mode', basic: 'BASIC', advanced: 'ADVANCED', vibration: 'Vibration', haptics: 'Haptics',
    darkMode: 'Dark Mode', language: 'Language', moreSettings: 'More Settings', autoStop: 'Auto-Stop on Release',
    steerSensitivity: 'Tilt Sensitivity', previewMode: 'Local Monitor Mode', speedLabel: 'SPEED',
    leftMotor: 'L-MTR', rightMotor: 'R-MTR', btTitle: 'Bluetooth Connection',
    btBody: 'Connect to a BLE RC car (ESP32 / HM-10 / Nordic UART) using Web Bluetooth. Classic HC-05 modules require the Android APK.',
    cancel: 'CANCEL', enable: 'CONNECT',
  },
  hi: {
    mode: 'मोड', basic: 'बेसिक', advanced: 'एडवांस्ड', vibration: 'वाइब्रेशन', haptics: 'हैप्टिक्स',
    darkMode: 'डार्क मोड', language: 'भाषा', moreSettings: 'अधिक सेटिंग्स', autoStop: 'छोड़ने पर ऑटो-स्टॉप',
    steerSensitivity: 'टिल्ट संवेदनशीलता', previewMode: 'लोकल मॉनिटर मोड', speedLabel: 'रफ़्तार',
    leftMotor: 'बायाँ', rightMotor: 'दायाँ', btTitle: 'ब्लूटूथ कनेक्शन',
    btBody: 'Web Bluetooth से ESP32 / HM-10 BLE आरसी कार जोड़ें। क्लासिक HC-05 के लिए Android APK उपयोग करें।',
    cancel: 'रद्द करें', enable: 'कनेक्ट',
  },
  es: {
    mode: 'Modo', basic: 'BÁSICO', advanced: 'AVANZADO', vibration: 'Vibración', haptics: 'Háptica',
    darkMode: 'Modo Oscuro', language: 'Idioma', moreSettings: 'Más Ajustes', autoStop: 'Parada Automática',
    steerSensitivity: 'Sensibilidad Giro', previewMode: 'Monitor Local', speedLabel: 'VELOCIDAD',
    leftMotor: 'MTR-I', rightMotor: 'MTR-D', btTitle: 'Conexión Bluetooth',
    btBody: 'Conecta un coche RC BLE (ESP32 / HM-10) con Web Bluetooth. HC-05 clásico requiere la APK Android.',
    cancel: 'CANCELAR', enable: 'CONECTAR',
  },
  fr: {
    mode: 'Mode', basic: 'BASIQUE', advanced: 'AVANCÉ', vibration: 'Vibration', haptics: 'Haptique',
    darkMode: 'Mode Sombre', language: 'Langue', moreSettings: 'Plus de Réglages', autoStop: 'Arrêt Automatique',
    steerSensitivity: 'Sensibilité Gyro', previewMode: 'Moniteur Local', speedLabel: 'VITESSE',
    leftMotor: 'MTR-G', rightMotor: 'MTR-D', btTitle: 'Connexion Bluetooth',
    btBody: 'Connectez une voiture RC BLE (ESP32 / HM-10) via Web Bluetooth. HC-05 classique nécessite l’APK Android.',
    cancel: 'ANNULER', enable: 'CONNECTER',
  },
};

const DEFAULT_CFG = {
  forward: 'F', backward: 'B', left: 'L', right: 'R', stop: 'S',
  forwardLeft: 'G', forwardRight: 'I', backwardLeft: 'H', backwardRight: 'J',
  pwmPrefix: 'M', useClassic10: true,
};

const state = {
  fwd: false, back: false, left: false, right: false, tiltDir: 0,
  rearLight: false, headlight: false, park: false, hazard: false, drift: false, horn: false, gyro: false,
  fn: { 1: false, 2: false, 3: false, 4: false },
  dockOpen: true,
  speedMode: 'pwm', // 'pwm' | '10'
  pwm: 180,
  lvl10: 7,
  mode: 'basic',
  vibration: false,
  haptics: true,
  darkMode: true,
  language: 'en',
  autoStop: true,
  sensitivity: 0.55,
  simMode: false,
  activeToken: 'S',
  cfg: { ...DEFAULT_CFG },
  bleDevice: null,
  bleChar: null,
  logs: [],
};

const $ = (id) => document.getElementById(id);
let hazardTimer = null;
let toastTimer = null;
let speedTimer = null;
let txQueue = Promise.resolve();

function pwmTo10(v) { return Math.min(10, Math.max(0, Math.round((v / 255) * 10))); }
function lvl10ToPwm(v) { return Math.min(255, Math.max(0, Math.round((v / 10) * 255))); }

function showToast(msg) {
  const el = $('toast');
  el.textContent = msg;
  el.classList.remove('hidden');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.classList.add('hidden'), 2400);
}

function haptic(ms = 16) {
  if (state.vibration && navigator.vibrate) {
    try { navigator.vibrate(ms); } catch {}
  }
}

function addLog(dir, payload) {
  const t = new Date().toLocaleTimeString('en-GB', { hour12: false });
  state.logs.push({ t, dir, payload });
  if (state.logs.length > 80) state.logs.shift();
  renderLogs();
}

function renderLogs() {
  const box = $('log-list');
  if (!box) return;
  box.innerHTML = state.logs
    .map((e) => `<div class="log-${e.dir.toLowerCase()}">${e.t} <b>${e.dir}</b> ${escapeHtml(e.payload)}</div>`)
    .join('');
  box.scrollTop = box.scrollHeight;
}

function escapeHtml(s) {
  return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}

function sendPacket(raw) {
  addLog('TX', raw.replace(/\n/g, '\\n'));
  if (!state.bleChar) return;
  const bytes = new TextEncoder().encode(raw);
  txQueue = txQueue.then(async () => {
    try {
      if (state.bleChar.properties.writeWithoutResponse && state.bleChar.writeValueWithoutResponse) {
        await state.bleChar.writeValueWithoutResponse(bytes);
      } else {
        await state.bleChar.writeValue(bytes);
      }
    } catch (err) {
      addLog('SYS', 'BLE TX failed: ' + (err?.message || 'disconnected'));
    }
  });
}

function computeDrive() {
  const c = state.cfg;
  const l = state.left || (state.gyro && state.tiltDir < 0);
  const r = state.right || (state.gyro && state.tiltDir > 0);
  let token = c.stop;
  let cmd = 'STOP';

  if (!state.park) {
    if (state.fwd && l) { token = c.forwardLeft; cmd = 'FL'; }
    else if (state.fwd && r) { token = c.forwardRight; cmd = 'FR'; }
    else if (state.back && l) { token = c.backwardLeft; cmd = 'BL'; }
    else if (state.back && r) { token = c.backwardRight; cmd = 'BR'; }
    else if (state.fwd) { token = c.forward; cmd = 'F'; }
    else if (state.back) { token = c.backward; cmd = 'B'; }
    else if (l) { token = c.left; cmd = 'L'; }
    else if (r) { token = c.right; cmd = 'R'; }
  }

  if (cmd === 'STOP' && !state.autoStop && !state.park) return;

  if (token !== state.activeToken) {
    state.activeToken = token;
    sendPacket(token);
  }
  updateDriveUi(cmd, l, r);
}

function updateDriveUi(cmd, effL, effR) {
  const tok = $('cmd-token');
  tok.textContent = state.activeToken.slice(0, 2);
  tok.classList.toggle('stop', cmd === 'STOP');

  document.querySelector('[data-drive="F"]').classList.toggle('pressed', state.fwd);
  document.querySelector('[data-drive="B"]').classList.toggle('pressed', state.back);
  document.querySelector('[data-drive="L"]').classList.toggle('pressed', effL);
  document.querySelector('[data-drive="R"]').classList.toggle('pressed', effR);

  const eff = Math.min(255, Math.round(state.pwm * (state.drift ? 1.15 : 1)));
  const turn = Math.round(eff * 0.45);
  let lm = 0, rm = 0;
  if (cmd === 'F') { lm = eff; rm = eff; }
  else if (cmd === 'B') { lm = -eff; rm = -eff; }
  else if (cmd === 'L') { lm = -eff; rm = eff; }
  else if (cmd === 'R') { lm = eff; rm = -eff; }
  else if (cmd === 'FL') { lm = turn; rm = eff; }
  else if (cmd === 'FR') { lm = eff; rm = turn; }
  else if (cmd === 'BL') { lm = -turn; rm = -eff; }
  else if (cmd === 'BR') { lm = -eff; rm = -turn; }

  $('left-pwm-val').textContent = lm;
  $('right-pwm-val').textContent = rm;
  $('left-pwm-fill').style.width = `${Math.round((Math.abs(lm) / 255) * 100)}%`;
  $('right-pwm-fill').style.width = `${Math.round((Math.abs(rm) / 255) * 100)}%`;
  $('left-pwm-fill').style.background = lm < 0 ? 'var(--warning)' : 'var(--primary)';
  $('right-pwm-fill').style.background = rm < 0 ? 'var(--warning)' : 'var(--primary)';
}

function renderSpeedUi() {
  const isPwm = state.speedMode === 'pwm';
  const slider = $('speed-slider');
  slider.max = isPwm ? '255' : '10';
  slider.value = isPwm ? String(state.pwm) : String(state.lvl10);

  const pct = Math.round((state.pwm / 255) * 100);
  $('speed-val').textContent = isPwm ? state.pwm : state.lvl10;
  $('speed-max').textContent = isPwm ? '/255' : '/10';
  $('speed-sub').textContent = isPwm
    ? `Lv ${state.lvl10}/10 • ${pct}% PWM`
    : `${state.pwm} PWM • ${pct}%`;

  const fillPct = isPwm ? (state.pwm / 255) * 100 : (state.lvl10 / 10) * 100;
  slider.style.background = `linear-gradient(90deg, var(--primary) 0%, var(--primary) ${fillPct}%, var(--track) ${fillPct}%)`;

  $('scale-255').classList.toggle('active', isPwm);
  $('scale-10').classList.toggle('active', !isPwm);
  $('scale-255').setAttribute('aria-selected', String(isPwm));
  $('scale-10').setAttribute('aria-selected', String(!isPwm));

  const markers = isPwm ? ['0', '64', '128', '192', '255'] : ['0', '2', '5', '8', '10'];
  $('speed-markers').innerHTML = markers.map((m) => `<span>${m}</span>`).join('');

  const tickCount = isPwm ? 24 : 10;
  const ticksHtml = [];
  for (let i = 0; i <= tickCount; i++) {
    const major = isPwm ? i % 6 === 0 : i % 2 === 0;
    const lit = (i / tickCount) * 100 <= fillPct + 0.5;
    ticksHtml.push(`<span class="speed-tick ${major ? 'major' : ''} ${lit ? 'lit' : ''}"></span>`);
  }
  $('speed-ticks').innerHTML = ticksHtml.join('');
}

function txSpeed(immediate = false) {
  clearTimeout(speedTimer);
  const run = () => {
    if (state.speedMode === '10' && state.cfg.useClassic10) {
      sendPacket(state.lvl10 >= 10 ? 'q' : String(state.lvl10));
    } else {
      sendPacket(`${state.cfg.pwmPrefix}${state.pwm}\n`);
    }
  };
  if (immediate) run();
  else speedTimer = setTimeout(run, 45);
}

function setPwm(v) {
  state.pwm = Math.min(255, Math.max(0, Math.round(v)));
  state.lvl10 = pwmTo10(state.pwm);
  renderSpeedUi();
  computeDrive();
  txSpeed(false);
}

function setLvl10(v) {
  state.lvl10 = Math.min(10, Math.max(0, Math.round(v)));
  state.pwm = lvl10ToPwm(state.lvl10);
  renderSpeedUi();
  computeDrive();
  txSpeed(false);
}

function updateBtBadge() {
  const badge = $('bt-badge');
  const btn = $('btn-bt');
  badge.classList.remove('disconnected', 'connected', 'sim');
  btn.classList.remove('active', 'warn-active');

  if (state.bleChar) {
    badge.classList.add('connected');
    badge.textContent = '✓';
    btn.classList.add('active');
  } else if (state.simMode) {
    badge.classList.add('sim');
    badge.textContent = '•';
    btn.classList.add('warn-active');
  } else {
    badge.classList.add('disconnected');
    badge.textContent = '✕';
  }
}

async function acquireWakeLock() {
  try {
    if ('wakeLock' in navigator && !wakeLock) {
      wakeLock = await navigator.wakeLock.request('screen');
      wakeLock.addEventListener('release', () => { wakeLock = null; });
    }
  } catch {}
}

async function releaseWakeLock() {
  try {
    if (wakeLock) { await wakeLock.release(); wakeLock = null; }
  } catch {}
}

async function disconnectBle() {
  if (state.bleChar) {
    try { sendPacket(state.cfg.stop || 'S'); } catch {}
  }
  try {
    if (state.bleDevice?.gatt?.connected) state.bleDevice.gatt.disconnect();
  } catch {}
  state.bleChar = null;
  state.bleDevice = null;
  await releaseWakeLock();
  updateBtBadge();
  $('bt-enable').textContent = I18N[state.language]?.enable || 'CONNECT';
  addLog('SYS', 'BLE disconnected (STOP sent)');
  showToast('Disconnected');
}

async function connectWebBluetooth() {
  if (state.bleChar) {
    await disconnectBle();
    $('bt-modal').classList.add('hidden');
    return;
  }
  if (!navigator.bluetooth) {
    showToast('Web Bluetooth needs Chrome on Android / Desktop');
    addLog('SYS', 'Web Bluetooth API unavailable in this browser');
    $('bt-modal').classList.add('hidden');
    return;
  }
  try {
    addLog('SYS', 'Opening mobile Bluetooth scanner…');
    const device = await navigator.bluetooth.requestDevice({
      acceptAllDevices: true,
      optionalServices: BLE_UART_SERVICES,
    });
    device.addEventListener('gattserverdisconnected', () => {
      state.bleChar = null;
      state.bleDevice = null;
      releaseWakeLock();
      updateBtBadge();
      $('bt-enable').textContent = I18N[state.language]?.enable || 'CONNECT';
      addLog('SYS', 'BLE link lost');
      showToast('Link lost');
    });
    const server = await device.gatt.connect();
    let activeSvc = null;
    let txChar = null;
    for (const svcUuid of BLE_UART_SERVICES) {
      try {
        const svc = await server.getPrimaryService(svcUuid);
        for (const chUuid of BLE_TX_CHARS) {
          try {
            txChar = await svc.getCharacteristic(chUuid);
            activeSvc = svc;
            break;
          } catch {}
        }
        if (txChar) break;
      } catch {}
    }
    if (!txChar) throw new Error('UART TX characteristic not found on device');

    // Subscribe to live RX telemetry notifications if exposed
    if (activeSvc) {
      for (const rxUuid of BLE_RX_CHARS) {
        try {
          const rxChar = await activeSvc.getCharacteristic(rxUuid);
          if (rxChar.properties.notify) {
            await rxChar.startNotifications();
            rxChar.addEventListener('characteristicvaluechanged', (ev) => {
              const text = new TextDecoder().decode(ev.target.value).trim();
              if (text) addLog('RX', text);
            });
            break;
          }
        } catch {}
      }
    }

    state.bleDevice = device;
    state.bleChar = txChar;
    state.simMode = false;
    $('opt-sim').checked = false;
    await acquireWakeLock();
    updateBtBadge();
    $('bt-enable').textContent = 'DISCONNECT';
    addLog('SYS', `Linked to ${device.name || 'BLE RC Car'} (RX active)`);
    showToast(`Linked: ${device.name || 'BLE Car'}`);
    $('bt-modal').classList.add('hidden');
  } catch (err) {
    addLog('SYS', err?.message || 'Bluetooth cancelled');
    showToast(err?.name === 'NotFoundError' ? 'Scan cancelled' : 'Connection failed');
  }
}

// Safety failsafe: auto-stop RC car if mobile browser goes into background
document.addEventListener('visibilitychange', () => {
  if (document.hidden && state.bleChar) {
    state.fwd = false; state.back = false; state.left = false; state.right = false;
    state.activeToken = state.cfg.stop || 'S';
    sendPacket(state.activeToken);
    updateDriveUi('STOP', false, false);
  }
});

function applyLanguage(lang) {
  state.language = lang;
  const dict = I18N[lang] || I18N.en;
  document.querySelectorAll('[data-i18n]').forEach((el) => {
    const k = el.getAttribute('data-i18n');
    if (dict[k]) el.textContent = dict[k];
  });
}

function bindPadZone(selector, key) {
  const el = document.querySelector(selector);
  const down = (e) => {
    e.preventDefault();
    haptic(20);
    if (key === 'fwd') { state.fwd = true; state.back = false; state.park = false; $('btn-park').classList.remove('danger-active'); }
    if (key === 'back') { state.back = true; state.fwd = false; state.park = false; $('btn-park').classList.remove('danger-active'); }
    if (key === 'left') { state.left = true; state.right = false; }
    if (key === 'right') { state.right = true; state.left = false; }
    computeDrive();
  };
  const up = (e) => {
    e.preventDefault();
    state[key] = false;
    computeDrive();
  };
  el.addEventListener('pointerdown', down);
  el.addEventListener('pointerup', up);
  el.addEventListener('pointercancel', up);
  el.addEventListener('pointerleave', up);
}

// Wire controls
bindPadZone('[data-drive="F"]', 'fwd');
bindPadZone('[data-drive="B"]', 'back');
bindPadZone('[data-drive="L"]', 'left');
bindPadZone('[data-drive="R"]', 'right');

// Keyboard support (WASD + Arrows)
window.addEventListener('keydown', (e) => {
  if (e.target.tagName === 'INPUT') return;
  const k = e.key.toLowerCase();
  if (k === 'w' || k === 'arrowup') { state.fwd = true; state.back = false; computeDrive(); }
  if (k === 's' || k === 'arrowdown') { state.back = true; state.fwd = false; computeDrive(); }
  if (k === 'a' || k === 'arrowleft') { state.left = true; state.right = false; computeDrive(); }
  if (k === 'd' || k === 'arrowright') { state.right = true; state.left = false; computeDrive(); }
});
window.addEventListener('keyup', (e) => {
  if (e.target.tagName === 'INPUT') return;
  const k = e.key.toLowerCase();
  if (k === 'w' || k === 'arrowup') { state.fwd = false; computeDrive(); }
  if (k === 's' || k === 'arrowdown') { state.back = false; computeDrive(); }
  if (k === 'a' || k === 'arrowleft') { state.left = false; computeDrive(); }
  if (k === 'd' || k === 'arrowright') { state.right = false; computeDrive(); }
});

// Speed controller events
$('scale-255').addEventListener('click', () => { state.speedMode = 'pwm'; renderSpeedUi(); txSpeed(true); });
$('scale-10').addEventListener('click', () => { state.speedMode = '10'; renderSpeedUi(); txSpeed(true); });
$('speed-slider').addEventListener('input', (e) => {
  const v = Number(e.target.value);
  if (state.speedMode === 'pwm') setPwm(v);
  else setLvl10(v);
});
$('speed-dec').addEventListener('click', () => {
  haptic(14);
  if (state.speedMode === 'pwm') setPwm(state.pwm - 5);
  else setLvl10(state.lvl10 - 1);
});
$('speed-inc').addEventListener('click', () => {
  haptic(14);
  if (state.speedMode === 'pwm') setPwm(state.pwm + 5);
  else setLvl10(state.lvl10 + 1);
});

// Top bar toggles
$('btn-rear-light').addEventListener('click', (e) => {
  state.rearLight = !state.rearLight;
  e.currentTarget.classList.toggle('active', state.rearLight);
  sendPacket(state.rearLight ? 'U' : 'u');
});
$('btn-headlight').addEventListener('click', (e) => {
  state.headlight = !state.headlight;
  e.currentTarget.classList.toggle('active', state.headlight);
  sendPacket(state.headlight ? 'W' : 'w');
});
$('btn-park').addEventListener('click', (e) => {
  state.park = !state.park;
  e.currentTarget.classList.toggle('danger-active', state.park);
  sendPacket(state.park ? 'P' : state.cfg.stop);
  computeDrive();
});
$('btn-hazard').addEventListener('click', (e) => {
  state.hazard = !state.hazard;
  sendPacket(state.hazard ? 'X' : 'x');
  clearInterval(hazardTimer);
  if (state.hazard) {
    let on = true;
    e.currentTarget.classList.add('warn-active');
    hazardTimer = setInterval(() => {
      on = !on;
      $('btn-hazard').classList.toggle('warn-active', on);
    }, 480);
  } else {
    e.currentTarget.classList.remove('warn-active');
  }
});
$('btn-drift').addEventListener('click', (e) => {
  state.drift = !state.drift;
  e.currentTarget.classList.toggle('warn-active', state.drift);
  $('boost-chip').classList.toggle('hidden', !state.drift);
  document.querySelector('.speed-panel').classList.toggle('boosted', state.drift);
  sendPacket(state.drift ? 'D' : 'd');
  computeDrive();
});
$('btn-horn').addEventListener('pointerdown', (e) => { e.preventDefault(); haptic(35); e.currentTarget.classList.add('active'); sendPacket('V'); });
const hornUp = (e) => { e.preventDefault(); e.currentTarget.classList.remove('active'); sendPacket('v'); };
$('btn-horn').addEventListener('pointerup', hornUp);
$('btn-horn').addEventListener('pointercancel', hornUp);

const onDeviceTilt = (ev) => {
  if (!state.gyro) return;
  const gamma = ev.gamma ?? 0;
  const deadzone = 20 - state.sensitivity * 14;
  const dir = gamma < -deadzone ? -1 : gamma > deadzone ? 1 : 0;
  if (dir !== state.tiltDir) { state.tiltDir = dir; computeDrive(); }
};
$('btn-gyro').addEventListener('click', async (e) => {
  state.gyro = !state.gyro;
  if (state.gyro && typeof DeviceOrientationEvent?.requestPermission === 'function') {
    try { await DeviceOrientationEvent.requestPermission(); } catch {}
  }
  e.currentTarget.classList.toggle('active', state.gyro);
  if (state.gyro) {
    window.addEventListener('deviceorientation', onDeviceTilt);
    showToast('Tilt steering enabled');
  } else {
    window.removeEventListener('deviceorientation', onDeviceTilt);
    state.tiltDir = 0;
    computeDrive();
  }
});

// Dock
$('dock-toggle').addEventListener('click', () => {
  state.dockOpen = !state.dockOpen;
  $('dock-bar').classList.toggle('hidden', !state.dockOpen);
  $('dock-chevron').textContent = state.dockOpen ? '⌄' : '⌃';
});
document.querySelectorAll('.fn-key').forEach((btn) => {
  btn.addEventListener('click', () => {
    const n = btn.getAttribute('data-fn');
    state.fn[n] = !state.fn[n];
    btn.classList.toggle('active', state.fn[n]);
    sendPacket(n);
    showToast(`F${n} ${state.fn[n] ? 'ON' : 'OFF'}`);
  });
});

// Drawer
const setDrawer = (open) => {
  $('settings-drawer').classList.toggle('open', open);
  $('drawer-backdrop').classList.toggle('hidden', !open);
};
$('btn-menu').addEventListener('click', () => setDrawer(true));
$('drawer-close').addEventListener('click', () => setDrawer(false));
$('drawer-backdrop').addEventListener('click', () => setDrawer(false));

$('mode-basic').addEventListener('click', () => {
  state.mode = 'basic';
  $('mode-basic').classList.add('active');
  $('mode-advanced').classList.remove('active');
  $('advanced-motors').classList.add('hidden');
});
$('mode-advanced').addEventListener('click', () => {
  state.mode = 'advanced';
  $('mode-advanced').classList.add('active');
  $('mode-basic').classList.remove('active');
  $('advanced-motors').classList.remove('hidden');
});
$('opt-vibration').addEventListener('change', (e) => { state.vibration = e.target.checked; if (state.vibration) haptic(40); });
$('opt-haptics').addEventListener('change', (e) => { state.haptics = e.target.checked; });
$('opt-darkmode').addEventListener('change', (e) => {
  state.darkMode = e.target.checked;
  document.body.classList.toggle('light', !state.darkMode);
});
$('opt-language').addEventListener('change', (e) => applyLanguage(e.target.value));
$('more-toggle').addEventListener('click', () => {
  const hidden = $('more-body').classList.toggle('hidden');
  $('more-arrow').textContent = hidden ? '⌄' : '⌃';
});
$('opt-autostop').addEventListener('change', (e) => { state.autoStop = e.target.checked; });
$('opt-sensitivity').addEventListener('input', (e) => {
  state.sensitivity = Number(e.target.value) / 100;
  $('sens-val').textContent = `${e.target.value}%`;
});
$('opt-sim').addEventListener('change', (e) => {
  state.simMode = e.target.checked;
  updateBtBadge();
  addLog('SYS', state.simMode ? 'Local Monitor Mode ON' : 'Local Monitor Mode OFF');
});

// Bluetooth modal
$('btn-bt').addEventListener('click', () => $('bt-modal').classList.remove('hidden'));
$('bt-cancel').addEventListener('click', () => $('bt-modal').classList.add('hidden'));
$('bt-enable').addEventListener('click', connectWebBluetooth);

// Terminal modal
const openTerminal = () => {
  $('cfg-f').value = state.cfg.forward;
  $('cfg-b').value = state.cfg.backward;
  $('cfg-l').value = state.cfg.left;
  $('cfg-r').value = state.cfg.right;
  $('cfg-s').value = state.cfg.stop;
  $('cfg-fl').value = state.cfg.forwardLeft;
  $('cfg-fr').value = state.cfg.forwardRight;
  $('cfg-bl').value = state.cfg.backwardLeft;
  $('cfg-br').value = state.cfg.backwardRight;
  $('cfg-pre').value = state.cfg.pwmPrefix;
  $('cfg-classic10').checked = state.cfg.useClassic10;
  $('terminal-modal').classList.remove('hidden');
};
$('btn-terminal').addEventListener('click', openTerminal);
$('btn-cmd-badge').addEventListener('click', openTerminal);
$('term-close').addEventListener('click', () => $('terminal-modal').classList.add('hidden'));
$('tab-log').addEventListener('click', () => {
  $('tab-log').classList.add('active'); $('tab-map').classList.remove('active');
  $('pane-log').classList.remove('hidden'); $('pane-map').classList.add('hidden');
});
$('tab-map').addEventListener('click', () => {
  $('tab-map').classList.add('active'); $('tab-log').classList.remove('active');
  $('pane-map').classList.remove('hidden'); $('pane-log').classList.add('hidden');
});
$('btn-clear-log').addEventListener('click', () => { state.logs = []; renderLogs(); });
$('btn-send-cmd').addEventListener('click', () => {
  const v = $('manual-cmd').value.trim();
  if (!v) return;
  sendPacket(v);
  $('manual-cmd').value = '';
});
$('cfg-reset').addEventListener('click', () => { state.cfg = { ...DEFAULT_CFG }; openTerminal(); showToast('Defaults restored'); });
$('cfg-save').addEventListener('click', () => {
  state.cfg = {
    forward: $('cfg-f').value || 'F',
    backward: $('cfg-b').value || 'B',
    left: $('cfg-l').value || 'L',
    right: $('cfg-r').value || 'R',
    stop: $('cfg-s').value || 'S',
    forwardLeft: $('cfg-fl').value || 'G',
    forwardRight: $('cfg-fr').value || 'I',
    backwardLeft: $('cfg-bl').value || 'H',
    backwardRight: $('cfg-br').value || 'J',
    pwmPrefix: $('cfg-pre').value ?? 'M',
    useClassic10: $('cfg-classic10').checked,
  };
  $('terminal-modal').classList.add('hidden');
  showToast('Command map saved');
});

// PWA Service Worker & Install App flow
let deferredInstallPrompt = null;
const installBtn = $('btn-install-app');

if ('serviceWorker' in navigator) {
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('/sw.js').catch(() => {});
  });
}

window.addEventListener('beforeinstallprompt', (e) => {
  e.preventDefault();
  deferredInstallPrompt = e;
  if (installBtn) installBtn.classList.remove('hidden');
  showToast('Tap Menu → Install App');
});

window.addEventListener('appinstalled', () => {
  deferredInstallPrompt = null;
  if (installBtn) installBtn.classList.add('hidden');
  showToast('ApexRC installed!');
  addLog('SYS', 'App installed to home screen');
});

if (installBtn) {
  installBtn.addEventListener('click', async () => {
    if (!deferredInstallPrompt) {
      showToast('Use browser menu → Add to Home Screen');
      return;
    }
    deferredInstallPrompt.prompt();
    const { outcome } = await deferredInstallPrompt.userChoice;
    if (outcome === 'accepted') {
      installBtn.classList.add('hidden');
    }
    deferredInstallPrompt = null;
  });
}

// Boot
renderSpeedUi();
updateBtBadge();
addLog('SYS', `ApexRC Web ready • Speed ${state.pwm}/255 (Lv ${state.lvl10}/10)`);
