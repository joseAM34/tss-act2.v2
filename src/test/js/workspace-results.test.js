'use strict';
const test=require('node:test'),assert=require('node:assert/strict');
const {createResultsCoordinator,resultRepresentations}=require('../../main/resources/static/js/workspace-results.js');
const {textRepresentationAvailability,opensReviewedThemes}=require('../../main/resources/static/js/workspace-results.js');
const {numericDictionaryLabel,responseExportFilename,responseExportAction}=require('../../main/resources/static/js/workspace-results.js');
const {associationMapOption,chiCurveOption,shuffleOption}=require('../../main/resources/static/js/results-consultation.js');
test('el mapa de asociaciones dibuja cada par en los dos sentidos, marca los que el barajado no atribuye a la casualidad y deja en gris los no calculados',()=>{
  const option=associationMapOption({questions:[{id:'a',label:'A'},{id:'b',label:'B'},{id:'c',label:'C'}],pairs:[
    {row:'a',column:'c',v:.8,n:40,reliable:false,note:'Poco fiable: pocos datos',p:.0005},
    {row:'a',column:'b',v:.2,n:8,reliable:true,note:'Datos suficientes',p:.412},
    {row:'b',column:'c',v:null,n:0,reliable:false,note:'Sin calcular'}]});
  const [series]=option.series;
  assert.deepEqual(series.data.map(cell=>cell.value),[[2,0,.8],[0,2,.8],[1,0,.2],[0,1,.2]]);
  assert.deepEqual(series.data.map(data=>series.label.formatter({data})),['✓','✓','','']);
  assert.deepEqual([option.visualMap.min,option.visualMap.max],[0,1]);
  assert.deepEqual(option.yAxis.data,['1 · A','2 · B','3 · C']);
  assert.match(option.tooltip.formatter({data:series.data[2]}),/1 · A\n×\n2 · B[^]*0,20\n8 envíos con ambas respuestas\nBarajado: p = 0,412 · puede ser casualidad\nChi-cuadrado: Datos suficientes/);
  assert.match(option.tooltip.formatter({data:series.data[0]}),/Barajado: p menor que 0,001 · no parece casualidad/);
});
test('la curva de chi-cuadrado pinta la zona desde el valor crítico y marca el calculado, o lo lleva al borde si no entra',()=>{
  const data={points:[[0,.5],[2,.18],[5.99,.02],[8,.01]],critical:5.99,statistic:7.5,alpha:.05,limit:14,peak:.5,beyond:false};
  const [curve,zone,critical,statistic]=chiCurveOption(data).series;
  assert.equal(curve.data.length,4);assert.deepEqual(zone.data,[[5.99,.02],[8,.01]]);
  assert.deepEqual([critical.name,critical.data],['χ² crítico = 5,99',[[5.99,0],[5.99,.5]]]);
  assert.deepEqual([statistic.name,statistic.data],['χ² calculado = 7,50',[[7.5,0],[7.5,.5]]]);
  const far=chiCurveOption({...data,statistic:120,beyond:true}).series[3];
  assert.equal(far.data[0][0],14);assert.match(far.name,/120,00 \(queda más a la derecha\)/);
});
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
test('solo los temas guardados para la pregunta se abren al entrar en Resultados',()=>{
  const data={dictionaryScope:'PRIVATE',groupable:true,dictionaryRevision:1,base:2,keywords:{distribution:[{count:2}]}};
  assert.equal(opensReviewedThemes(data),true);
  assert.equal(opensReviewedThemes({...data,dictionaryScope:'GLOBAL'}),false);
  assert.equal(opensReviewedThemes({...data,keywords:{distribution:[{count:0}]}}),false);
  assert.equal(opensReviewedThemes({...data,sensitive:true,sensitiveAcknowledged:true}),false);
  assert.equal(opensReviewedThemes({...data,numericVariable:{numeric:{n:2}}}),false);
  assert.equal(opensReviewedThemes(undefined),false);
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
test('el gráfico del barajado marca las mezclas que igualan o superan a la relación real',()=>{
  const data={bins:[5,10,4,1],limit:8,statistic:5,reached:3,beyond:false};
  const [all,over,real]=shuffleOption(data).series;
  assert.deepEqual(all.data,[[0,5],[2,5],[2,10],[4,10],[4,4],[5,4]]);
  assert.deepEqual(over.data,[[5,4],[6,4],[6,1],[8,1]]);
  assert.deepEqual(real.data,[[5,0],[5,10]]);assert.match(real.name,/χ² real = 5,00/);assert.match(over.name,/3$/);
  const [,none,far]=shuffleOption({...data,statistic:90,reached:0,beyond:true},'H').series;
  assert.deepEqual(none.data,[]);assert.equal(shuffleOption({...data,statistic:90,beyond:true}).series[0].data.length,8);assert.deepEqual(far.data[0],[8,0]);assert.match(far.name,/H real = 90,00 \(queda más a la derecha\)/);
});

test('las piezas del cruce que Relacionamiento reordena siguen en los fragmentos de los reportes',()=>{
  const read=name=>require('node:fs').readFileSync(require('node:path').join(__dirname,'../../main/resources/templates/fragments',name),'utf8');
  for(const [file,pieces] of [['report-results.html',['<p>Conteo;',"'Esperada: '",'cross-technical',"'Estados de pares: '",'Huella del cruce',"'Pertenencias a celdas: '"]],
    ['chi-square-details.html',['class="chi-square-details"','<caption>Matriz de frecuencias observadas','<caption>Tabla de frecuencias esperadas','class="chi-comparison"','class="chi-conclusion"']],
    ['statistical-help.html',['<strong>¿Se puede ejecutar chi-cuadrado?']]])
    for(const piece of pieces)assert.ok(read(file).includes(piece),file+' ya no tiene «'+piece+'»');
});
