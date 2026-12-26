'use strict';

function reportPreparationConfiguration(config, crosses) {
  const request=JSON.parse(JSON.stringify(config));
  request.crossIds=request.crossIds.filter(id=>!id.startsWith('local-'));
  request.crossSettings=(request.crossSettings||[]).filter(c=>!c.id.startsWith('local-'));
  crosses=crosses.filter(c=>!c.id.startsWith('local-'));
  for(const item of crosses)if(request.crossIds.length<10&&!request.crossIds.includes(item.id))request.crossIds.push(item.id);
  request.crossSettings=request.crossSettings||[];
  for(const item of crosses)if(request.crossIds.includes(item.id)&&!request.crossSettings.some(c=>c.id===item.id))
    request.crossSettings.push({id:item.id,title:[item.result.row_label,item.result.column_label].map(label=>globalThis.VariableNames?.of(label)??label).join(' × ').slice(0,200),comment:'',representations:['table','heat']});
  return request;
}

// La preparación y los datos viven en memoria de esta página, nunca en almacenamiento sin cifrar.
function createReportPreparation({download, usable, report, delay = 1500, schedule = setTimeout, cancel = clearTimeout}) {
  let packet = null, controller = null, timer = null, wanted = null, stopped = false, serial = 0;
  const pause = () => {
    serial++; cancel(timer); timer = null; controller?.abort(); controller = null;
    if (wanted && !stopped) report('paused');
  };
  const run = async () => {
    timer = null;
    if (stopped || !wanted || !usable()) { if (wanted && !stopped) report('paused'); return; }
    const config = wanted, token = ++serial;
    controller = new AbortController(); report('downloading');
    const requestController = controller;
    const timeout = schedule(() => requestController.abort(), 90000);
    try {
      const result = await download(config, controller.signal);
      if (token !== serial || stopped || !usable()) return;
      // Límite de memoria, sin expulsar silenciosamente el paquete que ya era utilizable.
      if (JSON.stringify(result).length > 24 * 1024 * 1024) throw new Error('Paquete demasiado grande para esta preparación.');
      packet = result; wanted = null; report('ready');
    } catch (error) {
      if (token === serial && !stopped) {
        if(error.status>=400&&error.status<500)wanted=null;
        report(error.name === 'AbortError' ? 'paused' : 'error', error.message);
      }
      // Sin bucle automático de reintentos: reanudar al volver o mediante botón explícito.
    } finally { cancel(timeout); if (token === serial) controller = null; }
  };
  return {
    request(config) {
      if (stopped) return;
      pause(); wanted = JSON.parse(JSON.stringify(config));
      if (usable()) timer = schedule(run, delay); else report('paused');
    },
    pause,
    resume() { if (!stopped && wanted && !controller && !timer && usable()) timer = schedule(run, delay); },
    clear() { pause(); packet = null; wanted = null; },
    stop() { stopped = true; pause(); wanted = null; packet = null; },
    packet: () => packet
  };
}

function reportLocalCoverage(packet, config) {
  const source = packet?.configuration;
  if (!source || source.analysisId !== config.analysisId) return false;
  if (!!source.assumeIndependent !== !!config.assumeIndependent || !!source.exploratorySmallCounts !== !!config.exploratorySmallCounts) return false;
  for (const q of config.questions) {
    const prepared = source.questions.find(item => item.id === q.id);
    if (!prepared || (q.representations || []).some(rep => !prepared.representations.includes(rep))) return false;
    // Quitar representaciones descargadas no necesita red; solicitar textos nuevos sí.
    const texts = (q.representations || []).filter(rep => rep.startsWith('text-'));
    if (texts.length && !!q.sensitiveAcknowledged !== !!prepared.sensitiveAcknowledged) return false;
  }
  if (config.crossIds.some(id => !source.crossIds.includes(id))) return false;
  for (const c of config.crossSettings || []) {
    const prepared=source.crossSettings?.find(item=>item.id===c.id);
    if(config.crossIds.includes(c.id)&&['assumeIndependent','exploratorySmallCounts'].some(key=>(c[key]??null)!==(prepared?.[key]??null)))return false;
    if (config.crossIds.includes(c.id) && (c.representations || []).some(rep => !['table','heat','grouped','stacked'].includes(rep))) return false;
  }
  const key = a => JSON.stringify([a.type, a.questions]);
  return (config.advanced || []).filter(a => a.included).every(a => (source.advanced || []).some(p => p.included && key(a) === key(p)));
}

function projectReportLocal(packet, config, doc = document) {
  if (config.questions.some(question => question.cut)) return null;
  if ((config.advanced||[]).some(item=>item.included&&item.type==='tabulation'&&item.cuts&&Object.keys(item.cuts).length)) return null;
  if (!reportLocalCoverage(packet, config)) return null;
  const content = JSON.parse(JSON.stringify(packet.content));
  const result = content.display_result || content.analysis.result;
  const catalog = doc.createElement('div'); catalog.innerHTML = packet.html;
  const create = (tag, text) => { const n = doc.createElement(tag); n.textContent = text; return n; };
  const annotate = (section, title, comment, attribute, index, reps) => {
    const heading = section.querySelector('h3'),previousTitle=heading?.textContent;if (heading) heading.textContent = title;
    if(previousTitle&&previousTitle!==title)section.querySelectorAll('caption').forEach(c=>{if(c.textContent.includes(previousTitle))c.textContent=c.textContent.replaceAll(previousTitle,title);});
    // Solo el comentario directo de la sección; los textos de evidencia se conservan.
    for (const p of [...section.children].filter(n => n.matches('p.report-prose'))) p.remove();
    if (comment && heading) { const p = create('p', comment); p.className = 'report-prose'; heading.after(p); }
    section.querySelectorAll('[' + attribute + ']').forEach(chart => {
      if (!config.charts || !reps.includes(chart.dataset.representation || 'columns')) {
        if (chart.previousElementSibling?.tagName === 'H4') chart.previousElementSibling.remove();
        chart.remove();
      } else { chart.setAttribute(attribute, index); chart.setAttribute('aria-label', title + '; cifras equivalentes en tabla o resumen'); }
    });
    const frequency=section.querySelector('[data-cross-frequency-table]');
    if(frequency){frequency.open=!!config.tables&&reps.includes('table');frequency.querySelector('summary').hidden=frequency.open;}
    section.querySelectorAll('[data-report-equivalent-table="variable"]').forEach(table=>{table.open=!!config.tables&&reps.includes('table');table.querySelector('summary').hidden=table.open;});
    section.querySelectorAll('[data-report-representation-detail]').forEach(detail=>{
      const kind=detail.dataset.reportRepresentationDetail;
      if(!config.charts||!(kind==='time'?reps.some(r=>r==='line'||r==='area'):reps.includes(kind)))detail.remove();
    });
  };
  const sourceVariables = result.variables;
  for (let i = 0; i < sourceVariables.length; i++) {
    const v = sourceVariables[i], q = config.questions.find(q => q.id === v.question_id);
    const section = [...catalog.querySelectorAll('[data-question-id]')].find(s => s.dataset.questionId === v.question_id);
    if (!q || !section) continue;
    v.label = q.title; v.report_comment = q.comment;
    v.report_tables=!!config.tables&&(q.representations||[]).includes('table');
    v.report_text_content=!!config.tables&&(q.representations||[]).includes('text-content');
    v.report_text_table=!!config.tables&&(q.representations||[]).includes('text-table');
    v.report_graphs = config.charts ? (q.representations || []).filter(r => !['table','text-table','text-content'].includes(r)) : [];
    annotate(section, q.title, q.comment, 'data-report-variable', i, q.representations || []);
    const original=section.querySelector('[data-original-question]');
    if(original)original.hidden=!(globalThis.VariableNames?.differs(q.title,v.original_label)??q.title!==v.original_label);
    if(!v.report_text_content){section.querySelectorAll('[data-report-text-content]').forEach(n=>n.remove());delete v.text_content;}
    const countsVisible=v.report_text_table||v.report_graphs.some(r=>['text-bars','text-pie','text-donut'].includes(r));
    if(!countsVisible)section.querySelectorAll('[data-report-text-counts]').forEach(n=>n.remove());
    if(!countsVisible&&!v.report_text_content)section.querySelectorAll('[data-report-sensitive-text-notice]').forEach(n=>n.remove());
    section.querySelectorAll('[data-report-equivalent-table="text"]').forEach(table=>{table.open=v.report_text_table;table.querySelector('summary').hidden=table.open;});
    if(v.sensitive_text&&!q.sensitiveAcknowledged){delete v.text_counts;delete v.text_content;}
  }
  const sourceCrosses = content.display_crosses || content.crosses || [];
  sourceCrosses.forEach((c, i) => {
    const setting = (config.crossSettings || []).find(s => s.id === c.id);
    const title = setting?.title || [c.result.row_label,c.result.column_label].map(label=>globalThis.VariableNames?.of(label)??label).join(' × ');
    c.display_title = title; c.report_comment = setting?.comment || '';
    c.report_tables=!!config.tables&&(setting?.representations||['table','heat']).includes('table');
    c.report_graphs=config.charts?(setting?.representations||['table','heat']).filter(r=>r!=='table'):[];
    const section = [...catalog.querySelectorAll('[data-cross-id]')].find(s => s.dataset.crossId === c.id);
    if (section) annotate(section, title, c.report_comment, 'data-report-cross', i, setting?.representations || ['table','heat']);
  });
  (content.advanced_charts || []).forEach((a, i) => {
    const setting = (config.advanced || []).find(s => s.type === a.type && JSON.stringify(s.questions) === JSON.stringify(a.questions));
    const section = [...catalog.querySelectorAll('[data-advanced-id]')].find(s => s.dataset.advancedId === a.id);
    // Los id del motor también permiten asociar representaciones sin duplicar cálculos.
    const current = setting || (config.advanced || []).find(s => s.type + ':' + s.questions.join('|') === a.id);
    if (current && section) {
      a.title = current.title; a.comment = current.comment;
      const h = section.querySelector('h3'); if (h) h.textContent = current.title;
      const p = [...section.children].find(n => n.matches('p.report-prose')); if (p) p.textContent = current.comment;
      if (!config.charts) section.querySelectorAll('[data-report-advanced]').forEach(n => n.remove());
      section.querySelectorAll('[data-report-equivalent-table="advanced"]').forEach(table=>{table.open=!!config.tables;table.querySelector('summary').hidden=table.open;});
    }
  });
  // Conservar el documento del backend y sus secciones en vez de reconstruir uno reducido.
  const holder=doc.createElement('div');holder.innerHTML=catalog.innerHTML;
  const full=holder.querySelector('.report-document')||holder;
  const findSection=(key,title)=>full.querySelector('[data-report-section="'+key+'"]')||[...full.querySelectorAll('section')].find(s=>[...s.children].some(n=>n.tagName==='H2'&&n.textContent===title));
  const title=full.querySelector('[data-report-title], h1');if(title)title.textContent=config.title;
  const introduction=full.querySelector('[data-report-introduction]')||[...full.children].find(n=>n.matches('p.report-prose'));if(introduction)introduction.textContent=config.introduction||'';
  let notice=full.querySelector('[data-report-local-status]');
  if(!notice){notice=create('p','');notice.setAttribute('data-report-local-status','true');title?.after(notice);}
  notice.textContent='Vista local de la captura descargada. Pendiente de verificación y registro en el servidor.';
  if(!config.context)findSection('context','Contexto y fuentes')?.remove();
  full.querySelectorAll('[data-question-id]').forEach(s=>{if(!config.questions.some(q=>q.id===s.dataset.questionId&&q.included))s.remove();});
  const strata = full.querySelector('.result-strata');
  if (strata) {
    [...strata.children].filter(n => n.tagName === 'SECTION').forEach((section, index) => {
      const variables = (result.strata || [])[index]?.variables || [];
      [...section.children].filter(n => n.matches('div.table-scroll')).forEach((table, i) => {
        const variable = variables[i], q = config.questions.find(q => q.id === variable?.question_id);
        if (!q?.included) table.remove();
        else { const caption = table.querySelector('caption'); if (caption) caption.textContent = q.title + caption.textContent.slice(String(variable.label).length); }
      });
    });
  }
  const crosses=findSection('crosses','Cruces seleccionados');
  const crossSections=new Map([...full.querySelectorAll('[data-cross-id]')].map(s=>[s.dataset.crossId,s]));
  crossSections.forEach(s=>s.remove());
  if(crosses){
    [...crosses.querySelectorAll('p')].filter(p=>p.hasAttribute('data-report-empty-crosses')||p.textContent==='No se seleccionaron cruces.').forEach(p=>p.remove());
    for(const id of config.crossIds){const section=crossSections.get(id);if(section)crosses.append(section);}
    if(!config.crossIds.length)crosses.append(create('p','No se seleccionaron cruces.'));
  }
  const advancedSections=new Map([...full.querySelectorAll('[data-advanced-id]')].map(s=>[s.dataset.advancedId,s]));
  advancedSections.forEach(s=>s.remove());
  const descriptives=findSection('descriptives','Resultados descriptivos');
  for(const a of config.advanced||[])if(a.included){const section=advancedSections.get(a.type+':'+a.questions.join('|'));if(section)descriptives?.append(section);}
  const comments=full.querySelector('[data-report-comment]')||findSection('comments','Comentarios e interpretación')?.querySelector('p.report-prose');if(comments)comments.textContent=config.comment||'Sin comentarios.';
  content.template = {...content.template, title: config.title, introduction: config.introduction,charts:config.charts}; content.comment = config.comment;content.presentation=JSON.parse(JSON.stringify(config));
  return {local: true, hash: '', content, html: full.outerHTML, catalog: content, catalogHtml: catalog.innerHTML};
}

if (typeof module !== 'undefined') module.exports = {createReportPreparation, reportLocalCoverage, reportPreparationConfiguration};
if (typeof window !== 'undefined') window.ReportLocal = {createReportPreparation, projectReportLocal, reportLocalCoverage, reportPreparationConfiguration};
