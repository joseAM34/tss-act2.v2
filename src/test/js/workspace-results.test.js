'use strict';
const test=require('node:test'),assert=require('node:assert/strict');
const {createResultsCoordinator,resultRepresentations}=require('../../main/resources/static/js/workspace-results.js');
const {textRepresentationAvailability}=require('../../main/resources/static/js/workspace-results.js');
const {numericDictionaryLabel,responseExportFilename,responseExportAction}=require('../../main/resources/static/js/workspace-results.js');
test('la descarga usa la acción del formulario salvo cuando el botón declara una ruta propia',()=>{
  const form={action:'/resultados/respuestas.csv'};
  const csvButton={formAction:'/resultados',getAttribute:()=>null};
  const excelButton={getAttribute:name=>name==='formaction'?'/resultados/respuestas.xlsx':null};
  assert.equal(responseExportAction(form,csvButton),form.action);
  assert.equal(responseExportAction(form,excelButton),'/resultados/respuestas.xlsx');
  assert.equal(responseExportAction(form,null),form.action);
});
test('identifica diccionarios cuantificables compartidos con nombre y revisión efectiva',()=>{
  assert.equal(numericDictionaryLabel({revision:3,definition:{shared_id:'g',shared_name:'Duración',shared_revision:7}}),'Normalización compartida «Duración» · revisión 7');
  assert.equal(numericDictionaryLabel({revision:3,definition:{}}),'Normalización privada · revisión 3');
});
test('descargas protegidas conservan el nombre del servidor sin rutas ni caracteres de control',()=>{
  assert.equal(responseExportFilename('attachment; filename="encuesta-respuestas.csv"',false),'encuesta-respuestas.csv');
  assert.equal(responseExportFilename("attachment; filename*=UTF-8''Encuesta%20de%20prueba.xlsx",true),'Encuesta de prueba.xlsx');
  assert.equal(responseExportFilename('attachment; filename="../privado.csv"',false),'.._privado.csv');
});
test('polígono y ojiva se habilitan solo con la distribución numérica preparada',()=>{
  const enabled=v=>resultRepresentations(v).filter(([id])=>['polygon','ogive'].includes(id)).map(([, ,active])=>active);
  assert.deepEqual(enabled({type:'radio'}),[false,false]);assert.deepEqual(enabled({numeric:{n:0},univariate:{intervals:[]}}),[false,false]);assert.deepEqual(enabled({numeric:{n:2},univariate:{intervals:[{count:2}]}}),[true,true]);
});
test('textos y coincidencias sensibles requieren confirmación incluso si hay menciones',()=>{
  const data={sensitive:true,sensitiveAcknowledged:false,groupable:true,dictionaryRevision:1,base:2,keywords:{distribution:[{count:2}]}};
  assert.deepEqual(textRepresentationAvailability(data),{texts:false,matches:false,'match-chart':false,'match-pie':false,'match-donut':false});
  assert.deepEqual(textRepresentationAvailability({...data,sensitiveAcknowledged:true}),{texts:true,matches:true,'match-chart':true,'match-pie':true,'match-donut':true});
});
test('coincidencias y gráficas usan menciones del diccionario guardado, no respuestas completas repetidas',()=>{
  const unique={groupable:true,dictionaryRevision:1,base:2,distribution:[{count:1},{count:1}],keywords:{distribution:[{count:0}]}};
  assert.deepEqual(textRepresentationAvailability(unique),{texts:true,matches:false,'match-chart':false,'match-pie':false,'match-donut':false});
  assert.equal(textRepresentationAvailability({...unique,distribution:[{count:2}]}).matches,false);
  assert.deepEqual(textRepresentationAvailability({...unique,keywords:{distribution:[{count:1}]}}),{texts:true,matches:true,'match-chart':true,'match-pie':true,'match-donut':true});
  assert.equal(textRepresentationAvailability({...unique,groupable:false,keywords:{distribution:[{count:1}]}})['match-pie'],false);
  assert.equal(textRepresentationAvailability({...unique,groupable:false}).matches,false);
  assert.equal(textRepresentationAvailability(null).texts,false);
  assert.equal(textRepresentationAvailability({...unique,dictionaryRevision:0,distribution:[{count:2}]}).matches,false);
});
test('una consulta anterior no puede reemplazar una actualización manual más reciente',()=>{const c=createResultsCoordinator(),old=c.start(),latest=c.start();assert.equal(c.current(old),false);assert.equal(c.current(latest),true);c.invalidate();assert.equal(c.current(latest),false);});
test('las representaciones dependen de la escala y los datos preparados, no fabrican compatibilidad',()=>{const multiple=resultRepresentations({type:'checkbox'}),single=resultRepresentations({type:'select'}),numeric=resultRepresentations({type:'number',numeric:{n:3},advanced:{histogram:{},box:{},time:{}}});assert.equal(multiple.find(([id])=>id==='pie')[2],false);assert.equal(single.find(([id])=>id==='pie')[2],true);assert.equal(numeric.find(([id])=>id==='pie')[2],false);assert.equal(numeric.find(([id])=>id==='histogram')[2],true);assert.equal(multiple.find(([id])=>id==='histogram')[2],false);});

test('Coincidencias admite cantidades convertidas y conserva el bloqueo sensible',()=>{
 const data={base:3,numericVariable:{numeric:{n:2}}};
 assert.equal(textRepresentationAvailability(data).matches,true);
 assert.equal(textRepresentationAvailability(data)['match-pie'],false);
 assert.equal(textRepresentationAvailability({...data,sensitive:true}).matches,false);
});
