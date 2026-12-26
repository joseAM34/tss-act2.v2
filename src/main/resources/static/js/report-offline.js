'use strict';
(() => {
  const workerURL=new URL('offline-statistics-worker.js',document.currentScript.src);
  function createEngine(){
    const worker=new Worker(workerURL),pending=new Map();let serial=0,readyResolve,readyReject;
    const ready=new Promise((resolve,reject)=>{readyResolve=resolve;readyReject=reject;});ready.catch(()=>{});
    worker.onmessage=({data})=>{if(data.ready){readyResolve();return;}const p=pending.get(data.id);if(p){pending.delete(data.id);data.error?p.reject(Error(data.error)):p.resolve(data.result);}};
    worker.onerror=()=>{const error=Error('No se pudo cargar el motor local. Vuelve con conexión para descargarlo.');readyReject(error);for(const p of pending.values())p.reject(error);pending.clear();};
    const call=async(operation,payload)=>{await ready;return new Promise((resolve,reject)=>{const id=++serial;pending.set(id,{resolve,reject});worker.postMessage({id,operation,payload});});};
    const ordered=value=>Array.isArray(value)?value.map(ordered):value&&typeof value==='object'?Object.fromEntries(Object.keys(value).sort().map(k=>[k,ordered(value[k])])):value;
    async function setSource(operation,source){
      const {hash,...body}=source;
      const digest=await crypto.subtle.digest('SHA-256',new TextEncoder().encode(JSON.stringify(ordered(body))));
      const actual=Array.from(new Uint8Array(digest),b=>b.toString(16).padStart(2,'0')).join('');
      if(actual!==hash)throw Error('Los datos de cálculo no coinciden con su huella. Vuelve a prepararlos.');
      return call(operation,source);
    }
    return {ready,source:source=>setSource('source',source),tabulationSource:source=>setSource('tabulationSource',source),tabulate:ids=>call('tabulate',ids),calculate:pair=>call('calculate',pair),compatibility:pair=>call('compatibility',pair)};
  }
  const short=label=>globalThis.VariableNames?.of(label)??label;
  function crossHTML(saved,doc=document){
    const r=saved.result,t=r.table,section=doc.createElement('section');section.className='review-card';section.dataset.crossId=saved.id;
    const add=(tag,text,parent=section)=>{const e=doc.createElement(tag);e.textContent=text;parent.append(e);return e;};
    const number=value=>value==null?'Sin base':Number.isInteger(value)?String(value):Number(value).toPrecision(7);
    add('h3',saved.display_title||short(r.row_label)+' × '+short(r.column_label));
    for(const line of globalThis.VariableNames?.lines([r.row_label,r.column_label])||[])add('p',line).className='original-question';
    add('p','Cálculo local sobre la captura descargada. Pendiente de verificación y registro en el servidor.');
    add('p',`Total: ${r.total_submissions} · Pares con valor: ${t.n} · Excluidos: ${r.excluded_pairs} · Origen: ${r.origin} · ${r.instrument_version}`);
    const detail=chiSquareDetails(saved,doc);
    // El resumen aparece primero, antes de matrices extensas o gráficos.
    section.append(detail.querySelector('.chi-comparison'));
    const guide=add('aside','');guide.className='stat-help';guide.setAttribute('aria-label','Cómo interpretar este cruce');
    add('strong','¿Qué muestra este cruce?',guide);
    add('p','Cada celda cuenta envíos con ambas respuestas. El mapa de calor representa esas frecuencias observadas: más intensidad significa más envíos, no mayor asociación estadística. Un cruce descriptivo no demuestra causalidad.',guide);
    add('p','Los porcentajes de fila comparan la distribución de columnas dentro de cada fila. Los de columna usan su total de columna y los del total usan todos los pares con valor. Una base vacía se muestra como «Sin base».',guide);
    add('strong','¿Se puede ejecutar chi-cuadrado?',guide);const checks=add('ul','',guide);checks.className='stat-checks';
    for(const text of [
      t.n>0?'Datos: hay pares con valor.':'Sin pares con valor; revisa la selección y las respuestas.',
      t.active_rows.length>=2&&t.active_columns.length>=2?'Variación: hay al menos dos categorías activas por eje.':'No cumple variación: se necesitan al menos dos categorías con observaciones por eje.',
      t.independence_documented?'Independencia: evidencia registrada; consulta su unidad y alcance.':saved.localPair?.assumeIndependent?'Independencia asumida para el ejercicio; no comprobada en campo.':'Pendiente: documentar o asumir explícitamente la independencia de las observaciones.',
      t.structural_zeros?'Requiere revisión: se declararon ceros estructurales.':'No se declararon ceros estructurales; esto no certifica el diseño.',
      t.min_expected==null?'Frecuencias esperadas: sin base suficiente para evaluarlas.':t.below_five_count>0?'Hay esperadas activas menores de cinco; la aproximación exploratoria puede ser poco fiable.':'Todas las esperadas activas son al menos cinco.'
    ])add('li',text,checks);
    add('p','p no es la probabilidad de que H₀ sea verdadera. Alpha es el umbral registrado. V de Cramér mide intensidad, no dirección ni causalidad; no se asignan etiquetas universales de débil o fuerte. Explorar muchos cruces aumenta el riesgo de hallazgos por azar.',guide);
    // Matrices O y E separadas, como en la vista del backend; nunca sustituirlas por el resumen mixto.
    section.append(detail);
    const frequency=add('details','');frequency.dataset.crossFrequencyTable='true';frequency.open=saved.report_tables!==false;
    const frequencyToggle=add('summary','Consultar tabla equivalente',frequency);frequencyToggle.hidden=frequency.open;
    add('h4','Frecuencias y porcentajes del cruce',frequency);
    const scroll=add('div','',frequency);scroll.className='table-scroll';const table=add('table','',scroll);
    add('caption','Tabla de contingencia: '+short(r.row_label)+' por '+short(r.column_label),table);const head=add('thead','',table),hr=add('tr','',head);add('th','Filas / columnas',hr).scope='col';
    r.column_options.forEach(o=>{add('th',o.label,hr).scope='col';});add('th','Total de fila',hr).scope='col';
    const body=add('tbody','',table);
    const percentage=value=>value==null?'Sin base':number(value)+'%';
    r.row_options.forEach((o,i)=>{const row=add('tr','',body);add('th',o.label,row).scope='row';r.column_options.forEach((_,j)=>{
      const cell=add('td','',row);add('strong',String(t.observed[i][j]),cell);add('br','',cell);
      add('small',`% fila: ${percentage(t.row_percentages[i][j])} · % columna: ${percentage(t.column_percentages[i][j])} · % total: ${percentage(t.total_percentages[i][j])} · esperada: ${number(t.expected[i][j])}`,cell);
    });add('td',String(t.row_totals[i]),row);});
    const footer=add('tr','',body);add('th','Total de columna',footer);t.column_totals.forEach(n=>add('td',String(n),footer));add('td',String(t.n),footer);
    add('p','Denominadores: porcentajes de fila / total de esa fila; columna / total de esa columna; total / pares con valor. Las esperadas son diagnósticas. No sabe conserva su categoría; no es un faltante.',frequency);
    const technical=add('details','');technical.className='site-calculation-help cross-technical';add('summary','Ver diagnóstico y detalle técnico',technical);
    add('p',`Aplicabilidad: ${t.status} · Motivo: ${t.reason||'Sin impedimento numérico registrado'} · Alpha: ${t.alpha}`,technical);
    add('p',`Mínima esperada activa: ${number(t.min_expected)} · Celdas con esperada menor de 5: ${t.below_five_count}`,technical);
    if(t.p==null)add('p','Prueba no ejecutada: p, decisión y V de Cramér permanecen ausentes; no significa ausencia de asociación.',technical);
    add('p',r.multiplicity||'Un contraste por cruce; sin ajuste global entre cruces exploratorios.',technical);
    add('p',`Unidad declarada: ${saved.spec?.unit||'No declarada'} · Independencia documentada: ${t.independence_documented?'Sí':'No'} · Ceros estructurales declarados: ${t.structural_zeros?'Sí':'No'}`,technical);
    add('p',saved.spec?.evidence||'Sin evidencia de independencia registrada para este cruce.',technical);
    const stateScroll=add('div','',technical);stateScroll.className='table-scroll';const states=add('table','',stateScroll);add('caption','Estados de los pares de respuestas',states);
    const stateHeader=add('tr','',add('thead','',states));add('th','Estado de fila / columna',stateHeader).scope='col';add('th','Envíos',stateHeader).scope='col';
    const stateBody=add('tbody','',states);
    for(const [state,count] of Object.entries(r.pair_states||{})){const row=add('tr','',stateBody);add('th',state,row).scope='row';add('td',String(count),row);}
    if(!Object.keys(r.pair_states||{}).length)add('p','No hay estados de pares registrados en esta representación.',technical);
    const persisted=!saved.local&&saved.id!=='preview'&&!saved.id.startsWith('local-');
    if(persisted&&saved.result_hash)add('p','Huella del cruce fuente: '+saved.result_hash,technical);
    if(persisted){const link=add('a','Cruce fuente y diagnóstico completo');link.className='text-link';link.href='/admin/cruces-generales/'+encodeURIComponent(saved.id);}
    add('p','Fuente congelada: '+saved.source_hash);
    const chartNames={heat:'Mapa de calor de frecuencias observadas',grouped:'Barras agrupadas',stacked:'Barras apiladas'};
    for(const style of t.n>0?saved.report_graphs||[]:[]){add('h4',chartNames[style]||'Representación del cruce');const chart=add('div','');chart.className='general-chart';chart.dataset.reportCross='0';chart.dataset.representation=style;chart.setAttribute('role','img');chart.setAttribute('aria-label',short(r.row_label)+' por '+short(r.column_label)+'; tabla equivalente disponible');}
    return section.outerHTML;
  }
  function chiSquareDetails(saved,doc=document){
    const r=saved.result,t=r.table,d=OfflineStatistics.describe(t),root=doc.createElement('section');root.className='chi-square-details';
    const add=(tag,text,parent=root)=>{const n=doc.createElement(tag);n.textContent=text;parent.append(n);return n;};
    const number=(value,missing='No calculable')=>value==null?missing:Number.isInteger(value)?String(value):Number(value).toPrecision(7);
    const makeTable=(caption,headers,rows,parent=root)=>{
      const scroll=add('div','',parent);scroll.className='table-scroll';const table=add('table','',scroll);add('caption',caption,table);
      const hr=add('tr','',add('thead','',table));headers.forEach(label=>{const th=add('th',label,hr);th.scope='col';});
      const body=add('tbody','',table);for(const values of rows){const tr=add('tr','',body);values.forEach((value,i)=>{const cell=add(i===0?'th':'td',String(value),tr);if(i===0)cell.scope='row';});}return table;
    };
    const help=(title,texts,parent=root)=>{const details=add('details','',parent);details.className='site-calculation-help';add('summary',title,details);texts.forEach(text=>add('p',text,details));return details;};
    const summary=add('section','');summary.className='chi-comparison'+(t.exploratory?' chi-exploratory':'');
    add('h3','Resultado de la comparación',summary);add('p','Chi-cuadrado de Pearson · Estado: '+t.status,summary);
    if(t.exploratory){const warning=add('p','Resultado exploratorio: hay frecuencias esperadas menores de 5. La aproximación de chi-cuadrado puede ser poco fiable, incluso producir falsos positivos. Esta comparación no es una conclusión confirmatoria.',summary);warning.className='chi-exploratory-warning';}
    add('p','Pares de respuestas utilizados: '+t.n,summary);
    const reasons={SIN_PARES_VALIDOS:'No hay pares de respuestas con valor.',MENOS_DE_DOS_CATEGORIAS_ACTIVAS:'Se necesitan al menos dos filas y dos columnas con respuestas. Las categorías vacías no aportan variación.',FALTA_UNIDAD_Y_EVIDENCIA_DE_INDEPENDENCIA:'Falta documentar o asumir explícitamente la independencia para el ejercicio.',CEROS_ESTRUCTURALES_DECLARADOS:'Se declararon ceros estructurales.',ALGUNA_ESPERADA_MENOR_5:'Hay frecuencias esperadas menores de cinco y el modo exploratorio está desactivado.'};
    if(d.executed){
      makeTable('Resumen de chi-cuadrado',['Medida','Resultado'],[
        ['χ² calculado',number(t.chi_square)],['χ² crítico (valor de la tabla)',number(d.critical)],['Grados de libertad',t.df],
        ['Nivel de significancia (α)',t.alpha],['Valor p',number(t.p)],['V de Cramér',number(t.cramers_v)]],summary);
      const comparison=add('p',`χ² calculado ${t.chi_square.toFixed(2)} ${t.chi_square>d.critical?'>':t.chi_square<d.critical?'<':'='} χ² crítico ${d.critical.toFixed(2)}`,summary);comparison.className='chi-comparison-values';
    }else add('p','Comparación no disponible: la prueba no se ha ejecutado. '+(reasons[t.reason]||t.reason),summary);
    const conclusion=add('div','',summary);conclusion.className='chi-conclusion';add('strong','Conclusión',conclusion);
    let message=!d.executed?'No se puede concluir si hay asociación: la prueba no cumple las condiciones de aplicabilidad.':t.reject_h0?'Hay evidencia estadística de asociación entre las variables; se rechaza H₀ de independencia. No implica causalidad.':'No hay evidencia estadística suficiente de asociación; no se rechaza H₀. Esto no demuestra independencia.';
    if(t.exploratory)message='Comparación exploratoria: '+message+' La aproximación puede ser poco fiable por esperadas menores de 5; no confirma independencia ni dependencia.';
    add('p',message,conclusion);
    add('p',t.independence_documented?'Independencia documentada en la fuente; no implica aprobación institucional.':saved.localPair?.assumeIndependent?'Independencia asumida para el ejercicio; no documentada ni comprobada en campo.':'Independencia no documentada. No se otorga aprobación institucional.',summary);
    add('h3','Hipótesis y detalle de chi-cuadrado de Pearson');
    add('p','Variables: '+short(r.row_label)+' × '+short(r.column_label));
    add('p','H₀: las dos variables categóricas son independientes en la población de referencia.');
    add('p','H₁: existe asociación entre las dos variables categóricas en la población de referencia.');
    help('¿Cómo se toma la decisión?',['Solo si la prueba es aplicable: rechazar H₀ si p < α. La independencia de las observaciones es un supuesto previo distinto de H₀. No se infiere aprobación institucional ni representatividad de estos envíos.']);
    add('h4','Frecuencias observadas');
    add('p','Esta matriz contiene los conteos observados del cruce, los mismos que representa el mapa de calor. Los márgenes muestran las sumas por fila y columna.');
    makeTable('Matriz de frecuencias observadas (O)',['Filas / columnas',...r.column_options.map(o=>o.label),'Total fila'],[
      ...r.row_options.map((o,i)=>[o.label,...t.observed[i],t.row_totals[i]]),['Total columna',...t.column_totals,t.n]]);
    add('h4','Frecuencias esperadas bajo H₀');
    help('¿Cómo se calculan las esperadas?',['Eᵢⱼ = (total de fila i × total de columna j) / n; n = pares con valor incluidos. Las esperadas son diagnósticas, no datos observados.']);
    makeTable('Tabla de frecuencias esperadas; no son datos observados',['Filas / columnas',...r.column_options.map(o=>o.label),'Total fila'],[
      ...r.row_options.map((o,i)=>[o.label,...t.expected[i].map(value=>number(value,'Sin base')),t.row_totals[i]]),['Total columna',...t.column_totals,t.n]]);
    const expectedHelp=help('Ver cómo se calcula cada frecuencia esperada',['E = (total de fila × total de columna) / total general. Cada resultado ocupa la misma casilla que su observada.']);
    makeTable('Cálculo de la matriz esperada',['Filas / columnas',...r.column_options.map(o=>o.label)],r.row_options.map((o,i)=>[o.label,...t.expected[i].map((value,j)=>t.n===0?'Sin base':`(${t.row_totals[i]} × ${t.column_totals[j]}) / ${t.n} = ${number(value,'Sin base')}`)]),expectedHelp);
    add('p',`Mínima esperada activa: ${number(t.min_expected,'Sin base')} · Celdas con esperada menor de cinco: ${t.below_five_count}.`);
    add('h4','Cálculo por celda');
    help('¿Cómo se calculan los aportes y los grados de libertad?',[
      'Aporteᵢⱼ = (Oᵢⱼ − Eᵢⱼ)² / Eᵢⱼ. χ² es la suma de aportes sobre filas y columnas activas.',
      'Residuo de Pearsonᵢⱼ = (Oᵢⱼ − Eᵢⱼ) / √Eᵢⱼ. Su cuadrado coincide con el aporte de la celda.',
      'gl = (filas activas − 1) × (columnas activas − 1). V de Cramér = √[χ² / (n × min(filas activas − 1, columnas activas − 1))]. Las categorías con total cero permanecen en las tablas y se retiran solo de la prueba.']);
    makeTable('Observadas, esperadas, aportes y residuos de Pearson',['Fila','Columna','O','E','O − E','(O − E)² / E','Residuo de Pearson'],
      d.cells.map(c=>[r.row_options[c.row].label,r.column_options[c.column].label,c.observed,number(c.expected,'Sin base'),number(c.difference,'Sin base'),number(c.contribution),number(c.pearson_residual)]));
    add('p',`Suma diagnóstica de aportes calculables: ${number(d.diagnostic_sum,'Sin base')} · Celdas calculables: ${d.calculated_cells} · No calculables: ${d.uncalculated_cells}. La suma diagnóstica no autoriza una prueba suspendida.`);
    help('¿Cómo leer los residuos y el redondeo?',[
      'Son residuos de Pearson, no residuos ajustados ni pruebas por celda. Un signo positivo indica más observaciones que las esperadas y uno negativo indica menos. No prueban causalidad.',
      'Si E es cero o no hay base, el cociente no se calcula. Se usan valores completos; el redondeo es solo de presentación. La suma de aportes redondeados puede diferir del total.']);
    help('¿Qué significa el resultado?',[message]);
    return root;
  }
  function packetWithCrosses(packet,locals,config){
    if(!packet)return packet;
    const additions=locals.filter(c=>(c.local||c.localVerified)&&c.result?.table&&!packet.configuration.crossIds.includes(c.id));
    const content={...packet.content},originals=content.display_crosses||content.crosses||[];
    content.display_crosses=[...originals,...additions].map(c=>{
      const table=OfflineStatistics.contingency(c.result.table.observed,!!config.assumeIndependent||!!c.result.table.independence_documented,!!c.result.table.structural_zeros,c.result.table.alpha,!!config.exploratorySmallCounts);
      table.independence_documented=!!c.result.table.independence_documented;
      return {...c,localPair:{...c.localPair,assumeIndependent:!!config.assumeIndependent},result:{...c.result,table},report_graphs:['heat','grouped','stacked']};
    });
    const source={...packet.configuration,assumeIndependent:config.assumeIndependent,exploratorySmallCounts:config.exploratorySmallCounts,crossIds:[...packet.configuration.crossIds,...additions.map(c=>c.id)]};
    const holder=document.createElement('div');holder.innerHTML=packet.html;
    const destination=holder.querySelector('[data-report-section="crosses"]')||[...holder.querySelectorAll('section')].find(s=>[...s.children].some(n=>n.tagName==='H2'&&n.textContent==='Cruces seleccionados'))||holder.querySelector('.report-document')||holder;
    holder.querySelectorAll('[data-cross-id]').forEach(n=>n.remove());
    content.display_crosses.forEach((c,i)=>{const wrapper=document.createElement('div');wrapper.innerHTML=crossHTML(c);wrapper.querySelectorAll('[data-report-cross]').forEach(e=>e.dataset.reportCross=i);destination.append(...wrapper.childNodes);});
    return {...packet,configuration:source,content,html:holder.innerHTML};
  }
  window.ReportOffline={createEngine,crossHTML,packetWithCrosses};
})();
