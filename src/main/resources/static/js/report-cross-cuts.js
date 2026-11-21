'use strict';

window.reportCrossRangeLabel = function (group, index, groups) {
  if (Number(group.minimum) === Number(group.maximum)) return group.minimum;
  const earlier = groups.slice(0, index);
  const openMinimum = earlier.some(range => Number(range.maximum) === Number(group.minimum));
  const openMaximum = earlier.some(range => Number(range.minimum) === Number(group.maximum));
  return (openMinimum ? '> ' : '≥ ') + group.minimum + ' y ' + (openMaximum ? '< ' : '≤ ') + group.maximum;
};

window.createReportCrossCutEditor = function (dialog, load, apply) {
  const field = name => dialog.querySelector('[data-cut-' + name + ']');
  const sourceSelect = field('source'), mode = field('mode'), options = field('options');
  const message = field('message'), filter = field('search'), save = field('apply');
  const minimum = field('minimum'), maximum = field('maximum'), exact = field('exact');
  const lower = field('lower'), upper = field('upper');
  let request = 0, question, sources = [], source, categories, numbers, ranges, sliderValues = [];
  let session={};

  function item(tag, text) {
    const element = document.createElement(tag);
    element.textContent = text;
    return element;
  }

  function renderOptions() {
    options.replaceChildren();
    const query = filter.value.trim().toLocaleLowerCase();
    for (const option of source.options.filter(option => option.label.toLocaleLowerCase().includes(query))) {
      const label = document.createElement('label');
      const checkbox = document.createElement('input');
      checkbox.type = 'checkbox';
      checkbox.checked = categories.has(option.value);
      checkbox.addEventListener('change', () => {
        if (checkbox.checked) categories.add(option.value);
        else categories.delete(option.value);
      });
      label.append(checkbox, item('span', option.label));
      options.append(label);
    }
  }

  function renderGroups() {
    const list = field('groups');
    list.replaceChildren();
    const isRange = mode.value === 'ranges';
    const groups = isRange ? ranges : numbers;
    groups.forEach((group, index) => {
      const label = isRange ? window.reportCrossRangeLabel(group, index, groups) : group;
      const row = item('li', label + (source.unit ? ' ' + source.unit : '') + ' ');
      const remove = item('button', 'Quitar');
      remove.type = 'button';
      remove.setAttribute('aria-label', 'Quitar ' + label);
      remove.addEventListener('click', () => { groups.splice(index, 1); renderGroups(); });
      row.append(remove);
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
    numbers = source.numeric ? [...initial?.values || []] : [];
    ranges = [...initial?.ranges || []];
    mode.value = ranges.length ? 'ranges' : numbers.length ? 'exact' : 'ranges';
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
    for (const input of [minimum, maximum, exact]) {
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
    field('scale-min').textContent = low ?? '';
    field('scale-max').textContent = high ?? '';
    exact.value = '';
    syncSlider();
    updateMode();
  }

  function updateMode() {
    field('range-fields').hidden = mode.value !== 'ranges';
    field('value-fields').hidden = mode.value !== 'exact';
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
      message.textContent = '';
      renderGroups();
    } catch (error) { message.textContent = error.message; }
  });

  field('add-value').addEventListener('click', () => {
    try {
      const value = validated(exact);
      if (numbers.some(saved => Number(saved) === value)) throw Error('Ese valor ya está añadido.');
      numbers.push(exact.value);
      exact.value = '';
      message.textContent = '';
      renderGroups();
    } catch (error) { message.textContent = error.message; }
  });
  for (const [input, action] of [[exact, 'add-value'], [minimum, 'add-range'], [maximum, 'add-range']]) {
    input.addEventListener('keydown', event => {
      if (event.key === 'Enter') { event.preventDefault(); field(action).click(); }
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
    const values = source.numeric ? (mode.value === 'exact' ? numbers : []) : [...categories];
    const intervals = source.numeric && mode.value === 'ranges' ? ranges : [];
    if (!values.length && !intervals.length) { message.textContent = 'Añade al menos una categoría, rango o valor.'; return; }
    dialog.close();
    (session.apply||apply)(question.id, {source:source.id, values, ranges:intervals}, !!(session.allowMean&&source.numeric&&field('mean')?.checked));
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
