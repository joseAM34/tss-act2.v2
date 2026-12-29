'use strict';

/** Counts what the marked chips will apply; pure so it can be tested without a browser. */
function summarizeAdaptation(counts) {
  const parts = [];
  const phrase = (n, singular, plural) => n === 1 ? `${singular} 1 campo` : `${plural} ${n} campos`;
  if (counts.faltan) parts.push(phrase(counts.faltan, "se eliminará", "se eliminarán"));
  if (counts.sobran) parts.push(phrase(counts.sobran, "se añadirá", "se añadirán"));
  if (counts.formato) parts.push(phrase(counts.formato, "se ajustará", "se ajustarán"));
  if (!parts.length) return 'Marca «Aplicar» y al menos un campo para ver qué cambiará.';
  const text = parts.length > 1 ? `${parts.slice(0, -1).join(', ')} y ${parts.at(-1)}` : parts[0];
  return `${text.charAt(0).toUpperCase()}${text.slice(1)} en una nueva versión. La versión actual no cambia.`;
}

if (typeof module !== 'undefined') module.exports = {summarizeAdaptation};
if (typeof document !== 'undefined') {
  const root = document.querySelector('[data-import-adapt]');
  if (root) {
    const chips = [...root.querySelectorAll('[data-chip]:not(.is-empty)')];
    const panels = [...root.querySelectorAll('[data-chip-panel]')];
    const summary = root.querySelector('[data-adapt-summary]');
    const show = name => {
      panels.forEach(panel => { panel.hidden = panel.dataset.chipPanel !== name; });
      chips.forEach(chip => chip.classList.toggle('is-active', chip.dataset.chip === name));
    };
    const update = () => {
      const counts = {};
      chips.forEach(chip => {
        const name = chip.dataset.chip;
        const marked = chip.querySelector('input[name="chip"]')?.checked === true;
        const panel = root.querySelector(`[data-chip-panel="${name}"]`);
        chip.classList.toggle('is-marked', marked);
        counts[name] = marked && panel ? panel.querySelectorAll('[data-adapt-item]:checked').length : 0;
      });
      summary.textContent = summarizeAdaptation(counts);
    };
    chips.forEach(chip => {
      chip.querySelector('[data-chip-view]').addEventListener('click', () => show(chip.dataset.chip));
    });
    root.addEventListener('change', update);
    if (chips.length) show(chips[0].dataset.chip);
    update();
  }
}
