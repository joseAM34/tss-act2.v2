'use strict';
// Ejecutar antes: .\mvnw.cmd "-Dtest=OfflineStatisticsContractTest" test
const fs=require('node:fs'),assert=require('node:assert/strict');
const {contingency,equivalent,describe}=require('../src/main/resources/static/js/offline-statistics.js');
const cases=JSON.parse(fs.readFileSync('.codex-tmp/offline-statistics-contract.json','utf8'));
let maximum=0;
for(const reference of cases){
  const actual=contingency(reference.counts,reference.independent,false,.05,reference.exploratory);
  assert(equivalent(actual,reference.expected),'Discrepancia con backend: '+JSON.stringify(reference.counts));
  const detail=describe(actual);
  assert.equal(detail.executed,reference.comparison.executed);
  if(detail.executed)assert(Math.abs(detail.critical-reference.comparison.critical)<1e-9,'Valor crítico');
  assert.equal(detail.calculated_cells,reference.details.calculated_cells);
  for(let i=0;i<detail.cells.length;i++)for(const key of ['expected','difference','contribution','pearson_residual']){
    const a=detail.cells[i][key],b=reference.details.cells[i][key];
    assert(a==null||b==null?a===b:Math.abs(a-b)<=1e-10+1e-8*Math.abs(b),key);
  }
  for(const key of ['expected','row_percentages','column_percentages','total_percentages']){
    for(let i=0;i<actual[key].length;i++)for(let j=0;j<actual[key][i].length;j++){
      const a=actual[key][i][j],b=reference.expected[key][i][j];
      assert(a==null||b==null?a===b:Math.abs(a-b)<=1e-10+1e-8*Math.abs(b),key);
    }
  }
  if(actual.p!=null)maximum=Math.max(maximum,Math.abs(actual.p-reference.expected.p));
}
console.log(cases.length+' casos concordantes con backend; máxima diferencia absoluta de p: '+maximum);
