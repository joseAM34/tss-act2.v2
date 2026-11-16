const test = require('node:test');
const assert = require('node:assert/strict');
const {createReportPreparation, reportLocalCoverage, reportPreparationConfiguration} = require('../../main/resources/static/js/report-local.js');

const config = () => ({analysisId:'cut-1',questions:[{id:'q1',representations:['table','columns'],included:true}],crossIds:[],crossSettings:[],advanced:[],assumeIndependent:true,exploratorySmallCounts:true});
const tick = () => new Promise(resolve => setTimeout(resolve, 5));

test('títulos automáticos de cruces largos respetan 200 caracteres sin alterar originales',()=>{
  const source=config(),cross={id:'c1',result:{row_label:'Pregunta larga '.repeat(20),column_label:'Otra pregunta '.repeat(20)}};
  const prepared=reportPreparationConfiguration(source,[cross]);
  assert.equal(prepared.crossSettings[0].title.length,200);assert.deepEqual(source.crossIds,[]);
  assert(cross.result.row_label.length>200);assert.deepEqual(prepared.crossIds,['c1']);
});
test('el título elegido por el usuario se conserva y se priorizan sus cruces',()=>{
  const c=config();c.crossIds=['selected'];c.crossSettings=[{id:'selected',title:'Mi comparación',comment:'Comentario'}];
  const items=Array.from({length:15},(_,i)=>({id:'c'+i,result:{row_label:'Fila',column_label:'Columna'}}));
  const prepared=reportPreparationConfiguration(c,items);
  assert.equal(prepared.crossIds.length,10);assert.equal(prepared.crossIds[0],'selected');assert.equal(prepared.crossSettings[0].title,'Mi comparación');
});

test('precarga autónoma pausa una descarga y reanuda sin aceptar la respuesta antigua', async () => {
  let usable=true, calls=0, release; const states=[];
  const preparation=createReportPreparation({usable:()=>usable,delay:0,report:s=>states.push(s),
    download:(_,signal)=>{calls++;if(calls===1)return new Promise(resolve=>{release=resolve;signal.addEventListener('abort',()=>{});});return Promise.resolve({configuration:config(),content:{}});}});
  preparation.request(config()); await tick(); assert.equal(calls,1);
  usable=false;preparation.pause();release({obsolete:true});await tick();assert.equal(preparation.packet(),null);
  preparation.resume();await tick();assert.equal(calls,1);
  usable=true;preparation.resume();await tick();assert.equal(calls,2);assert.equal(states.at(-1),'ready');
  preparation.stop();assert.equal(preparation.packet(),null);
});
test('error no anuncia preparación y no genera bucle de consultas', async () => {
  let calls=0;const states=[];
  const p=createReportPreparation({usable:()=>true,delay:0,report:s=>states.push(s),download:async()=>{calls++;throw Error('503');}});
  p.request(config());await tick();await tick();assert.equal(calls,1);assert.equal(states.at(-1),'error');assert.equal(p.packet(),null);p.stop();
});
test('un 400 muestra el motivo y conserva el paquete previo sin repetir al volver',async()=>{
  let calls=0,last;
  const p=createReportPreparation({usable:()=>true,delay:0,report:(state,detail)=>{last={state,detail};},download:async()=>{
    calls++;if(calls===1)return {configuration:config(),content:{}};
    throw Object.assign(Error('Texto de presentación no válido'),{status:400});
  }});
  p.request(config());await tick();const previous=p.packet();
  p.request(config());await tick();assert.equal(last.state,'error');assert.equal(last.detail,'Texto de presentación no válido');assert.equal(p.packet(),previous);
  p.resume();await tick();assert.equal(calls,2);p.stop();
});
test('cambios de presentación usan el paquete; cambios de corte, hipótesis o datos ausentes no', () => {
  const original=config(),packet={configuration:original};
  assert.equal(reportLocalCoverage(packet,{...original,title:'Otro título',comment:'Texto nuevo'}),true);
  assert.equal(reportLocalCoverage(packet,{...original,analysisId:'cut-2'}),false);
  assert.equal(reportLocalCoverage(packet,{...original,assumeIndependent:false}),false);
  assert.equal(reportLocalCoverage(packet,{...original,crossIds:['not-downloaded']}),false);
  assert.equal(reportLocalCoverage(packet,{...original,questions:[{...original.questions[0],representations:['text-content']}]}),false);
  assert.equal(reportLocalCoverage(packet,{...original,advanced:[{type:'scatter',questions:['x','y'],included:true}]}),false);
});
test('la confirmación sensible no se hereda y quitarla requiere otra preparación', () => {
  const c=config();c.questions[0]={id:'q1',representations:['text-content'],sensitiveAcknowledged:true};
  assert.equal(reportLocalCoverage({configuration:c},c),true);
  assert.equal(reportLocalCoverage({configuration:c},{...c,questions:[{...c.questions[0],sensitiveAcknowledged:false}]}),false);
});
test('reducir representaciones de textos descargados se permite sin red ni nueva confirmación',()=>{
  const prepared=config();prepared.questions[0]={id:'q1',representations:['table','columns','text-content','text-bars'],sensitiveAcknowledged:true};
  const requested={...prepared,questions:[{id:'q1',representations:['table','columns'],sensitiveAcknowledged:false}]};
  assert.equal(reportLocalCoverage({configuration:prepared},requested),true);
  requested.questions[0].representations.push('text-donut');assert.equal(reportLocalCoverage({configuration:prepared},requested),false);
});
