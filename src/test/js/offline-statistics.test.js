const test=require('node:test'),assert=require('node:assert/strict');
const {contingency,calculate,compatibility,equivalent,criticalValue,describe}=require('../../main/resources/static/js/offline-statistics.js');
test('detalle de un cruce sintético incluye crítico, aportes y residuos sin alterar cifras',()=>{
  const t=contingency([[70,18,7,11],[15,5,3,9]],true,false,.05,true),before=JSON.stringify(t),d=describe(t);
  assert.equal(t.status,'EXPLORATORIO');assert.equal(t.df,3);assert.equal(t.below_five_count,2);
  assert(t.chi_square>0);assert(t.p>0&&t.p<1);
  assert(Math.abs(d.critical-7.814727903251)<1e-10);assert(d.cells[0].pearson_residual>0);
  assert.equal(d.cells.length,8);assert(Math.abs(d.diagnostic_sum-t.chi_square)<1e-12);assert.equal(JSON.stringify(t),before);
});
test('el crítico usa alpha registrado y no se inventa cuando la prueba está suspendida',()=>{
  assert(Math.abs(criticalValue(1,.05)-3.841458820694)<1e-10);
  assert(Math.abs(criticalValue(1,.01)-6.634896601021)<1e-10);
  const blocked=describe(contingency([[80,0,0],[20,0,0]],true,false,.05,true));
  assert.equal(blocked.executed,false);assert.equal(blocked.critical,null);assert.equal(blocked.uncalculated_cells,4);
  assert.equal(describe(contingency([[0,0],[0,0]],true)).diagnostic_sum,null);
  assert.throws(()=>criticalValue(0,.05));assert.throws(()=>criticalValue(1,1));
});
test('Pearson coincide con referencia backend y conserva denominadores',()=>{
  const t=contingency([[20,10],[10,20]],true,false,.05);
  assert(Math.abs(t.chi_square-6.666666666666667)<1e-12);assert(Math.abs(t.p-.009823274507519235)<1e-14);
  assert(Math.abs(t.cramers_v-1/3)<1e-12);assert.equal(t.reject_h0,true);assert.equal(t.expected[0][0],15);assert.equal(t.row_percentages[0][0],200/3);
});
test('ausencia, variación, independencia, esperadas y ceros estructurales suspenden la prueba',()=>{
  for(const [counts,independent,structural,status] of [
    [[[0,0],[0,0]],true,false,'SIN_DATOS'],[[[1,0],[0,0]],true,false,'SIN_VARIACION'],
    [[[20,10],[10,20]],false,false,'INDEPENDENCIA_NO_DOCUMENTADA'],[[[20,10],[10,20]],true,true,'ESTRUCTURA_INCOMPATIBLE'],
    [[[1,4],[4,1]],true,false,'FRECUENCIAS_INSUFICIENTES']]){
    const t=contingency(counts,independent,structural,.05);assert.equal(t.status,status);assert.equal(t.p,null);assert.equal(t.reject_h0,null);
  }
  const t=contingency([[1,4],[4,1]],true,false,.05,true);assert.equal(t.status,'EXPLORATORIO');assert(t.p>0);assert.equal(t.independence_documented,false);
});
test('categorías marginales vacías se retiran solo del contraste y cero no es ausencia',()=>{
  const t=contingency([[0,20,10],[0,10,20],[0,0,0]],true);
  assert.deepEqual(t.removed_rows,[2]);assert.deepEqual(t.removed_columns,[0]);assert.equal(t.column_percentages[0][0],null);assert.equal(t.row_percentages[0][0],0);
  assert(Math.abs(t.p-.009823274507519235)<1e-14);
});
const source=()=>({protocol:'CRUCES_LOCALES_V1',analysisId:'a',sourceHash:'frozen',totals:true,context:{origin:'NO_DECLARADO'},dictionary:[{id:'x',label:'Filas',options:[{value:'NO_SABE',label:'No sabe'},{value:'SI',label:'Sí'}]},{id:'y',label:'Columnas',options:[{value:'A',label:'A'},{value:'B',label:'B'}]}],rows:[[['CON_VALOR','NO_SABE'],['CON_VALOR','A']],[['CON_VALOR','SI'],['CON_VALOR','B']],[['NO_APLICA',null],['CON_VALOR','A']],[[null,null],['CON_VALOR','A']],[['SIN_RESPUESTA',null],['CON_VALOR','B']]]});
test('cruza categorías por envío, conserva No sabe, faltantes y preguntas no recolectadas',()=>{
  const c=calculate(source(),{analysisId:'a',row:'x',column:'y',representations:['table','heat'],assumeIndependent:true,exploratorySmallCounts:true});
  assert.deepEqual(c.result.table.observed,[[1,0],[0,1]]);assert.equal(c.result.total_submissions,5);assert.equal(c.result.excluded_pairs,3);
  assert.equal(c.result.pair_states.NO_RECOLECTADA_EN_VERSION,1);assert.equal(c.result.pair_states['NO_APLICA|CON_VALOR'],1);assert.deepEqual(c.report_graphs,['heat']);
  assert.equal(compatibility(source(),{analysisId:'a',row:'x',assumeIndependent:true,exploratorySmallCounts:true})[0].status,'EXPLORATORIO');
});
test('rechaza categoría fuera de diccionario, fuente ajena y discrepancias con backend',()=>{
  const s=source();s.rows[0][0][1]='inventada';assert.throws(()=>calculate(s,{analysisId:'a',row:'x',column:'y'}),/Categoría/);
  assert.throws(()=>calculate(source(),{analysisId:'otro',row:'x',column:'y'}),/incompatible/);
  const t=contingency([[20,10],[10,20]],true);assert(equivalent(t,{...t,p:t.p+1e-13}));assert(!equivalent(t,{...t,p:.8}));assert(!equivalent(t,{...t,status:'ERROR'}));
});
