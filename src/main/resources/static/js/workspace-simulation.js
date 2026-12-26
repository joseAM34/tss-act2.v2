'use strict';

/**
 * Formularios de la pestaña Simular: muestra solo los parámetros del generador elegido y, al cambiarlo, carga sus valores de
 * ejemplo. Sin JavaScript todos los campos quedan visibles y el servidor ignora los que el generador no usa.
 */
function mountSimulationForm(root, selector = '[data-simulation-form]') {
  const form = root.querySelector(selector);
  if (!form) return null;
  const generator = form.querySelector('[data-simulation-generator]');
  const seed = form.querySelector('[name="seed"]');
  const hint = form.querySelector('[data-simulation-random-hint]');
  const params = {
    multiplier: form.querySelector('[data-simulation-param="multiplier"]'),
    increment: form.querySelector('[data-simulation-param="increment"]'),
    modulus: form.querySelector('[data-simulation-param="modulus"]')
  };
  const used = {MIXTO: ['multiplier', 'increment', 'modulus'], MULTIPLICATIVO: ['multiplier', 'modulus'], RANDOM: []};

  function show() {
    const type = generator.value;
    Object.entries(params).forEach(([name, group]) => {
      const active = (used[type] || []).includes(name);
      group.hidden = !active;
      const input = group.querySelector('input');
      input.disabled = !active;
      input.required = active;
    });
    seed.required = type !== 'RANDOM';
    if (hint) hint.hidden = type !== 'RANDOM';
  }

  function load() {
    const option = generator.options[generator.selectedIndex];
    seed.value = option.dataset.seed || '';
    Object.entries(params).forEach(([name, group]) => {
      const value = option.dataset[name];
      if (value !== undefined) group.querySelector('input').value = value;
    });
    show();
  }

  generator.addEventListener('change', load);
  show();
  return {show, load};
}

/**
 * Vista previa de los números r de un lote. El servidor calcula los números, dónde empieza cada envío y dónde se repite
 * la secuencia; aquí solo se dibujan. Las posiciones n empiezan en 1.
 */
const SimulationPreview = {
  WINDOW: 100,
  MAX_ROWS: 200,

  /** Envío que usa el número n. */
  submission(data, n) {
    let low = 0, high = data.starts.length;
    while (low < high) {
      const middle = (low + high) >> 1;
      if (data.starts[middle] <= n) low = middle + 1; else high = middle;
    }
    return low;
  },

  /** Número anterior que vale lo mismo que n, o null si n todavía no repite a ninguno. */
  repeated(data, n) {
    return data.repeatsFrom && n >= data.repeatsFrom ? n - data.period : null;
  },

  /** Vueltas del ciclo que se ven entre from y to, recortadas a ese tramo. Vacío si la secuencia no se repite. */
  laps(data, from, to) {
    if (!data.repeatsFrom) return [];
    const first = data.repeatsFrom, laps = [];
    for (let lap = from < first ? 1 : 2 + Math.floor((from - first) / data.period); ; lap++) {
      const start = lap === 1 ? 1 : first + (lap - 2) * data.period;
      if (start > to) return laps;
      const end = lap === 1 ? first : start + data.period;
      laps.push({lap, start, from: Math.max(start, from), to: Math.min(end, to)});
    }
  },

  /** Fondo alternado y línea donde empieza cada vuelta. Con demasiadas vueltas a la vista no se marca ninguna. */
  marks(data, from, to, labels) {
    const laps = this.laps(data, from, to), shown = laps.length > 60 ? [] : laps, span = Math.max(1, to - from);
    const name = lap => {
      const share = (lap.to - lap.from) / span;
      return share >= .22 ? 'Vuelta ' + lap.lap + ' · desde n = ' + lap.start : share >= .08 ? 'Vuelta ' + lap.lap : '';
    };
    return {
      markArea: {silent: true, animation: false, label: {show: labels, position: 'top', color: '#20384d', fontSize: 12},
        data: shown.map(lap => [{name: labels ? name(lap) : '', xAxis: lap.from, itemStyle: {color: lap.lap % 2 ? 'transparent' : 'rgba(191,106,20,.13)'}}, {xAxis: lap.to}])},
      markLine: {silent: true, animation: false, symbol: 'none', label: {show: false}, lineStyle: {color: '#bf6a14', width: 2, type: 'solid'},
        data: shown.filter(lap => lap.lap > 1 && lap.from === lap.start).map(lap => ({xAxis: lap.start}))}
    };
  },

  tooltip(data, n) {
    const same = this.repeated(data, n);
    return 'Número n = ' + n + ' (envío ' + this.submission(data, n) + ')\nr = ' + data.numbers[n - 1].toFixed(4)
      + (same ? '\nRepite al número ' + same : '');
  },

  /** Gráfico de detalle (arriba) y de toda la secuencia (abajo), con una ventana que elige el tramo. */
  option(data, from, to) {
    const total = data.numbers.length, points = data.numbers.map((r, i) => [i + 1, r]), last = Math.max(2, total);
    const x = {type: 'value', min: 1, max: last, minInterval: 1, splitLine: {show: false}, axisLabel: {color: '#5c6a72', hideOverlap: true, formatter: value => Number.isInteger(value) ? String(value) : ''}};
    const y = {type: 'value', min: 0, max: 1, axisLabel: {color: '#5c6a72'}, splitLine: {lineStyle: {color: '#e6ebe9'}}};
    const line = {type: 'line', data: points, color: '#008573', animation: false};
    return {
      animation: false,
      tooltip: {trigger: 'axis', renderMode: 'richText', confine: true, axisPointer: {snap: true, label: {show: false}},
        formatter: items => { const item = [].concat(items).find(entry => entry.seriesId === 'detalle'); return item ? this.tooltip(data, item.value[0]) : ''; }},
      grid: [{left: 44, right: 24, top: 40, height: 210}, {left: 44, right: 24, top: 318, height: 70}],
      xAxis: [{...x, gridIndex: 0, name: 'Tramo elegido: número n', nameLocation: 'middle', nameGap: 26, nameTextStyle: {color: '#5c6a72'}},
        {...x, gridIndex: 1, name: 'Todos los números del lote', nameLocation: 'middle', nameGap: 26, nameTextStyle: {color: '#5c6a72'}, axisPointer: {show: false, triggerTooltip: false}}],
      yAxis: [{...y, gridIndex: 0, name: 'r', interval: .25, nameTextStyle: {color: '#5c6a72'}}, {...y, gridIndex: 1, interval: 1, splitLine: {show: false}}],
      dataZoom: [{type: 'slider', xAxisIndex: 0, startValue: from, endValue: to, minValueSpan: Math.min(5, last - 1), left: 44, right: 24, top: 318, height: 70,
        showDataShadow: false, showDetail: false, brushSelect: false, backgroundColor: 'transparent', fillerColor: 'rgba(23,50,77,.14)', borderColor: '#b6c6c1',
        handleStyle: {color: '#fff', borderColor: '#17324d'}, moveHandleStyle: {color: '#17324d'}},
        {type: 'inside', xAxisIndex: 0, zoomOnMouseWheel: false, moveOnMouseWheel: false, moveOnMouseMove: true}],
      series: [{...line, id: 'detalle', name: 'Detalle', xAxisIndex: 0, yAxisIndex: 0, lineStyle: {width: 2}, symbol: 'circle', symbolSize: 7,
        showSymbol: to - from <= 150, sampling: 'minmax', ...this.marks(data, from, to, true)},
        {...line, id: 'todo', name: 'Todos', xAxisIndex: 1, yAxisIndex: 1, silent: true, lineStyle: {width: 1}, showSymbol: false, sampling: 'minmax', ...this.marks(data, 1, last, false)}]
    };
  }
};

/** Bondad de ajuste: el servidor hace la prueba; aquí se muestran sus resultados y se dibuja lo que salió contra lo esperado. */
const SimulationFit = {
  number: new Intl.NumberFormat('es-BO', {minimumFractionDigits: 2, maximumFractionDigits: 2}),
  results: {CUMPLE: 'Salió parejo', NO_CUMPLE: 'No salió parejo', POCOS_DATOS: 'Pocos datos'},

  row(fit) {
    const value = n => n == null ? '—' : this.number.format(n);
    return [fit.label, fit.n, value(fit.statistic), value(fit.critical), this.results[fit.result]];
  },

  option(fit, narrow) {
    return {
      animation: false,
      aria: {enabled: true},
      tooltip: {trigger: 'axis', renderMode: 'richText', confine: true, axisPointer: {type: 'shadow'},
        formatter: items => { const item = [].concat(items)[0]; return item.name + '\nSalió: ' + item.value + '\nEsperado: ' + this.number.format(fit.expected); }},
      title: {text: '┃ Esperado: ' + this.number.format(fit.expected), right: 24, top: 4, padding: 0, textStyle: {fontSize: 13, fontWeight: 400, color: '#8a4a0b'}},
      grid: {left: 8, right: 24, top: 34, bottom: 8, containLabel: true},
      xAxis: {type: 'value', minInterval: 1, axisLabel: {color: '#5c6a72'}, splitLine: {lineStyle: {color: '#e6ebe9'}}},
      yAxis: {type: 'category', inverse: true, data: fit.categories, axisTick: {show: false}, axisLabel: {interval: 0, width: narrow ? 120 : 260, overflow: 'truncate', color: '#17324d'}},
      series: [{type: 'bar', data: fit.observed.map(n => n ? n : {value: n, label: {position: 'right', color: '#17324d'}}), barMaxWidth: 26, itemStyle: {color: '#008573', borderRadius: [0, 4, 4, 0]}, label: {show: true, position: 'insideLeft', color: '#fff'},
        markLine: {silent: true, animation: false, symbol: 'none', lineStyle: {color: '#bf6a14', width: 2, type: 'solid'},
          label: {show: false}, data: [{xAxis: fit.expected}]}}]
    };
  }
};

/**
 * Botón «Visualizar números»: pide al servidor los números del lote y los muestra. Generar sigue siempre disponible.
 * charts() devuelve la librería de gráficos, que se carga después para no retrasar el formulario.
 */
function mountSimulationPreview(root, charts, request) {
  const form = root.querySelector('[data-simulation-form]'), panel = root.querySelector('[data-simulation-preview]');
  const button = root.querySelector('[data-simulation-preview-button]');
  if (!form || !panel || !button) return null;
  const find = name => panel.querySelector('[data-preview-' + name + ']');
  const status = find('status'), result = find('result'), jumps = find('jumps'), rows = find('rows'), caption = find('caption');
  let data = null, chart = null, fitChart = null, turn = 0;

  const view = () => {
    const zoom = chart.getOption().dataZoom[0], total = data.numbers.length;
    const from = Math.max(1, Math.round(zoom.startValue)), to = Math.min(total, Math.round(zoom.endValue));
    return {from, to: Math.max(from, to)};
  };
  const table = () => {
    const {from, to} = view(), end = Math.min(to, from + SimulationPreview.MAX_ROWS - 1), body = [];
    caption.textContent = 'Números ' + from + ' a ' + end + (end < to ? ' (primeros ' + SimulationPreview.MAX_ROWS + ' del tramo).' : '.');
    for (let n = from; n <= end; n++) {
      const row = document.createElement('tr');
      for (const value of [n, SimulationPreview.submission(data, n), data.numbers[n - 1].toFixed(4), SimulationPreview.repeated(data, n) || '—']) {
        const cell = document.createElement('td');
        cell.textContent = value;
        row.append(cell);
      }
      body.push(row);
    }
    rows.replaceChildren(...body);
  };
  const refresh = () => {
    const {from, to} = view();
    chart.setOption({series: [{id: 'detalle', showSymbol: to - from <= 150, ...SimulationPreview.marks(data, from, to, true)}]});
    table();
  };
  const show = from => {
    const last = Math.max(2, data.numbers.length), start = Math.max(1, Math.min(from, last - SimulationPreview.WINDOW + 1));
    chart.setOption(SimulationPreview.option(data, start, Math.min(last, start + SimulationPreview.WINDOW - 1)), true);
    table();
  };
  const add = (parent, tag, text) => {
    const element = document.createElement(tag);
    if (text !== undefined) element.textContent = text;
    parent.append(element);
    return element;
  };
  const drawFit = fit => {
    const element = find('fit-chart');
    find('fit-name').textContent = fit.label;
    element.style.height = (fit.categories.length * 34 + 60) + 'px';
    element.setAttribute('aria-label', fit.label + '. ' + SimulationFit.results[fit.result] + '. Esperado en cada opción: ' + SimulationFit.number.format(fit.expected)
      + '. Salió: ' + fit.categories.map((name, i) => name + ' ' + fit.observed[i]).join('; ') + '.');
    fitChart?.dispose();
    fitChart = charts().init(element);
    fitChart.setOption(SimulationFit.option(fit, element.clientWidth < 600));
  };
  const showFit = () => {
    const body = find('fit-rows');
    find('fit-summary').textContent = data.fitSummary;
    body.replaceChildren();
    for (const fit of data.fit) {
      const row = add(body, 'tr');
      row.dataset.fitResult = fit.result;
      for (const value of SimulationFit.row(fit)) add(row, 'td', value);
      const button = add(add(row, 'td'), 'button', 'Ver');
      button.type = 'button';
      button.className = 'button button-outline';
      button.setAttribute('aria-label', 'Ver el reparto de ' + fit.label);
      button.addEventListener('click', () => { drawFit(fit); find('fit-name').scrollIntoView({block: 'nearest'}); });
    }
    drawFit(data.fit[0]);
  };
  const clear = message => {
    turn++;
    data = null;
    result.hidden = true;
    status.textContent = message;
  };

  button.addEventListener('click', async () => {
    if (!form.reportValidity()) return;
    clear('Calculando los números…');
    panel.hidden = false;
    const current = turn, query = new URLSearchParams();
    for (const [name, value] of new FormData(form)) {
      if (['version', 'count', 'generator', 'seed', 'multiplier', 'increment', 'modulus'].includes(name)) query.append(name, value);
    }
    let answer;
    try {
      const response = await request(form.dataset.previewUrl + '?' + query, {headers: {Accept: 'application/json'}, credentials: 'same-origin'});
      answer = await response.json();
      if (!response.ok && !answer.error) throw new Error('Respuesta ' + response.status);
    } catch (error) {
      if (current === turn) status.textContent = 'No se pudieron calcular los números. Recarga la página e inténtalo otra vez.';
      return;
    }
    if (current !== turn) return;
    if (answer.error) { status.textContent = answer.error; return; }
    if (!charts()) { status.textContent = 'El gráfico todavía se está cargando. Pulsa «Visualizar números» otra vez.'; return; }
    data = answer;
    const seed = form.querySelector('[name="seed"]');
    if (seed.value === '') {
      seed.value = data.seed;
      status.textContent = data.summary + ' La semilla quedó escrita en el formulario: si generas ahora, se usarán estos números.';
    } else status.textContent = data.summary;
    result.hidden = false;
    jumps.hidden = !data.repeatsFrom || data.repeatsFrom > data.numbers.length;
    if (!chart) {
      chart = charts().init(find('chart'));
      chart.on('datazoom', refresh);
      window.addEventListener('resize', () => { chart.resize(); fitChart?.resize(); });
    } else chart.resize();
    show(1);
    showFit();
  });
  find('start').addEventListener('click', () => show(1));
  find('repeat').addEventListener('click', () => show(data.repeatsFrom - SimulationPreview.WINDOW / 2));
  const changed = () => { if (!panel.hidden) clear('Cambiaste el formulario. Pulsa «Visualizar números» para ver los nuevos.'); };
  form.addEventListener('input', changed);
  form.addEventListener('change', changed);
  button.hidden = false;
  return {show};
}

if (typeof document !== 'undefined') {
  mountSimulationForm(document);
  mountSimulationForm(document, '[data-scenario-form]');
  mountSimulationPreview(document, () => window.echarts, (url, options) => fetch(url, options));
}
if (typeof module !== 'undefined') module.exports = {mountSimulationForm, mountSimulationPreview, SimulationPreview, SimulationFit};
