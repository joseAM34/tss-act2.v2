'use strict';

/**
 * Escenarios «¿qué pasaría si…?» de la pestaña Simular. El servidor calcula los porcentajes de hoy, las simulaciones,
 * los rangos y las conclusiones; aquí se llenan el formulario, las tablas y el gráfico.
 */
const Scenarios = {
  // Los tres primeros colores de la paleta de reportes, comprobada para daltonismo.
  colors: ['#257de0', '#f47230', '#00b894'],
  changes: {SUBE: 'Sube y se nota', BAJA: 'Baja y se nota', AZAR: 'Puede ser azar', IGUAL: 'Mismo porcentaje que hoy'},
  decimal: new Intl.NumberFormat('es-BO', {maximumFractionDigits: 2}),
  /** Título de la columna con los datos de partida y cómo se explican al pie de la tabla. */
  sources: {
    RECIBIDAS: {option: 'Respuestas recibidas', title: 'Recibidas', note: '«Recibidas» son los datos reales; lo demás es simulado.'},
    FICTICIAS: {option: 'Datos ficticios', title: 'Ficticias', note: '«Ficticias» son datos de prueba importados; lo demás es simulado.'}
  },
  long: new Intl.NumberFormat('es-BO', {minimumFractionDigits: 4, maximumFractionDigits: 4}),

  /** Suma de los porcentajes escritos; null si alguno no es un número entre 0 y 100. */
  sum(values) {
    const numbers = values.map(value => value.trim() === '' ? NaN : Number(value.replace(',', '.')));
    return numbers.every(n => n >= 0 && n <= 100) ? Math.round(numbers.reduce((total, n) => total + n, 0) * 100) / 100 : null;
  },

  sumText(total) {
    if (total === null) return 'Revisa: cada uno entre 0 y 100';
    const rest = Math.round((100 - total) * 100) / 100;
    if (rest === 0) return '100 %';
    return this.decimal.format(total) + ' % · ' + (rest > 0 ? 'faltan ' : 'sobran ') + this.decimal.format(Math.abs(rest));
  },

  /** El escenario no cambia nada: tiene los mismos porcentajes que hoy. */
  same(values, options) {
    return options.every((option, i) => Math.abs(Number(values[i].replace(',', '.')) - option.percentage) < .005);
  },

  outcome(outcome) {
    return Math.round(outcome.mean) + ' (' + outcome.low + ' a ' + outcome.high + ')';
  },

  /** Tramo [inicio, fin) de una opción en los números r. */
  range(series, option) {
    const from = option === 0 ? 0 : series.limits[option - 1], to = series.limits[option];
    return to > from ? this.long.format(from) + ' a ' + this.long.format(to) : 'No sale';
  },

  chart(result, narrow) {
    const labels = result.question.options.map(option => option.label), names = this.names(result), layout = {barGap: '25%', barCategoryGap: '30%'};
    const tooltip = items => {
      const option = [].concat(items)[0].dataIndex;
      return labels[option] + '\n' + result.series.map((series, i) => names[i] + ': ' + this.outcome(series.outcomes[option])).join('\n');
    };
    return {
      animation: false,
      aria: {enabled: true},
      color: this.colors,
      tooltip: {trigger: 'axis', renderMode: 'richText', confine: true, axisPointer: {type: 'shadow'}, formatter: tooltip},
      legend: {top: 0, left: 'center', data: names, textStyle: {color: '#17324d'}},
      grid: {left: 8, right: 20, top: narrow ? 30 + 24 * names.length : 44, bottom: 34, containLabel: true},
      xAxis: {type: 'value', min: 0, minInterval: 1, name: 'Respuestas de ' + result.count, nameLocation: 'middle', nameGap: 26, axisLabel: {color: '#5c6a72'}, splitLine: {lineStyle: {color: '#e6ebe9'}}},
      yAxis: {type: 'category', inverse: true, data: labels, axisTick: {show: false}, axisLabel: {interval: 0, width: narrow ? 110 : 260, overflow: 'break', lineHeight: 14, color: '#17324d'}},
      series: [
        ...result.series.map((series, i) => ({name: names[i], type: 'bar', ...layout, itemStyle: {borderRadius: [0, 4, 4, 0]}, data: series.outcomes.map(outcome => Math.round(outcome.mean * 10) / 10)})),
        ...result.series.map((series, i) => ({
          name: names[i], type: 'custom', z: 5, silent: true, itemStyle: {color: '#17212b'}, encode: {x: [1, 2], y: 0},
          data: series.outcomes.map((outcome, option) => [option, outcome.low, outcome.high]),
          renderItem: (params, api) => {
            const bar = api.barLayout({...layout, count: result.series.length})[i], low = api.coord([api.value(1), api.value(0)]), high = api.coord([api.value(2), api.value(0)]);
            const y = low[1] + bar.offsetCenter, end = Math.min(5, bar.width / 3), style = {stroke: '#17212b', lineWidth: 1.5};
            const line = (x1, y1, x2, y2) => ({type: 'line', shape: {x1, y1, x2, y2}, style});
            return {type: 'group', children: [line(low[0], y, high[0], y), line(low[0], y - end, low[0], y + end), line(high[0], y - end, high[0], y + end)]};
          }
        }))
      ]
    };
  },

  names(result) {
    const used = new Set();
    return result.series.map((series, i) => {
      let name = i === 0 ? 'Hoy (simulado)' : series.name;
      while (used.has(name)) name += ' ' + (i + 1);
      used.add(name);
      return name;
    });
  }
};

/** charts() devuelve la librería de gráficos, que se carga después para no retrasar el formulario. */
function mountScenarios(root, charts, request) {
  const section = root.querySelector('[data-scenarios]');
  if (!section) return null;
  const find = name => section.querySelector('[data-scenario-' + name + ']');
  const form = find('form'), status = find('status'), select = find('question'), origin = find('source'), panel = find('result');
  const boxes = [...section.querySelectorAll('[data-scenario]')], count = form.querySelector('[name="count"]');
  let questions = [], source = null, chart = null, last = null, turn = 0;

  const add = (parent, tag, text) => {
    const element = root.createElement(tag);
    if (text !== undefined) element.textContent = text;
    parent.append(element);
    return element;
  };
  const header = (parent, titles) => {
    parent.replaceChildren();
    const row = add(parent, 'tr');
    for (const title of titles) add(row, 'th', title).scope = 'col';
    return row;
  };
  const question = () => questions.find(item => item.id === select.value);
  const active = () => boxes.filter(box => !box.hidden).map(box => Number(box.dataset.scenario));
  const name = number => form.querySelector('[name="name' + number + '"]').value.trim() || 'Escenario ' + number;
  const inputs = number => [...form.querySelectorAll('input[name="p' + number + '"]')];

  const draw = () => {
    const element = find('chart');
    chart ||= charts().init(element);
    chart.setOption(Scenarios.chart(last, element.clientWidth < 600), true);
    chart.resize();
  };
  const clear = message => {
    turn++;
    panel.hidden = true;
    status.className = '';
    status.textContent = message;
  };
  /** Mensaje destacado junto al botón; el cursor queda en el campo que hay que corregir. */
  const warn = (message, field) => {
    clear(message);
    status.className = 'alert alert-error';
    field?.focus();
  };
  const written = number => inputs(number).map(input => input.value);
  const sums = () => {
    for (const number of active()) {
      const cell = form.querySelector('[data-scenario-total="' + number + '"]'), total = Scenarios.sum(written(number));
      cell.textContent = Scenarios.sumText(total);
      cell.dataset.scenarioSum = total === 100 ? 'bien' : 'mal';
    }
  };
  const titles = () => {
    for (const number of active()) {
      form.querySelector('[data-scenario-column="' + number + '"]').textContent = name(number) + ' (%)';
      inputs(number).forEach((input, i) => input.setAttribute('aria-label', name(number) + ', porcentaje de «' + question().options[i].label + '»'));
    }
  };
  /** Dibuja la tabla de porcentajes; conserva lo escrito en los escenarios que ya estaban si no cambió la pregunta. */
  const percentages = keep => {
    const selected = question(), before = new Map(keep ? boxes.map(box => [Number(box.dataset.scenario), written(Number(box.dataset.scenario))]) : []);
    const head = header(find('head'), ['Respuesta', 'Hoy']), body = find('options'), foot = find('totals');
    for (const number of active()) {
      const title = add(head, 'th');
      title.scope = 'col';
      title.dataset.scenarioColumn = number;
    }
    body.replaceChildren();
    selected.options.forEach((option, i) => {
      const row = add(body, 'tr');
      add(row, 'th', option.label).scope = 'row';
      add(row, 'td', Scenarios.decimal.format(option.percentage) + ' % (' + option.count + ' de ' + selected.n + ')');
      for (const number of active()) {
        const input = add(add(row, 'td'), 'input');
        input.type = 'number';
        input.name = 'p' + number;
        input.min = 0;
        input.max = 100;
        input.step = 'any';
        input.inputMode = 'decimal';
        input.value = before.get(number)?.[i] ?? option.percentage;
      }
    });
    foot.replaceChildren();
    const total = add(foot, 'tr');
    add(total, 'td', 'Suma');
    add(total, 'td', '100 %');
    for (const number of active()) add(total, 'td').dataset.scenarioTotal = number;
    titles();
    sums();
  };
  const show = result => {
    const options = result.question.options, names = Scenarios.names(result), scenarios = result.series.slice(1);
    find('title').textContent = result.question.label;
    const conclusions = find('conclusions');
    conclusions.replaceChildren();
    if (source === 'FICTICIAS') add(conclusions, 'p', 'Resultado con datos ficticios.').className = 'scenario-fictitious';
    scenarios.forEach((series, i) => {
      const paragraph = add(conclusions, 'p'), number = active()[i];
      add(paragraph, 'strong', names[i + 1] + '. ');
      paragraph.append(root.createTextNode(series.conclusion));
      const reason = form.querySelector('[data-scenario-reason="' + number + '"]').value.trim();
      add(conclusions, 'p', reason ? 'Supuesto: ' + reason : 'No escribiste el supuesto de este escenario.').className = 'field-hint';
    });
    find('caption').textContent = 'Cantidad de respuestas de ' + result.count + ': promedio y, entre paréntesis, rango de 95 de cada 100 simulaciones. ' + Scenarios.sources[source].note;
    header(find('result-head'), ['Respuesta', Scenarios.sources[source].title + ' (' + result.question.n + ')', ...names]);
    const body = find('result-rows');
    body.replaceChildren();
    options.forEach((option, o) => {
      const row = add(body, 'tr');
      add(row, 'th', option.label).scope = 'row';
      add(row, 'td', option.count + ' · ' + Scenarios.decimal.format(option.percentage) + ' %');
      result.series.forEach((series, i) => {
        const cell = add(row, 'td', Scenarios.outcome(series.outcomes[o]));
        if (i === 0) return;
        const change = add(cell, 'small', Scenarios.changes[series.outcomes[o].change]);
        change.dataset.scenarioChange = series.outcomes[o].change;
      });
    });
    header(find('limit-head'), ['Respuesta', ...names]);
    const limits = find('limits');
    limits.replaceChildren();
    options.forEach((option, o) => {
      const row = add(limits, 'tr');
      add(row, 'th', option.label).scope = 'row';
      result.series.forEach(series => add(row, 'td', Scenarios.range(series, o)));
    });
    header(find('example-head'), ['r', ...names]);
    const examples = find('examples');
    examples.replaceChildren();
    for (const example of result.examples) {
      const row = add(examples, 'tr');
      add(row, 'td', Scenarios.long.format(Math.min(9999, Math.round(example.r * 10000)) / 10000));
      for (const option of example.options) add(row, 'td', options[option].label);
    }
    find('numbers').textContent = result.numbers;
    const element = find('chart');
    element.style.height = (options.length * (result.series.length * 26 + 22) + 110) + 'px';
    element.setAttribute('aria-label', result.question.label + '. ' + options.map((option, o) => option.label + ': '
      + result.series.map((series, i) => names[i] + ' ' + Scenarios.outcome(series.outcomes[o])).join(', ')).join('; ') + '.');
    last = result;
    panel.hidden = false;
    draw();
  };

  /** Sin procedencia, el servidor elige: las recibidas o, si no hay, las ficticias. */
  const load = async wanted => {
    const current = turn, before = select.value;
    let today;
    try {
      const query = new URLSearchParams({version: form.querySelector('[name="version"]').value, source: wanted});
      const response = await request(section.dataset.url + '?' + query, {headers: {Accept: 'application/json'}, credentials: 'same-origin'});
      if (!response.ok) throw new Error('Respuesta ' + response.status);
      today = await response.json();
    } catch (error) {
      if (current === turn) { status.textContent = 'No se pudieron cargar las preguntas. Recarga la página e inténtalo otra vez.'; form.hidden = true; }
      return;
    }
    if (current !== turn) return;
    ({questions, source} = today);
    if (!questions.length) {
      status.textContent = 'Todavía no hay respuestas recibidas para comparar. Los escenarios parten de ellas.';
      return;
    }
    origin.replaceChildren();
    for (const item of today.available) add(origin, 'option', Scenarios.sources[item.source].option + ' (' + item.submissions + (item.submissions === 1 ? ' envío)' : ' envíos)')).value = item.source;
    origin.value = source;
    find('source-box').hidden = today.available.length < 2;
    find('fictitious').hidden = source !== 'FICTICIAS';
    select.replaceChildren();
    for (const item of questions) add(select, 'option', item.label + ' (' + item.n + ')').value = item.id;
    if (questions.some(item => item.id === before)) select.value = before;
    status.textContent = '';
    form.hidden = false;
    choose();
  };
  const choose = () => {
    count.value = Math.min(question().n, Number(count.max) || question().n);
    percentages(false);
  };

  form.addEventListener('submit', async event => {
    event.preventDefault();
    const wrong = active().find(number => Scenarios.sum(written(number)) !== 100);
    if (wrong) {
      warn('Los porcentajes de «' + name(wrong) + '» deben sumar 100. ' + Scenarios.sumText(Scenarios.sum(written(wrong))) + '.', inputs(wrong)[0]);
      return;
    }
    const unchanged = active().find(number => Scenarios.same(written(number), question().options));
    if (unchanged) {
      warn('«' + name(unchanged) + '» tiene los mismos porcentajes que hoy, así que saldría igual. Cambia al menos uno en la tabla: el nombre es solo una etiqueta.', inputs(unchanged)[0]);
      return;
    }
    if (!charts()) { status.textContent = 'El gráfico todavía se está cargando. Pulsa «Simular escenarios» otra vez.'; return; }
    clear('Simulando…');
    origin.value = source; // si se estaba cambiando la procedencia, vale la que está en pantalla
    const current = turn, query = new URLSearchParams();
    for (const [key, value] of new FormData(form)) if (key !== 'name2' || active().includes(2)) query.append(key, value);
    let answer;
    try {
      const response = await request(section.dataset.url + '/calcular?' + query, {headers: {Accept: 'application/json'}, credentials: 'same-origin'});
      answer = await response.json();
      if (!response.ok && !answer.error) throw new Error('Respuesta ' + response.status);
    } catch (error) {
      if (current === turn) status.textContent = 'No se pudo simular. Recarga la página e inténtalo otra vez.';
      return;
    }
    if (current !== turn) return;
    if (answer.error) { warn(answer.error); return; }
    status.textContent = 'Listo: ' + answer.repetitions + ' simulaciones de ' + answer.count + (answer.count === 1 ? ' respuesta.' : ' respuestas.');
    show(answer);
    find('title').focus({preventScroll: true});
    find('title').scrollIntoView({block: 'nearest'});
  });
  const changed = () => { if (!panel.hidden) clear('Cambiaste el escenario. Pulsa «Simular escenarios» para ver el resultado nuevo.'); };
  form.addEventListener('input', event => {
    if (event.target.name?.startsWith('name')) titles();
    if (/^p\d$/.test(event.target.name || '')) sums();
    changed();
  });
  form.addEventListener('change', event => { if (event.target !== origin) changed(); });
  origin.addEventListener('change', () => { clear('Cargando las preguntas…'); load(origin.value); });
  select.addEventListener('change', choose);
  const second = shown => {
    boxes[1].hidden = !shown;
    find('add').hidden = shown;
    percentages(true);
    changed();
  };
  find('add').addEventListener('click', () => { second(true); form.querySelector('[name="name2"]').focus(); });
  find('remove').addEventListener('click', () => { second(false); find('add').focus(); });
  window.addEventListener('resize', () => { if (last && !panel.hidden) draw(); });
  section.hidden = false;
  return load('');
}

if (typeof document !== 'undefined') mountScenarios(document, () => window.echarts, (url, options) => fetch(url, options));
if (typeof module !== 'undefined') module.exports = {Scenarios, mountScenarios};
