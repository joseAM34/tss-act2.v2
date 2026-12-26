(() => {
  'use strict';

  const form = document.querySelector('[data-survey-form]');
  if (form) {
    if (form.dataset.previewReadonly === 'true') form.addEventListener('submit', event => event.preventDefault());
    const questions = Array.from(form.querySelectorAll('[data-question-id]'));
    const questionById = new Map(questions.map(question => [question.dataset.questionId, question]));
    const sections = [];
    for (const question of questions) {
      const heading = question.closest('.question-block').querySelector('.form-section-heading');
      if (heading) {
        sections.push({
          heading,
          link: document.querySelector(`.survey-sidebar a[href="#${heading.id}"]`),
          questions: []
        });
      }
      if (sections.length) sections[sections.length - 1].questions.push(question);
    }

    const answersOf = question => {
      if (!question || question.hidden) return [];
      return Array.from(question.querySelectorAll('input, select, textarea'))
        .filter(input => !input.disabled && ((input.type !== 'checkbox' && input.type !== 'radio') || input.checked))
        .map(input => input.value);
    };

    const hasContent = value => /[^\s\p{Z}\p{Cf}\p{Cc}]/u.test(value);
    const emptyMessage = form.querySelector('[data-empty-survey]');
    form.addEventListener('submit', event => {
      if (!questions.some(question => answersOf(question).some(hasContent))) {
        event.preventDefault();
        emptyMessage.hidden = false;
        emptyMessage.focus();
      }
    });

    function formatError(input, required) {
      const value = input.value;
      if (!hasContent(value)) return required ? 'Responde esta pregunta.' : '';
      const controls = input.type === 'textarea' ? /[\x00-\x08\x0b\x0c\x0e-\x1f\x7f-\x9f]/ : /\p{Cc}/u;
      if (controls.test(value)) return 'Quita los caracteres de control de la respuesta.';
      if (['text', 'textarea'].includes(input.type) && !/[\p{L}\p{Nd}]/u.test(value)) return 'Escribe al menos una letra o un número; no uses solo símbolos.';
      if (input.minLength > value.length) return 'Ingresa al menos ' + input.minLength + ' caracteres.';
      if (input.maxLength > 0 && input.maxLength < value.length) return 'Ingresa como máximo ' + input.maxLength + ' caracteres.';
      if (input.type === 'tel' && (!/^[+()0-9 .-]{5,30}$/.test(value) || value.replace(/\D/g, '').length < 5))
        return 'Ingresa un teléfono con al menos cinco dígitos.';
      if (input.type === 'email' && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value)) return 'Ingresa un correo electrónico válido.';
      if (input.type === 'url') {
        try {
          const url = new URL(value);
          if (/^https?:\/\//i.test(value) && url.hostname && !url.username && !url.password) return '';
        } catch { /* Mostrar la misma ayuda para cualquier URL inválida. */ }
        return 'Ingresa un enlace completo que comience con http:// o https://.';
      }
      return '';
    }

    const updateQuestions = event => {
      emptyMessage.hidden = true;
      // Definiciones ordenadas: cada condición hace referencia a una pregunta anterior.
      for (const question of questions) {
        const parentId = question.dataset.dependsOn;
        const parentAnswers = answersOf(questionById.get(parentId));
        const active = !parentId || question.dataset.dependsValue.split('|').some(value => parentAnswers.includes(value));
        question.hidden = !active;
        const required = active && question.dataset.required === 'true';
        for (const input of question.querySelectorAll('input, select, textarea')) {
          input.disabled = !active;
          if (['text', 'textarea', 'email', 'tel', 'url'].includes(input.type)) {
            const error = active ? formatError(input, required) : '';
            input.setCustomValidity(error);
            const feedback = question.querySelector('[data-format-error]');
            if (feedback && (!active || event?.target === input)) {
              feedback.textContent = error;
              feedback.hidden = !error;
              input.setAttribute('aria-invalid', String(Boolean(error)));
              const previous = question.querySelector('.field-error:not([data-format-error])');
              if (previous) previous.hidden = true;
            }
          }
          // Cada grupo tiene su propio límite; required en cada casilla exigiría marcarlas todas.
          input.required = required && input.type !== 'checkbox';
        }
        const counter = question.querySelector('[data-selection-count]');
        if (counter) {
          const checkboxes = Array.from(question.querySelectorAll('input[type="checkbox"]'));
          const selected = checkboxes.filter(input => input.checked).length;
          const min = Number(question.dataset.minSelections) || 0;
          const max = Number(question.dataset.maxSelections) || 0;
          const minimum = required ? Math.max(1, min) : min;
          let error = '';
          if (active && ((required || selected > 0) && selected < minimum)) {
            error = min > 0 && min === max
              ? `Selecciona exactamente ${min} ${min === 1 ? 'opción' : 'opciones'}${required ? '.' : ' o deja la pregunta vacía.'}`
              : `Selecciona al menos ${minimum} ${minimum === 1 ? 'opción' : 'opciones'}.`;
          } else if (active && max > 0 && selected > max) {
            error = min > 0 && min === max
              ? `Selecciona exactamente ${max} ${max === 1 ? 'opción' : 'opciones'}.`
              : `Selecciona como máximo ${max} ${max === 1 ? 'opción' : 'opciones'}.`;
          }
          for (const input of checkboxes) input.setCustomValidity('');
          if (checkboxes.length) checkboxes[0].setCustomValidity(error);
          counter.textContent = `${selected} ${selected === 1 ? 'opción seleccionada' : 'opciones seleccionadas'}`
            + (min > 0 && min === max
              ? ` · ${required ? 'Selecciona' : 'Si respondes, selecciona'} exactamente ${min}`
              : (max > 0 ? ` · Máximo: ${max}` : '') + (minimum > 0 ? ` · Mínimo: ${minimum}` : ''));
          counter.classList.toggle('over-limit', error !== '');
        }
      }
      for (const section of sections) {
        const active = section.questions.some(question => !question.hidden);
        section.heading.hidden = !active;
        if (section.link) section.link.hidden = !active;
      }
    };

    form.addEventListener('change', updateQuestions);
    form.addEventListener('input', updateQuestions);
    updateQuestions();

    const errorSummary = form.querySelector('[data-error-summary]');
    if (errorSummary) errorSummary.focus();
  }

  const passwordToggle = document.querySelector('[data-password-toggle]');
  if (passwordToggle) {
    const password = document.getElementById(passwordToggle.getAttribute('aria-controls'));
    if (password) {
      passwordToggle.hidden = false;
      passwordToggle.addEventListener('click', () => {
        const show = password.type === 'password';
        password.type = show ? 'text' : 'password';
        passwordToggle.textContent = show ? 'Ocultar' : 'Mostrar';
        passwordToggle.setAttribute('aria-pressed', String(show));
      });
    }
  }
})();
