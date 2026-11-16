const test = require('node:test');
const assert = require('node:assert/strict');
const {createChecker, INTERVAL} = require('../../main/resources/static/js/change-check.js');

function fixture() {
  const f = {clock: 0, visible: true, online: true, calls: 0, states: [], etag: '"a"', code: 304};
  f.checker = createChecker({url: '/revision', revision: 'a', now: () => f.clock,
    visible: () => f.visible, online: () => f.online,
    report: state => f.states.push(state), fetcher: async (_, options) => {
      f.calls++; f.options = options;
      return {status: f.code, headers: {get: () => f.etag}};
    }});
  return f;
}
test('espera doce minutos; oculta y offline no consultan; manual permite anticipar', async () => {
  const f = fixture();
  await f.checker.check(); assert.equal(f.calls, 0);
  f.clock = INTERVAL; f.visible = false;
  await f.checker.check(); assert.equal(f.calls, 0);
  f.visible = true; f.online = false;
  await f.checker.check(); assert.equal(f.calls, 0);
  f.online = true; await f.checker.check(); assert.equal(f.calls, 1);
  assert.equal(f.options.headers['If-None-Match'], '"a"');
  await f.checker.check(); assert.equal(f.calls, 1);
  await f.checker.check(true); assert.equal(f.calls, 2);
});
test('un 304 posterior no oculta cambios todavía no cargados en pantalla', async () => {
  const f = fixture(); f.code = 200; f.etag = '"b"';
  await f.checker.check(true); assert.equal(f.states.at(-1), 'changed');
  f.code = 304; await f.checker.check(true);
  assert.equal(f.options.headers['If-None-Match'], '"b"');
  assert.equal(f.states.at(-1), 'changed');
});
test('error no confirma actualización y espacia los intentos', async () => {
  const f = fixture(); f.code = 503;
  await f.checker.check(true); assert.equal(f.states.at(-1), 'error');
  f.clock = INTERVAL; await f.checker.check(); assert.equal(f.calls, 1);
  f.clock = INTERVAL * 2; await f.checker.check(); assert.equal(f.calls, 2);
});
test('no solapa peticiones y no interpreta una pantalla de login como actualización', async () => {
  let finish, calls = 0;
  const states = [];
  const checker = createChecker({url: '/revision', revision: 'a', visible: () => true,
    online: () => true, report: state => states.push(state), fetcher: () => {
      calls++; return new Promise(resolve => { finish = resolve; });
    }});
  const pending = checker.check(true);
  await checker.check(true); assert.equal(calls, 1);
  finish({status: 200, headers: {get: () => null}});
  await pending; assert.equal(states.at(-1), 'error');
});
