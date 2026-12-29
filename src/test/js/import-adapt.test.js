'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const {summarizeAdaptation} = require('../../main/resources/static/js/import-adapt.js');

test('summary lists only marked chips with selected items', () => {
  assert.equal(summarizeAdaptation({faltan: 2, sobran: 0, formato: 1}),
    'Se eliminarán 2 campos y se ajustará 1 campo en una nueva versión. La versión actual no cambia.');
  assert.equal(summarizeAdaptation({faltan: 1, sobran: 1, formato: 2}),
    'Se eliminará 1 campo, se añadirá 1 campo y se ajustarán 2 campos en una nueva versión. La versión actual no cambia.');
  assert.equal(summarizeAdaptation({sobran: 1}), 'Se añadirá 1 campo en una nueva versión. La versión actual no cambia.');
});

test('summary asks for a selection when nothing is marked', () => {
  assert.match(summarizeAdaptation({faltan: 0, sobran: 0, formato: 0}), /^Marca «Aplicar»/);
});
