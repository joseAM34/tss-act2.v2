'use strict';
// Nombres cortos de las preguntas oficiales; el servidor los entrega en la página. Solo cambian lo que se muestra.
((scope)=>{
  const key=label=>String(label??'').replace(/\s+/g,' ').trim();
  const letters=text=>key(text).replace(/[^\p{L}\p{N}]+/gu,' ').trim().toLowerCase();
  let names;
  function known(){
    if(!names){
      const source=typeof document==='undefined'?null:document.getElementById('variable-names');
      names=new Map(Object.entries(source?JSON.parse(source.value):{}));
    }
    return names;
  }
  const of=label=>known().get(key(label))??label;
  const differs=(title,label)=>letters(title)!==letters(label);
  const lines=labels=>[...new Set(labels.filter(label=>label!=null&&differs(of(label),label)).map(label=>of(label)+': '+key(label)))];
  const item=value=>({...value,label:of(value.label)});
  function named(chart){
    const copy={...chart};
    for(const axis of ['x_label','y_label'])if(chart[axis]!=null)copy[axis]=of(chart[axis]);
    for(const group of ['criteria','dimensions'])if(chart[group])copy[group]=chart[group].map(item);
    if(chart.numeric)copy.numeric=item(chart.numeric);
    // El rótulo de una capa empieza cada parte con la pregunta: «pregunta: respuesta · pregunta: respuesta».
    if(chart.layers)copy.layers=chart.layers.map(layer=>({...layer,label:(chart.dimensions||[]).slice(2)
      .reduce((text,field)=>text.replaceAll(field.label+': ',of(field.label)+': '),layer.label||'')}));
    if(chart.strata)copy.strata=chart.strata.map(stratum=>({...stratum,result:stratum.result&&named(stratum.result)}));
    return copy;
  }
  // Letras X, Y, Z, W de una tabulación delante de cada pregunta, en tablas y gráficos. Se quitan de la copia para no repetirlas si se vuelve a pasar.
  function lettered(chart,letters){
    if(!letters)return chart;
    const mark=(field,index)=>({...field,label:letters[index]+' · '+field.label}),dimensions=chart.dimensions||[];
    const shared=chart.numeric?dimensions.findIndex(field=>field.id===chart.numeric.id+'#eje-promedio'):-1;
    return {...chart,letters:undefined,dimensions:dimensions.map(mark),
      numeric:chart.numeric&&mark(chart.numeric,shared<0?dimensions.length:shared),
      layers:(chart.layers||[]).map(layer=>({...layer,label:dimensions.slice(2)
        .reduce((text,field,index)=>text.replace(field.label+': ',letters[index+2]+' · '+field.label+': '),layer.label||'')})),
      strata:(chart.strata||[]).map(stratum=>({...stratum,result:stratum.result&&lettered(stratum.result,letters)}))};
  }
  /** Copia de una dispersión, radar o tabulación con nombres cortos y, aparte, las preguntas completas. */
  const chart=value=>({...lettered(named(value),value.letters),question_lines:lines([value.x_label,value.y_label,
    ...[...(value.criteria||[]),...(value.dimensions||[]),...(value.numeric?[value.numeric]:[])].map(field=>field.label)])});
  const api={of,differs,lines,chart,use:entries=>{names=new Map(Object.entries(entries));}};
  if(typeof module!=='undefined')module.exports=api;
  scope.VariableNames=api;
})(typeof self!=='undefined'?self:globalThis);
