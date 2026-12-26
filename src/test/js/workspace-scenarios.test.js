const test = require('node:test');
const assert = require('node:assert/strict');
const {Scenarios, mountScenarios} = require('../../main/resources/static/js/workspace-scenarios.js');

const result = {
  count: 80,
  question: {n: 80, label: '¿Contratará?', options: [{label: 'Depende', count: 45, percentage: 56.25}, {label: 'No', count: 12, percentage: 15}]},
  series: [
    {name: 'Hoy', limits: [.85, 1], outcomes: [{mean: 45.2, low: 36, high: 53, change: 'IGUAL'}, {mean: 11.9, low: 6, high: 18, change: 'IGUAL'}]},
    {name: 'Crisis', limits: [0, 1], outcomes: [{mean: 23, low: 15, high: 31, change: 'BAJA'}, {mean: 34.04, low: 25, high: 43, change: 'SUBE'}]}
  ]
};

test('la suma avisa cuánto falta o sobra para llegar a 100', () => {
  assert.equal(Scenarios.sum(['28.75', '28,75', '42.5']), 100);
  assert.equal(Scenarios.sum(['0.1', '0.2', '99.7']), 100);
  assert.deepEqual([['50', ''], ['50', 'x'], ['-10', '110']].map(values => Scenarios.sum(values)), [null, null, null]);
  assert.equal(Scenarios.sumText(100), '100 %');
  assert.equal(Scenarios.sumText(90.5), '90,5 % · faltan 9,5');
  assert.equal(Scenarios.sumText(110), '110 % · sobran 10');
  assert.match(Scenarios.sumText(null), /entre 0 y 100/);
});

test('reconoce un escenario sin cambios', () => {
  const options = result.question.options;
  assert.equal(Scenarios.same(['56.25', '15'], options), true);
  assert.equal(Scenarios.same(['56,25', '15.00'], options), true);
  assert.equal(Scenarios.same(['56.24', '15.01'], options), false);
});

test('muestra promedio con rango y el tramo de cada respuesta', () => {
  assert.equal(Scenarios.outcome(result.series[1].outcomes[1]), '34 (25 a 43)');
  assert.equal(Scenarios.range(result.series[0], 0), '0,0000 a 0,8500');
  assert.equal(Scenarios.range(result.series[0], 1), '0,8500 a 1,0000');
  assert.equal(Scenarios.range(result.series[1], 0), 'No sale');
});

test('el gráfico usa los promedios y rangos del servidor', () => {
  const option = Scenarios.chart(result, false);
  assert.deepEqual(option.series.map(series => [series.name, series.type]), [['Hoy (simulado)', 'bar'], ['Crisis', 'bar'], ['Hoy (simulado)', 'custom'], ['Crisis', 'custom']]);
  assert.deepEqual(option.series[1].data, [23, 34]);
  assert.deepEqual(option.series[3].data, [[0, 15, 31], [1, 25, 43]]);
  assert.deepEqual(option.yAxis.data, ['Depende', 'No']);
  assert.equal(option.tooltip.formatter([{dataIndex: 1}]), 'No\nHoy (simulado): 12 (6 a 18)\nCrisis: 34 (25 a 43)');
});

test('dos escenarios con el mismo nombre no se confunden', () => {
  const crisis = result.series[1];
  assert.deepEqual(Scenarios.names({series: [result.series[0], crisis, crisis]}), ['Hoy (simulado)', 'Crisis', 'Crisis 3']);
});

test('sin la sección no hace nada', () => {
  assert.equal(mountScenarios({querySelector: () => null}), null);
});
