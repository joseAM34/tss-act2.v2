'use strict';
const test=require('node:test'),assert=require('node:assert/strict'),engine=require('../../main/resources/static/js/multivariable-tabulation.js'),charts=require('../../main/resources/static/js/report-charts.js');
const cat=(id,multiple=false)=>({id,label:id,numeric:false,multiple,options:[{value:'A',label:'A'},{value:'B',label:'B'}]});
const source={protocol:'TABULACION_MULTIVARIABLE_V1',dictionary:[cat('x',true),cat('y'),cat('layer'),cat('cohort'),{id:'z',label:'Antigüedad',unit:'años',numeric:true}],rows:[[['CON_VALOR',['A','B','A']],['CON_VALOR','A'],['CON_VALOR','A'],['CON_VALOR','A'],['CON_VALOR',0]],[['CON_VALOR',['A']],['CON_VALOR','B'],['CON_VALOR','B'],['CON_VALOR','B'],['CON_VALOR',10]],[['CON_VALOR',['B']],['CON_VALOR','B'],['CON_VALOR','A'],['CON_VALOR','A'],['NO_APLICA',null]]]};
test('cuatro categorías conservan 16 combinaciones y cuatro capas sin duplicar selecciones',()=>{const r=engine.calculate(source,['x','y','layer','cohort']);assert.equal(r.cells.length,16);assert.equal(r.layers.length,4);assert.equal(r.assignments,4);assert.equal(r.cells.reduce((n,c)=>n+c.frequency,0),4);assert.equal(r.eligible_submissions,3);});
test('la numérica cuenta dentro de cuatro y conserva cero frente a media ausente',()=>{assert.throws(()=>engine.calculate(source,['x','y','layer','cohort','z']),/cuatro/);const r=engine.calculate(source,['x','y','z']);assert.equal(r.mean,5);assert.equal(r.numeric_n,2);assert.equal(r.numeric_excluded,1);assert.deepEqual(r.cells.map(c=>c.mean),[0,10,0,null]);const frequencies=charts.advanced(r),means=charts.advanced(r,'mean');assert.deepEqual(frequencies.series.map(s=>[s.name,s.data]),[['A',[1,1]],['B',[1,1]]]);assert.equal(frequencies.title.text,'Color: y');assert.deepEqual(means.series.map(s=>s.data),[[['A',0,1],['B',0,1]],[['A',10,1],['B',null,0]]]);assert(means.series.every(s=>s.type==='scatter'));});
test('las barras tienen un color por grupo y conservan cada frecuencia de la tabla, con dos o más categorías',()=>{
  const four=engine.calculate(source,['x','y','layer','cohort']),chart=charts.advanced(four);
  assert.deepEqual(chart.series.map(s=>s.name),['A','B']);
  assert.deepEqual(chart.xAxis.data,['A / A / A','A / A / B','A / B / A','A / B / B','B / A / A','B / A / B','B / B / A','B / B / B']);
  four.cells.forEach(cell=>{const [x,y,layer,cohort]=cell.codes;assert.equal(chart.series.find(s=>s.name===y).data[chart.xAxis.data.indexOf([x,layer,cohort].join(' / '))],cell.frequency);});
  const many={...cat('m'),options:Array.from({length:9},(_,i)=>({value:String(i),label:'Opción '+i}))},wide={...source,dictionary:[cat('x'),many],rows:[[['CON_VALOR','A'],['CON_VALOR','3']],[['CON_VALOR','B'],['CON_VALOR','3']]]};
  const swapped=charts.advanced(engine.calculate(wide,['x','m']));
  assert.equal(swapped.title.text,'Color: x');assert.equal(swapped.xAxis.data.length,9);assert.deepEqual(swapped.series.map(s=>s.data[3]),[1,1]);
  const tooMany=charts.advanced(engine.calculate({...wide,dictionary:[{...many,id:'x'},many],rows:[]},['x','m']));
  assert.equal(tooMany.series.length,1);assert.equal(tooMany.series[0].data.length,81);
  assert.equal(charts.advanced(engine.calculate(source,['y','z'])).series.length,1);
});
test('las barras por grupo se deslizan si no caben y la leyenda usa las filas que necesita',()=>{
  const four=engine.calculate(source,['x','y','layer','cohort']);
  assert.equal(charts.advanced(four).dataZoom,undefined);assert.equal(charts.advanced(four,'frequency',300).dataZoom.length,1);
  const names=['Grande (100 funcionarios o más)','Mediana (entre 31 a 99 funcionarios)','Pequeña (entre 11 a 30 funcionarios)'];
  assert.deepEqual([charts.groupLegend(['Hombre','Mujer'],640,20).bottom,charts.groupLegend(names,640,20).bottom,charts.groupLegend(names,330,20).bottom],[44,68,92]);
  const many=charts.groupLegend(Array.from({length:8},(_,i)=>i+' '+'x'.repeat(50)),330,20).option;
  assert.equal(many.type,'scroll');assert.equal(many.formatter('x'.repeat(50)).length,40);
});
test('los porcentajes de envíos múltiples y de menciones declaran bases distintas',()=>{const r=engine.calculate(source,['x','y']);assert(Math.abs(r.cells.reduce((n,c)=>n+c.mention_percentage,0)-100)<1e-10);assert(r.cells.reduce((n,c)=>n+c.submission_percentage,0)>100);assert.equal(r.assignments,4);assert.equal(r.total_submissions,3);});
test('cero envíos conserva ceros y porcentajes ausentes; no transforma faltantes en categorías',()=>{const r=engine.calculate({...source,rows:[]},['x','z']);assert(r.cells.every(c=>c.frequency===0&&c.mean===null&&c.submission_percentage===null));const missing=engine.calculate({...source,rows:[[[null,null],['NO_APLICA',null]]]},['x','y']);assert.equal(missing.excluded_submissions,1);assert.deepEqual(missing.exclusions,{'x:ESTADO_NO_REGISTRADO':1,'y:NO_APLICA':1});});
test('categorías fuera del corte se rechazan y 2500 es un límite previo al cálculo',()=>{assert.throws(()=>engine.calculate({...source,rows:[[['CON_VALOR','FOREIGN'],['CON_VALOR','A']]]},['x','y']),/ajena/);const opts=Array.from({length:51},(_,i)=>({value:String(i),label:String(i)}));assert.throws(()=>engine.plan({...source,dictionary:[{...cat('x'),options:opts},{...cat('y'),options:opts}]},['x','y']),/2500/);});
