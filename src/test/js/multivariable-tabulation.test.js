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
test('las barras apiladas conservan cada frecuencia y ponen la cifra solo donde cabe',()=>{
  const result=engine.calculate(source,['x','y']),grouped=charts.advanced(result),stacked=charts.advanced(result,'stacked');
  assert(grouped.series.every(s=>s.stack===undefined));assert(stacked.series.every(s=>s.stack==='envios'));
  const plain=value=>typeof value==='object'?value.value:value;
  assert.deepEqual(stacked.series.map(s=>s.data.map(plain)),grouped.series.map(s=>s.data.map(plain)));
  const label=stacked.series[0].label.formatter;assert.equal(label({value:1}),'1');assert.equal(label({value:0}),'');
});
test('la dispersión dibuja un punto por envío, sin tapar los iguales, y la media que calculó el servidor',()=>{
  const names=['Datos','Redes','Robótica'].map((label,i)=>({value:String(i),label})),funding=['Beca','Propios'].map((label,i)=>({value:String(i),label}));
  const chart={type:'tabulation',numeric:{label:'Antigüedad',unit:'años'},dimensions:[{label:'Área',options:names},{label:'Financiamiento',options:funding}],
    points:{points:[{codes:[0,0],value:3,n:2},{codes:[0,1],value:3,n:1},{codes:[0,1],value:7.5,n:1},{codes:[1,1],value:2,n:1}],
      means:[[{n:4,mean:4.125},{n:1,mean:2},{n:0,mean:null}],[{n:2,mean:3},{n:3,mean:4.17}]]}};
  const option=charts.advanced(chart,'points',640),[grants,own,mean]=option.series;
  assert.deepEqual(option.series.map(s=>s.name),['Beca','Propios','Promedio de cada categoría']);
  assert.deepEqual([grants.data.length,own.data.length],[2,3]);
  const same=[...grants.data,...own.data].filter(p=>p.category===0&&p.value[1]===3).map(p=>p.value[0]);
  assert.equal(new Set(same).size,3);assert(same.every(x=>Math.abs(x)<.5));
  assert.deepEqual(mean.data.map(p=>[p.value,p.n]),[[[0,4.125],4],[[1,2],1]]);
  assert.deepEqual(option.xAxis[0].data,['Datos','Redes','Robótica']);
  assert.deepEqual([0,2].map(i=>option.xAxis[0].axisLabel.formatter(option.xAxis[0].data[i],i)),['Datos\nPromedio: 4,13','Robótica\nSin envíos']);
  assert.equal(option.tooltip.formatter({seriesName:'Propios',data:own.data.find(p=>p.value[1]===7.5)}),'Datos\nPropios\n7,5 años');
  assert.equal(option.tooltip.formatter({seriesName:'Promedio',data:mean.data[0]}),'Datos\nPromedio (4 envíos)\n4,13 años');
  const crowded=charts.advanced({...chart,points:{...chart.points,points:[{codes:[0,0],value:3,n:500}]}},'points',640);
  assert(crowded.series[0].data.every(p=>Math.abs(p.value[0])<.5));
});
test('el color de los puntos es el mismo que en las barras y pasa a la otra dimensión si no caben ocho',()=>{
  const options=n=>Array.from({length:n},(_,i)=>({value:String(i),label:'Opción '+i})),dimensions=[{label:'x',options:options(2)},{label:'m',options:options(9)}];
  const points={points:[{codes:[1,8],value:4,n:1}],means:[[{n:0,mean:null},{n:1,mean:4}],Array.from({length:9},(_,i)=>i===8?{n:1,mean:4}:{n:0,mean:null})]};
  const swapped=charts.advanced({type:'tabulation',numeric:{label:'z',unit:'años'},dimensions,points},'points');
  assert.equal(swapped.title.text,'Color: x');assert.equal(swapped.xAxis[0].data.length,9);
  assert.deepEqual([swapped.series[0].name,swapped.series[0].itemStyle.color,swapped.series[0].data[0].category],['Opción 1',charts.palette[1],8]);
  const single=charts.advanced({type:'tabulation',numeric:{label:'z',unit:'años'},dimensions:[dimensions[1]],points:{points:[{codes:[8],value:4,n:1}],means:[points.means[1]]}},'points');
  assert.equal(single.title.text,'');assert.equal(single.series[0].name,'Envíos');
  assert.equal(new Set(charts.pointSymbols.slice(3)).size,5);assert.equal(charts.pointSymbols.length,charts.palette.length);
});
test('un valor de Z y de W trae solo sus combinaciones, y entre todos no falta ni sobra ninguna',()=>{
  const four={...engine.calculate(source,['x','y','layer','cohort']),letters:['X','Y','Z','W']},seen=[];
  for(let z=0;z<2;z++)for(let w=0;w<2;w++){
    const part=engine.slice(four,z,w),options=['A','B'];
    assert.deepEqual(part.dimensions.map(f=>f.id),['x','y']);
    assert.deepEqual(part.cells.map(c=>c.codes),[['A','A'],['A','B'],['B','A'],['B','B']]);
    assert.equal(part.layers.length,1);assert.equal(part.layers[0].label,'layer: '+options[z]+' · cohort: '+options[w]);
    assert.deepEqual(part.layers[0].matrix.flatMap(row=>row.counts),part.cells.map(c=>c.frequency));
    assert.equal(part.eligible_submissions,3);
    part.cells.forEach(c=>{const same=four.cells.find(o=>o.codes.join()===[...c.codes,options[z],options[w]].join());assert.equal(c.submission_percentage,same.submission_percentage);seen.push(c.frequency);});
  }
  assert.equal(seen.length,16);assert.equal(seen.reduce((n,f)=>n+f,0),4);
});
test('al recorrer Z se conservan los promedios, la letra de la cantidad y los envíos separados por origen',()=>{
  const mixed={...source,totals:true,origins:['REAL','SINTETICO','REAL']},three={...engine.calculate(mixed,['x','y','layer','z']),letters:['X','Y','Z','W']},part=engine.slice(three,1);
  assert.deepEqual(part.cells.map(c=>c.mean),[null,10,null,null]);assert.deepEqual(part.letters,['X','Y','W']);
  assert.deepEqual(part.strata.map(s=>[s.origin,s.result.cells.map(c=>c.frequency)]),[['REAL',[0,0,0,0]],['SINTETICO',[0,1,0,0]]]);
  const shared={...three,numeric:{...three.numeric,id:'q'},dimensions:three.dimensions.map((f,i)=>i===2?{...f,id:'q#eje-promedio'}:f),letters:['X','Y','Z']};
  assert.deepEqual(engine.slice(shared,0).letters,['X','Y','Z']);
});
test('la escala común solo se aplica si llega con los datos',()=>{
  const result=engine.calculate(source,['x','y','layer','z']),axis=max=>({interval:1,min:0,max}),part={...engine.slice(result,0),scale:{frequency:axis(4),stacked:axis(7),mean:axis(12)}};
  assert.deepEqual(['frequency','stacked','mean'].map(metric=>charts.advanced(part,metric).yAxis.max),[4,7,12]);
  assert.deepEqual(['frequency','stacked','mean'].map(metric=>charts.advanced(result,metric).yAxis.max),[undefined,undefined,undefined]);
});
