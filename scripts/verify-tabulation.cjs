'use strict';
const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm'),crypto=require('node:crypto');
const engine=require('../src/main/resources/static/js/multivariable-tabulation.js');
const cases=JSON.parse(fs.readFileSync('.codex-tmp/tabulation-contract.json','utf8'));
const ordered=v=>Array.isArray(v)?v.map(ordered):v&&typeof v==='object'?Object.fromEntries(Object.keys(v).sort().map(k=>[k,ordered(v[k])])):v;
for(const c of cases){const result=engine.calculate(c.source,c.ids);assert(engine.equivalent(result,c.expected));assert.deepEqual(result,c.expected);if(c.source.hash){const {hash,...body}=c.source;assert.equal(crypto.createHash('sha256').update(JSON.stringify(ordered(body))).digest('hex'),hash);}}
const c=cases[0];assert.throws(()=>engine.calculate(c.source,['area','area']));assert.throws(()=>engine.calculate(c.source,['years','area']));
const remote=structuredClone(c.expected);remote.cells[0].frequency++;assert(!engine.equivalent(c.expected,remote));
// Execute the actual worker protocol in an isolated context, including its imports.
const messages=[],sandbox={postMessage:message=>messages.push(message)};sandbox.self=sandbox;vm.createContext(sandbox);sandbox.importScripts=(...files)=>files.forEach(file=>vm.runInContext(fs.readFileSync('src/main/resources/static/js/'+file,'utf8'),sandbox));vm.runInContext(fs.readFileSync('src/main/resources/static/js/offline-statistics-worker.js','utf8'),sandbox);
sandbox.onmessage({data:{id:1,operation:'tabulationSource',payload:c.source}});sandbox.onmessage({data:{id:2,operation:'tabulate',payload:c.ids}});assert(engine.equivalent(c.expected,messages.at(-1).result));
console.log('Tabulación: '+cases.length+' contratos Java/JavaScript, límites, detección de diferencias y protocolo del worker correctos.');
