/* Solo detecta revisiones. No confirma guardados ni reemplaza datos de la pantalla. */
(() => {
  'use strict';
  const INTERVAL = 12 * 60 * 1000;
  function createChecker({url, revision, fetcher, visible, online, now = Date.now, report}) {
    const baseline = `"${revision}"`;
    let latest = baseline, checkedAt = now(), busy = false, failures = 0;
    return {
      async check(manual = false) {
        if (busy || !visible()) return;
        if (!online()) { report('offline'); return; }
        const delay = INTERVAL * Math.min(8, 2 ** failures);
        if (!manual && now() - checkedAt < delay) return;
        busy = true;
        checkedAt = now();
        report('checking');
        try {
          const response = await fetcher(url, {
            credentials: 'same-origin', cache: 'no-store', redirect: 'error',
            headers: {'If-None-Match': latest}, signal: AbortSignal.timeout(45000)
          });
          if (response.status !== 200 && response.status !== 304) throw new Error('No confirmado');
          const etag = response.headers.get('ETag');
          if (response.status === 200 && !etag) throw new Error('Falta revisión');
          if (etag) latest = etag;
          failures = 0;
          report(latest === baseline ? 'unchanged' : 'changed', now());
        } catch (_) {
          failures = Math.min(failures + 1, 3);
          report('error');
        } finally { busy = false; }
      }
    };
  }
  if (typeof module !== 'undefined' && module.exports) module.exports = {createChecker, INTERVAL};
  if (typeof document === 'undefined') return;
  const root = document.querySelector('[data-change-check]');
  if (!root) return;
  const button = root.querySelector('[data-check-now]');
  const status = root.querySelector('[data-check-status]');
  const time = root.querySelector('[data-check-time]');
  const messages = {
    offline: 'Sin conexión. Comprobación pendiente.', checking: 'Verificando cambios…',
    unchanged: 'Sin cambios desde la carga de esta página.',
    changed: 'Hay cambios en el sistema. Guarda tu trabajo antes de volver a cargar la vista. Las capturas se conservan.',
    error: 'No se pudo comprobar. Puedes volver a intentarlo; no se confirmó ninguna actualización.'
  };
  const checker = createChecker({
    url: root.dataset.revisionUrl, revision: root.dataset.revision,
    fetcher: (...args) => fetch(...args), visible: () => document.visibilityState === 'visible',
    online: () => navigator.onLine,
    report(state, timestamp) {
      button.disabled = state === 'checking';
      status.textContent = messages[state];
      if (timestamp) time.textContent = 'Última comprobación: ' + new Date(timestamp).toLocaleString('es-BO');
    }
  });
  button.addEventListener('click', () => checker.check(true));
  setInterval(() => checker.check(), INTERVAL);
  document.addEventListener('visibilitychange', () => checker.check());
  window.addEventListener('online', () => checker.check());
})();
