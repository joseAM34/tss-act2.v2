'use strict';
((scope)=>{
  const protocol='TABULACION_MULTIVARIABLE_V1';
  const method='Cada envío cuenta una vez por combinación distinta. % envíos usa los envíos con todas las categorías válidas; puede sumar más de 100% con selección múltiple. % menciones usa el total de pertenencias a combinaciones. La media general usa envíos únicos con valor numérico válido, no medias de grupos. No sabe conserva su categoría. Sin inferencia ni chi-cuadrado multivariable.';
  function plan(source,ids){
    if(source?.protocol!==protocol)throw Error('Descarga primero los datos de tabulación.');
    if(!Array.isArray(ids)||ids.length<2||ids.length>4||new Set(ids).size!==ids.length)throw Error('Selecciona de dos a cuatro variables distintas en total.');
    const positions=ids.map(id=>source.dictionary.findIndex(f=>f.id===id));if(positions.includes(-1))throw Error('Variable no disponible para tabulación.');
    const fields=positions.map(i=>source.dictionary[i]),numericFields=fields.filter(f=>f.numeric),numeric=numericFields[0]||null;
    if(numericFields.length>1||numeric&&fields.at(-1)!==numeric)throw Error('Solo una magnitud numérica, al final.');
    const dimensions=fields.filter(f=>!f.numeric),combinations=dimensions.reduce((n,f)=>n*f.options.length,1);
    if(!dimensions.length||!combinations||combinations>2500)throw Error('La tabulación admite hasta 2500 combinaciones teóricas.');
    return {positions,fields,numeric,dimensions,combinations};
  }
  function product(values){return values.reduce((out,list)=>out.flatMap(prefix=>list.map(value=>[...prefix,value])),[[]]);}
  function calculate(source,ids){
    const p=plan(source,ids),allowedValues=p.dimensions.map(f=>new Set(f.options.map(o=>String(o.value)))),cells=product(p.dimensions.map(f=>f.options)).map(options=>({codes:options.map(o=>String(o.value)),labels:options.map(o=>o.label),frequency:0,numeric_n:0,sum:0})),lookup=new Map(cells.map(c=>[JSON.stringify(c.codes),c]));
    let eligible=0,assignments=0,numericN=0,numericSum=0;const exclusions={},numericExclusions={};
    const increment=(counts,key)=>counts[key]=(counts[key]||0)+1;
    for(const row of source.rows){
      let valid=true;const selections=p.dimensions.map((field,i)=>{
        const [state,raw]=row[p.positions[i]],allowed=allowedValues[i];
        const values=state==='CON_VALOR'?[...new Set((Array.isArray(raw)?raw:raw==null?[]:[raw]).map(String))]:[];
        if(values.some(v=>!allowed.has(v)))throw Error('Categoría ajena al diccionario congelado.');
        if(!values.length){valid=false;increment(exclusions,field.id+':'+(state==='CON_VALOR'?'SIN_VALOR_VALIDO':state??(source.totals?'NO_RECOLECTADA_EN_VERSION':'ESTADO_NO_REGISTRADO')));}return values;
      });
      if(!valid)continue;eligible++;let number=null;
      if(p.numeric){const [state,raw]=row[p.positions.at(-1)],value=typeof raw==='number'?raw:source.numeric_encoding==='DECIMAL_STRING_V1'&&typeof raw==='string'&&/^[+-]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:[eE][+-]?[0-9]+)?$/.test(raw)?Number(raw):null;if(state==='CON_VALOR'&&typeof value==='number'&&Number.isFinite(value)){number=value;numericN++;numericSum+=value;}else increment(numericExclusions,state==='CON_VALOR'?'SIN_VALOR_NUMERICO_VALIDO':state??(source.totals?'NO_RECOLECTADA_EN_VERSION':'ESTADO_NO_REGISTRADO'));}
      for(const key of product(selections)){const cell=lookup.get(JSON.stringify(key));cell.frequency++;assignments++;if(number!==null){cell.numeric_n++;cell.sum+=number;}}
    }
    for(const cell of cells){cell.submission_percentage=eligible?cell.frequency*100/eligible:null;cell.mention_percentage=assignments?cell.frequency*100/assignments:null;cell.numeric_excluded=p.numeric?cell.frequency-cell.numeric_n:0;cell.mean=cell.numeric_n?cell.sum/cell.numeric_n:null;delete cell.sum;}
    const layers=[];if(p.dimensions.length>=2){const groups=new Map();for(const c of cells){const key=JSON.stringify(c.codes.slice(2));if(!groups.has(key))groups.set(key,[]);groups.get(key).push(c);}for(const [key,group] of groups){const labels=group[0].labels.slice(2);layers.push({label:labels.map((l,i)=>p.dimensions[i+2].label+': '+l).join(' · '),matrix:p.dimensions[0].options.map(o=>({label:o.label,counts:group.filter(c=>c.codes[0]===String(o.value)).map(c=>c.frequency)}))});}}
    const strata=source.totals&&source.origins?[...new Set(source.origins)].map(origin=>({origin,result:calculate({...source,origins:null,rows:source.rows.filter((_,i)=>source.origins[i]===origin)},ids)})):[];
    return {type:'tabulation',protocol,strata,totals:!!source.totals,context:source.context||{},dimensions:p.dimensions,numeric:p.numeric,cells,layers,theoretical_combinations:p.combinations,total_submissions:source.rows.length,eligible_submissions:eligible,excluded_submissions:source.rows.length-eligible,assignments,multiple:p.dimensions.some(f=>f.multiple),exclusions,numeric_exclusions:numericExclusions,numeric_n:numericN,numeric_excluded:p.numeric?eligible-numericN:0,mean:numericN?numericSum/numericN:null,available:eligible>0,method};
  }
  /** Las tablas X por Y de un solo valor de Z y de W, con las cifras que ya trae el resultado. Los porcentajes conservan su base: todos los envíos válidos. */
  function slice(a,z,w=0){
    const named=globalThis.VariableNames?.chart(a)??a,fields=a.dimensions,at=z*(fields[3]?.options.length||1)+w;
    const codes=[fields[2].options[z],fields[3]?.options[w]].filter(Boolean).map(option=>String(option.value));
    const cut=(data,labels)=>({...data,dimensions:data.dimensions.slice(0,2),layers:[{...data.layers[at],label:labels.layers[at].label}],
      cells:data.cells.filter(cell=>codes.every((code,i)=>String(cell.codes[i+2])===code)).map(cell=>({...cell,codes:cell.codes.slice(0,2),labels:cell.labels.slice(0,2)}))});
    // El promedio conserva su letra aunque sea de la misma pregunta que forma las capas.
    const shared=a.numeric?fields.findIndex(field=>field.id===a.numeric.id+'#eje-promedio'):-1;
    return {...cut(a,named),letters:a.letters&&[...a.letters.slice(0,2),a.letters[shared<0?fields.length:shared]],
      strata:(a.strata||[]).map((stratum,i)=>({...stratum,result:cut(stratum.result,named.strata[i].result)}))};
  }
  // All labels and administrator text use textContent, including offline projections.
  function html(a,index=0,doc=document,showOrigins=true){
    a=globalThis.VariableNames?.chart(a)??a;
    const section=doc.createElement('section');section.className='review-card';section.dataset.advancedId=a.id;
    const add=(tag,text,parent=section)=>{const el=doc.createElement(tag);el.textContent=text;parent.append(el);return el;},number=n=>n==null?'Sin base':Number.isInteger(n)?String(n):n.toFixed(4);
    add('h3',a.title);for(const line of a.question_lines||[])add('p',line).className='original-question';add('p',a.comment||'').className='report-prose';add('p',a.method);
    add('p',`Envíos totales: ${a.total_submissions} · Con categorías válidas: ${a.eligible_submissions} · Excluidos: ${a.excluded_submissions} · Menciones de combinaciones: ${a.assignments}`);
    if(a.numeric)add('p',`Media general de ${a.numeric.label}: ${number(a.mean)} ${a.numeric.unit||''} · Base numérica (envíos únicos): ${a.numeric_n} · Sin valor numérico: ${a.numeric_excluded}`);
    const details=add('details','');details.dataset.reportEquivalentTable='advanced';details.open=true;add('summary','Consultar tabla equivalente',details).hidden=true;
    const table=(caption,headers,rows,parent,combinations,axisColumns=[])=>{
      const scroll=add('div','',parent);scroll.className='table-scroll';
      const t=add('table','',scroll);add('caption',caption,t);
      if(combinations)t.dataset.tabulationCombinations='';
      const hr=add('tr','',add('thead','',t));headers.forEach(h=>add('th',h,hr).scope='col');
      const body=add('tbody','',t);
      rows.forEach((values,index)=>{
        const row=add('tr','',body);
        const combination=combinations?.[index];
        if(combination?.frequency===0)row.dataset.tabulationZero='';
        values.forEach((value,column)=>{
          const cell=add('td',value,row);
          const axis=axisColumns.indexOf(column);
          if(axis>=0)cell.dataset.tabulationAxis=String(combination.codes[axis]);
        });
      });
      if(combinations&&!combinations.some(cell=>cell.frequency>0)){
        const message=add('p','Ninguna combinación tiene envíos.',scroll);
        message.dataset.tabulationEmpty='';message.hidden=true;
      }
      return t;
    };
    const flat=(data,parent)=>{
      const dimensions=data.dimensions.map(field=>field.label);
      const grouped=data.numeric?data.dimensions.findIndex(field=>field.id===data.numeric.id+'#eje-promedio'):-1;
      const meanHeader=data.numeric?'Promedio ('+(data.numeric.unit||'unidad declarada')+')':null;
      const metrics=['Frecuencia de envíos','% envíos válidos','% menciones',...(data.numeric?['Base numérica','Sin valor numérico']:[])];
      if(grouped>=0)dimensions.splice(grouped+1,0,meanHeader);
      else if(meanHeader)metrics.push(meanHeader);
      const rows=data.cells.map(c=>{
        const labels=[...c.labels];
        if(grouped>=0)labels.splice(grouped+1,0,number(c.mean));
        return [...labels,String(c.frequency),number(c.submission_percentage),number(c.mention_percentage),
          ...(data.numeric?[String(c.numeric_n),String(c.numeric_excluded)]:[]),...(meanHeader&&grouped<0?[number(c.mean)]:[])];
      });
      const axisColumns=data.dimensions.map((_,index)=>grouped>=0&&index>grouped?index+1:index);
      table('Tabulación cruzada: frecuencias y resumen por combinación',[...dimensions,...metrics],rows,parent,data.cells,axisColumns);
      for(const layer of data.layers||[]){
        const hasMargins=layer.total!=null;
        const headings=[data.dimensions[0].label+' / '+data.dimensions[1].label,...data.dimensions[1].options.map(option=>option.label)];
        if(hasMargins)headings.push('Total de fila');
        const matrix=layer.matrix.map((row,index)=>[row.label,...row.counts,...(hasMargins?[layer.row_totals[index]]:[])]);
        const grid=table('Frecuencia observada'+(layer.label?' · '+layer.label:''),headings,matrix,parent);
        if(hasMargins){
          const total=add('tr','',add('tfoot','',grid));
          add('th','Total de columna',total).scope='row';
          for(const value of [...layer.column_totals,layer.total])add('td',value,total);
        }
      }
    };
    flat(a,details);
    for(const stratum of showOrigins?a.strata||[]:[]){
      const d=stratum.result,block=add('section','',details);
      add('h4','Resultados separados por origen: '+stratum.origin,block);
      add('p',`Envíos: ${d.total_submissions} · Con categorías válidas: ${d.eligible_submissions} · Excluidos: ${d.excluded_submissions} · Menciones: ${d.assignments}`,block);
      if(d.numeric)add('p',`Media general: ${number(d.mean)} ${d.numeric.unit||''} · Base numérica de envíos únicos: ${d.numeric_n} · Sin valor numérico: ${d.numeric_excluded}`,block);
      flat(d,block);
      for(const [state,n] of Object.entries(d.exclusions))add('p',state+': '+n,block);
      for(const [state,n] of Object.entries(d.numeric_exclusions))add('p','Magnitud · '+state+': '+n,block);
    }
    const diagnostic=add('details','');add('summary','Estados excluidos y bases',diagnostic);add('p','Un envío excluido puede figurar en más de un estado. Estos conteos no se suman para obtener excluidos.',diagnostic);for(const [key,value] of Object.entries(a.exclusions))add('p',key+': '+value,diagnostic);for(const [key,value] of Object.entries(a.numeric_exclusions))add('p','Magnitud · '+key+': '+value,diagnostic);
    if(a.available)for(const metric of a.numeric?['frequency','mean']:['frequency']){const chart=add('div','');chart.className='general-chart';chart.dataset.reportAdvanced=String(index);chart.dataset.tabulationMetric=metric;chart.setAttribute('role','img');chart.setAttribute('aria-label',a.title+' · '+(metric==='mean'?'Media numérica':'Frecuencia de envíos')+'; tabla equivalente disponible');}
    return section.outerHTML;
  }
  function updateCombinationView(holder,{nonzero,group}){
    holder.querySelectorAll('[data-tabulation-zero]').forEach(row=>{row.hidden=nonzero;});
    holder.querySelectorAll('[data-tabulation-empty]').forEach(message=>{message.hidden=!nonzero;});
    for(const table of holder.querySelectorAll('[data-tabulation-combinations]')){
      let previous=[],anchors=[];
      for(const row of table.tBodies[0].rows){
        const cells=[...row.querySelectorAll('[data-tabulation-axis]')];
        cells.forEach(cell=>{cell.hidden=false;cell.rowSpan=1;});
        if(!group||row.hidden)continue;
        const codes=cells.map(cell=>cell.dataset.tabulationAxis);
        let sameGroup=true;
        cells.forEach((cell,index)=>{
          sameGroup=sameGroup&&codes[index]===previous[index];
          if(sameGroup){anchors[index].rowSpan++;cell.hidden=true;}
          else anchors[index]=cell;
        });
        previous=codes;
      }
    }
  }
  function comparisonView(result,state,doc=document){
    const details=doc.createElement('details');details.className='combination-view-options';
    const append=(parent,tag,text)=>{const element=doc.createElement(tag);if(text!==undefined)element.textContent=text;parent.append(element);return element;};
    append(details,'summary','Opciones de vista');
    details.open=state.open;
    details.addEventListener('toggle',()=>{state.open=details.open;});
    for(const [key,title] of [['nonzero','Mostrar solo combinaciones con datos'],['group','Agrupar celdas repetidas']]){
      const label=append(details,'label'),check=append(label,'input');
      check.type='checkbox';check.checked=state[key];check.dataset.combinationView='';
      label.append(doc.createTextNode(' '+title));
      check.addEventListener('change',()=>{state[key]=check.checked;updateCombinationView(details,state);});
    }
    const scroll=append(details,'div');scroll.className='table-scroll';
    const table=append(scroll,'table');table.dataset.tabulationCombinations='';
    append(table,'caption','Frecuencias por combinación');
    const heading=append(append(table,'thead'),'tr');
    const short=label=>globalThis.VariableNames?.of(label)??label;
    for(const title of [short(result.row_label),short(result.column_label),'Frecuencia','% de fila','% de columna','% del total']){
      append(heading,'th',title).scope='col';
    }
    const body=append(table,'tbody');
    const percent=value=>value==null?'Sin base':new Intl.NumberFormat('es-BO',{maximumFractionDigits:2}).format(value)+' %';
    result.row_options.forEach((row,i)=>result.column_options.forEach((column,j)=>{
      const tr=append(body,'tr'),counts=result.table,frequency=counts.observed[i][j];
      if(frequency===0)tr.dataset.tabulationZero='';
      append(tr,'td',row.label).dataset.tabulationAxis=String(i);
      append(tr,'td',column.label).dataset.tabulationAxis=String(j);
      for(const value of [frequency,percent(counts.row_percentages[i][j]),percent(counts.column_percentages[i][j]),percent(counts.total_percentages[i][j])])append(tr,'td',value);
    }));
    if(result.table.n===0)append(scroll,'p','Ninguna combinación tiene envíos.').dataset.tabulationEmpty='';
    updateCombinationView(details,state);
    return details;
  }
  function packet(packet,results,config){
    if(!packet)return packet;const additions=(config.advanced||[]).filter(a=>a.type==='tabulation'&&a.included).map(a=>{const key=a.type+':'+a.questions.join('|'),result=results.get(key);return result?{...result,id:key,title:a.title,comment:a.comment}:null;}).filter(Boolean);
    if(!additions.length)return packet;
    const keys=new Set(additions.map(a=>a.id)),content={...packet.content,advanced_charts:[...(packet.content.advanced_charts||[]).filter(a=>!keys.has(a.id)),...additions]},holder=document.createElement('div');holder.innerHTML=packet.html;
    for(const section of holder.querySelectorAll('[data-advanced-id]'))if(keys.has(section.dataset.advancedId))section.remove();
    // Reindex existing chart markers when a previously prepared tabulation was replaced.
    for(const section of holder.querySelectorAll('[data-advanced-id]')){const i=content.advanced_charts.findIndex(a=>a.id===section.dataset.advancedId);section.querySelectorAll('[data-report-advanced]').forEach(el=>el.dataset.reportAdvanced=i);}
    const destination=holder.querySelector('[data-report-section="descriptives"]');if(!destination)return packet;
    additions.forEach(a=>{
      const wrapper=document.createElement('div');
      wrapper.innerHTML=html(a,content.advanced_charts.indexOf(a));
      const setting=config.advanced.find(item=>item.type+':'+item.questions.join('|')===a.id);
      updateCombinationView(wrapper,{nonzero:setting?.nonzero??false,group:setting?.group??false});
      destination.append(...wrapper.childNodes);
    });
    const advanced=[...(packet.configuration.advanced||[]).filter(a=>!keys.has(a.type+':'+a.questions.join('|'))),...config.advanced.filter(a=>keys.has(a.type+':'+a.questions.join('|')))];
    return {...packet,configuration:{...packet.configuration,advanced},content,html:holder.innerHTML};
  }
  function equivalent(local,remote){
    const same=(a,b)=>typeof a==='number'&&typeof b==='number'?Math.abs(a-b)<=1e-10*Math.max(1,Math.abs(a),Math.abs(b)):Array.isArray(a)?Array.isArray(b)&&a.length===b.length&&a.every((v,i)=>same(v,b[i])):a&&typeof a==='object'?b&&typeof b==='object'&&Object.keys(a).every(k=>same(a[k],b[k])):a===b;
    return !!remote&&same(local,remote);
  }
  const api={plan,calculate,slice,html,packet,equivalent,updateCombinationView,comparisonView};if(typeof module!=='undefined')module.exports=api;scope.MultivariableTabulation=api;
})(typeof self!=='undefined'?self:globalThis);
