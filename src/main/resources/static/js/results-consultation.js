'use strict';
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
  let previewTimer;
  const quickCuts=new Map();
  let editingRecipe=null,editingAttachment=null;
  const view={open:false,nonzero:true,group:true};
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
        button.type="button";button.dataset.representation=input.value;button.title=label;
        button.setAttribute("aria-pressed",String(input.checked));
        const icon=append(button,"span",representationIcons[input.value]);icon.className="representation-icon";icon.setAttribute("aria-hidden","true");
        append(button,"span",label);
        button.addEventListener("click",()=>{
          input.checked=!input.checked;input.dispatchEvent(new Event("change",{bubbles:true}));
          host.querySelector("[data-representation=\""+input.value+"\"]")?.focus();
        });
      }
    }
    const help=append(host,"p","Puedes activar varias representaciones. Resaltado: seleccionado; apagado: disponible.");help.className="representation-help";
    if(focused)host.querySelector("[data-representation=\""+focused+"\"]")?.focus();
  }
  function syncIndependenceTile(){
    const tile=$("independence-tile"),check=$("independent");if(!tile)return;
    tile.replaceChildren();
    const icon=append(tile,"span","χ²");icon.className="representation-icon";icon.setAttribute("aria-hidden","true");
    append(tile,"span","Independencia");
    tile.disabled=check.disabled;tile.setAttribute("aria-pressed",String(check.checked));
    tile.title=check.disabled?"Este corte combina estratos: selecciona una versión y un origen para evaluar chi-cuadrado."
      :"Asumir independencia de las observaciones: "+(check.checked?"activada":"desactivada");
    tile.setAttribute("aria-label",tile.title);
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
    serial++;last=null;dispose?.();dispose=null;$('preview').replaceChildren();
    $('status').textContent='';
    $('open-analysis').hidden=true;
    $('save').disabled=true;$('report').disabled=true;
  }
  const question=id=>frame.questions.find(item=>item.id===id);
  const isMean=id=>type==='tabulation'&&question(id)?.numeric&&!cuts[id];
  const allowedDefault=item=>item&&(type==='scatter'?item.numeric:
    item.eligible||type==='tabulation'&&(item.numeric||item.type==='checkbox'||item.terms));
  const canPreview=()=>selection.length>=2&&selection.filter(isMean).length+Number(selection.includes(mean))<=1
    &&(type!=='cross'||chosenRepresentations().length>0);
  function checkApplicability(base){
    const exploratory=$('exploratory').checked;
    const key=type==='cross'&&frame.allowsIndependence&&$('independent').checked&&base?.eligible&&!cuts[base.id]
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
  function schedulePreview(){
    invalidate();
    if(canPreview())previewTimer=setTimeout(preview,300);
  }
  function applyCut(id,cut,average=mean===id){
      if(cut){
        cuts[id]=cut;
        if(!selection.includes(id)&&selection.length<(type==='cross'?2:4))selection.push(id);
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
    const active=Object.fromEntries(ids.map(id=>[id,cuts[id]||(type==='tabulation'&&question(id)?.terms?{source:'terms'}:null)]).filter(([,cut])=>cut));
    const presentation={comment:$('comment').value,nonzero:view.nonzero,group:view.group};
    if(type==='cross'){
      presentation.representations=chosenRepresentations();
      presentation.assumeIndependent=$('independent').checked;
      presentation.exploratorySmallCounts=$('exploratory').checked;
    }
    return {type,title:$('title').value.trim()||ids.map(id=>question(id)?.label||id).join(' × ').slice(0,200),
      questions:ids,cuts:Object.keys(active).length?active:null,mean:ids.includes(mean)&&active[mean]?mean:null,presentation};
  }
  function renderOrder(dimensions){
    const order=$('order');order.replaceChildren();
    for(const [index,id] of dimensions.entries()){
      const row=append(order,'li');
      const labelText=(type==='scatter'?['Eje X','Eje Y']:['Filas','Columnas','Capa 1','Capa 2'])[index]+' · '+question(id).label;
      const label=append(row,'span',labelText);
      label.title=labelText;
      const actions=append(row,'div');
      actions.className='consultation-order-actions';
      for(const [step,label] of [[-1,'Subir'],[1,'Bajar']]){
        const target=dimensions[index+step];
        if(!target)continue;
        const button=append(actions,'button',step<0?'↑':'↓');
        button.type='button';button.className='button button-outline';
        button.setAttribute('aria-label',label+' '+question(id).label);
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
    $('heading').textContent={cross:'Realizar comparación',scatter:'Dispersión',tabulation:'Realizar tabulación'}[type];
    $('axis-help').textContent={cross:'Selecciona las preguntas de filas y columnas.',scatter:'Selecciona dos magnitudes para los ejes X e Y.',
      tabulation:'Elige las preguntas de filas, columnas y capas. Puedes añadir una magnitud para el promedio.'}[type];
    $('mode').hidden=type==='tabulation';
    $('mode').querySelectorAll('button').forEach(button=>button.setAttribute('aria-pressed',String(button.dataset.consultationMode===type)));
    $('source').textContent=frame.title+' · Corte del '+new Intl.DateTimeFormat('es-BO',{dateStyle:'medium',timeStyle:'short',timeZone:'America/La_Paz'}).format(new Date(frame.cutoff));
    const list=$('questions');
    const focused=document.activeElement;
    const focusedQuick=[...quickCuts.values()].find(quick=>quick.panel.contains(focused));
    const focusedValue=focusedQuick?focused.dataset.quickCutValue:undefined;
    list.replaceChildren();
    const dimensions=selection.filter(id=>!isMean(id)),limit=type==='tabulation'?4:2;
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
      const selected=selection.includes(item.id),cut=cuts[item.id];
      if(!selected&&search&&!item.label.toLocaleLowerCase('es-BO').includes(search))continue;
      if(!item.configurable){
        const excluded=append(group(item.group),"div"),label=append(excluded,"label"),box=append(label,"input");
        excluded.className="cross-candidate unavailable";box.type="checkbox";box.disabled=true;
        append(label,"span",item.label);append(excluded,"small","Campo excluido de los cruces.");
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
      append(label,'span',item.label);
      const role=selected?(isMean(item.id)?'Promedio':(type==='scatter'?['Eje X','Eje Y']:['Filas','Columnas','Capa 1','Capa 2'])[dimensions.indexOf(item.id)]):'';
      const source=cut?({terms:'Términos extraídos',numeric:'Cantidades extraídas'}[cut.source]||'Respuestas originales'):
        item.numeric?'Cuantificable':item.terms?'Términos extraídos':allowedDefault(item)?'Datos de origen':'Configura los cortes para usar esta pregunta.';
      const bands=cut?.ranges?.length?cut.ranges.map(window.reportCrossRangeLabel).join(', '):cut?.values?.length?cut.values.length+' seleccionados':'';
      const compatibility=overLimit&&!selected?'Supera 2500 celdas. Reduce categorías con un corte.':
        extraMean&&!selected?'Solo puedes elegir una magnitud para el promedio.':
        type==='cross'&&!selected&&!check.disabled?'Compatible para el cruce descriptivo.':'';
      append(card,'small',[role,source,bands,compatibility].filter(Boolean).join(' · '));
      const diagnosis=!cut&&applicability.choices.get(item.id);
      if(diagnosis)append(card,'small',diagnosis.exploratory?'Chi-cuadrado exploratorio.':
        diagnosis.executed?'Chi-cuadrado aplicable con el supuesto seleccionado.':diagnosis.reason);
      check.addEventListener('change',()=>{
        if(check.checked)selection.push(item.id);else selection=selection.filter(id=>id!==item.id);
        schedulePreview();renderQuestions();
      });
      if(type==='scatter')continue;
      const edit=append(card,'button',cut?'Editar cortes':'Realizar cortes');
      edit.type='button';edit.className='button button-outline';edit.dataset.questionCut=item.id;
      edit.addEventListener('click',()=>cutEditor(item,cut||(type==='tabulation'&&item.terms?{source:'terms'}:null),
        {allowMean:type==='tabulation',mean:mean===item.id}));
      if(!quickCuts.has(item.id)){
        const quick=window.createReportQuickCut({
          getCut:()=>cuts[item.id]||(type==='tabulation'&&item.terms?{source:'terms'}:null),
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
  function comparison(holder,{result,html}){
    holder.innerHTML=html;
    // As in the report editor: the comparison result goes right after the totals, before the long tables.
    const summary=holder.querySelector(".chi-comparison"),intro=[...holder.querySelectorAll("section > p")].find(p=>p.textContent.startsWith("Conteo;"));
    if(summary&&intro)intro.before(summary);
    root.dataset.crossExploratory=String(!!result?.table?.exploratory);
    holder.prepend(MultivariableTabulation.comparisonView(result,view));
    dispose=window.ReportCharts(holder,{analysis:{result:{variables:[]}},crosses:[{result}]});
  }
  function scatter(holder,result){
    const section=append(holder,'section');section.className='review-card';
    append(section,'h3',result.title);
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
  function tabulation(holder,result,query){
    const chart={...result,title:query.title,id:'consulta',comment:query.presentation.comment};
    holder.innerHTML=MultivariableTabulation.html(chart,0,document,true);
    const options=document.createElement('details');options.className='combination-view-options';options.open=view.open;
    append(options,'summary','Opciones de vista');holder.prepend(options);
    options.addEventListener('toggle',()=>{view.open=options.open;});
    for(const [key,label] of [['nonzero','Mostrar solo combinaciones con datos'],['group','Agrupar celdas repetidas']]){
      const wrapper=append(options,'label'),input=append(wrapper,'input');
      input.type='checkbox';input.checked=view[key];wrapper.append(document.createTextNode(' '+label));
      input.addEventListener('change',()=>{view[key]=input.checked;MultivariableTabulation.updateCombinationView(holder,view);});
    }
    MultivariableTabulation.updateCombinationView(holder,view);
    dispose=window.ReportCharts(holder,{advanced_charts:[chart]});
  }
  async function preview(){
    if(!canPreview())return;
    invalidate();
    const token=serial,query=buildQuery(),active=frame;
    busy=true;$('preview-button').disabled=true;$('status').textContent='Calculando…';
    try{
      const response=await request(active.slug,'preview',{body:{frameId:active.id,query}});
      if(token!==serial)return;
      const holder=$('preview');
      if(query.type==='cross')comparison(holder,response);
      else if(query.type==='scatter')scatter(holder,response.result);
      else tabulation(holder,response.result,query);
      last={frameId:active.id,query,expectedHash:response.hash};
      $('save').disabled=false;$('report').disabled=false;
      $('status').textContent='Vista previa de la consulta.';
    }catch(error){if(token===serial)$('status').textContent=error.message;}
    finally{if(token===serial){busy=false;$('preview-button').disabled=!canPreview();}}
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
      if(type===button.dataset.consultationMode)return;
      type=button.dataset.consultationMode;selection=[];cuts=Object.create(null);mean=null;quickCuts.clear();editingRecipe=null;editingAttachment=null;
      $('report').textContent='Añadir al análisis';
      $('title').value='';$('comment').value='';invalidate();renderQuestions();
    });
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
      schedulePreview();renderQuestions();
    });
  }
  function currentPreview(){
    return {...last,query:{...last.query,presentation:{...last.query.presentation,nonzero:view.nonzero,group:view.group}}};
  }
  $('preview-button').addEventListener('click',preview);
  $('independence-tile').addEventListener('click',()=>{
    const check=$('independent');if(check.disabled)return;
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
  return {frameId:frame.id,resize:()=>dispose?.resize?.(),dispose:invalidate};
}
mountResultsConsultation(document.querySelector('[data-consultation]'));
