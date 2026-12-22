'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const {mountSimulationForm} = require('../../main/resources/static/js/workspace-simulation.js');

class Element {
  constructor(attributes = {}) { this.listeners = {}; this.dataset = {}; this.value = ''; this.hidden = false; Object.assign(this, attributes); }
  addEventListener(name, callback) { (this.listeners[name] ||= []).push(callback); }
  fire(name) { (this.listeners[name] || []).forEach(callback => callback()); }
}

function page(type = 'MIXTO') {
  const options = [
    new Element({dataset: {seed: '23', multiplier: '21', increment: '13', modulus: '16384'}}),
    new Element({dataset: {seed: '1', multiplier: '11', modulus: '1009'}}),
    new Element({dataset: {seed: ''}})
  ];
  const generator = new Element({options, value: type});
  Object.defineProperty(generator, 'selectedIndex', {get: () => ['MIXTO', 'MULTIPLICATIVO', 'RANDOM'].indexOf(generator.value)});
  const seed = new Element({value: '23'});
  const hint = new Element();
  const groups = {};
  for (const name of ['multiplier', 'increment', 'modulus']) {
    const input = new Element({value: 'x'});
    groups[name] = new Element({input, querySelector: () => input});
  }
  const form = new Element({
    querySelector(selector) {
      if (selector === '[data-simulation-generator]') return generator;
      if (selector === '[name="seed"]') return seed;
      if (selector === '[data-simulation-random-hint]') return hint;
      return groups[selector.match(/"(.+)"/)[1]];
    }
  });
  const root = {querySelector: selector => selector === '[data-simulation-form]' ? form : null};
  return {root, generator, seed, hint, groups};
}

test('sin formulario no hace nada', () => {
  assert.equal(mountSimulationForm({querySelector: () => null}), null);
});

test('mixto muestra a, c y m y exige la semilla', () => {
  const p = page('MIXTO');
  mountSimulationForm(p.root);
  assert.deepEqual(Object.values(p.groups).map(g => g.hidden), [false, false, false]);
  assert.equal(p.seed.required, true);
  assert.equal(p.hint.hidden, true);
});

test('al elegir multiplicativo oculta c, la desactiva y carga los valores de ejemplo', () => {
  const p = page('MIXTO');
  mountSimulationForm(p.root);
  p.generator.value = 'MULTIPLICATIVO';
  p.generator.fire('change');
  assert.equal(p.groups.increment.hidden, true);
  assert.equal(p.groups.increment.input.disabled, true);
  assert.equal(p.groups.increment.input.required, false);
  assert.equal(p.seed.value, '1');
  assert.equal(p.groups.multiplier.input.value, '11');
  assert.equal(p.groups.modulus.input.value, '1009');
});

test('random deja la semilla opcional y vacía, y oculta los parámetros congruenciales', () => {
  const p = page('MIXTO');
  mountSimulationForm(p.root);
  p.generator.value = 'RANDOM';
  p.generator.fire('change');
  assert.equal(p.seed.value, '');
  assert.equal(p.seed.required, false);
  assert.equal(p.hint.hidden, false);
  assert.deepEqual(Object.values(p.groups).map(g => g.hidden), [true, true, true]);
});

test('al abrir la página conserva los valores escritos (por ejemplo, tras un error)', () => {
  const p = page('MULTIPLICATIVO');
  p.seed.value = '7';
  mountSimulationForm(p.root);
  assert.equal(p.seed.value, '7');
  assert.equal(p.groups.multiplier.input.value, 'x');
  assert.equal(p.groups.increment.hidden, true);
});
