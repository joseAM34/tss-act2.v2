'use strict';
const test=require('node:test'),assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs'),path=require('node:path');
const statistics=require('../../main/resources/static/js/offline-statistics.js'),names=require('../../main/resources/static/js/variable-names.js');
const file=path.join(__dirname,'../../main/resources/static/js/report-offline.js');
const hired='¿La organización ha contratado Ingenieros en los últimos 5 años?';
// Documento mínimo: solo guarda el árbol y su texto, suficiente para revisar lo que se escribe.
class Node{
  constructor(tag){this.tag=tag;this.children=[];this.dataset={};this.attributes={};this.textContent='';this.className='';}
  append(...items){for(const item of items){if(item.parent)item.parent.children=item.parent.children.filter(c=>c!==item);item.parent=this;this.children.push(item);}}
  querySelector(selector){for(const c of this.children){const found=c.className.split(' ').includes(selector.slice(1))?c:c.querySelector(selector);if(found)return found;}return null;}
  setAttribute(name,value){this.attributes[name]=value;}
  get outerHTML(){return [this.textContent,this.attributes['aria-label'],...this.children.map(c=>c.outerHTML)].filter(Boolean).join('\n');}
}
function crossHTML(variableNames,saved){
  const document={currentScript:{src:'http://localhost/js/report-offline.js'},createElement:tag=>new Node(tag)};
  const window={},context=vm.createContext({window,document,URL,OfflineStatistics:statistics,VariableNames:variableNames});
  vm.runInContext(fs.readFileSync(file,'utf8'),context,{filename:file});
  return window.ReportOffline.crossHTML(saved);
}
const saved=counts=>({id:'local-1',source_hash:'abc',report_graphs:['heat'],localPair:{assumeIndependent:true},result:{
  row_label:hired,column_label:'Otra pregunta',row_options:[{label:'Sí'},{label:'No'}],column_options:[{label:'A'},{label:'B'}],
  table:statistics.contingency(counts,true,false,.05),total_submissions:60,excluded_pairs:0,origin:'TODOS',instrument_version:'v1'}});
test('una comparación creada con los datos descargados se dibuja completa y con nombres cortos',()=>{
  names.use({[hired]:'Contratación reciente'});
  for(const counts of [[[20,10],[10,20]],[[1,4],[4,1]],[[0,0],[0,0]]]){
    const html=crossHTML(names,saved(counts));
    assert.match(html,/^Contratación reciente × Otra pregunta$/m);
    assert.match(html,/Variables: Contratación reciente × Otra pregunta/);
    assert.match(html,/Tabla de contingencia: Contratación reciente por Otra pregunta/);
  }
});
test('sin la lista de nombres cortos la comparación conserva la pregunta completa',()=>{
  const html=crossHTML(undefined,saved([[20,10],[10,20]]));
  assert(html.includes('Variables: '+hired+' × Otra pregunta'));
});
