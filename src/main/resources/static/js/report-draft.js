'use strict';

// La configuración de edición puede conservar cruces locales no incluidos.
// Ningún identificador temporal se envía al backend.
function reportServerConfiguration(configuration) {
  if ((configuration.crossIds || []).some(id => id.startsWith('local-'))) {
    throw Error('Verifica las comparaciones locales incluidas antes de registrar el reporte.');
  }
  const copy = JSON.parse(JSON.stringify(configuration));
  copy.crossSettings = (copy.crossSettings || []).filter(c => !c.id.startsWith('local-'));
  return copy;
}

// Las plantillas adaptan presentación, no sustituyen los supuestos elegidos en esta sesión.
function reportTemplateConfiguration(incoming, current) {
  return {...incoming,
    assumeIndependent: current.assumeIndependent ?? true,
    exploratorySmallCounts: current.exploratorySmallCounts ?? true};
}

function reconcileReportQuestions(config, variables, mustAcknowledge = false) {
  const byId = new Map(variables.map(variable => [variable.question_id, variable]));
  let changed = false;
  for (const question of config.questions) {
    const variable = byId.get(question.id);
    if (!variable || !Array.isArray(question.representations)) continue;
    const allowed = new Set(['table', 'columns', 'bars']);
    if (variable.text_counts && (!variable.sensitive_text || (!mustAcknowledge && question.sensitiveAcknowledged))) {
      ['text-content', 'text-table', 'text-bars', 'text-pie', 'text-donut'].forEach(key => allowed.add(key));
    }
    if (['radio', 'select', 'coverage'].includes(variable.type) && variable.numeric == null) {
      allowed.add('pie'); allowed.add('donut');
    }
    if (variable.advanced?.histogram) allowed.add('histogram');
    if (variable.advanced?.box) allowed.add('box');
    if (variable.advanced?.time) { allowed.add('line'); allowed.add('area'); }
    if (variable.univariate?.n > 0 || (variable.quality?.kind === 'NUMERIC' && variable.quality.n > 0)) {
      allowed.add('polygon'); allowed.add('ogive');
    }
    if (question.cut?.source === 'numeric' || question.cut?.source === 'original' && variable.treatment === 'MAGNITUD_ENTERA') {
      ['histogram','polygon','ogive','box'].forEach(key => allowed.add(key));
    }
    const retained = question.representations.filter(key => allowed.has(key));
    if (retained.length === question.representations.length) continue;
    if (question.included && !retained.some(key => ['table','text-content','text-table'].includes(key) ? config.tables : config.charts)) {
      if (config.tables) retained.push('table');
      else if (config.charts) retained.push('columns');
    }
    question.representations = retained;
    changed = true;
  }
  return changed;
}

function reportLocalCrossForPair(crosses, snapshot) {
  if (!snapshot?.local || !snapshot.localPair) return null;
  return crosses.find(c => c.local && c.source_hash === snapshot.source_hash
    && c.localPair?.analysisId === snapshot.localPair.analysisId
    && c.localPair.row === snapshot.localPair.row && c.localPair.column === snapshot.localPair.column) || null;
}

// Only presentation choices are persisted: never bootstrap results, HTML, tokens or hashes of previews.
function reportDraftConfiguration(config) {
  const pick = (item, fields) => Object.fromEntries(fields.map(key => [key, item[key]]));
  const copy = pick(config, ['analysisId', 'title', 'introduction', 'context', 'tables', 'charts', 'comment', 'assumeIndependent', 'exploratorySmallCounts']);
  copy.questions = config.questions.map(q => ({...pick(q, ['id', 'included', 'title', 'comment', 'representations', 'cut']), sensitiveAcknowledged: false}));
  copy.crossIds = [...config.crossIds];
  copy.crossSettings = (config.crossSettings || []).map(c => pick(c, ['id', 'title', 'comment', 'representations','assumeIndependent','exploratorySmallCounts','nonzero','group']));
  copy.advanced = (config.advanced || []).map(a => pick(a, ['type', 'questions', 'title', 'comment', 'included','cuts','mean','nonzero','group']));
  return JSON.parse(JSON.stringify(copy));
}

function createReportDraftStore(getStorage, scope, now = Date.now) {
  const key = 'umss:report-draft:v1:' + JSON.stringify(scope);
  const ttl = 7 * 24 * 60 * 60 * 1000;
  let previous;
  const strings = value => Array.isArray(value) ? value.filter(item => typeof item === 'string') : [];
  const uiState = (ui = {}) => ({
    templateName: typeof ui.templateName === 'string' ? ui.templateName : '',
    saveTemplate: ui.saveTemplate === true,
    hiddenCrosses: strings(ui.hiddenCrosses), pair: strings(ui.pair).slice(0, 2),
    appliedConsultations: strings(ui.appliedConsultations).slice(0,110),
    pairRepresentations: strings(ui.pairRepresentations),
    pairCuts: (Array.isArray(ui.pairCuts) ? ui.pairCuts : []).slice(0,2)
      .filter(item => item && typeof item.id === 'string' && ['original','original-text','terms','numeric'].includes(item.source))
      .map(item => ({id:item.id, source:item.source, values:strings(item.values).slice(0,2500),
        ranges:(Array.isArray(item.ranges) ? item.ranges : []).slice(0,2500)
          .filter(range => range && typeof range.minimum === 'string' && typeof range.maximum === 'string')
          .map(({minimum,maximum}) => ({minimum,maximum})),
        ...(Array.isArray(item.selectedRanges) ? {selectedRanges:item.selectedRanges.filter(Number.isInteger).slice(0,2500)} : {})})),
    pairTitle: typeof ui.pairTitle === 'string' ? ui.pairTitle : '',
    pairComment: typeof ui.pairComment === 'string' ? ui.pairComment : '',
    tabulation: {questions:strings(ui.tabulation?.questions).slice(0,4),title:typeof ui.tabulation?.title==='string'?ui.tabulation.title.slice(0,200):'',comment:typeof ui.tabulation?.comment==='string'?ui.tabulation.comment.slice(0,1000):'',editingKey:typeof ui.tabulation?.editingKey==='string'?ui.tabulation.editingKey:'',
      ...(ui.tabulation?.cuts?{cuts:ui.tabulation.cuts}:{}), ...(typeof ui.tabulation?.mean==='string'?{mean:ui.tabulation.mean}:{})},
    localCrosses: (Array.isArray(ui.localCrosses)?ui.localCrosses:[]).filter(item=>item&&['id','row','column'].every(key=>typeof item[key]==='string')&&item.id.startsWith('local-')).slice(0,100).map(({id,row,column})=>({id,row,column})),
    crossLabels: (Array.isArray(ui.crossLabels) ? ui.crossLabels : [])
      .filter(item => item && ['id', 'row', 'column'].every(key => typeof item[key] === 'string'))
      .map(({id, row, column}) => ({id, row, column}))
  });
  return {
    load() {
      try {
        const storage = getStorage(); previous = storage.getItem(key);
        if (!previous) return {status: 'empty'};
        const value = JSON.parse(previous);
        if (value.version !== 1 || JSON.stringify(value.scope) !== JSON.stringify(scope)
            || !Number.isFinite(value.updatedAt) || now() - value.updatedAt > ttl
            || !value.configuration || value.configuration.analysisId !== scope.analysisId
            || !Array.isArray(value.configuration.questions) || !Array.isArray(value.configuration.crossIds)) {
          storage.removeItem(key); previous = null; return {status: 'invalid'};
        }
        value.configuration = reportDraftConfiguration(value.configuration);
        value.ui = uiState(value.ui || {});
        return {status: 'restored', value};
      } catch (_) { return {status: 'unavailable'}; }
    },
    save(configuration, ui) {
      try {
        const storage = getStorage();
        if (storage.getItem(key) !== previous) return {status: 'conflict'};
        const value = {version: 1, scope, updatedAt: now(), configuration: reportDraftConfiguration(configuration), ui: uiState(ui)};
        const serialized = JSON.stringify(value);
        if (serialized.length > 250000) return {status: 'unavailable'};
        storage.setItem(key, serialized); previous = serialized;
        return {status: 'saved', updatedAt: value.updatedAt};
      } catch (_) { return {status: 'unavailable'}; }
    },
    clear() {
      try {
        const storage = getStorage();
        if (storage.getItem(key) !== previous) return false;
        storage.removeItem(key); previous = null; return true;
      } catch (_) { return false; }
    }
  };
}

if (typeof module !== 'undefined') module.exports = {createReportDraftStore, reportDraftConfiguration, reportServerConfiguration, reportTemplateConfiguration, reportLocalCrossForPair, reconcileReportQuestions};
if (typeof window !== 'undefined') window.ReportDrafts = {createReportDraftStore, reportServerConfiguration, reportTemplateConfiguration, reportLocalCrossForPair, reconcileReportQuestions};
