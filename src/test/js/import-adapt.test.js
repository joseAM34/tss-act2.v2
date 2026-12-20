'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const {summarizeAdaptation} = require('../../main/resources/static/js/import-adapt.js');

test('summary lists only marked chips with selected items', () => {
  assert.equal(summarizeAdaptation({faltan: 2, sobran: 0, formato: 1}),
    'Se quitarán 2 preguntas, se ajustará 1 pregunta en una nueva versión. La versión actual no cambia.');
  assert.equal(summarizeAdaptation({sobran: 1}), 'Se creará 1 pregunta en una nueva versión. La versión actual no cambia.');
});

test('summary asks for a selection when nothing is marked', () => {
  assert.match(summarizeAdaptation({faltan: 0, sobran: 0, formato: 0}), /^Marca un caso/);
});
