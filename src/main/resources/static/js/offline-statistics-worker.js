'use strict';
importScripts('offline-statistics.js','multivariable-tabulation.js');
let source,tabulationSource;
self.onmessage=event=>{
  const {id,operation,payload}=event.data;
  try{
    if(operation==='source'){source=payload;self.postMessage({id,result:true});return;}
    if(operation==='tabulationSource'){tabulationSource=payload;self.postMessage({id,result:true});return;}
    if(operation==='tabulate'){self.postMessage({id,result:MultivariableTabulation.calculate(tabulationSource,payload)});return;}
    if(!source)throw Error('Descarga primero los datos de cálculo.');
    const result=operation==='compatibility'?OfflineStatistics.compatibility(source,payload):OfflineStatistics.calculate(source,payload);
    self.postMessage({id,result});
  }catch(error){self.postMessage({id,error:error.message});}
};
self.postMessage({ready:true});
