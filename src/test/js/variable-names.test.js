'use strict';
const test=require('node:test'),assert=require('node:assert/strict');
const names=require('../../main/resources/static/js/variable-names.js'),charts=require('../../main/resources/static/js/report-charts.js');
const hired='¿La organización ha contratado Ingenieros en los últimos 5 años?',level='¿Qué nivel demanda su organización?';
names.use({[hired]:'Contratación reciente',[level]:'Nivel demandado','Género:':'Género'});
test('una pregunta conocida muestra su nombre corto y una desconocida conserva su texto',()=>{
  assert.equal(names.of(hired.replace(' ha ','\n ha  ')),'Contratación reciente');
  assert.equal(names.of('Otra pregunta'),'Otra pregunta');
  assert.equal(names.differs('Género','Género:'),false);
  assert.deepEqual(names.lines([hired,'Género:','Otra pregunta',hired]),['Contratación reciente: '+hired]);
});
test('los gráficos usan los nombres cortos sin modificar los datos recibidos',()=>{
  const table={type:'tabulation',dimensions:[{id:'a',label:'Otra pregunta',options:[]},{id:'b',label:hired,options:[]},{id:'c',label:level,options:[]}],
    layers:[{label:level+': Licenciatura'}],strata:[]};
  const before=JSON.stringify(table),named=names.chart(table);
  assert.equal(JSON.stringify(table),before);
  assert.deepEqual(named.dimensions.map(d=>d.label),['Otra pregunta','Contratación reciente','Nivel demandado']);
  assert.equal(named.layers[0].label,'Nivel demandado: Licenciatura');
  assert.deepEqual(named.question_lines,['Contratación reciente: '+hired,'Nivel demandado: '+level]);
  const radar=charts.advanced({type:'radar',criteria:[{label:hired,percentage:50},{label:'Otra pregunta',percentage:20}]});
  assert.deepEqual(radar.radar.indicator.map(i=>i.name),['Contratación reciente','Otra pregunta']);
});
