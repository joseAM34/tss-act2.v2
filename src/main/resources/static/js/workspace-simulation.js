'use strict';

/**
 * Formulario «Simular»: muestra solo los parámetros del generador elegido y, al cambiarlo, carga sus valores de
 * ejemplo. Sin JavaScript todos los campos quedan visibles y el servidor ignora los que el generador no usa.
 */
function mountSimulationForm(root) {
  const form = root.querySelector('[data-simulation-form]');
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

if (typeof document !== 'undefined') mountSimulationForm(document);
if (typeof module !== 'undefined') module.exports = {mountSimulationForm};
