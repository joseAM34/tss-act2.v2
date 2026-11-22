'use strict';
(() => {
  const root=document.querySelector('[data-consultation]');
  if(!root)return;
  const $=id=>document.getElementById('consultation-'+id);
  const bootstrap=JSON.parse($('bootstrap').value);
  const append=(parent,tag,value)=>{
    const element=document.createElement(tag);
    if(value!==undefined)element.textContent=value;
    parent.append(element);
    return element;
  };
  let frame=bootstrap.frame,type=bootstrap.type,saved=bootstrap.saved,selection=[],cuts=Object.create(null),mean=null;
  let last=null,serial=0,busy=false,dispose,picker={surveys:[]};
  const view={open:false,nonzero:true,group:true};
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
    serial++;last=null;dispose?.();dispose=null;$('preview').replaceChildren();
    $('status').textContent='';
    $('open-analysis').hidden=true;
    $('save').disabled=true;$('report').disabled=true;
  }
  const question=id=>frame.questions.find(item=>item.id===id);
  const isMean=id=>type==='tabulation'&&question(id)?.numeric&&!cuts[id];
  const allowedDefault=item=>item&&(
    ['select','radio'].includes(item.type)||type==='tabulation'&&(item.numeric||item.type==='checkbox'||item.terms));
  const cutEditor=window.createReportCrossCutEditor(document.getElementById('cross-cut-dialog'),
    id=>request(frame.slug,'fuentes',{params:{frameId:frame.id,question:id}}).then(response=>response.sources),
    (id,cut,average)=>{
      if(cut){
        cuts[id]=cut;
        if(!selection.includes(id)&&selection.length<(type==='cross'?2:4))selection.push(id);
      }else{
        delete cuts[id];
        if(!allowedDefault(question(id)))selection=selection.filter(value=>value!==id);
      }
      if(average)mean=id;else if(mean===id)mean=null;
      invalidate();renderQuestions();
      [...$('questions').querySelectorAll('[data-question-cut]')].find(button=>button.dataset.questionCut===id)?.focus();
    });
  function buildQuery(){
    const dimensions=selection.filter(id=>!isMean(id)),means=selection.filter(isMean);
    const ids=[...dimensions,...means];
    const active=Object.fromEntries(ids.map(id=>[id,cuts[id]||(type==='tabulation'&&question(id)?.terms?{source:'terms'}:null)]).filter(([,cut])=>cut));
    return {type,title:$('title').value.trim()||ids.map(id=>question(id)?.label||id).join(' × ').slice(0,200),
      questions:ids,cuts:Object.keys(active).length?active:null,mean:ids.includes(mean)&&active[mean]?mean:null};
  }
  function renderQuestions(){
    $('heading').textContent=type==='cross'?'Realizar comparación':'Realizar tabulación';
    $('axis-help').textContent=type==='cross'?'Selecciona las preguntas de filas y columnas.':'Elige las preguntas de filas, columnas y capas. Puedes añadir una magnitud para el promedio.';
    $('source').textContent=frame.title+' · Corte del '+new Intl.DateTimeFormat('es-BO',{dateStyle:'medium',timeStyle:'short',timeZone:'America/La_Paz'}).format(new Date(frame.cutoff));
    const list=$('questions');list.replaceChildren();
    const dimensions=selection.filter(id=>!isMean(id)),limit=type==='cross'?2:4;
    for(const item of frame.questions.filter(item=>item.configurable)){
      const card=append(list,'div'),label=append(card,'label'),check=append(label,'input');
      const selected=selection.includes(item.id),cut=cuts[item.id];
      card.className='cross-candidate'+(selected?' chosen':'');
      check.type='checkbox';check.checked=selected;
      check.disabled=!selected&&(selection.length>=limit||!allowedDefault(item)&&!cut);
      append(label,'span',item.label);
      const role=selected?(isMean(item.id)?'Promedio':['Filas','Columnas','Capa 1','Capa 2'][dimensions.indexOf(item.id)]):'';
      const source=cut?({terms:'Términos extraídos',numeric:'Cantidades extraídas'}[cut.source]||'Respuestas originales'):
        item.numeric?'Cuantificable':item.terms?'Términos extraídos':allowedDefault(item)?'Datos de origen':'Configura los cortes para usar esta pregunta.';
      const bands=cut?.ranges?.length?cut.ranges.map(window.reportCrossRangeLabel).join(', '):cut?.values?.length?cut.values.length+' seleccionados':'';
      append(card,'small',[role,source,bands].filter(Boolean).join(' · '));
      check.addEventListener('change',()=>{
        if(check.checked)selection.push(item.id);else selection=selection.filter(id=>id!==item.id);
        invalidate();renderQuestions();
      });
      const edit=append(card,'button',cut?'Editar cortes':'Realizar cortes');
      edit.type='button';edit.className='button button-outline';edit.dataset.questionCut=item.id;
      edit.addEventListener('click',()=>cutEditor(item,cut||(type==='tabulation'&&item.terms?{source:'terms'}:null),
        {allowMean:type==='tabulation',mean:mean===item.id}));
    }
    $('preview-button').disabled=busy||selection.length<2;
  }
  function comparison(holder,result){
    holder.append(MultivariableTabulation.comparisonView(result,view));
    const section=append(holder,'section');section.className='review-card';
    append(section,'h3',result.row_label+' × '+result.column_label);
    append(section,'p','Envíos totales: '+result.total_submissions+' · Envíos incluidos: '+(result.unique_submissions??result.table.n)+' · Excluidos: '+result.excluded_pairs);
    const scroll=append(section,'div');scroll.className='table-scroll';
    const table=append(scroll,'table');append(table,'caption','Frecuencia observada');
    const heading=append(append(table,'thead'),'tr');
    append(heading,'th','Filas / columnas').scope='col';
    result.column_options.forEach(column=>{append(heading,'th',column.label).scope='col';});
    append(heading,'th','Total').scope='col';
    const rows=append(table,'tbody');
    result.row_options.forEach((row,i)=>{
      const tr=append(rows,'tr');append(tr,'th',row.label).scope='row';
      result.table.observed[i].forEach(value=>append(tr,'td',value));
      append(tr,'td',result.table.row_totals[i]);
    });
    const total=append(append(table,'tfoot'),'tr');
    append(total,'th','Total').scope='row';[...result.table.column_totals,result.table.n].forEach(value=>append(total,'td',value));
    if(result.table.n>0){
      const chart=append(section,'div');chart.className='general-chart';chart.dataset.reportCross='0';chart.dataset.representation='heat';
      chart.setAttribute('role','img');chart.setAttribute('aria-label','Mapa de calor de frecuencias observadas');
      dispose=window.ReportCharts(holder,{analysis:{result:{variables:[]}},crosses:[{result}]});
    }
  }
  function tabulation(holder,result,query){
    const chart={...result,title:query.title,id:'consulta',comment:''};
    holder.innerHTML=MultivariableTabulation.html(chart,0,document,false);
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
    invalidate();
    const token=serial,query=buildQuery(),active=frame;
    busy=true;$('preview-button').disabled=true;$('status').textContent='Calculando…';
    try{
      const response=await request(active.slug,'preview',{body:{frameId:active.id,query}});
      if(token!==serial)return;
      const holder=$('preview');
      if(query.type==='cross')comparison(holder,response.result);else tabulation(holder,response.result,query);
      last={frameId:active.id,query,expectedHash:response.hash};
      $('save').disabled=false;$('report').disabled=false;
      $('status').textContent='Vista previa de la consulta.';
    }catch(error){if(token===serial)$('status').textContent=error.message;}
    finally{busy=false;$('preview-button').disabled=selection.length<2;}
  }
  function renderSaved(){
    const list=$('saved');list.replaceChildren();
    if(!saved.length)append(list,'li','Aún no hay configuraciones guardadas.');
    for(const entry of saved){
      const button=append(append(list,'li'),'button',entry.name);button.type='button';button.className='button button-outline';
      button.addEventListener('click',()=>openPicker(entry.id));
    }
  }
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
      frame=applied.frame;type=applied.query.type;selection=[...applied.query.questions];
      cuts=Object.assign(Object.create(null),applied.query.cuts);mean=applied.query.mean;
      $('title').value=applied.query.title;pickerDialog.close();renderQuestions();await preview();
    }catch(error){$('picker-status').textContent=error.message;$('apply').disabled=false;}
  });
  $('title').addEventListener('input',invalidate);
  $('preview-button').addEventListener('click',preview);
  $('save').addEventListener('click',()=>{
    $('save-status').textContent='';$('name').value=last.query.title;$('save-dialog').showModal();
  });
  $('save-form').addEventListener('submit',async event=>{
    event.preventDefault();
    const button=event.submitter;if(button)button.disabled=true;
    try{
      const result=await request(frame.slug,'save',{body:{...last,name:$('name').value}});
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
      const result=await request(frame.slug,'adjuntar',{body:{...last,destination,newAnalysisId}});
      const link=$('open-analysis');link.href=result.url;link.hidden=false;
      $('status').textContent='Consulta adjuntada al análisis.';
      reportDialog.close();
    }catch(error){reportStatus.textContent=error.message;}
    finally{sendingReport=false;setReportBusy(false);}
  }
  $('report-new').addEventListener('click',()=>sendToReport('new'));
  $('report-cancel').addEventListener('click',()=>reportDialog.close());
  reportDialog.addEventListener('cancel',event=>{if(sendingReport)event.preventDefault();});
  $('report').addEventListener('click',async ()=>{
    if(!last||reportDialog.open)return;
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
})();
