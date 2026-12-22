// What a creation can ask of Cardo. The box writes the values in capitals when it serves this file.
(() => {
  'use strict';
  // The box refuses these in any case. Without them a page finds out at once, instead of waiting for an answer.
  for (const name of ['RTCPeerConnection', 'webkitRTCPeerConnection', 'RTCDataChannel', 'WebTransport', 'WebSocket', 'EventSource',
    'XMLHttpRequest', 'fetch', 'fetchLater', 'Worker', 'SharedWorker', 'Notification', 'PaymentRequest']) delete window[name];

  let saved = SAVED;
  let port = null;
  let changed = false;
  let timer = 0;
  const waiting = [];

  const send = (message) => {
    if (port) port.postMessage(message);
    else if (waiting.length < 100) waiting.push(message);
  };
  const flush = () => {
    if (!changed) return;
    changed = false;
    send('save:' + saved);
  };

  // Cardo hands over the only way out once the page is there.
  addEventListener('message', function first(event) {
    if (port || event.source || event.ports.length !== 1) return;
    event.stopImmediatePropagation();
    removeEventListener('message', first);
    port = event.ports[0];
    waiting.splice(0).forEach(send);
  });
  addEventListener('pagehide', flush);
  document.addEventListener('visibilitychange', flush);

  Object.defineProperty(window, 'cardo', {
    value: Object.freeze({
      lang: LANGUAGE,
      load() {
        try { return saved === null ? null : JSON.parse(saved); } catch { return null; }
      },
      save(value) {
        const text = JSON.stringify(value);
        if (text === undefined) throw new TypeError('cardo.save() takes a value that JSON can hold');
        if (new Blob([text]).size > LIMIT) throw new RangeError('cardo.save() takes up to ' + LIMIT / 1024 + ' KB');
        saved = text;
        changed = true;
        // The first change goes at once. While more keep coming, the last one goes every so often.
        if (timer) return;
        flush();
        timer = setTimeout(() => { timer = 0; flush(); }, 200);
      },
      vibrate(milliseconds = 40) { send('vibrate:' + Math.round(milliseconds)); },
      share(text) { send('share:' + text); },
    }),
  });

  // Nobody hears a creation that is out of sight.
  const sounds = [];
  let hushed = [];
  if (window.AudioContext) {
    window.AudioContext = window.webkitAudioContext = class AudioContext extends window.AudioContext {
      constructor(...options) {
        super(...options);
        sounds.push(this);
      }
    };
  }
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) {
      hushed = sounds.filter((one) => one.state === 'running');
      hushed.forEach((one) => one.suspend());
    } else hushed.splice(0).forEach((one) => one.resume());
  });

  // Asking for a random name is common and this page is not where browsers offer it.
  if (!crypto.randomUUID) {
    crypto.randomUUID = () => '10000000-1000-4000-8000-100000000000'.replace(/[018]/g,
      (c) => (+c ^ crypto.getRandomValues(new Uint8Array(1))[0] & 15 >> +c / 4).toString(16));
  }
  document.addEventListener('DOMContentLoaded', () => { document.documentElement.lang ||= cardo.lang; });
})();
