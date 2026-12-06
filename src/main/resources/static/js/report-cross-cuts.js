'use strict';

window.reportCrossRangeLabel = function (group, index, groups) {
  if (Number(group.minimum) === Number(group.maximum)) return group.minimum;
  const earlier = groups.slice(0, index);
  const openMinimum = earlier.some(range => Number(range.maximum) === Number(group.minimum));
  const openMaximum = earlier.some(range => Number(range.minimum) === Number(group.maximum));
  return (openMinimum ? '> ' : '≥ ') + group.minimum + ' y ' + (openMaximum ? '< ' : '≤ ') + group.maximum;
};

window.reportCrossDecimalKey = function (value) {
  const [mantissa, exponent = '0'] = value.toLowerCase().split('e');
  const [whole, fraction = ''] = mantissa.replace(/^[+-]/, '').split('.');
  const digits = (whole + fraction).replace(/^0+/, '');
  if (!digits) return '0';
  const significant = digits.replace(/0+$/, '');
  const scale = Number(exponent) - fraction.length + digits.length - significant.length;
  return (mantissa.startsWith('-') ? '-' : '') + significant + 'e' + scale;
};

window.createReportQuickCut = function ({getCut, load, apply, disabled = () => false, implicitSelection = true}) {
  const node = (tag, text = '') => {
    const element = document.createElement(tag);
    element.textContent = text;
    return element;
  };
  const panel = node('details');
  panel.className = 'report-quick-cut';
  const summary = node('summary', 'Corte rápido');
  const message = node('p');
  message.className = 'field-hint';
  message.setAttribute('role', 'status');
  const selectAll = node('button', 'Marcar todos');
  selectAll.type = 'button';
  selectAll.className = 'button button-outline';
  selectAll.hidden = true;
  const choices = node('div');
  choices.className = 'quick-cut-choices';
  panel.append(summary, message, selectAll, choices);
  let sources, pending;

  function render() {
    if (!panel.open || !sources) return;
    const cut = getCut();
    const current = cut ? sources.find(item => item.id === cut.source)
      : sources.find(item => item.id === 'original')
      || sources.find(item => item.id === 'numeric')
      || sources[0];
    if (!current) {
      selectAll.hidden = true;
      choices.replaceChildren();
      message.textContent = 'La fuente del corte ya no está disponible.';
      return;
    }
    const ranges = cut?.ranges || [];
    const byRange = ranges.length > 0;
    const unit = current?.unit ? ' ' + current.unit : '';
    const offered = byRange
      ? ranges.map((_, index) => ({value:index, label:window.reportCrossRangeLabel(ranges[index], index, ranges) + unit}))
      : current?.numeric
        ? (current.observedValues || []).map(value => ({value, label:value + unit}))
        : current.options;
    const decimalKey = window.reportCrossDecimalKey;
    const observed = new Map((current.observedValues || []).map(value => [decimalKey(value), value]));
    const explicit = byRange ? cut.selectedRanges : current.numeric
      ? cut?.values?.map(value => observed.get(decimalKey(value)) ?? value)
      : cut?.values;
    const selected = new Set(explicit ?? (byRange || ((cut || implicitSelection) && !current.numeric && current.id !== 'original-text')
      ? offered.map(option => option.value) : []));
    const available = new Set(offered.map(option => option.value));
    for (const value of selected) {
      if (!available.has(value)) offered.push({value, label:value + unit + ' (corte guardado)'});
    }
    const all = offered.map(option => option.value);
    selectAll.hidden = !all.length;
    selectAll.disabled = disabled() || all.every(value => selected.has(value));
    message.textContent = all.length ? '' : 'No hay opciones disponibles para el corte rápido.';

    function applySelection(values) {
      if (disabled()) return;
      if (!values.length) {
        message.textContent = 'Selecciona al menos una opción.';
        return;
      }
      const next = byRange
        ? {...cut, selectedRanges:values.length === ranges.length ? undefined : values}
        : {...cut, source:current.id, values, ranges:[]};
      apply(next);
    }

    selectAll.onclick = () => applySelection(all);
    const focused = choices.contains(document.activeElement) ? document.activeElement.dataset.quickCutValue : undefined;
    choices.replaceChildren(...offered.map(option => {
      const button = node('button', option.label);
      button.type = 'button';
      button.disabled = disabled();
      button.dataset.quickCutValue = String(option.value);
      button.setAttribute('aria-pressed', String(selected.has(option.value)));
      button.addEventListener('click', () => {
        const next = new Set(selected);
        if (next.has(option.value)) next.delete(option.value);
        else next.add(option.value);
        applySelection(all.filter(value => next.has(value)));
      });
      return button;
    }));
    if (focused !== undefined) {
      [...choices.children].find(button => button.dataset.quickCutValue === focused)?.focus({preventScroll:true});
    }
  }

  panel.addEventListener('toggle', async () => {
    if (!panel.open) return;
    if (sources) { render(); return; }
    if (pending) return;
    message.textContent = 'Cargando opciones…';
    pending = true;
    try {
      sources = await load();
      render();
    } catch (error) {
      message.textContent = error.message;
    } finally {
      pending = false;
    }
  });
  return {panel, render};
};

window.createReportCrossCutEditor = function (dialog, load, apply) {
  const field = name => dialog.querySelector('[data-cut-' + name + ']');
  const sourceSelect = field('source'), mode = field('mode'), options = field('options');
  const message = field('message'), filter = field('search'), save = field('apply');
  const minimum = field('minimum'), maximum = field('maximum'), exactSearch = field('exact-search');
  const lower = field('lower'), upper = field('upper');
  let request = 0, question, sources = [], source, categories, numbers, exactChoices, ranges, selectedRanges, fixedBounds, sliderValues = [];
  let session={};

  function item(tag, text) {
    const element = document.createElement(tag);
    element.textContent = text;
    return element;
  }

  function renderOptions() {
    renderCheckboxes(options, source.options, filter, categories);
  }

  function renderCheckboxes(container, choices, search, selection, onChange = () => {}) {
    container.replaceChildren();
    const query = search.value.trim().toLocaleLowerCase();
    for (const option of choices.filter(option => option.label.toLocaleLowerCase().includes(query))) {
      const label = document.createElement('label');
      const checkbox = document.createElement('input');
      checkbox.type = 'checkbox';
      checkbox.checked = selection.has(option.value);
      checkbox.addEventListener('change', () => {
        if (checkbox.checked) selection.add(option.value);
        else selection.delete(option.value);
        onChange();
      });
      label.append(checkbox, item('span', option.label));
      container.append(label);
    }
  }

  function updateExactStatus() {
    field('exact-status').textContent = numbers.size + ' valores seleccionados';
    field('exact-none').disabled = numbers.size === 0;
  }

  function renderExactOptions() {
    renderCheckboxes(field('exact-options'), exactChoices, exactSearch, numbers, updateExactStatus);
    field('exact-all').disabled = source.observedValues.length === 0;
    updateExactStatus();
  }

  function renderGroups() {
    const list = field('groups');
    list.replaceChildren();
    if (mode.value !== 'ranges') return;
    ranges.forEach((group, index) => {
      const label = window.reportCrossRangeLabel(group, index, ranges);
      const row = document.createElement('li');
      const inactive = selectedRanges && !selectedRanges.has(index);
      const description = item('span', label + (source.unit ? ' ' + source.unit : '') + (inactive ? ' (desmarcado)' : ''));
      const remove = item('button', 'Quitar');
      remove.type = 'button';
      remove.className = 'button button-outline cross-cut-remove';
      remove.setAttribute('aria-label', 'Quitar ' + label);
      remove.addEventListener('click', () => {
        ranges.splice(index, 1);
        if (selectedRanges) {
          selectedRanges = new Set([...selectedRanges].filter(position => position !== index)
            .map(position => position > index ? position - 1 : position));
          if (!selectedRanges.size) selectedRanges = null;
        }
        renderGroups();
      });
      row.append(description, remove);
      list.append(row);
    });
  }

  function syncSlider() {
    const last = sliderValues.length - 1;
    const left = last > 0 ? Number(lower.value) / last : 0;
    const right = last > 0 ? Number(upper.value) / last : 1;
    field('slider').style.setProperty('--cut-left', (left * 100) + '%');
    field('slider').style.setProperty('--cut-right', (right * 100) + '%');
    lower.setAttribute('aria-valuetext', [minimum.value, source.unit].filter(Boolean).join(' '));
    upper.setAttribute('aria-valuetext', [maximum.value, source.unit].filter(Boolean).join(' '));
  }

  function sliderScale(low, high) {
    if (low === null || high === null || low === high) return [low ?? '0'];
    const start = Number(low), end = Number(high);
    const step = Math.pow(10, Math.floor(Math.log10((end - start) / 10)));
    if (!(step > 0) || !Number.isFinite(step)) return [low, high];
    const ticks = [low];
    const first = Math.floor(start / step) + 1;
    for (let i = 0; i < 100; i++) {
      const value = Number(((first + i) * step).toPrecision(14));
      if (value >= end) break;
      if (value > start && value > Number(ticks.at(-1))) ticks.push(String(value));
    }
    return [...ticks, high];
  }

  function renderSliderScale(low) {
    const scale = field('scale');
    scale.replaceChildren();
    if (low === null) return;
    const last = sliderValues.length - 1;
    const spacing = Math.max(1, Math.ceil(last / 7));
    for (let index = 0; index <= last; index++) {
      if (index !== last && (index % spacing !== 0 || (index > 0 && last - index < spacing / 2))) continue;
      const value = sliderValues[index];
      const tick = item('span', value);
      tick.title = value;
      tick.style.left = (last === 0 ? 50 : 100 * index / last) + '%';
      scale.append(tick);
    }
  }

  function nearestTick(input) {
    if (input.value === '') return;
    const value = Number(input.value);
    let best = 0;
    for (let i = 1; i < sliderValues.length; i++) {
      if (Math.abs(Number(sliderValues[i]) - value) < Math.abs(Number(sliderValues[best]) - value)) best = i;
    }
    return best;
  }

  function selectSource(initial) {
    source = sources.find(item => item.id === sourceSelect.value);
    const allowed = new Set((source.options || []).map(option => option.value));
    const initialValues=initial?.source==='terms'&&initial.values==null?[...allowed]:initial?.values||[];
    categories = new Set((!source.numeric ? initialValues : []).filter(value => allowed.has(value)));
    if (source.numeric) {
      const decimalKey = window.reportCrossDecimalKey;
      const observed = new Map(source.observedValues.map(value => [decimalKey(value), value]));
      numbers = new Set(initialValues.map(value => observed.get(decimalKey(value)) ?? value));
      const saved = [...numbers].filter(value => !observed.has(decimalKey(value)));
      exactChoices = [...source.observedValues.map(value => ({value, label:value})),
        ...saved.map(value => ({value, label:value + ' (corte guardado)'}))];
    } else {
      numbers = new Set();
    }
    ranges = [...initial?.ranges || []];
    selectedRanges = initial?.selectedRanges ? new Set(initial.selectedRanges) : null;
    fixedBounds = initial?.fixedBounds;
    mode.value = ranges.length ? 'ranges' : numbers.size ? 'exact' : 'ranges';
    filter.value = '';
    field('categorical').hidden = source.numeric;
    field('quantitative').hidden = !source.numeric;
    const mean=field('mean');
    if(mean){field('mean-field').hidden=!session.allowMean||!source.numeric;mean.checked=!!session.mean;}
    field('original-note').hidden = source.id !== 'original-text';
    save.disabled = source.numeric ? source.minimum === null : !source.options.length;
    field('bounds').textContent = source.minimum === null ? 'No hay valores numéricos disponibles.'
      : 'Intervalo observado ' + source.minimum + '–' + source.maximum + (source.unit ? ' ' + source.unit : '');
    if (!source.numeric) { renderOptions(); return; }
    const [low, high] = [source.minimum, source.maximum];
    for (const input of [minimum, maximum]) {
      input.min = low ?? '0';
      input.max = high ?? '0';
      input.disabled = low === null;
    }
    sliderValues = sliderScale(low, high);
    for (const handle of [lower, upper]) {
      handle.min = '0';
      handle.max = String(sliderValues.length - 1);
      handle.disabled = sliderValues.length < 2;
    }
    lower.value = lower.min;
    upper.value = upper.max;
    minimum.value = low ?? '';
    maximum.value = high ?? '';
    renderSliderScale(low);
    exactSearch.value = '';
    syncSlider();
    updateMode();
  }

  function updateMode() {
    field('range-fields').hidden = mode.value !== 'ranges';
    field('value-fields').hidden = mode.value !== 'exact';
    if (mode.value === 'exact') renderExactOptions();
    renderGroups();
  }

  function validated(input) {
    if (!input.value || !input.checkValidity()) throw Error('Escribe un valor dentro del intervalo observado.');
    return Number(input.value);
  }

  field('add-range').addEventListener('click', () => {
    try {
      const low = validated(minimum), high = validated(maximum);
      if (low > high) throw Error('El mínimo debe ser menor o igual al máximo.');
      if (ranges.some(range => {
        const start = Number(range.minimum), end = Number(range.maximum);
        const sharedLow = Math.max(low, start), sharedHigh = Math.min(high, end);
        const contiguous = low < high && (low === end || high === start);
        return sharedLow < sharedHigh || (sharedLow === sharedHigh && !contiguous);
      })) {
        throw Error('Los rangos solo pueden coincidir en un límite compartido.');
      }
      ranges.push({minimum:minimum.value, maximum:maximum.value});
      selectedRanges?.add(ranges.length - 1);
      message.textContent = '';
      renderGroups();
    } catch (error) { message.textContent = error.message; }
  });

  exactSearch.addEventListener('input', renderExactOptions);
  exactSearch.addEventListener('keydown', event => {
    if (event.key === 'Enter') event.preventDefault();
  });
  field('exact-all').addEventListener('click', () => {
    for (const value of source.observedValues) numbers.add(value);
    renderExactOptions();
  });
  field('exact-none').addEventListener('click', () => {
    numbers.clear();
    renderExactOptions();
  });
  for (const input of [minimum, maximum]) {
    input.addEventListener('keydown', event => {
      if (event.key === 'Enter') { event.preventDefault(); field('add-range').click(); }
    });
  }

  lower.addEventListener('input', () => {
    if (Number(lower.value) > Number(upper.value)) lower.value = upper.value;
    minimum.value = sliderValues[Number(lower.value)];
    syncSlider();
  });
  upper.addEventListener('input', () => {
    if (Number(upper.value) < Number(lower.value)) upper.value = lower.value;
    maximum.value = sliderValues[Number(upper.value)];
    syncSlider();
  });
  minimum.addEventListener('input', () => { const tick = nearestTick(minimum); if (tick !== undefined) lower.value = tick; syncSlider(); });
  maximum.addEventListener('input', () => { const tick = nearestTick(maximum); if (tick !== undefined) upper.value = tick; syncSlider(); });
  sourceSelect.addEventListener('change', () => { message.textContent = ''; selectSource(); });
  mode.addEventListener('change', updateMode);
  filter.addEventListener('input', renderOptions);
  field('all').addEventListener('click', () => {
    const query = filter.value.trim().toLocaleLowerCase();
    const visible = source.options.filter(option => option.label.toLocaleLowerCase().includes(query));
    const allChecked = visible.every(option => categories.has(option.value));
    for (const option of visible) {
      if (allChecked) categories.delete(option.value);
      else categories.add(option.value);
    }
    renderOptions();
  });
  field('cancel').addEventListener('click', () => dialog.close());
  field('clear').addEventListener('click', () => { dialog.close(); (session.apply||apply)(question.id, null,false); });
  dialog.addEventListener('close', () => { request++; });
  dialog.querySelector('form').addEventListener('submit', event => {
    event.preventDefault();
    if (save.disabled) return;
    const values = source.numeric
      ? (mode.value === 'exact' ? exactChoices.map(option => option.value).filter(value => numbers.has(value)) : [])
      : [...categories];
    const intervals = source.numeric && mode.value === 'ranges' ? ranges : [];
    if (!values.length && !intervals.length) { message.textContent = 'Añade al menos una categoría, rango o valor.'; return; }
    dialog.close();
    const cut = {source:source.id, values, ranges:intervals};
    if (fixedBounds) cut.fixedBounds = true;
    if (intervals.length && selectedRanges && selectedRanges.size < intervals.length) cut.selectedRanges = [...selectedRanges];
    (session.apply||apply)(question.id, cut, !!(session.allowMean&&source.numeric&&field('mean')?.checked));
  });

  return async (choice, initial, settings={}) => {
    session=settings;
    question = choice;
    const token = ++request;
    field('question').textContent = choice.label;
    field('body').hidden = true;
    field('clear').hidden = !initial;
    save.disabled = true;
    message.textContent = 'Cargando fuentes disponibles…';
    dialog.showModal();
    try {
      sources = await load(choice.id);
      if (token !== request || !dialog.open) return;
      const names = {original:'Respuestas originales', 'original-text':'Respuestas originales', terms:'Términos extraídos', numeric:'Cantidades extraídas'};
      sourceSelect.replaceChildren(...sources.map(source => {
        const option = item('option', names[source.id]);
        option.value = source.id;
        return option;
      }));
      sourceSelect.value = sources.some(source => source.id === initial?.source) ? initial.source : sources[0].id;
      field('body').hidden = false;
      message.textContent = '';
      selectSource(initial?.source === sourceSelect.value ? initial : null);
    } catch (error) {
      if (token === request) message.textContent = error.message;
    }
  };
};
