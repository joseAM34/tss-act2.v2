'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const {mountSimulationForm, SimulationPreview, SimulationFit} = require('../../main/resources/static/js/workspace-simulation.js');

class Element {
  constructor(attributes = {}) { this.listeners = {}; this.dataset = {}; this.value = ''; this.hidden = false; Object.assign(this, attributes); }
  addEventListener(name, callback) { (this.listeners[name] ||= []).push(callback); }
  fire(name) { (this.listeners[name] || []).forEach(callback => callback()); }
}

function page(type = 'MIXTO') {
  const options = [
    new Element({dataset: {seed: '12345', multiplier: '9301', increment: '49297', modulus: '233280'}}),
    new Element({dataset: {seed: '12345', multiplier: '16807', modulus: '2147483647'}}),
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

test('la bondad de ajuste muestra el resultado del servidor y dibuja lo que salió contra lo esperado', () => {
  const fit = {label: 'Género', categories: ['Mujer', 'Hombre'], observed: [12, 28], n: 40, expected: 20, df: 1, statistic: 6.4, critical: 3.8415, p: .011, result: 'NO_CUMPLE'};
  assert.deepEqual(SimulationFit.row(fit), ['Género', 40, '6,40', '3,84', 'No salió parejo']);
  assert.deepEqual(SimulationFit.row({...fit, statistic: null, critical: null, result: 'POCOS_DATOS'}).slice(2), ['—', '—', 'Pocos datos']);
  const option = SimulationFit.option(fit);
  assert.deepEqual(option.yAxis.data, ['Mujer', 'Hombre']);
  assert.deepEqual(option.series[0].data, [12, 28]);
  assert.deepEqual(option.series[0].markLine.data, [{xAxis: 20}]);
  assert.match(option.title.text, /Esperado: 20,00$/);
  assert.equal(SimulationFit.option({...fit, observed: [0, 40]}).series[0].data[0].label.position, 'right');
  assert.equal(option.tooltip.formatter([{name: 'Mujer', value: 12}]), 'Mujer\nSalió: 12\nEsperado: 20,00');
});

test('cada formulario con generador se monta por separado', () => {
  const asked = [];
  mountSimulationForm({querySelector: selector => { asked.push(selector); return null; }}, '[data-scenario-form]');
  assert.deepEqual(asked, ['[data-scenario-form]']);
});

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
  assert.equal(p.seed.value, '12345');
  assert.equal(p.groups.multiplier.input.value, '16807');
  assert.equal(p.groups.modulus.input.value, '2147483647');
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

/** Ciclo de 4 números: 1 a 4 es la primera vuelta y desde el 5 se repite. Tres envíos: 1-3, 4-6 y 7-10. */
const cycle = {numbers: [.1, .4, .2, .8, .1, .4, .2, .8, .1, .4], starts: [1, 4, 7], used: 10, period: 4, repeatsFrom: 5};

test('vista previa: envío y número repetido de cada posición', () => {
  assert.deepEqual([1, 3, 4, 6, 7, 10].map(n => SimulationPreview.submission(cycle, n)), [1, 1, 2, 2, 3, 3]);
  assert.deepEqual([4, 5, 9].map(n => SimulationPreview.repeated(cycle, n)), [null, 1, 5]);
  assert.equal(SimulationPreview.repeated({...cycle, period: null, repeatsFrom: null}, 9), null);
  assert.equal(SimulationPreview.tooltip(cycle, 5), 'Número n = 5 (envío 2)\nr = 0.1000\nRepite al número 1');
  assert.equal(SimulationPreview.tooltip(cycle, 2), 'Número n = 2 (envío 1)\nr = 0.4000');
});

test('vista previa: vueltas del ciclo recortadas al tramo visible', () => {
  assert.deepEqual(SimulationPreview.laps(cycle, 1, 10), [
    {lap: 1, start: 1, from: 1, to: 5}, {lap: 2, start: 5, from: 5, to: 9}, {lap: 3, start: 9, from: 9, to: 10}]);
  assert.deepEqual(SimulationPreview.laps(cycle, 6, 8), [{lap: 2, start: 5, from: 6, to: 8}]);
  assert.deepEqual(SimulationPreview.laps({...cycle, repeatsFrom: null}, 1, 10), []);
});

test('vista previa: marca solo los comienzos de vuelta visibles y conserva todos los números', () => {
  const marks = SimulationPreview.marks(cycle, 1, 10, true);
  assert.deepEqual(marks.markLine.data, [{xAxis: 5}, {xAxis: 9}]);
  assert.equal(marks.markArea.data[1][0].name, 'Vuelta 2 · desde n = 5');
  assert.deepEqual(SimulationPreview.marks(cycle, 6, 8, true).markLine.data, []);
  const option = SimulationPreview.option(cycle, 1, 5);
  assert.deepEqual(option.series.map(s => s.data.length), [10, 10]);
  assert.deepEqual([option.dataZoom[0].startValue, option.dataZoom[0].endValue], [1, 5]);
});
