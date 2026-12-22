// Stands in for Cardo when a creation is opened in a browser: what it saves stays in that browser.
(() => {
  'use strict';
  const key = 'cardo ' + document.title;
  Object.defineProperty(window, 'cardo', {
    value: Object.freeze({
      lang: navigator.language.startsWith('es') ? 'es' : 'en',
      load() {
        try { return JSON.parse(localStorage.getItem(key)); } catch { return null; }
      },
      save(value) {
        try { localStorage.setItem(key, JSON.stringify(value)); } catch { /* The browser keeps nothing for this page. */ }
      },
      vibrate(milliseconds = 40) { navigator.vibrate?.(Math.min(500, milliseconds)); },
      share(text) {
        if (navigator.share) navigator.share({ text: String(text) }).catch(() => {});
        else navigator.clipboard?.writeText(String(text));
      },
    }),
  });
  document.addEventListener('DOMContentLoaded', () => { document.documentElement.lang ||= cardo.lang; });
})();
