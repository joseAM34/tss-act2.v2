'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const vm = require('node:vm');
const fs = require('node:fs');

test('Solo cuentan respuestas visibles con contenido, incluso en encuestas opcionales', () => {
  const listeners = {};
  const message = { focus() { this.focused = true; } };
  const text = { type: 'text', value: ' \u00a0\u200b\ufeff', setCustomValidity(error) { this.error = error; } };
  const feedback = {};
  text.setAttribute = (key, value) => { text[key] = value; };
  const choice = { type: 'radio', value: 'SI', checked: false };
  const question = (id, input, data = {}) => ({
    dataset: { questionId: id, ...data },
    closest: () => ({ querySelector: () => null }),
    querySelectorAll: () => [input],
    querySelector: selector => selector === '[data-format-error]' ? feedback : null
  });
  const questions = [question('interes', choice), question('detalle', text, {
    dependsOn: 'interes', dependsValue: 'SI', required: 'true'
  })];
  const form = {
    dataset: {},
    querySelectorAll: () => questions,
    querySelector: selector => selector === '[data-empty-survey]' ? message : null,
    addEventListener: (name, handler) => { listeners[name] = handler; }
  };
  const document = { querySelector: selector => selector === '[data-survey-form]' ? form : null };
  vm.runInNewContext(fs.readFileSync(require.resolve('../../main/resources/static/js/app.js'), 'utf8'), { document, URL });
  const blocked = () => {
    let stopped = false;
    listeners.submit({ preventDefault() { stopped = true; } });
    return stopped;
  };
  assert.equal(blocked(), true);
  assert.equal(message.focused, true);
  choice.checked = true;
  listeners.change();
  assert.equal(message.hidden, true);
  assert.ok(text.error);
  text.minLength = 3;
  text.value = 'ab';
  listeners.input();
  assert.match(text.error, /3 caracteres/);
  text.value = 'Ingeniería de Software';
  listeners.input();
  assert.equal(text.error, '');
  assert.equal(blocked(), false);
  for (const [type, bad, good] of [
    ['tel', '-----', '+591 70000000'],
    ['email', 'usuario@dominio', 'prueba@example.org'],
    ['url', 'ftp://example.org', 'https://example.org'],
    ['text', 'a\u0007b', 'C++']
  ]) {
    text.type = type;
    text.value = bad;
    listeners.input({target: text});
    assert.equal(feedback.hidden, false);
    assert.equal(feedback.textContent, text.error);
    assert.equal(text['aria-invalid'], 'true');
    assert.ok(text.error);
    text.value = good;
    listeners.input({target: text});
    assert.equal(feedback.hidden, true);
    assert.equal(text['aria-invalid'], 'false');
    assert.equal(text.error, '');
  }
  choice.checked = false;
  listeners.change();
  assert.equal(text.disabled, true);
  assert.equal(blocked(), true);
});

test('al cambiar de perfil se desactivan ramas anidadas y sus enlaces', () => {
  const listeners = {};
  const questions = [], links = {};
  function add(id, type, value, dependsOn, dependsValue) {
    const input = {type, value, checked: true};
    const heading = {id};
    links[id] = {};
    const question = {
      dataset: {questionId: id, dependsOn, dependsValue, required: 'true'},
      closest: () => ({querySelector: () => heading}),
      querySelectorAll: () => [input], querySelector: () => null
    };
    questions.push(question);
    return {question, input, heading};
  }
  const profile = add('perfil', 'select', 'EMPLEADO');
  const business = add('negocio', 'radio', 'SI', 'perfil', 'EMPRENDIMIENTO');
  const funding = add('fuente', 'select', 'PROPIA', 'negocio', 'SI');
  const active = add('actividad', 'select', 'ACTUAL', 'perfil', 'EMPLEADO|EMPRENDIMIENTO');
  const form = {
    dataset: {}, querySelectorAll: () => questions,
    querySelector: selector => selector === '[data-empty-survey]' ? {} : null,
    addEventListener: (name, handler) => { listeners[name] = handler; }
  };
  const document = {querySelector: selector => {
    if (selector === '[data-survey-form]') return form;
    const match = selector.match(/#(\w+)/);
    return match ? links[match[1]] : null;
  }};
  vm.runInNewContext(fs.readFileSync(require.resolve('../../main/resources/static/js/app.js'), 'utf8'), { document });
  assert.equal(active.input.disabled, false);
  assert.equal(business.heading.hidden, true);
  assert.equal(funding.input.disabled, true);
  profile.input.value = 'EMPRENDIMIENTO';
  listeners.change();
  assert.equal(funding.input.required, true);
  assert.equal(links.fuente.hidden, false);
  assert.equal(active.input.disabled, false);
  profile.input.value = 'DESEMPLEADO';
  listeners.change();
  assert.equal(active.input.disabled, true);
  assert.equal(funding.input.disabled, true);
  assert.equal(funding.input.required, false);
  assert.equal(links.fuente.hidden, true);
});
