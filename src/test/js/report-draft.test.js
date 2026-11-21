'use strict';
const test = require('node:test'), assert = require('node:assert/strict');
const {createReportDraftStore, reportDraftConfiguration, reportServerConfiguration, reportTemplateConfiguration, reportLocalCrossForPair, reconcileReportQuestions} = require('../../main/resources/static/js/report-draft.js');
const scope = {owner: 'admin-a', analysisId: 'cut-a', mode: 'report', templateHash: ''};
test('respalda definiciones de cruces locales sin guardar conteos ni datos de participantes',()=>{
  const storage=memory(),store=createReportDraftStore(()=>storage,scope);store.load();
  store.save(config(),{localCrosses:[{id:'local-one',row:'q1',column:'q2',rows:['privado'],result:{n:123}}]});
  const saved=createReportDraftStore(()=>storage,scope).load();
  assert.deepEqual(saved.value.ui.localCrosses,[{id:'local-one',row:'q1',column:'q2'}]);assert(![...storage.data.values()][0].includes('privado'));
});
const config = () => ({analysisId: 'cut-a', title: 'Mi reporte', introduction: 'Texto pendiente', context: true, tables: true, charts: true, comment: 'Comentario', questions: [{id: 'q1', included: true, title: 'Título', comment: 'Nota', representations: ['bars'], sensitiveAcknowledged: true}], crossIds: ['c1'], crossSettings: [{id: 'c1', title: 'Comparación', comment: '', representations: ['heat']}], advanced: [{type: 'scatter', questions: ['q1','q2'], title: 'Dispersión', comment: '', included: true}]});
test('recupera el borrador con las representaciones vigentes tras cambiar la extracción', () => {
  const draft = config();
  draft.questions[0].representations = ['histogram', 'pie'];
  assert.equal(reconcileReportQuestions(draft,[{question_id:'q1',type:'coverage',numeric:{n:2}}],true),true);
  assert.deepEqual(draft.questions[0].representations,['table']);
  draft.questions[0].representations = ['text-content','bars'];
  assert.equal(reconcileReportQuestions(draft,[{question_id:'q1',type:'coverage',sensitive_text:true,text_counts:{}}],true),true);
  assert.deepEqual(draft.questions[0].representations,['bars']);
});
test('payload al backend excluye settings temporales sin borrar el borrador ni confirmaciones sensibles',()=>{
  const source=config();source.crossSettings.push({id:'local-unchecked',title:'Local pendiente',representations:['table']});
  const outgoing=reportServerConfiguration(source);
  assert.deepEqual(outgoing.crossSettings.map(c=>c.id),['c1']);assert.equal(source.crossSettings.length,2);
  assert.equal(outgoing.questions[0].sensitiveAcknowledged,true);
  source.crossIds.push('local-unchecked');assert.throws(()=>reportServerConfiguration(source),/Verifica las comparaciones/);
});
test('aplicar plantilla conserva supuestos de la sesión, incluidas elecciones falsas',()=>{
  const incoming={...config(),assumeIndependent:null,exploratorySmallCounts:null};
  assert.deepEqual([reportTemplateConfiguration(incoming,{assumeIndependent:false,exploratorySmallCounts:true}).assumeIndependent,reportTemplateConfiguration(incoming,{assumeIndependent:false,exploratorySmallCounts:true}).exploratorySmallCounts],[false,true]);
  assert.equal(reportTemplateConfiguration({...incoming,assumeIndependent:true},{assumeIndependent:false}).assumeIndependent,false);
  assert.equal(reportTemplateConfiguration(incoming,{}).assumeIndependent,true);
});
test('recupera cruces locales no incluidos o quitados sin perder sus definiciones',()=>{
  const storage=memory(),store=createReportDraftStore(()=>storage,scope);store.load();
  const localCrosses=Array.from({length:12},(_,i)=>({id:'local-'+i,row:'q1',column:'q2'}));
  const source=config();source.crossIds=[];source.crossSettings=localCrosses.map(c=>({id:c.id,title:'Comparación',comment:'',representations:['table']}));
  assert.equal(store.save(source,{localCrosses,hiddenCrosses:['local-1']}).status,'saved');
  const restored=createReportDraftStore(()=>storage,scope).load().value;
  assert.equal(restored.ui.localCrosses.length,12);assert.equal(restored.configuration.crossSettings.length,12);assert.deepEqual(restored.ui.hiddenCrosses,['local-1']);
  assert.equal(reportServerConfiguration(restored.configuration).crossSettings.length,0);
});
test('reutiliza una comparación local del mismo par y captura sin mezclar fuentes o invertir ejes',()=>{
  const stored={id:'local-one',local:true,source_hash:'snapshot-a',localPair:{analysisId:'cut-a',row:'q1',column:'q2'}};
  assert.equal(reportLocalCrossForPair([stored],{...stored,id:'preview'}).id,'local-one');
  assert.equal(reportLocalCrossForPair([stored],{...stored,source_hash:'snapshot-b'}),null);
  assert.equal(reportLocalCrossForPair([stored],{...stored,localPair:{...stored.localPair,row:'q2',column:'q1'}}),null);
});
function memory() {
  const data = new Map();
  return {getItem: key => data.get(key) ?? null, setItem: (key, value) => data.set(key, value), removeItem: key => data.delete(key), data};
}
test('recupera textos y elecciones tras recrear el editor y solo borra por acción explícita', () => {
  const storage = memory(), store = createReportDraftStore(() => storage, scope);
  assert.equal(store.load().status, 'empty');
  assert.equal(store.save(config(), {templateName: 'Plantilla pendiente', pair: ['q1','q2'], pairComment: 'Sin añadir todavía'}).status, 'saved');
  const reopened = createReportDraftStore(() => storage, scope), restored = reopened.load();
  assert.equal(restored.status, 'restored');
  assert.deepEqual(restored.value.configuration, reportDraftConfiguration(config()));
  assert.equal(restored.value.ui.pairComment, 'Sin añadir todavía');
  assert.equal(reopened.clear(), true);
  assert.equal(createReportDraftStore(() => storage, scope).load().status, 'empty');
});
test('excluye resultados, tokens, vistas previas y confirmaciones sensibles', () => {
  const raw = config();raw.result = {contact: 'dato privado'};raw.csrf = 'token';raw.html = '<b>respuesta</b>';raw.expectedHash = 'hash';raw.questions[0].answers = ['respuesta'];
  const clean = reportDraftConfiguration(raw), serialized = JSON.stringify(clean);
  for (const secret of ['dato privado', 'token', '<b>', 'expectedHash', 'answers']) assert.equal(serialized.includes(secret), false);
  assert.equal(clean.questions[0].sensitiveAcknowledged, false);
});
test('separa cuenta, corte y revisión de plantilla', () => {
  const storage = memory(), store = createReportDraftStore(() => storage, scope);store.load();store.save(config(), {});
  for (const different of [{owner: 'admin-b'}, {analysisId: 'cut-b'}, {mode: 'template'}, {templateHash: 'otra-revision'}]) {
    assert.equal(createReportDraftStore(() => storage, {...scope, ...different}).load().status, 'empty');
  }
});
test('un error de almacenamiento no rompe el editor ni elimina una copia anterior', () => {
  const storage = memory(), store = createReportDraftStore(() => storage, scope);store.load();store.save(config(), {});
  const original = [...storage.data.values()][0];
  storage.setItem = () => {throw Error('QuotaExceededError');};
  assert.equal(store.save({...config(), title: 'Otro'}, {}).status, 'unavailable');
  assert.equal([...storage.data.values()][0], original);
  assert.equal(createReportDraftStore(() => {throw Error('SecurityError');}, scope).load().status, 'unavailable');
});
test('dos pestañas no se sobrescriben ni borran mutuamente sus cambios', () => {
  const storage = memory(), a = createReportDraftStore(() => storage, scope), b = createReportDraftStore(() => storage, scope);
  a.load();b.load();a.save(config(), {});
  assert.equal(b.save({...config(), title: 'Cambio concurrente'}, {}).status, 'conflict');
  assert.equal(b.clear(), false);
  assert.equal(createReportDraftStore(() => storage, scope).load().value.configuration.title, 'Mi reporte');
});
test('rechaza copias caducadas y contenido corrupto sin afectar otras claves', () => {
  const storage = memory(), store = createReportDraftStore(() => storage, scope, () => 1000);store.load();store.save(config(), {});
  assert.equal(createReportDraftStore(() => storage, scope, () => 1000 + 8 * 86400000).load().status, 'invalid');
  store.load();store.save(config(), {});
  const key = [...storage.data.keys()][0];storage.setItem(key, '{corrupto');
  assert.equal(createReportDraftStore(() => storage, scope).load().status, 'unavailable');
});
