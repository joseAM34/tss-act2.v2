'use strict';
importScripts('offline-statistics.js');
let source;
self.onmessage=event=>{
  const {id,operation,payload}=event.data;
  try{
    if(operation==='source'){source=payload;self.postMessage({id,result:true});return;}
    if(!source)throw Error('Descarga primero los datos de cálculo.');
    const result=operation==='compatibility'?OfflineStatistics.compatibility(source,payload):OfflineStatistics.calculate(source,payload);
    self.postMessage({id,result});
  }catch(error){self.postMessage({id,error:error.message});}
};
self.postMessage({ready:true});
