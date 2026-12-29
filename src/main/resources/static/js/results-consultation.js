'use strict';
const associationNumber=new Intl.NumberFormat('es-BO',{minimumFractionDigits:2,maximumFractionDigits:2});
const probabilityNumber=new Intl.NumberFormat('es-BO',{minimumFractionDigits:3,maximumFractionDigits:3}),wholeNumber=new Intl.NumberFormat('es-BO');
const probability=p=>p<.001?'menor que 0,001':probabilityNumber.format(p);
const shuffleVerdict=pair=>pair.p==null?'Sin calcular':'p '+(pair.p<.001?'':'= ')+probability(pair.p)+(pair.p<.05?' · no parece casualidad':' · puede ser casualidad');
// El servidor calcula la V de Cramér de cada par; aquí solo se dibuja, en los dos sentidos (fila × columna).
function associationMapOption({questions,pairs},labelWidth=275){
  const position=new Map(questions.map((question,index)=>[question.id,index]));
  const name=index=>(index+1)+' · '+questions[index].label;
  const full=index=>(index+1)+' · '+(questions[index].question||questions[index].label);
  const lines=text=>text.replace(/(.{1,60})(\s+|$)/g,'$1\n').trim();
  const axis={type:'category',axisTick:{show:false},axisLine:{show:false}};
  return {animation:false,aria:{enabled:true},
    tooltip:{renderMode:'richText',confine:true,formatter:({data:{value:[x,y],pair}})=>[lines(full(y)),'×',lines(full(x)),'',
      'Relación (V de Cramér): '+associationNumber.format(pair.v),pair.n+' envíos con ambas respuestas','Barajado: '+shuffleVerdict(pair),'Chi-cuadrado: '+pair.note].join('\n')},
    grid:{left:labelWidth+15,right:10,top:28,bottom:54,show:true,borderWidth:0,backgroundColor:'#e3e7e5'},
    xAxis:{...axis,position:'top',data:questions.map((_,index)=>String(index+1)),axisLabel:{interval:0,color:'#17324d'}},
    yAxis:{...axis,inverse:true,data:questions.map((_,index)=>name(index)),axisLabel:{interval:0,width:labelWidth,overflow:'truncate',color:'#17324d'}},
    visualMap:{min:0,max:1,precision:2,orient:'horizontal',left:'center',bottom:4,itemHeight:180,text:['1 · muy relacionadas','sin relación · 0'],
      inRange:{color:['#eef6f3','#86bdb3','#126f67','#07302c']}},
    series:[{type:'heatmap',itemStyle:{borderColor:'#fff',borderWidth:1},emphasis:{itemStyle:{borderColor:'#bf6a14',borderWidth:2}},
      label:{show:true,fontWeight:700,formatter:({data})=>data.pair.p<.05?'✓':''},
      data:pairs.filter(pair=>pair.v!=null).flatMap(pair=>{
        const row=position.get(pair.row),column=position.get(pair.column),label={color:pair.v>.4?'#fff':'#17324d'};
        return [[column,row],[row,column]].map(cell=>({value:[...cell,pair.v],pair,label}));
      })}]};
}
// El servidor calcula los puntos de la curva, el valor crítico y el calculado; aquí solo se dibujan.
function chiCurveOption({points,critical,statistic,alpha,limit,peak,beyond},narrow=false){
  const number=value=>associationNumber.format(value),at=beyond?limit:statistic;
  const line=(name,x,color,type)=>({name,type:'line',symbol:'none',data:[[x,0],[x,peak]],color,lineStyle:{color,width:3,type}});
  const names={curve:'Curva χ² si no hubiera relación',zone:'Zona de rechazo (α = '+number(alpha)+')',critical:'χ² crítico = '+number(critical),
    statistic:'χ² calculado = '+number(statistic)+(beyond?' (queda más a la derecha)':'')};
  return {animation:false,aria:{enabled:true},legend:{top:0,left:'center',textStyle:{color:'#17324d'}},
    grid:{left:34,right:24,top:narrow?100:58,bottom:36,containLabel:true},
    xAxis:{type:'value',min:0,max:limit,name:'Valor de χ²',nameLocation:'middle',nameGap:28,splitLine:{show:false},axisLabel:{showMaxLabel:false,color:'#5c6a72'}},
    yAxis:{type:'value',min:0,max:peak*1.05,name:'Densidad',nameLocation:'middle',nameGap:12,axisLabel:{show:false},axisTick:{show:false},splitLine:{show:false}},
    series:[{name:names.curve,type:'line',symbol:'none',data:points,color:'#126f67',lineStyle:{color:'#126f67',width:2}},
      {name:names.zone,type:'line',symbol:'none',data:points.filter(([x])=>x>=critical),color:'#f47230',lineStyle:{color:'#f47230',width:2},areaStyle:{color:'#f47230',opacity:.45}},
      line(names.critical,critical,'#bf6a14','dashed'),line(names.statistic,at,'#17324d','solid')]};
}
// El servidor mezcla las respuestas y cuenta; aquí solo se dibuja cuántas mezclas dieron cada valor y dónde quedó el real.
function shuffleOption({bins,limit,statistic,reached,beyond},measure='χ²',narrow=false){
  const width=limit/bins.length,at=beyond?limit:statistic,peak=Math.max(...bins);
  const steps=(from,to)=>bins.flatMap((count,index)=>(index+1)*width<=from||index*width>=to?[]:[[Math.max(from,index*width),count],[Math.min(to,(index+1)*width),count]]);
  const area=(name,data,color,opacity)=>({name,type:'line',symbol:'none',data,color,lineStyle:{color,width:1},areaStyle:{color,opacity}});
  return {animation:false,aria:{enabled:true},legend:{top:0,left:'center',textStyle:{color:'#17324d'}},
    grid:{left:34,right:24,top:narrow?84:42,bottom:36,containLabel:true},
    xAxis:{type:'value',min:0,max:limit,name:measure+' de cada mezcla',nameLocation:'middle',nameGap:28,splitLine:{show:false},axisLabel:{showMaxLabel:false,color:'#5c6a72'}},
    yAxis:{type:'value',min:0,max:peak*1.05,name:'Mezclas',nameLocation:'middle',nameGap:12,axisLabel:{show:false},axisTick:{show:false},splitLine:{show:false}},
    series:[area('Mezclas al azar',steps(0,at),'#126f67',.35),area('Igualan o superan a la real: '+wholeNumber.format(reached),beyond?[]:steps(at,limit),'#f47230',.6),
      {name:measure+' real = '+associationNumber.format(statistic)+(beyond?' (queda más a la derecha)':''),type:'line',symbol:'none',data:[[at,0],[at,peak]],
        color:'#17324d',lineStyle:{color:'#17324d',width:3}}]};
}
function mountResultsConsultation(root) {
  if(!root)return;
  const $=id=>root.querySelector('#consultation-'+id);
  const bootstrap=JSON.parse($('bootstrap').value);
  const append=(parent,tag,value)=>{
    const element=document.createElement(tag);
    if(value!==undefined)element.textContent=value;
    parent.append(element);
    return element;
  };
  let frame=bootstrap.frame,type=bootstrap.type,saved=bootstrap.saved,selection=[],cuts=Object.create(null),mean=null;
  let last=null,serial=0,busy=false,dispose,picker={surveys:[]};
  let previewTimer,painting=null;
  const quickCuts=new Map();
  let editingRecipe=null,editingAttachment=null;
  let mapOpen=false,mapView=null,mapRequest=0;
  const view={open:false,nonzero:true,group:true,bars:'frequency',shuffle:true,place:null};
  const axisRoles=()=>type==='scatter'?['Eje X','Eje Y']:['X · Filas','Y · Columnas','Z · Capas','W · Cubos'];
  const representations=[...root.querySelectorAll('input[name="representation"]')];
  const chosenRepresentations=()=>representations.filter(input=>input.checked).map(input=>input.value);
  const closedGroups=new Set();
  // As in the report editor, independence and the exploratory mode start enabled until the administrator changes them.
  let assumptionsTouched=false;
  const representationIcons={table:"▦",heat:"▩",grouped:"▥",stacked:"▤"};
  const representationGroups={table:"Datos",heat:"Comparaciones",grouped:"Comparaciones",stacked:"Comparaciones"};
  // Same tiles as the report editor; the hidden checkboxes remain the state that builds the query.
  function renderRepresentationTiles(){
    const host=$("representation-tiles");if(!host)return;
    const focused=host.contains(document.activeElement)?document.activeElement.dataset.representation:undefined;
    host.replaceChildren();
    for(const group of ["Datos","Comparaciones"]){
      const field=append(host,"fieldset");append(field,"legend",group);
      const buttons=append(field,"div");buttons.className="representation-buttons";
      for(const input of representations.filter(item=>representationGroups[item.value]===group)){
        const label=input.getAttribute("aria-label"),button=append(buttons,"button");
        button.type="button";button.dataset.representation=input.value;
        button.disabled=!drawable(input.value);button.title=!button.disabled?label:input.value==="stacked"?label+": los promedios no se apilan, porque no se suman":label+": con una cantidad necesita otras dos preguntas";
        button.setAttribute("aria-pressed",String(input.checked&&!button.disabled));
        const icon=append(button,"span",representationIcons[input.value]);icon.className="representation-icon";icon.setAttribute("aria-hidden","true");
        append(button,"span",label);
        button.addEventListener("click",()=>{
          input.checked=!input.checked;input.dispatchEvent(new Event("change",{bubbles:true}));
          host.querySelector("[data-representation=\""+input.value+"\"]")?.focus();
        });
      }
    }
    const help=append(host,"p",layered()?"La tabla y los gráficos muestran un valor de Z a la vez. Cámbialo con la barra que está encima de ellos."
      :"Puedes activar varias representaciones. Resaltado: seleccionado; apagado: disponible.");help.className="representation-help";
    if(focused)host.querySelector("[data-representation=\""+focused+"\"]")?.focus();
  }
  function syncIndependenceTile(){
    const tile=$("independence-tile"),check=$("independent"),amount=selection.some(isMean),{chi,shuffle}=tests();if(!tile)return;
    tile.replaceChildren();
    const icon=append(tile,"span","χ²");icon.className="representation-icon";icon.setAttribute("aria-hidden","true");
    append(tile,"span","Independencia");
    tile.disabled=check.disabled||amount;tile.setAttribute("aria-pressed",String(chi));
    tile.title=check.disabled?"Este corte combina estratos: selecciona una versión y un origen para evaluar chi-cuadrado."
      :amount?"Chi-cuadrado compara respuestas que se cuentan. Con una cantidad usa el barajado."
      :"Asumir independencia de las observaciones: "+(check.checked?"activada":"desactivada");
    tile.setAttribute("aria-label",tile.title);
    // La ayuda de cada prueba solo se ve cuando la prueba está marcada.
    $("independence-help").hidden=!chi;$("shuffle-help").hidden=!shuffle;$("exploratory-option").hidden=!chi||relational();
    syncShuffleTile();
  }
  function syncShuffleTile(){
    const tile=$('shuffle-tile');if(!tile)return;
    tile.replaceChildren();
    const icon=append(tile,'span','⇄');icon.className='representation-icon';icon.setAttribute('aria-hidden','true');
    append(tile,'span','Barajado');
    tile.disabled=!frame.allowsIndependence;tile.setAttribute('aria-pressed',String(view.shuffle&&!tile.disabled));
    tile.title=tile.disabled?'Este corte combina estratos: selecciona una versión y un origen para usar el barajado.'
      :'Prueba por barajado: '+(view.shuffle?'visible':'oculta');
    tile.setAttribute('aria-label',tile.title);
  }
  let applicability={key:'',choices:new Map()};
  const endpoint=(slug,action)=>'/admin/espacio/'+encodeURIComponent(slug)+'/resultados/consulta/'+action;
  async function request(slug,action,{params={},body}={}){
    const query=new URLSearchParams(params);
    const response=await fetch(endpoint(slug,action)+(query.size?'?'+query:''),
      {method:body?'POST':'GET',cache:'no-store',signal:AbortSignal.timeout(90000),
        headers:{Accept:'application/json',...(body?{'Content-Type':'application/json','X-CSRF-TOKEN':$('csrf').value}:{})},
        body:body?JSON.stringify(body):undefined});
    if(!response.headers.get('Content-Type')?.includes('application/json'))throw Error('Vuelve a iniciar sesión o abre Resultados para actualizar la carga.');
    const data=await response.json();
    if(!response.ok)throw Error(data.message||'No se pudo completar la consulta.');
    return data;
  }
  function invalidate(){
    clearTimeout(previewTimer);
    busy=false;
    serial++;last=null;painting=null;dispose?.();dispose=null;$('preview').replaceChildren();
    $('status').textContent='';
    $('open-analysis').hidden=true;
    $('save').disabled=true;$('report').disabled=true;
  }
  const question=id=>frame.questions.find(item=>item.id===id);
  const isMean=id=>type!=='scatter'&&question(id)?.numeric&&!cuts[id];
  const allowedDefault=item=>item&&(type==='scatter'?item.numeric:item.eligible||item.numeric||item.type==='checkbox'||item.terms);
  const questionLimit=()=>type==='scatter'?2:4;
  // Relacionamiento usa el cruce completo con dos preguntas de una sola respuesta (o con cortes); con más preguntas, una cantidad o selección múltiple, el cubo.
  const relational=()=>type==='cross'&&(selection.length>2||selection.some(id=>!question(id)?.eligible&&!cuts[id]));
  const tests=()=>({chi:$('independent').checked&&!selection.some(isMean),shuffle:view.shuffle&&frame.allowsIndependence});
  // Con una cantidad, los gráficos muestran promedios: no se apilan, y el mapa de calor necesita dos preguntas además de ella.
  const drawable=style=>!relational()||!selection.some(isMean)||(style==='heat'?selection.length>2:style!=='stacked');
  const layered=()=>type==='cross'&&selection.length>2+Number(selection.some(isMean));
  const visibleRepresentations=()=>chosenRepresentations().filter(drawable);
  const marked=()=>{const {chi,shuffle}=tests();return chi||shuffle||visibleRepresentations().length>0;};
  const canPreview=()=>selection.length>=2&&selection.filter(isMean).length+Number(selection.includes(mean))<=1&&(type!=='cross'||marked());
  function checkApplicability(base){
    const exploratory=$('exploratory').checked;
    const key=type==='cross'&&selection.length<3&&frame.allowsIndependence&&$('independent').checked&&base?.eligible&&!cuts[base.id]
      ?JSON.stringify([frame.id,base.id,exploratory]):'';
    if(applicability.key===key)return;
    const active=applicability={key,choices:new Map()};
    if(!key)return;
    request(frame.slug,'aplicabilidad',{params:{frameId:frame.id,row:base.id,exploratory}}).then(({choices})=>{
      if(applicability!==active)return;
      active.choices=new Map(choices.map(choice=>[choice.id,choice]));
      renderQuestions();
    }).catch(()=>{
      if(applicability===active)active.choices.clear();
    });
  }
  const cutEditor=window.createReportCrossCutEditor(root.querySelector('#cross-cut-dialog'),
    id=>request(frame.slug,'fuentes',{params:{frameId:frame.id,question:id}}).then(response=>response.sources),
    applyCut);
  // El barajado y el cubo ya vienen en la última respuesta: mostrarlos u ocultarlos no pide otro cálculo.
  const repaint=()=>{if(painting&&marked())painting();else schedulePreview();};
  function schedulePreview(){
    invalidate();
    if(canPreview())previewTimer=setTimeout(preview,300);
    else if(type==='cross'&&selection.length>1&&!marked())$('status').textContent='Marca una representación o una prueba para ver el resultado.';
  }
  function applyCut(id,cut,average=mean===id){
      if(cut){
        cuts[id]=cut;
        if(!selection.includes(id)&&selection.length<questionLimit())selection.push(id);
      }else{
        delete cuts[id];
        if(!allowedDefault(question(id)))selection=selection.filter(value=>value!==id);
      }
      if(average)mean=id;else if(mean===id)mean=null;
      schedulePreview();renderQuestions();
  }
  function buildQuery(){
    const dimensions=selection.filter(id=>!isMean(id)),means=selection.filter(isMean);
    const ids=[...dimensions,...means];
    const tabulated=type==='tabulation'||relational();
    const active=Object.fromEntries(ids.map(id=>[id,cuts[id]||(tabulated&&question(id)?.terms?{source:'terms'}:null)]).filter(([,cut])=>cut));
    const presentation={comment:$('comment').value,nonzero:view.nonzero,group:view.group};
    if(type==='cross'&&!tabulated){
      const shown=chosenRepresentations();
      presentation.representations=shown.length?shown:['table'];
      presentation.assumeIndependent=$('independent').checked;
      presentation.exploratorySmallCounts=$('exploratory').checked;
    }
    return {type:tabulated?'tabulation':type,title:$('title').value.trim()||ids.map(id=>VariableNames.of(question(id)?.label||id)).join(' × ').slice(0,200),
      questions:ids,cuts:Object.keys(active).length?active:null,mean:ids.includes(mean)&&active[mean]?mean:null,presentation};
  }
  function renderOrder(dimensions){
    const order=$('order');order.replaceChildren();
    for(const [index,id] of dimensions.entries()){
      const row=append(order,'li');
      const name=VariableNames.of(question(id).label);
      const label=append(row,'span',axisRoles()[index]+' · '+name);
      label.title=question(id).label;
      const actions=append(row,'div');
      actions.className='consultation-order-actions';
      for(const [step,label] of [[-1,'Subir'],[1,'Bajar']]){
        const target=dimensions[index+step];
        if(!target)continue;
        const button=append(actions,'button',step<0?'↑':'↓');
        button.type='button';button.className='button button-outline';
        button.setAttribute('aria-label',label+' '+name);
        button.title=label;
        button.addEventListener('click',()=>{
          const from=selection.indexOf(id),to=selection.indexOf(target);
          [selection[from],selection[to]]=[selection[to],selection[from]];
          schedulePreview();renderQuestions();
          order.querySelectorAll('li')[index+step]?.querySelector('button')?.focus();
        });
      }
    }
  }
  function renderQuestions(){
    $('heading').textContent=mapOpen?'Mapa de asociaciones':{cross:'Realizar comparación',scatter:'Dispersión',tabulation:'Realizar tabulación'}[type];
    $('map').hidden=!mapOpen;$('columns').hidden=mapOpen;
    $('axis-help').textContent={cross:'Elige de dos a cuatro preguntas para probar si tienen relación. Una de ellas puede ser una cantidad.',scatter:'Selecciona dos magnitudes para los ejes X e Y.',
      tabulation:'Elige las preguntas de filas, columnas y capas. Puedes añadir una magnitud para el promedio. Para probar si tienen relación, usa Relacionamiento.'}[type];
    $('mode').hidden=type==='tabulation';
    $('mode').querySelectorAll('button').forEach(button=>button.setAttribute('aria-pressed',String(button.dataset.consultationMode===(mapOpen?'map':type))));
    $('source').textContent=frame.title+' · Corte del '+new Intl.DateTimeFormat('es-BO',{dateStyle:'medium',timeStyle:'short',timeZone:'America/La_Paz'}).format(new Date(frame.cutoff));
    const list=$('questions');
    const focused=document.activeElement;
    const focusedQuick=[...quickCuts.values()].find(quick=>quick.panel.contains(focused));
    const focusedValue=focusedQuick?focused.dataset.quickCutValue:undefined;
    list.replaceChildren();
    const dimensions=selection.filter(id=>!isMean(id)),limit=questionLimit();
    $('cross-options').hidden=type!=='cross';
    $('mixed-strata').hidden=frame.allowsIndependence;
    $('independent').disabled=!frame.allowsIndependence;
    if(frame.allowsIndependence&&!assumptionsTouched){
      $('independent').checked=true;
      $('exploratory').disabled=false;$('exploratory').checked=true;
    }
    if(!frame.allowsIndependence){
      $('independent').checked=false;
      $('exploratory').checked=false;$('exploratory').disabled=true;
    }
    renderOrder(dimensions);
    const search=$('search').value.trim().toLocaleLowerCase('es-BO');
    const base=question(selection[0]);
    checkApplicability(base);
    const groups=new Map();
    const group=name=>{
      if(!groups.has(name)){
        const details=append(list,"details");details.open=!closedGroups.has(name);append(details,"summary",name);
        details.addEventListener("toggle",()=>{if(details.open)closedGroups.delete(name);else closedGroups.add(name);});
        groups.set(name,details);
      }
      return groups.get(name);
    };
    for(const item of frame.questions.filter(item=>type!=='scatter'||item.numeric)){
      const selected=selection.includes(item.id),cut=cuts[item.id],name=VariableNames.of(item.label);
      if(!selected&&search&&!(name+' '+item.label).toLocaleLowerCase('es-BO').includes(search))continue;
      const original=parent=>{if(VariableNames.differs(name,item.label))append(parent,'small',item.label).className='original-question';};
      if(!item.configurable){
        const excluded=append(group(item.group),"div"),label=append(excluded,"label"),box=append(label,"input");
        excluded.className="cross-candidate unavailable";box.type="checkbox";box.disabled=true;
        append(label,"span",name);original(excluded);append(excluded,"small","Campo excluido de los cruces.");
        continue;
      }
      group(item.group);
      const card=append(group(item.group),'div'),label=append(card,'label'),check=append(label,'input');
      const overLimit=type==='cross'&&base&&!cuts[base.id]&&!cut&&base.options*item.options>2500;
      const extraMean=isMean(item.id)&&(selection.some(isMean)||selection.includes(mean));
      card.className='cross-candidate'+(selected?' chosen':'');
      check.type='checkbox';check.checked=selected;
      check.disabled=!selected&&(selection.length>=limit||!allowedDefault(item)&&!cut||overLimit||extraMean);
      if(type==='cross'&&!selected)card.classList.add(check.disabled?'unavailable':'compatible');
      append(label,'span',name);original(card);
      const role=selected?(isMean(item.id)?(type==='cross'?'Cantidad':'Promedio'):axisRoles()[dimensions.indexOf(item.id)]):'';
      const source=cut?({terms:'Términos extraídos',numeric:'Cantidades extraídas'}[cut.source]||'Respuestas originales'):
        item.numeric?'Cuantificable':item.terms?'Términos extraídos':allowedDefault(item)?'Datos de origen':'Configura los cortes para usar esta pregunta.';
      const bands=cut?.ranges?.length?cut.ranges.map(window.reportCrossRangeLabel).join(', '):cut?.values?.length?cut.values.length+' seleccionados':'';
      const compatibility=overLimit&&!selected?'Supera 2500 celdas. Reduce categorías con un corte.':
        extraMean&&!selected?(type==='cross'?'Solo puedes elegir una cantidad.':'Solo puedes elegir una magnitud para el promedio.'):
        type==='cross'&&selection.length<2&&!selected&&!check.disabled&&item.eligible?'Compatible para el cruce descriptivo.':'';
      append(card,'small',[role,source,bands,compatibility].filter(Boolean).join(' · '));
      const diagnosis=!cut&&(selected?!relational():selection.length<2)&&applicability.choices.get(item.id);
      if(diagnosis)append(card,'small',diagnosis.exploratory?'Chi-cuadrado exploratorio.':
        diagnosis.executed?'Chi-cuadrado aplicable con el supuesto seleccionado.':diagnosis.reason);
      check.addEventListener('change',()=>{
        if(check.checked)selection.push(item.id);else selection=selection.filter(id=>id!==item.id);
        schedulePreview();renderQuestions();
      });
      if(type==='scatter')continue;
      const edit=append(card,'button',cut?'Editar cortes':'Realizar cortes');
      edit.type='button';edit.className='button button-outline';edit.dataset.questionCut=item.id;
      edit.addEventListener('click',()=>cutEditor(item,cut||(item.terms?{source:'terms'}:null),
        {allowMean:type==='tabulation',mean:mean===item.id}));
      if(!quickCuts.has(item.id)){
        const quick=window.createReportQuickCut({
          getCut:()=>cuts[item.id]||(item.terms?{source:'terms'}:null),
          load:()=>request(frame.slug,'fuentes',{params:{frameId:frame.id,question:item.id}}).then(data=>data.sources),
          apply:cut=>applyCut(item.id,cut)
        });
        quickCuts.set(item.id,quick);
      }
      const quick=quickCuts.get(item.id);
      card.append(quick.panel);quick.render();
    }
    if(focusedQuick&&focusedValue!==undefined){
      [...focusedQuick.panel.querySelectorAll('[data-quick-cut-value]')]
        .find(button=>button.dataset.quickCutValue===focusedValue)?.focus({preventScroll:true});
    }
    $('preview-button').disabled=busy||!canPreview();
    renderRepresentationTiles();syncIndependenceTile();
  }
  function chiCurve(summary,data,exploratory){
    append(summary,'h4','Curva de chi-cuadrado');
    append(summary,'p','Si la línea del χ² calculado cae en la zona naranja, hay evidencia de relación. Si queda antes, no alcanza para afirmarlo.'
      +(exploratory?' Aquí hay pocos datos: tómalo solo como referencia.':'')).className='field-hint';
    const element=append(summary,'div');element.className='chi-curve';element.setAttribute('role','img');
    element.setAttribute('aria-label','Curva de chi-cuadrado con '+data.df+' grados de libertad. χ² calculado '+associationNumber.format(data.statistic)+'; χ² crítico '+associationNumber.format(data.critical)+'.');
    return mountChart(element,narrow=>chiCurveOption(data,narrow));
  }
  const mountChart=(element,option)=>{
    const chart=echarts.init(element),draw=()=>chart.setOption(option(element.clientWidth<480));
    draw();return {resize:()=>{chart.resize();draw();},dispose:()=>chart.dispose()};
  };
  // Resultado de una prueba por barajado: números, conclusión y gráfico de las mezclas.
  function shuffleBlock(parent,data,{yes,no,measure='χ²',subject='una relación igual o más fuerte que la real'}){
    if(data?.status!=='CALCULADO'){
      append(parent,'p',data?.status==='SIN_DATOS'?'Barajado: ningún envío tiene todas las respuestas.':'Barajado: no se puede calcular, porque todos dieron la misma respuesta en una de las preguntas.');
      return null;
    }
    append(parent,'p',(data.p<.001?'p ':'p = ')+probability(data.p)+' · '+wholeNumber.format(data.reached)+' de '+wholeNumber.format(data.shuffles)+' mezclas').className='chi-comparison-values';
    append(append(parent,'p'),'strong',data.related?yes:no).parentElement.className='chi-conclusion'+(data.related?'':' shuffle-unclear');
    append(parent,'p','Se mezclaron al azar las respuestas entre los mismos '+wholeNumber.format(data.n)+' envíos, '+wholeNumber.format(data.shuffles)+' veces. En '
      +wholeNumber.format(data.reached)+' salió '+subject+'. Si pasa en menos de 5 de cada 100 (p menor que 0,05), se considera que no es casualidad.');
    const element=append(parent,'div');element.className='chi-curve';element.setAttribute('role','img');
    element.setAttribute('aria-label','Resultado de '+data.shuffles+' mezclas al azar. '+measure+' real '+associationNumber.format(data.statistic)+'; '+data.reached+' mezclas lo igualan o superan.');
    return mountChart(element,narrow=>shuffleOption(data,measure,narrow));
  }
  const shuffleLimits='No dice qué tan fuerte es la relación ni que una cosa cause la otra. Supone que cada envío es de una persona u organización distinta.';
  function lettersGuide(holder,letters,before=holder.firstChild){
    const guide=document.createElement('p');guide.className='axis-letters';
    for(const {letter,label,role} of letters){
      const item=append(guide,'span');append(item,'strong',letter);item.append(' = '+VariableNames.of(label)+' ('+role+')');
    }
    before.parentNode.insertBefore(guide,before);
  }
  // cell(x,y) da las cifras de la casilla (la principal y, si corresponde, otra debajo) y formats, cómo se escriben.
  function layerTable(parent,{rows,columns,caption,totals=true},cell,formats){
    const scroll=append(parent,'div'),table=append(scroll,'table');append(table,'caption',caption);
    scroll.className='table-scroll';table.className='cube-table';
    const write=(row,values)=>{const item=append(row,'td');values.forEach((value,i)=>append(item,i?'small':'span',value==null?(i?'':'—'):formats[i](value)));};
    const head=append(append(table,'thead'),'tr'),body=append(table,'tbody'),sum=(all,values)=>values.map((value,i)=>(all[i]||0)+value);
    for(const text of [rows.name+' / '+columns.name,...columns.options,...(totals?['Total']:[])])append(head,'th',text).scope='col';
    const data=rows.options.map((_,x)=>columns.options.map((_,y)=>cell(x,y)));
    rows.options.forEach((name,x)=>{
      const row=append(body,'tr');append(row,'th',name).scope='row';data[x].forEach(values=>write(row,values));
      if(totals)write(row,data[x].reduce(sum,[]));
    });
    if(!totals)return;
    const foot=append(append(table,'tfoot'),'tr');append(foot,'th','Total').scope='row';
    columns.options.forEach((_,y)=>write(foot,data.map(row=>row[y]).reduce(sum,[])));
    write(foot,data.flat().reduce(sum,[]));
  }
  const cubeAxes=(cube,letters)=>cube.dimensions.map((axis,index)=>({options:axis.options,letter:letters[index].letter,name:letters[index].letter+' · '+VariableNames.of(axis.label)}));
  // Observada y esperada de una casilla del cubo, guardadas en orden X, Y, Z, W.
  const cubeCell=(cube,x,y,z=0,w=0)=>{
    const [,columns,layers=1,cubes=1]=cube.dimensions.map(axis=>axis.options.length),at=((x*columns+y)*layers+z)*cubes+w;
    return [cube.observed[at],cube.expected[at]];
  };
  const whole=value=>wholeNumber.format(value),decimal=value=>associationNumber.format(value),count=value=>whole(value)+(value===1?' envío':' envíos');
  const asked=count=>'las '+['dos','tres','cuatro'][count-2]+' preguntas';
  let ticks=0;
  // Se ve un solo valor de Z y de W a la vez: Z se cambia con una barra deslizante y W con botones. Todo lo que los sigue cambia junto.
  // base son los envíos que se ven y questions, las preguntas que todos ellos contestaron: explican por qué a veces no hay nada que recorrer.
  function layerView([,,layers,cubes],base,questions){
    const key=JSON.stringify([layers,cubes]),parts=[],follow=part=>{parts.push(part);part();};
    if(view.place?.key!==key)view.place={key,z:0,w:0};
    const place=view.place,go=change=>{Object.assign(place,change);parts.forEach(part=>part());};
    const chosen=()=>[[layers,place.z],[cubes,place.w]].filter(([axis])=>axis).map(([axis,index])=>axis.name+': '+axis.options[index]);
    function controls(parent){
      if(!layers)return;
      const nav=append(parent,'div'),last=layers.options.length-1,move=z=>go({z:Math.min(last,Math.max(0,z))});nav.className='layer-nav';
      if(cubes){
        const group=append(nav,'div');group.className='layer-cubes';group.setAttribute('role','group');group.setAttribute('aria-label',cubes.name);
        append(group,'span',cubes.name+':');
        const buttons=cubes.options.map((name,w)=>{
          const button=append(group,'button',name);button.type='button';button.className='button button-outline';
          button.addEventListener('click',()=>go({w}));return button;
        });
        follow(()=>buttons.forEach((button,w)=>button.setAttribute('aria-pressed',String(w===place.w))));
      }
      const title=append(nav,'p',layers.name+': '),name=append(title,'strong'),position=append(title,'small'),bar=append(nav,'div');bar.className='layer-bar';bar.hidden=!last;
      const arrow=(mark,label,step)=>{
        const button=append(bar,'button',mark);button.type='button';button.className='button button-outline';
        button.title=label;button.setAttribute('aria-label',label);button.addEventListener('click',()=>move(place.z+step));return button;
      };
      const back=arrow('◀','Valor anterior',-1),range=append(bar,'input'),next=arrow('▶','Valor siguiente',1),marks=append(bar,'datalist');
      Object.assign(range,{type:'range',min:0,max:last,step:1});marks.id='layer-ticks-'+(++ticks);range.setAttribute('list',marks.id);range.setAttribute('aria-label',layers.name);
      layers.options.forEach((_,z)=>{append(marks,'option').value=String(z);});
      range.addEventListener('input',()=>move(Number(range.value)));
      follow(()=>{
        name.textContent=layers.options[place.z];position.textContent=' ('+(place.z+1)+' de '+(last+1)+')';
        range.value=String(place.z);range.setAttribute('aria-valuetext',layers.options[place.z]);
        back.setAttribute('aria-disabled',String(!place.z));next.setAttribute('aria-disabled',String(place.z===last));
      });
      const single=[[layers,'Z'],[cubes,'W']].filter(([axis])=>axis?.options.length===1).map(([,letter])=>letter);
      if(single.length)append(nav,'p','Aquí '+single.join(' y ')+(single.length>1?' tienen':' tiene')+' un solo valor: '
        +(base===1?'solo un envío contestó '+questions:'los '+whole(base)+' envíos que contestaron '+questions+' respondieron lo mismo')
        +'. Pon otra pregunta en '+single.join(' y en ')+(single.length>1?' para recorrerlas.':' para recorrerla.')).className='layer-single';
    }
    return {place,follow,chosen,controls};
  }
  // Eje con marcas redondas que cubre de low a high.
  function roundAxis(low,high,least=0){
    const rough=(high-low)/5||1,power=10**Math.floor(Math.log10(rough)),interval=Math.max(least,[1,2,5,10].find(step=>step*power>=rough*.999)*power);
    return {interval,min:Math.floor(low/interval+1e-9)*interval,max:Math.ceil(high/interval-1e-9)*interval};
  }
  // Los mismos gráficos del cruce de dos preguntas, con el valor de Z que se ve. La escala sale de todos los valores para poder compararlos.
  function layerCharts(parent,{axes,cell,formats,totals=true,unit='Envíos'},styles,layer){
    const [rows,columns={options:['Promedio']},layers,cubes]=axes,options=axis=>axis.options.map(label=>({label}));
    const grid=(z,w)=>rows.options.map((_,x)=>columns.options.map((_,y)=>cell(x,y,z,w)[0]));
    const all=(cubes?.options||[null]).flatMap((_,w)=>(layers?.options||[null]).flatMap((_,z)=>grid(z,w))),flat=all.flat().filter(value=>value!=null);
    const detail=(x,y,{z,w})=>{
      const [value,base]=cell(x,y,z,w);
      return [[rows,x],[columns,y]].map(([axis,index])=>axis.options[index]).join(' · ')+'\n'+(value==null?'Sin envíos':totals?count(value):unit+': '+formats[0](value)+' · '+count(base));
    };
    return styles.map(style=>{
      const label=representations.find(input=>input.value===style).getAttribute('aria-label');append(parent,'h4',label);
      const element=append(parent,'div');element.className='general-chart';element.dataset.layerChart=style;element.setAttribute('role','img');
      element.style.height=(style==='heat'?Math.max(330,rows.options.length*46+170):400)+'px';
      const high=Math.max(...(style==='stacked'?all.map(row=>row.reduce((sum,value)=>sum+value,0)):flat)),low=Math.min(...flat);
      const chart=mountChart(element,narrow=>{
        const option=ReportChartOptions.cross({row_options:options(rows),column_options:options(columns),table:{observed:grid(layer.place.z,layer.place.w)}},style);
        option.tooltip={trigger:'item',renderMode:'richText',confine:true,formatter:({value,dataIndex,seriesIndex})=>style==='heat'?detail(value[1],value[0],layer.place):detail(dataIndex,seriesIndex,layer.place)};
        if(style==='heat'){
          const least=totals?0:low;Object.assign(option.visualMap,{min:least,max:Math.max(high,least+(totals?1:.01))});
          option.series[0].label.formatter=({value})=>formats[0](value[2]);
          option.grid.top=15;if(narrow)option.xAxis.axisLabel.rotate=60;
        }else{
          Object.assign(option.yAxis,{name:unit,nameTextStyle:{align:'left'},...roundAxis(Math.min(0,low),Math.max(0,high),totals?1:0)});
          Object.assign(option.grid,{top:45,bottom:55});
        }
        return option;
      });
      layer.follow(()=>{element.setAttribute('aria-label',[label,...layer.chosen()].join('. '));chart.resize();});
      return chart;
    });
  }
  // Cada parte va en su propia tarjeta, con el mismo icono que el botón que la muestra.
  const block=(parent,icon,title)=>{
    const card=append(parent,'section'),heading=append(card,'h3'),mark=append(heading,'span',icon);
    card.className='review-card relation-block';mark.className='relation-icon';mark.setAttribute('aria-hidden','true');
    heading.append(title);return card;
  };
  // Las observadas y, con chi-cuadrado, las esperadas en otra tabla: las dos muestran el mismo valor de Z y de W.
  function observedTables(parent,cube,letters,withExpected,layer){
    const [rows,columns,layers,cubes]=cubeAxes(cube,letters);
    append(parent,'p',(withExpected?'Observadas: los envíos reales. Esperadas: los que habría en cada casilla si las preguntas no tuvieran relación.':'Cada casilla cuenta los envíos con esa combinación de respuestas.')
      +(cube.multiple?' Con selección múltiple, un envío puede contar en más de una casilla.':'')
      +(withExpected&&layers?' El resultado de arriba usa todos los valores de Z'+(cubes?' y W':'')+' juntos; las tablas muestran uno a la vez.':'')).className='field-hint';
    layer.controls(parent);
    const place=append(parent,'div'),tables=withExpected?[['Observadas (O)',whole],['Esperadas (E)',decimal]]:[['Observadas',whole]];place.className='cube-layers';
    layer.follow(()=>{
      place.replaceChildren();
      tables.forEach(([title,format],part)=>layerTable(place,{rows,columns,caption:[title,...layer.chosen()].join(' · ')},
        (x,y)=>[cubeCell(cube,x,y,layer.place.z,layer.place.w)[part]],[format]));
    });
    const unused=cube.dimensions.flatMap((axis,index)=>axis.unused.length?[letters[index].letter+': '+axis.unused.join(', ')]:[]);
    if(unused.length)append(parent,'p','Sin mostrar, porque ninguno de los envíos que contestaron '+asked(letters.length)+' las eligió: '+unused.join(' · ')+'.').className='field-hint';
  }
  // La misma tabla que trae el cruce de dos preguntas en los reportes.
  function chiSummary(parent,cube){
    const scroll=append(parent,'div'),table=append(scroll,'table');scroll.className='table-scroll';append(table,'caption','Resumen de chi-cuadrado');
    const head=append(append(table,'thead'),'tr'),body=append(table,'tbody');
    for(const text of ['Medida','Resultado'])append(head,'th',text).scope='col';
    for(const [label,value] of [['χ² calculado',decimal(cube.chi_square)],['χ² crítico (valor de la tabla)',decimal(cube.curve.critical)],['Grados de libertad',whole(cube.df)],
      ['Nivel de significancia (α)',decimal(cube.alpha)],['Valor p',probability(cube.p)],
      ['V de Cramér',cube.dimensions.length>2?'Solo se calcula con dos preguntas':cube.cramers_v==null?'No disponible':decimal(cube.cramers_v)]]){
      const row=append(body,'tr');append(row,'th',label).scope='row';append(row,'td',value);
    }
  }
  // Chi-cuadrado del cubo: resumen, conclusión, curva, observadas y esperadas y, cerrado, cómo se calculó.
  function cubeChi(box,cube,letters,names,layer){
    const count=cube.dimensions.length,axes=letters.map(item=>item.letter);
    const frequencies=()=>{append(box,'h4','Frecuencias observadas y esperadas');observedTables(box,cube,letters,true,layer);};
    if(!cube.df){
      append(box,'p',cube.multiple?'No se calcula: hay selección múltiple y un envío puede estar en varias casillas. Para este caso usa el barajado.'
        :cube.n?'No se puede calcular: todos dieron la misma respuesta en una de las preguntas.':'No se puede calcular: ningún envío tiene todas las respuestas.');
      if(cube.n)frequencies();
      return null;
    }
    if(cube.below_five)box.classList.add('chi-exploratory');
    chiSummary(box,cube);
    append(box,'p','χ² calculado '+decimal(cube.chi_square)+(cube.chi_square>cube.curve.critical?' > ':' < ')+'χ² crítico '+decimal(cube.curve.critical)).className='chi-comparison-values';
    const related=cube.p<cube.alpha,conclusion=append(box,'p');
    conclusion.className='chi-conclusion'+(related&&!cube.below_five?'':' shuffle-unclear');
    append(conclusion,'strong',cube.below_five?'Solo como referencia: '+cube.below_five+' de '+cube.cells+' casillas esperan menos de 5 envíos y este resultado no es fiable. Guíate por el barajado.'
      :related?(count===2?'Hay evidencia de relación entre las dos preguntas.':'Hay evidencia de que al menos dos de estas preguntas están relacionadas.')
      :'No hay evidencia suficiente de relación. Eso no demuestra que no exista.');
    const drawn=chiCurve(box,cube.curve,cube.below_five>0);
    frequencies();
    const how=append(box,'details');how.className='site-calculation-help';append(how,'summary','Ver cómo se calculó');
    append(how,'p','Hipótesis de partida (H₀): '+names+' no tienen relación. Alternativa (H₁): '+(count===2?'tienen relación.':'al menos dos tienen relación.')+' Se rechaza H₀ si p es menor que '+decimal(cube.alpha)+'.');
    append(how,'p','Esperada de cada casilla = total de '+axes.join(' × total de ')+' ÷ n'+['','²','³'][count-2]+'.');
    append(how,'p','χ² = suma de (observada − esperada)² ÷ esperada, en las '+cube.cells+' casillas.');
    append(how,'p','Grados de libertad = casillas − 1 − (opciones − 1) de cada pregunta = '+cube.cells+' − 1 − '+cube.dimensions.map(axis=>axis.options.length-1).join(' − ')+' = '+cube.df+'.');
    return drawn;
  }
  // Envíos y promedio de la cantidad en cada grupo que tiene datos.
  function groupTable(section,result,letters){
    const scroll=append(section,'div'),table=append(scroll,'table'),head=append(append(table,'thead'),'tr'),body=append(table,'tbody');
    scroll.className='table-scroll';table.className='group-table';
    for(const label of [...letters.slice(0,-1).map(item=>item.letter+' · '+VariableNames.of(item.label)),'Envíos','Promedio'+(result.numeric.unit?' ('+result.numeric.unit+')':'')])append(head,'th',label).scope='col';
    for(const cell of result.cells.filter(cell=>cell.numeric_n>0)){
      const row=append(body,'tr');
      for(const label of cell.labels)append(row,'th',label).scope='row';
      append(row,'td',wholeNumber.format(cell.numeric_n));append(row,'td',associationNumber.format(cell.mean));
    }
  }
  // Promedios en orden X, Y, Z, sin las opciones que no tienen datos.
  function groupAverages(result,letters){
    const sizes=result.dimensions.map(field=>field.options.length),used=sizes.map(()=>new Set());
    const position=index=>sizes.map((size,axis)=>Math.floor(index/sizes.slice(axis+1).reduce((all,next)=>all*next,1))%size);
    result.cells.forEach((cell,index)=>{if(cell.numeric_n>0)position(index).forEach((option,axis)=>used[axis].add(option));});
    const kept=used.map(options=>[...options].sort((a,b)=>a-b));
    return {axes:kept.map((options,axis)=>({letter:letters[axis].letter,name:letters[axis].letter+' · '+VariableNames.of(letters[axis].label),options:options.map(option=>result.dimensions[axis].options[option].label)})),
      cell:(...at)=>{const cell=result.cells[kept.reduce((index,options,axis)=>index*sizes[axis]+options[at[axis]],0)];return cell.numeric_n?[cell.mean,cell.numeric_n]:[null,null];},
      formats:[value=>associationNumber.format(value),count],totals:false,unit:'Promedio'+(result.numeric.unit?' ('+result.numeric.unit+')':'')};
  }
  // Relación entre 2, 3 o 4 preguntas: solo las partes marcadas.
  function relationship(preview,query,{result,relation:{letters,available,reason,cube,magnitude}},shown){
    const holder=append(preview,'div'),card=append(holder,'section'),drawn=[];holder.id='consultation-relation';card.className='review-card';
    append(card,'h3',query.title);
    for(const line of VariableNames.lines(letters.map(item=>item.label)))append(card,'p',line).className='original-question';
    if(query.presentation.comment)append(card,'p',query.presentation.comment).className='report-prose';
    lettersGuide(preview,letters);
    if(!available){append(card,'p',reason);return;}
    const joined=list=>list.map(item=>item.letter).join(', ').replace(/, ([^,]*)$/,(_,last)=>(last==='Y'?' e ':' y ')+last);
    const charts=shown.representations.filter(style=>style!=='table'),tabled=shown.representations.includes('table');
    if(cube){
      const count=cube.dimensions.length,names=joined(letters),axes=cubeAxes(cube,letters),layer=layerView(axes,cube.n,asked(count));
      append(card,'p','Base: '+wholeNumber.format(cube.n)+' envíos con respuesta en '+asked(count)+'.');
      if(count>2&&(shown.chi||shown.shuffle))append(card,'p','Las pruebas dicen si al menos dos están relacionadas, no cuáles: para saberlo, compáralas de a dos.'
        +(count>3?' Con cuatro preguntas quedan '+cube.empty+' de '+cube.cells+' casillas vacías: sirve para mirar los datos, no para sacar conclusiones.':'')).className='field-hint';
      if(shown.chi)drawn.push(cubeChi(block(holder,'χ²','Chi-cuadrado'),cube,letters,names,layer));
      if(shown.shuffle){
        const box=block(holder,'⇄','Barajado: ¿'+names+' tienen relación?');
        drawn.push(shuffleBlock(box,cube.shuffle,{yes:count===2?'La relación no parece casualidad.':'Al menos dos de estas preguntas están relacionadas; no parece casualidad.',
          no:count===2?'La relación puede ser casualidad: no alcanza para afirmarla.':'No alcanza para afirmar que estas preguntas estén relacionadas.'}));
        if(cube.multiple)append(box,'p','Hay selección múltiple: el barajado mueve juntas todas las respuestas de cada envío.').className='field-hint';
        append(box,'p',shuffleLimits).className='field-hint';
      }
      // Con chi-cuadrado las observadas ya salen junto a las esperadas.
      const table=tabled&&!shown.chi;
      if(cube.n&&(table||charts.length)){
        const box=block(holder,'▦',table?(charts.length?'Tabla y gráficos':'Frecuencias observadas'):'Gráficos');
        if(table)observedTables(box,cube,letters,false,layer);
        else{
          append(box,'p','Cantidad de envíos con cada combinación de respuestas.'+(cube.multiple?' Con selección múltiple, un envío puede contar en más de una.':'')).className='field-hint';
          layer.controls(box);
        }
        drawn.push(...layerCharts(box,{axes,cell:(...at)=>cubeCell(cube,...at),formats:[whole]},charts,layer));
      }
    }
    if(magnitude){
      const last=letters.at(-1),name=VariableNames.of(last.label),groups=letters.slice(0,-1);
      append(card,'p','Base: '+wholeNumber.format(magnitude.n??result.numeric_n)+' envíos con todos los datos.');
      if(shown.shuffle){
        const box=block(holder,'⇄','Barajado: ¿'+last.letter+' cambia según '+joined(groups)+'?');
        drawn.push(shuffleBlock(box,magnitude,{measure:'H',subject:'una diferencia entre grupos igual o mayor que la real',
          yes:name+' cambia de un grupo a otro; no parece casualidad.',no:'No alcanza para afirmar que '+name+' cambie de un grupo a otro.'}));
        append(box,'p','H compara el orden de los valores entre '+(groups.length===1?'las opciones de X':'las combinaciones')+', así un valor muy alto no decide por sí solo. '+shuffleLimits).className='field-hint';
      }
      if(result.numeric_n&&(tabled||charts.length)){
        const box=block(holder,'▦','Promedio de cada grupo'),data=groupAverages(result,groups),[rows,columns,layers]=data.axes,layer=layerView(data.axes,magnitude.n??result.numeric_n,asked(letters.length));
        layer.controls(box);
        if(tabled&&!layers)groupTable(box,result,letters);
        else if(tabled){
          const place=append(box,'div');
          layer.follow(()=>{place.replaceChildren();layerTable(place,{rows,columns,caption:layer.chosen()[0]+' · '+data.unit,totals:false},(x,y)=>data.cell(x,y,layer.place.z),data.formats);});
        }
        drawn.push(...layerCharts(box,data,charts,layer));
      }
    }
    keepSize(drawn);
  }
  // Redibuja los gráficos al cambiar el tamaño de la ventana y los cierra al cambiar de consulta.
  function keepSize(drawn,charts){
    const resize=()=>drawn.forEach(item=>item?.resize());window.addEventListener('resize',resize);
    dispose=()=>{window.removeEventListener('resize',resize);charts?.();drawn.forEach(item=>item?.dispose());};
    dispose.resize=()=>{charts?.resize();resize();};
  }
  // El cruce llega completo, igual que en los reportes; aquí se deja solo lo marcado, cada parte en su tarjeta.
  function comparison(holder,{result,html,curve,shuffle},{chi,shuffle:shuffled,representations:shown}){
    holder.innerHTML=html;
    const find=(parent,selector,start)=>[...parent.querySelectorAll(selector)].find(element=>element.textContent.startsWith(start));
    const card=holder.querySelector('section'),summary=card.querySelector('.chi-comparison'),detail=card.querySelector('.chi-square-details'),technical=card.querySelector('.cross-technical');
    const help=card.querySelector('.stat-help'),chiHelp=[],data=[],drawn=[];
    for(let item=find(help,'strong','¿Se puede ejecutar');item;item=item.nextElementSibling)chiHelp.push(item);
    for(let item=find(card,':scope > p','Conteo;');item!==detail;item=item.nextElementSibling)data.push(item);
    const [purpose,reading]=help.querySelectorAll('p');purpose.textContent='Describe los datos: no demuestra que una cosa cause la otra.';
    if(!shown.includes('heat'))reading.textContent='Cada celda cuenta envíos con ambas respuestas.';
    for(const expected of [...card.querySelectorAll('td > span')].filter(span=>span.textContent.startsWith('Esperada:'))){expected.previousElementSibling.remove();expected.remove();}
    data[0].textContent='Cada celda: conteo y porcentajes de fila, de columna y del total. «Sin base» aparece cuando no hay envíos.';
    if(chi){
      const place=block(holder,'χ²','Chi-cuadrado'),table=(start,title)=>{const caption=find(detail,'caption',start);caption.textContent=title;return caption.closest('.table-scroll');};
      const observed=table('Matriz de frecuencias observadas','Observadas (O)'),expected=table('Tabla de frecuencias esperadas','Esperadas (E); no son datos reales');
      observed.previousElementSibling.remove();observed.previousElementSibling.remove();
      place.append(summary);summary.querySelector('h3').remove();
      if(curve?.points)drawn.push(chiCurve(summary,curve,result.table.exploratory));
      append(summary,'h4','Frecuencias observadas y esperadas');
      append(summary,'p','Observadas: los envíos reales. Esperadas: los que habría en cada casilla si las dos preguntas no tuvieran relación.').className='field-hint';
      const pair=append(summary,'div');pair.className='cube-layers';pair.append(observed,expected);
      const how=append(summary,'details');how.className='site-calculation-help';append(how,'summary','Ver cómo se calculó');
      how.append(detail,...chiHelp);
    }else{
      detail.remove();chiHelp.forEach(item=>item.remove());
      const percentages=help.querySelector('details');percentages.querySelector('summary').textContent='Cómo leer los porcentajes';percentages.lastElementChild.remove();
      technical.querySelector('summary').textContent='Ver detalle técnico';
      for(const line of technical.querySelectorAll('p'))if(!/^(Estados de pares|Huella)/.test(line.textContent))line.remove();
      const memberships=find(card,':scope > p','Pertenencias a celdas');
      if(memberships)memberships.textContent=memberships.textContent.replace(' Chi-cuadrado deshabilitado para selección múltiple.','');
    }
    root.dataset.crossExploratory=String(!!result?.table?.exploratory);
    if(shuffled&&shuffle?.status){
      const box=block(holder,'⇄','Barajado');box.id='consultation-shuffle';
      drawn.push(shuffleBlock(box,shuffle,{yes:'La relación no parece casualidad.',no:'La relación puede ser casualidad: no alcanza para afirmarla.'}));
      append(box,'p',shuffleLimits+' Este bloque se ve solo aquí: todavía no se copia a los reportes.').className='field-hint';
    }
    const tabled=shown.includes('table');
    if(shown.length)block(holder,'▦',!tabled?'Gráficos':shown.length>1?'Tabla y gráficos':'Tabla').append(...data);else data.forEach(item=>item.remove());
    if(tabled)holder.prepend(MultivariableTabulation.comparisonView(result,view));
    lettersGuide(holder,[{letter:'X',label:result.row_label,role:'filas'},{letter:'Y',label:result.column_label,role:'columnas'}]);
    keepSize(drawn,window.ReportCharts(holder,{analysis:{result:{variables:[]}},crosses:[{result}]}));
  }
  function scatter(holder,result){
    result=VariableNames.chart(result);
    const section=append(holder,'section');section.className='review-card';
    append(section,'h3',result.title);
    for(const line of result.question_lines)append(section,'p',line).className='original-question';
    if(result.comment)append(section,'p',result.comment);
    append(section,'p',result.method);
    append(section,'p',result.n+' pares con valor · '+result.excluded+' excluidos');
    if(result.available){
      const chart=append(section,'div');chart.className='general-chart';chart.dataset.reportAdvanced='0';
      chart.setAttribute('role','img');chart.setAttribute('aria-label','Dispersión de '+result.x_label+' y '+result.y_label);
    }
    const details=append(section,'details');append(details,'summary','Ver tabla de pares');
    const table=append(details,'table'),head=append(append(table,'thead'),'tr'),body=append(table,'tbody');
    for(const label of [result.x_label+' · '+result.x_unit,result.y_label+' · '+result.y_unit,'Frecuencia'])append(head,'th',label).scope='col';
    for(const point of result.points){
      const row=append(body,'tr');
      for(const value of point)append(row,'td',value);
    }
    dispose=window.ReportCharts(holder,{advanced_charts:[result]});
  }
  // Los gráficos de la tabulación con su título: barras agrupadas o apiladas, un punto por envío y promedios.
  function tabulationCharts(holder,current){
    const chart=current(),draw=()=>window.ReportCharts(holder,{advanced_charts:[current()]});
    const heading=(before,text,note)=>{
      const block=document.createElement('div');block.className='tabulation-chart-heading';append(block,'h4',text);
      if(note)append(block,'p',note).className='field-hint';
      before.before(block);return block;
    };
    const bars=holder.querySelector('[data-tabulation-metric="frequency"]'),means=holder.querySelector('[data-tabulation-metric="mean"]');
    const multiple=chart.multiple?'Con selección múltiple, un envío puede contar en más de una combinación.':'';
    if(!bars)return draw;
    if(ReportChartOptions.tabulationGroups(chart)){
      const block=heading(bars,'Barras: envíos por combinación',multiple),choices=append(block,'div');
      choices.className='draft-actions';choices.setAttribute('role','group');choices.setAttribute('aria-label','Tipo de barras');
      for(const [metric,label] of [['frequency','Agrupadas'],['stacked','Apiladas']]){
        const button=append(choices,'button',label);button.type='button';button.className='button button-outline';
        button.setAttribute('aria-pressed',String(metric===view.bars));
        button.addEventListener('click',()=>{
          view.bars=metric;bars.dataset.tabulationMetric=metric;
          for(const other of choices.children)other.setAttribute('aria-pressed',String(other===button));
          dispose();dispose=draw();
        });
      }
      bars.dataset.tabulationMetric=view.bars;
    }
    if(chart.points?.points?.length){
      const scroll=document.createElement('div'),points=append(scroll,'div'),{x}=ReportChartOptions.pointAxes(chart);
      scroll.className='tabulation-points';points.className='general-chart';points.dataset.reportAdvanced='0';points.dataset.tabulationMetric='points';
      points.style.minWidth=chart.dimensions[x].options.length*110+90+'px';
      points.setAttribute('role','img');points.setAttribute('aria-label',chart.title+' · Un punto por envío; tabla equivalente disponible');
      bars.after(scroll);
      heading(scroll,'Puntos: cada punto es un envío','Base: '+chart.numeric_n+' envíos con todos los datos.'
        +(chart.numeric_excluded?' No aparecen '+chart.numeric_excluded+' sin valor numérico.':'')+' La línea marca el promedio.'
        +(multiple&&' Con selección múltiple, un envío puede aparecer en más de un punto.')
        +(chart.strata?.length>1?' Este total junta envíos de distinto origen.':''));
    }
    if(means)heading(means,'Promedio por combinación');
    return draw;
  }
  // Con tres o cuatro categorías los gráficos muestran un solo valor de Z y de W. Los que no tienen envíos no se recorren: se nombran aparte.
  function stepTabulation(place,chart){
    const named=VariableNames.chart(chart),fields=chart.dimensions.slice(2);
    const filled=(option,axis)=>chart.cells.some(cell=>cell.frequency>0&&String(cell.codes[axis])===String(option.value));
    const kept=fields.map((field,i)=>[...field.options.keys()].filter(index=>filled(field.options[index],i+2)));
    const layer=layerView([,,...fields.map((field,i)=>({name:named.dimensions[i+2].label,options:kept[i].map(index=>field.options[index].label)}))],
      chart.eligible_submissions,chart.numeric?chart.dimensions.map((_,i)=>chart.letters[i]).join(', ').replace(/, ([^,]*)$/,' y $1'):asked(chart.dimensions.length));
    const groups=ReportChartOptions.tabulationGroups(chart),means=chart.cells.filter(cell=>cell.numeric_n>0).map(cell=>cell.mean);
    const scale={frequency:roundAxis(0,Math.max(...chart.cells.map(cell=>cell.frequency)),1),
      stacked:groups&&roundAxis(0,Math.max(...groups.labels.map((_,row)=>groups.values.reduce((sum,values)=>sum+(values[row]||0),0))),1),
      mean:means.length?roundAxis(Math.min(0,...means),Math.max(0,...means)):null};
    const current=()=>({...MultivariableTabulation.slice(chart,kept[0][layer.place.z],kept[1]?.[layer.place.w]),scale});
    const top=document.createDocumentFragment();
    append(top,'p','Los gráficos muestran un valor de Z'+(fields[1]?' y uno de W':'')+' a la vez. Las tablas de arriba los tienen todos.').className='field-hint';
    layer.controls(top);
    const unused=fields.flatMap((field,i)=>kept[i].length<field.options.length
      ?[chart.letters[i+2]+': '+field.options.filter((_,index)=>!kept[i].includes(index)).map(option=>option.label).join(', ')]:[]);
    if(unused.length)append(top,'p','Sin gráfico, porque no tienen envíos: '+unused.join(' · ')+'.').className='field-hint';
    place.before(top);
    return {layer,current};
  }
  // Las tablas salen completas, como en los reportes. Las letras y el valor de Z y de W son solo de los gráficos.
  function tabulation(holder,result,query,{points,letters}){
    const full={...result,title:query.title,id:'consulta',comment:query.presentation.comment},chart={...full,points,letters:letters.map(item=>item.letter)};
    // Con un solo origen, separar por origen repetiría las mismas tablas: basta con nombrarlo.
    const origins=result.strata||[];
    holder.innerHTML=MultivariableTabulation.html(full,0,document,origins.length>1);
    if(origins.length===1)append(holder.querySelector('section'),'p','Origen de todos los envíos: '+origins[0].origin+'.').className='field-hint';
    const options=document.createElement('details');options.className='combination-view-options';options.open=view.open;
    append(options,'summary','Opciones de vista');holder.prepend(options);
    options.addEventListener('toggle',()=>{view.open=options.open;});
    for(const [key,label] of [['nonzero','Mostrar solo combinaciones con datos'],['group','Agrupar celdas repetidas']]){
      const wrapper=append(options,'label'),input=append(wrapper,'input');
      input.type='checkbox';input.checked=view[key];wrapper.append(document.createTextNode(' '+label));
      input.addEventListener('change',()=>{view[key]=input.checked;MultivariableTabulation.updateCombinationView(holder,view);});
    }
    MultivariableTabulation.updateCombinationView(holder,view);
    const first=holder.querySelector('[data-tabulation-metric]');
    if(!first)return;
    lettersGuide(holder,letters,first);
    const step=chart.dimensions.length>2?stepTabulation(first,chart):null,draw=tabulationCharts(holder,()=>step?step.current():chart);
    const update=()=>{dispose?.();dispose=draw();};
    if(step)step.layer.follow(update);else update();
  }
  async function preview(){
    if(!canPreview())return;
    invalidate();
    const token=serial,query=buildQuery(),active=frame,relating=relational();
    busy=true;$('preview-button').disabled=true;$('status').textContent='Calculando…';
    try{
      const response=await request(active.slug,'preview',{body:{frameId:active.id,query,...(relating?{relation:true}:{})}});
      if(token!==serial)return;
      painting=()=>{
        const holder=$('preview'),parts={...tests(),representations:visibleRepresentations()};
        dispose?.();dispose=null;holder.replaceChildren();
        if(relating)relationship(holder,query,response,parts);
        else if(query.type==='cross')comparison(holder,response,parts);
        else if(query.type==='scatter')scatter(holder,response.result);
        else tabulation(holder,response.result,query,response);
      };
      painting();
      // Los reportes todavía no tienen el cubo, y un cruce guardado necesita al menos una representación.
      const shown=chosenRepresentations(),storable=!relating&&(type!=='cross'||shown.length>0);
      if(storable)last={frameId:active.id,query,expectedHash:response.hash};
      $('save').disabled=$('report').disabled=!storable;
      $('status').textContent=storable?'Vista previa de la consulta.':relating?'Vista previa. Esta comparación todavía no se guarda ni se añade al análisis.'
        :'Vista previa. Para guardarla o añadirla al análisis, marca también Tabla o un gráfico.';
    }catch(error){if(token===serial)$('status').textContent=error.message;}
    finally{if(token===serial){busy=false;$('preview-button').disabled=!canPreview();}}
  }
  function associationTable(holder,pairs,labels){
    const table=append(append(holder,'div'),'table'),head=append(append(table,'thead'),'tr'),body=append(table,'tbody');
    table.parentElement.className='association-table';
    for(const label of ['Preguntas','Relación (0 a 1)','Envíos','Barajado','Chi-cuadrado','Cruce'])append(head,'th',label).scope='col';
    for(const pair of pairs){
      const row=append(body,'tr'),name=labels.get(pair.row)+' × '+labels.get(pair.column);
      append(row,'td',name);
      append(row,'td',pair.v==null?'—':associationNumber.format(pair.v));append(row,'td',pair.n);append(row,'td',shuffleVerdict(pair));append(row,'td',pair.note);
      const open=append(append(row,'td'),'button','Abrir');
      open.type='button';open.className='button button-outline';open.setAttribute('aria-label','Abrir el cruce '+name);
      open.addEventListener('click',()=>openPair(pair.row,pair.column));
    }
  }
  function closeMapView(){
    mapRequest++;mapView?.dispose();mapView=null;$('map-content').replaceChildren();$('map-status').textContent='';
  }
  function drawMap(data,frameId){
    const holder=$('map-content'),labels=new Map(data.questions.map((question,index)=>[question.id,(index+1)+' · '+question.label]));
    const related=data.pairs.filter(pair=>pair.v!=null),clear=related.filter(pair=>pair.p<.05).length,reliable=related.filter(pair=>pair.reliable).length;
    $('map-status').textContent=data.questions.length+' preguntas · '+data.pairs.length+' pares · '+clear+(clear===1?' no parece':' no parecen')+' casualidad según el barajado · '+reliable+' con datos suficientes para chi-cuadrado.';
    if(!related.length){append(holder,'p','Todavía no hay respuestas suficientes para comparar preguntas.');return {frameId,resize(){},dispose(){}};}
    append(holder,'p','✓ = no parece casualidad según el barajado (p menor que 0,05). Sin ✓ = puede ser casualidad. Gris = sin calcular o la misma pregunta. Aquí se hacen 2.000 mezclas por pareja; al abrir el cruce, 10.000.').className='field-hint';
    const element=append(append(holder,'div'),'div');
    element.parentElement.className='association-scroll';element.className='association-chart';
    element.style.height=(data.questions.length*26+90)+'px';element.style.maxWidth=(data.questions.length*70+300)+'px';
    element.setAttribute('role','img');element.setAttribute('aria-label','Mapa de asociaciones entre '+data.questions.length+' preguntas. Los mismos valores están en la tabla.');
    const chart=echarts.init(element),resize=()=>chart.resize();
    chart.setOption(associationMapOption(data,holder.clientWidth>0&&holder.clientWidth<600?130:275));
    chart.on('click',({data:{value:[column,row]}})=>openPair(data.questions[row].id,data.questions[column].id));
    window.addEventListener('resize',resize);
    append(holder,'h3','Las relaciones más fuertes');
    append(holder,'p','Primero las más difíciles de atribuir a la casualidad y, si empatan, las de relación más fuerte (0,10 o más). Ojo: '+(related.length<20?'al comparar varios pares, alguno puede pasar la prueba solo por azar':'al comparar '+related.length+' pares, cerca de '+Math.round(related.length*.05)+' pueden pasar la prueba solo por azar')+'. Abre el cruce antes de sacar una conclusión; relación no significa causa.');
    if(data.strongest.length)associationTable(holder,data.strongest,labels);else append(holder,'p','Ningún par pasa la prueba.');
    const details=append(holder,'details');append(details,'summary','Ver todos los pares en una tabla');
    associationTable(details,data.pairs,labels);
    return {frameId,resize,dispose(){window.removeEventListener('resize',resize);chart.dispose();}};
  }
  async function openMap(){
    if(mapOpen&&mapView)return;
    mapOpen=true;renderQuestions();
    if(mapView?.frameId===frame.id){mapView.resize();return;}
    closeMapView();
    const token=mapRequest,active=frame,status=$('map-status');
    if(!active.allowsIndependence){
      status.textContent='Estos datos mezclan versiones u orígenes. Elige una sola versión y un solo origen de los envíos para ver el mapa.';return;
    }
    status.textContent='Calculando…';
    try{
      const data=await request(active.slug,'asociaciones',{params:{frameId:active.id}});
      if(token===mapRequest)mapView=drawMap(data,active.id);
    }catch(error){if(token===mapRequest)status.textContent=error.message;}
  }
  function openPair(row,column){
    startQuery('cross',[row,column]);void preview();
    $('mode').scrollIntoView({block:'start'});
  }
  function renderSaved(){
    const list=$('saved');list.replaceChildren();
    const entries=saved.filter(entry=>!entry.type||(type==='tabulation')===(entry.type==='tabulation'));
    if(!entries.length)append(list,'li','Aún no hay configuraciones guardadas.');
    for(const entry of entries){
      const row=append(list,'li'),check=append(row,'input'),button=append(row,'button',entry.name);
      check.type='checkbox';check.value=entry.id;check.setAttribute('aria-label','Marcar '+entry.name);
      check.addEventListener('change',syncSavedSelection);
      button.type='button';button.className='button button-outline';
      button.addEventListener('click',()=>openPicker(entry.id));
    }
    syncSavedSelection();
  }
  const savedChecks=()=>[...$('saved').querySelectorAll('input[type="checkbox"]')];
  function syncSavedSelection(){
    const checks=savedChecks(),count=checks.filter(input=>input.checked).length;
    $('select-saved').disabled=!checks.length;
    $('select-saved').checked=!!checks.length&&count===checks.length;
    $('select-saved').indeterminate=count>0&&count<checks.length;
    $('remove-saved').disabled=!count;
  }
  $('select-saved').addEventListener('change',()=>{
    savedChecks().forEach(input=>{input.checked=$('select-saved').checked;});syncSavedSelection();
  });
  $('remove-saved').addEventListener('click',async ()=>{
    const ids=savedChecks().filter(input=>input.checked).map(input=>input.value);
    if(!ids.length||!window.confirm('¿Quitar las configuraciones seleccionadas?'))return;
    $('remove-saved').disabled=true;
    try{
      ({saved}=await request(frame.slug,'quitar-configuraciones',{body:ids}));
      if(ids.includes(editingRecipe))editingRecipe=null;
      renderSaved();$('saved-status').textContent='Configuraciones quitadas.';
    }catch(error){$('saved-status').textContent=error.message;syncSavedSelection();}
  });
  const analysisPanel=$('analysis-panel'),attachedList=$('attached'),attachedStatus=$('attached-status');
  const attachedChecks=()=>[...attachedList.querySelectorAll('input[type="checkbox"]')];
  let attachedRequest=0;
  function syncAttachedSelection(){
    const checks=attachedChecks(),count=checks.filter(input=>input.checked).length;
    $('select-attached').checked=!!checks.length&&count===checks.length;
    $('select-attached').indeterminate=count>0&&count<checks.length;
    $('select-attached').disabled=!checks.length;$('detach').disabled=!count;
  }
  function renderAttached(queries,analysisId){
    attachedList.replaceChildren();
    for(const entry of queries.filter(entry=>(type==='tabulation')===(entry.query.type==='tabulation'))){
      const row=append(attachedList,'li'),check=append(row,'input'),button=append(row,'button',entry.query.title);
      check.type='checkbox';check.value=entry.id;check.setAttribute('aria-label','Marcar '+entry.query.title);
      check.addEventListener('change',syncAttachedSelection);
      button.type='button';button.className='button button-outline';
      button.addEventListener('click',()=>{
        editingAttachment={id:entry.id,analysisId};
        editingRecipe=null;loadQuery(entry.query);
        void preview();
      });
    }
    if(!attachedList.children.length)append(attachedList,'li','No hay consultas adjuntas en esta vista.');
    syncAttachedSelection();
  }
  async function loadAttached(){
    const analysisId=$('analyses').value,token=++attachedRequest;
    attachedList.replaceChildren();syncAttachedSelection();
    if(!analysisId)return;
    try{
      const {queries}=await request(frame.slug,'adjuntas',{params:{frameId:frame.id,analysisId}});
      if(token===attachedRequest)renderAttached(queries,analysisId);
    }catch(error){if(token===attachedRequest)attachedStatus.textContent=error.message;}
  }
  analysisPanel.addEventListener('toggle',async ()=>{
    if(!analysisPanel.open)return;
    const active=frame;attachedStatus.textContent='Cargando análisis…';
    try{
      const {analyses}=await request(frame.slug,'analisis',{params:{frameId:frame.id}});
      if(active!==frame||!analysisPanel.open)return;
      const select=$('analyses');select.replaceChildren();
      for(const analysis of analyses)append(select,'option',analysis.title).value=analysis.id;
      attachedStatus.textContent=analyses.length?'':'Todavía no hay análisis de este corte.';
      await loadAttached();
    }catch(error){attachedStatus.textContent=error.message;}
  });
  $('analyses').addEventListener('change',loadAttached);
  $('select-attached').addEventListener('change',()=>{
    attachedChecks().forEach(input=>{input.checked=$('select-attached').checked;});syncAttachedSelection();
  });
  $('detach').addEventListener('click',async ()=>{
    const ids=attachedChecks().filter(input=>input.checked).map(input=>input.value),analysisId=$('analyses').value;
    if(!ids.length||!window.confirm('¿Quitar las consultas seleccionadas de este análisis?'))return;
    $('detach').disabled=true;
    try{
      await request(frame.slug,'adjuntas',{params:{frameId:frame.id,analysisId},body:ids});
      if(ids.includes(editingAttachment?.id)){editingAttachment=null;$('report').textContent='Añadir al análisis';}
      await loadAttached();
      attachedStatus.textContent='Consultas quitadas del análisis.';
    }catch(error){attachedStatus.textContent=error.message;syncAttachedSelection();}
  });
  const pickerDialog=$('picker');
  function resetReview(){
    $('review-label').hidden=true;$('reviewed').checked=false;$('picker-status').textContent='';
  }
  function populateCuts(){
    resetReview();
    const options=picker.surveys.find(item=>item.slug===$('survey').value)?.cuts||[];
    $('cut').replaceChildren();
    options.forEach(item=>{append($('cut'),'option',item.name).value=item.id;});
    $('apply').disabled=!options.length;
  }
  async function openPicker(recipeId){
    picker={recipeId,surveys:[]};
    $('survey').replaceChildren();populateCuts();
    pickerDialog.showModal();$('picker-status').textContent='Buscando encuestas y cortes compatibles…';
    const active=frame;
    try{
      const data=await request(active.slug,'compatibles',{params:{recipeId,frameId:active.id}});
      if(!pickerDialog.open||picker.recipeId!==recipeId)return;
      picker.surveys=data.surveys;
      data.surveys.forEach(item=>{append($('survey'),'option',item.title).value=item.slug;});
      if(data.surveys.some(item=>item.slug===active.slug))$('survey').value=active.slug;
      populateCuts();
      if(!data.surveys.length)$('picker-status').textContent='No hay encuestas compatibles con estas preguntas.';
    }catch(error){$('picker-status').textContent=error.message;}
  }
  $('survey').addEventListener('change',populateCuts);
  $('cut').addEventListener('change',()=>{resetReview();$('apply').disabled=!$('cut').value;});
  $('reviewed').addEventListener('change',()=>{$('apply').disabled=!$('reviewed').checked;});
  $('picker-form').addEventListener('submit',async event=>{
    event.preventDefault();$('apply').disabled=true;
    try{
      const applied=await request(frame.slug,'aplicar',{body:{frameId:frame.id,recipeId:picker.recipeId,
        survey:$('survey').value,target:$('cut').value,reviewed:$('reviewed').checked}});
      if(applied.warnings){
        $('picker-status').textContent=applied.warnings.join(' ');
        $('review-label').hidden=false;
        return;
      }
      frame=applied.frame;editingAttachment=null;attachedRequest++;
      analysisPanel.open=false;
      editingRecipe=picker.recipeId;
      loadQuery(applied.query);pickerDialog.close();await preview();
    }catch(error){$('picker-status').textContent=error.message;$('apply').disabled=false;}
  });
  function loadQuery(query){
      type=query.type;selection=[...query.questions];quickCuts.clear();
      cuts=Object.assign(Object.create(null),query.cuts);mean=query.mean;
      const style=query.presentation||{};
      $('comment').value=style.comment||'';
      assumptionsTouched=true;
      $('independent').checked=!!style.assumeIndependent;
      $('exploratory').checked=!!style.exploratorySmallCounts;
      $('exploratory').disabled=!$('independent').checked;
      for(const input of representations)input.checked=(style.representations||['table','heat']).includes(input.value);
      view.nonzero=style.nonzero??true;view.group=style.group??true;
      $('title').value=query.title;
      $('report').textContent=editingAttachment?'Actualizar en el análisis':'Añadir al análisis';
      renderQuestions();renderSaved();
  }
  $('title').addEventListener('input',schedulePreview);
  for(const button of $('mode').querySelectorAll('[data-consultation-mode]')){
    button.addEventListener('click',()=>{
      const mode=button.dataset.consultationMode;
      if(mode==='map')void openMap();
      else if(type!==mode)startQuery(mode,[]);
      else if(mapOpen){mapOpen=false;renderQuestions();dispose?.resize?.();}
    });
  }
  function startQuery(mode,questions){
    mapOpen=false;
    type=mode;selection=questions;cuts=Object.create(null);mean=null;quickCuts.clear();editingRecipe=null;editingAttachment=null;
    $('report').textContent='Añadir al análisis';
    $('title').value='';$('comment').value='';invalidate();renderQuestions();
  }
  $('comment').addEventListener('input',schedulePreview);
  $('search').addEventListener('input',renderQuestions);
  $('exploratory').addEventListener('change',()=>{assumptionsTouched=true;});
  $('independent').addEventListener('change',()=>{
    assumptionsTouched=true;
    $('exploratory').disabled=!$('independent').checked;
    if($('exploratory').disabled)$('exploratory').checked=false;
  });
  for(const input of [...representations,$('independent'),$('exploratory')]){
    input.addEventListener('change',()=>{
      if(relational())repaint();else schedulePreview();
      renderQuestions();
    });
  }
  function currentPreview(){
    return {...last,query:{...last.query,presentation:{...last.query.presentation,nonzero:view.nonzero,group:view.group}}};
  }
  $('preview-button').addEventListener('click',preview);
  $('shuffle-tile').addEventListener('click',()=>{view.shuffle=!view.shuffle;syncIndependenceTile();repaint();});
  $('independence-tile').addEventListener('click',()=>{
    const check=$('independent');
    check.checked=!check.checked;check.dispatchEvent(new Event('change',{bubbles:true}));
  });
  $('save').addEventListener('click',()=>{
    $('save-status').textContent='';$('name').value=saved.find(entry=>entry.id===editingRecipe)?.name||last.query.title;
    $('replace-label').hidden=!editingRecipe;$('replace').checked=false;$('save-dialog').showModal();
  });
  $('save-form').addEventListener('submit',async event=>{
    event.preventDefault();
    const button=event.submitter;if(button)button.disabled=true;
    try{
      const result=await request(frame.slug,'save',{body:{...currentPreview(),name:$('name').value,recipeId:$('replace').checked?editingRecipe:null}});
      saved=result.saved;renderSaved();$('save-dialog').close();$('status').textContent='Configuración guardada.';
    }catch(error){$('save-status').textContent=error.message;}
    finally{if(button)button.disabled=false;}
  });
  const reportDialog=$('report-dialog'),reportList=$('report-list'),reportStatus=$('report-status');
  let destinationRequest=0,sendingReport=false,newAnalysisId='';
  const reportDate=new Intl.DateTimeFormat('es-BO',{dateStyle:'medium',timeStyle:'short',timeZone:'America/La_Paz'});
  function setReportBusy(busy){
    $('report-new').disabled=busy;$('report-cancel').disabled=busy;
    reportList.querySelectorAll('button').forEach(button=>{button.disabled=busy;});
  }
  async function sendToReport(destination){
    if(!last||sendingReport)return;
    sendingReport=true;setReportBusy(true);reportStatus.textContent='Adjuntando al análisis…';
    try{
      const attachmentId=editingAttachment?.analysisId===destination?editingAttachment.id:null;
      const result=await request(frame.slug,'adjuntar',{body:{...currentPreview(),destination,newAnalysisId,attachmentId}});
      const link=$('open-analysis');link.href=result.url;link.hidden=false;
      $('status').textContent=attachmentId?'Consulta actualizada en el análisis.':'Consulta adjuntada al análisis.';
      editingAttachment=null;$('report').textContent='Añadir al análisis';
      if(analysisPanel.open)void loadAttached();
      reportDialog.close();
    }catch(error){reportStatus.textContent=error.message;}
    finally{sendingReport=false;setReportBusy(false);}
  }
  $('report-new').addEventListener('click',()=>sendToReport('new'));
  $('report-cancel').addEventListener('click',()=>reportDialog.close());
  reportDialog.addEventListener('cancel',event=>{if(sendingReport)event.preventDefault();});
  $('report').addEventListener('click',async ()=>{
    if(!last||reportDialog.open)return;
    if(editingAttachment){
      reportStatus.textContent='';reportList.replaceChildren();$('report-source').textContent=$('source').textContent;
      $('report-new').hidden=true;reportDialog.showModal();
      await sendToReport(editingAttachment.analysisId);return;
    }
    $('report-new').hidden=false;
    const token=++destinationRequest;
    newAnalysisId='';
    reportList.replaceChildren();$('report-new').disabled=true;
    $('report-source').textContent=$('source').textContent;
    reportStatus.textContent='Buscando análisis compatibles…';
    reportDialog.showModal();
    try{
      const result=await request(frame.slug,'analisis',{params:{frameId:frame.id}});
      if(!reportDialog.open||token!==destinationRequest)return;
      newAnalysisId=result.newAnalysisId;
      reportStatus.textContent=result.analyses.length?'Elige un análisis del mismo corte.':'No hay análisis guardados compatibles con este corte.';
      for(const item of result.analyses){
        const entry=append(reportList,'li'),button=append(entry,'button',item.title);
        button.type='button';button.className='button button-outline';
        append(entry,'small',reportDate.format(new Date(item.createdAt)));
        button.addEventListener('click',()=>sendToReport(item.id));
      }
    }catch(error){if(reportDialog.open&&token===destinationRequest)reportStatus.textContent=error.message;}
    finally{if(reportDialog.open&&token===destinationRequest)$('report-new').disabled=!newAnalysisId;}
  });
  for(const button of root.querySelectorAll('[data-close]'))button.addEventListener('click',()=>$(button.dataset.close.slice('consultation-'.length)).close());
  renderQuestions();renderSaved();
  return {frameId:frame.id,resize:()=>{dispose?.resize?.();mapView?.resize();},dispose:()=>{invalidate();closeMapView();}};
}
if(typeof module!=='undefined')module.exports={associationMapOption,chiCurveOption,shuffleOption};
if(typeof document!=='undefined')mountResultsConsultation(document.querySelector('[data-consultation]'));
