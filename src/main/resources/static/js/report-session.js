'use strict';

function createReportSession({owner, fetcher, endpoint, updateToken, report}) {
  let blocked = false, pending = false, unavailable = false;
  return {
    blocked: () => blocked,
    unavailable: () => unavailable,
    require() { blocked = true; report('required'); },
    markUnavailable() { unavailable = true; report('unavailable'); },
    async reconnect() {
      if (pending) return false;
      pending = true; report('checking');
      try {
        const response = await fetcher(endpoint, {credentials:'same-origin', cache:'no-store',
          headers:{Accept:'application/json'}, signal:AbortSignal.timeout(45000)});
        if (response.redirected || response.status === 401 || response.status === 403) {
          blocked = true; report('required'); return false;
        }
        if (!response.ok || !response.headers.get('Content-Type')?.includes('application/json')) throw Error('Sin respuesta válida');
        const data = await response.json();
        if (data.owner !== owner) { blocked = true; report('different'); return false; }
        if (data.csrfHeader !== 'X-CSRF-TOKEN' || typeof data.csrfToken !== 'string' || !data.csrfToken) throw Error('Token no válido');
        updateToken(data.csrfToken); blocked = false; unavailable = false; report('restored'); return true;
      } catch (_) { unavailable = true; report('unavailable'); return false; }
      finally { pending = false; }
    }
  };
}
if (typeof module !== 'undefined') module.exports = {createReportSession};
if (typeof window !== 'undefined') window.ReportSession = {createReportSession};
