'use strict';
function createResultsCoordinator(){let generation=0;return {start:()=>++generation,current:token=>token===generation,invalidate:()=>++generation};}
function resultRepresentations(v){const advanced=v.advanced||{},single=['radio','select','coverage'].includes(v.type)&&!v.numeric;return [
  ['table','▦ Tabla',true],['columns','▥ Columnas',true],['bars','☰ Barras',true],['pie','◕ Circular',single],['donut','◎ Anillo',single],
  ['histogram','▥ Histograma',!!advanced.histogram],['polygon','⌁ Polígono de frecuencias',!!(v.univariate||v.quality)?.intervals?.length],['ogive','⌁ Ojiva acumulada',!!(v.univariate||v.quality)?.intervals?.length],['box','⊞ Caja',!!advanced.box],['line','⌁ Líneas',!!advanced.time],['area','◩ Áreas',!!advanced.time]
];}
function textRepresentationAvailability(data){const locked=!!data?.sensitive&&!data.sensitiveAcknowledged,mentions=!locked&&!!data?.groupable&&data.dictionaryRevision>0&&!!data.keywords?.distribution?.some(r=>r.count>0);return {texts:!locked&&!!data&&data.base>0,matches:mentions||(!locked&&!!data?.numericVariable?.numeric),'match-chart':mentions,'match-pie':mentions,'match-donut':mentions};}
function numericDictionaryLabel(dictionary){const d=dictionary?.definition||{};return d.shared_id?'Normalización compartida «'+(d.shared_name||'Diccionario compartido')+'» · revisión '+(d.shared_revision??dictionary.revision):'Normalización privada · revisión '+(dictionary?.revision??0);}
function responseExportFilename(disposition,excel){let name;const encoded=disposition?.match(/filename\*=UTF-8''([^;]+)/i),plain=disposition?.match(/filename="?([^";]+)/i);try{name=encoded?decodeURIComponent(encoded[1]):plain?.[1];}catch{}return (name||('respuestas.'+(excel?'xlsx':'csv'))).replace(/[\\/:*?"<>|\u0000-\u001f]/g,'_');}
function responseExportAction(form,submitter){return submitter?.getAttribute('formaction')||form.action;}
function opensReviewedThemes(data){return data?.dictionaryScope==='PRIVATE'&&!data.sensitive&&!data.numericVariable?.numeric&&textRepresentationAvailability(data).matches;}
if(typeof module!=='undefined')module.exports={createResultsCoordinator,resultRepresentations,textRepresentationAvailability,opensReviewedThemes,numericDictionaryLabel,responseExportFilename,responseExportAction};
if(typeof document!=='undefined')(()=>{
  const root=document.querySelector('[data-results-root]');if(!root)return;
  const content=root.querySelector('[data-results-content]'),status=root.querySelector('[data-results-status]'),refresh=root.querySelector('[data-results-refresh]');
  const report=root.querySelector('[data-results-report]'),save=root.querySelector('[data-results-save]'),exportForm=root.querySelector('[data-results-export]');
  const coordinator=createResultsCoordinator(),charts=new Map(),prefs=new Map();let controller,frameId='',busy=false,sessionLost=false;
  const consultationButtons=root.querySelectorAll('[data-results-consultation]');
  const consultationPanel=root.querySelector('[data-results-consultation-panel]');
  const univariatePanel=root.querySelector('[data-results-univariate]');
  const consultations=new Map();
  let activeView='univariate',viewRequest=0;
  async function showView(type){
    const token=++viewRequest;
    activeView=type;
    for(const button of consultationButtons)button.setAttribute('aria-pressed',String(button.dataset.resultsConsultation===type));
    univariatePanel.hidden=type!=='univariate';
    consultationPanel.hidden=type==='univariate';
    if(consultations.has(type)){
      const view=consultations.get(type);
      consultationPanel.replaceChildren(view.element);
      view.resize();
      return;
    }
    if(type==='univariate'){
      charts.forEach(chart=>chart.resize());
      return;
    }
    consultationPanel.textContent='Cargando vista…';
    const url='/admin/espacio/'+encodeURIComponent(root.dataset.resultsRoot)+'/resultados/consulta?'+new URLSearchParams({frameId,type});
    try{
      const response=await fetch(url,{cache:'no-store'});
      if(!response.ok||response.redirected)throw Error();
      const page=new DOMParser().parseFromString(await response.text(),'text/html');
      if(token!==viewRequest)return;
      const source=page.querySelector('[data-consultation]');
      if(!source)throw Error();
      const element=document.createElement('section');
      element.dataset.consultation='';
      source.querySelectorAll('script, link, .back-link').forEach(node=>node.remove());
      element.append(...source.childNodes);
      consultationPanel.replaceChildren(element);
      const controls=mountResultsConsultation(element);
      consultations.set(type,{element,...controls});
    }catch{
      if(token===viewRequest)consultationPanel.textContent='No se pudo cargar esta vista. Pulsa la pestaña para reintentar.';
    }
  }
  for(const button of consultationButtons)button.addEventListener('click',()=>void showView(button.dataset.resultsConsultation));
  const scope='workspace-results:'+JSON.stringify([root.dataset.resultsRoot,root.dataset.resultsVersion,root.dataset.resultsVersions,root.dataset.resultsFrom,root.dataset.resultsUntil,root.dataset.resultsCut,root.dataset.resultsAllVersions]);
  const questionSettings=new Map();
  const cutsKey=scope+':cortes:'+(root.dataset.resultsOrigin||'');
  // Los cortes guardados valen solo para la misma carga: otra puede tener otros valores.
  const restoreCuts=()=>{
    try{
      const saved=JSON.parse(sessionStorage.getItem(cutsKey)||'{}');
      if(saved.frameId!==frameId)return;
      for(const [id,cut] of Object.entries(saved.cuts||{}))if(!questionSettings.has(id))questionSettings.set(id,{comment:'',cut});
    }catch{}
  };
  const pendingQuestionCuts=new Set();
  // Al salir, el navegador cancela las consultas pendientes: no es un rechazo y el corte se conserva.
  let leaving=false;
  window.addEventListener('beforeunload',()=>{leaving=true;});
  const questionEndpoint=(action,params)=>'/admin/espacio/'+encodeURIComponent(root.dataset.resultsRoot)+'/resultados/consulta/'+action+'?'+new URLSearchParams(params);
  const cutSources=async question=>{
    const response=await fetchResults(questionEndpoint('fuentes',{frameId,question}));
    const data=await json(response);
    if(!response.ok)throw Error(data.message||'No se pudieron cargar las opciones del corte. Vuelve a intentarlo.');
    return data.sources;
  };
  const univariateDialog=univariatePanel.querySelector('#cross-cut-dialog');
  univariateDialog.id='univariate-cut-dialog';
  univariateDialog.querySelector('#cross-cut-title').id='univariate-cut-title';
  univariateDialog.setAttribute('aria-labelledby','univariate-cut-title');
  const univariateEditor=window.createReportCrossCutEditor(univariateDialog,cutSources,()=>{});
  try{Object.entries(JSON.parse(sessionStorage.getItem(scope)||'{}')).forEach(([key,values])=>{if(Array.isArray(values))prefs.set(key,new Set(values));});}catch{}
  const styles=()=>Object.fromEntries([...prefs].map(([id,values])=>[id,[...values]]));
  const persist=()=>{
    const representations=styles();
    const cuts=Object.fromEntries([...questionSettings].filter(([,settings])=>settings.cut).map(([id,settings])=>[id,settings.cut]));
    try{sessionStorage.setItem(scope,JSON.stringify(representations));sessionStorage.setItem(cutsKey,JSON.stringify({frameId,cuts}));}catch{}
    for(const [id,{title,comment,cut,cutRepresentations,included}] of questionSettings)if(representations[id]){
      const selected=representations[id];
      representations[id]={title,comment,cut,representations:included===false?[]:cut&&selected.length?cutRepresentations||selected:selected};
    }
    report.elements.representations.value=JSON.stringify(representations);
  };
  const buttons=()=>{report.querySelector('button').disabled=busy||sessionLost||!frameId||pendingQuestionCuts.size>0||
    ![...prefs].some(([id,values])=>values.size>0&&questionSettings.get(id)?.included!==false);
    if(save)save.querySelector('button').disabled=busy||sessionLost||!frameId;exportForm?.querySelectorAll('[data-response-export]').forEach(button=>button.disabled=busy||sessionLost||!frameId);};
  const sessionNotice=root.querySelector('[data-results-session-notice]'),sessionMessage=root.querySelector('[data-results-session-message]');
  const session=window.ReportSession.createReportSession({owner:root.dataset.resultsOwner,endpoint:root.dataset.sessionUrl,fetcher:(...args)=>fetch(...args),
    updateToken:token=>root.querySelectorAll('input[name="_csrf"]').forEach(input=>input.value=token),
    report(state){
      const messages={required:'La sesión o los permisos necesitan verificarse. Las tablas y tus elecciones siguen abiertas.',different:'Se inició sesión con otra cuenta. Vuelve a la cuenta que abrió estos resultados.',checking:'Verificando la sesión sin salir de Resultados…',unavailable:'Servidor no disponible. Se conserva la última vista; no se confirmó ningún guardado.',restored:sessionLost?'Sesión verificada. Conservamos la vista anterior; pulsa Actualizar todos para obtener una carga válida en esta sesión antes de guardar o crear un reporte.':'Sesión verificada. La vista mostrada no se ha actualizado.'};
      sessionNotice.hidden=false;sessionMessage.textContent=messages[state];root.querySelector('[data-results-session-login]').hidden=!['required','different'].includes(state);root.querySelector('[data-results-session-reconnect]').disabled=state==='checking';
      if(['required','different'].includes(state)){sessionLost=true;buttons();}
    }});
  root.querySelector('[data-results-session-reconnect]').addEventListener('click',()=>session.reconnect());
  window.addEventListener('focus',()=>{if(session.blocked())session.reconnect();});
  async function fetchResults(url,options={}){
    if(session.blocked())throw Error('Verifica la sesión desde el aviso; tu vista se conserva.');
    let response;try{response=await fetch(url,{credentials:'same-origin',cache:'no-store',...options});}
    catch(error){if(error.name==='AbortError')throw error;session.markUnavailable();throw Error('No se pudo conectar con el servidor. Las tablas y elecciones se conservan.');}
    if(response.redirected||response.status===401||response.status===403){session.require();throw Error('La sesión o los permisos necesitan verificarse. No se abandonó esta página.');}
    if(response.status===409){const data=await response.clone().json().catch(()=>({}));if(data.message?.includes('sesión')){sessionLost=true;buttons();sessionNotice.hidden=false;sessionMessage.textContent='Esta carga ya no está en la sesión. Se conserva la vista anterior; pulsa Actualizar todos antes de guardar.';}}
    if(response.status>=500)session.markUnavailable();
    return response;
  }
  async function json(response){if(!response.headers.get('Content-Type')?.includes('application/json'))throw Error('El servidor no devolvió una respuesta válida. Se conserva esta página; verifica la conexión y la sesión.');return response.json();}
  const dispose=()=>{observer?.disconnect();charts.forEach(chart=>chart.dispose());charts.clear();};
  function drawChart(element){if(charts.has(element)||!element.isConnected)return;const {variable,style}=element._resultChart;if(!window.echarts||typeof ReportChartOptions==='undefined'){element.textContent='No se pudo dibujar esta gráfica. Consulta su tabla.';return;}
    try{element.replaceChildren();const chart=echarts.init(element);chart.setOption(ReportChartOptions.variable(variable,style));charts.set(element,chart);}catch{element.textContent='No se pudo dibujar esta gráfica. Consulta su tabla.';}
  }
  const observer=typeof IntersectionObserver==='undefined'?null:new IntersectionObserver(entries=>entries.filter(entry=>entry.isIntersecting).forEach(entry=>{drawChart(entry.target);observer.unobserve(entry.target);}),{rootMargin:'300px'});
  function drawQuestion(section,v,cuttable){
    const answerButton=section.querySelector('[data-question-answers]'),answerPanel=section.querySelector('[data-question-answers-panel]');
    answerButton.addEventListener('click',()=>{
      const url=new URL('/admin/espacio/'+encodeURIComponent(root.dataset.resultsRoot)+'/resultados/pregunta',location.origin);
      url.searchParams.set('frameId',frameId);url.searchParams.set('questionId',v.question_id);
      url.searchParams.set('back',location.pathname+location.search);
      const cut=questionSettings.get(v.question_id)?.cut;
      if(cut)url.searchParams.set('cut',JSON.stringify(cut));
      location.assign(url);
    });
    const container=section.querySelector('.result-representations'),figures=section.querySelector('[data-result-charts]'),available=resultRepresentations(v);
    if(!prefs.has(v.question_id))prefs.set(v.question_id,new Set(['table','columns']));const selected=prefs.get(v.question_id);
    for(const name of [...selected])if(!available.some(([key,,enabled])=>key===name&&enabled)&&!(['text','textarea'].includes(v.original_type)&&['histogram','polygon','ogive','box'].includes(name)))selected.delete(name);
    const render=()=>{
      container.querySelectorAll('[data-representation]').forEach(button=>button.setAttribute('aria-pressed',String(selected.has(button.dataset.representation))));section.querySelector('[data-result-table]').hidden=!selected.has('table');const numericSummary=section.querySelector('[data-derived-numeric-summary]');if(numericSummary)numericSummary.hidden=!selected.has('table');
      figures.querySelectorAll('[data-style]').forEach(element=>{if(!selected.has(element.dataset.style)){observer?.unobserve(element);charts.get(element)?.dispose();charts.delete(element);element.parentElement.remove();}});
      for(const [style,label,enabled] of available){if(!enabled||style==='table'||!selected.has(style)||figures.querySelector(`[data-style="${style}"]`))continue;
        const wrapper=document.createElement('section'),title=document.createElement('h4'),element=document.createElement('div');title.textContent=ReportChartOptions.labels[style]||label;element.className='result-chart';element.dataset.style=style;element.setAttribute('role','img');element.setAttribute('aria-label',v.label+' · '+title.textContent+'; cifras equivalentes en la tabla.');element._resultChart={variable:['text','textarea'].includes(v.original_type)&&!['histogram','polygon','ogive','box'].includes(style)?originalVariable:v,style};
        const spinner=document.createElement('span');spinner.className='results-spinner';spinner.setAttribute('aria-hidden','true');element.append(spinner,document.createTextNode(' Preparando gráfica…'));wrapper.append(title,element);
        if(['line','area'].includes(style)&&v.advanced?.time){const scroll=document.createElement('div'),table=document.createElement('table'),caption=document.createElement('caption'),head=document.createElement('thead'),row=document.createElement('tr'),body=document.createElement('tbody');scroll.className='table-scroll';caption.textContent='Envíos con valor por mes de recepción · America/La_Paz';for(const label of ['Mes','Envíos con valor']){const cell=document.createElement('th');cell.scope='col';cell.textContent=label;row.append(cell);}head.append(row);v.advanced.time.months.forEach((month,i)=>{const tr=document.createElement('tr'),th=document.createElement('th'),td=document.createElement('td');th.scope='row';th.textContent=month;td.textContent=String(v.advanced.time.counts[i]);tr.append(th,td);body.append(tr);});table.append(caption,head,body);scroll.append(table);const method=document.createElement('p');method.textContent=v.advanced.time.method;wrapper.append(scroll,method);}
        figures.append(wrapper);if(observer)observer.observe(element);else drawChart(element);
      }persist();buttons();section._refreshCut?.();
    };
    const originalVariable=JSON.parse(JSON.stringify(v));
    const extracted=['text','textarea'].includes(v.original_type);
    let derivedControls;
    if(extracted){derivedControls=document.createElement('div');derivedControls.dataset.derivedControls='true';derivedControls.hidden=true;container.append(derivedControls);}

    section._updateNumeric=data=>{
      for(const key of ['numeric','univariate','unit','advanced','converted','pending','method']){if(originalVariable[key]===undefined)delete v[key];else v[key]=originalVariable[key];}
      if(data.numericVariable?.numeric)Object.assign(v,data.numericVariable,{advanced:{...originalVariable.advanced,...data.numericVariable.advanced}});
      available.splice(0,available.length,...resultRepresentations(v).map(item=>extracted&&!['histogram','polygon','ogive','box'].includes(item[0])?resultRepresentations(originalVariable).find(original=>original[0]===item[0]):item));
      for(const [key,,enabled] of available){const button=container.querySelector('[data-representation="'+key+'"]');if(button){button.disabled=!enabled;button.hidden=['histogram','polygon','ogive','box'].includes(key)&&!enabled;button.title=enabled?'Activar o quitar representación':'Esta representación requiere otro tipo de dato o más valores.';}if(!enabled)selected.delete(key);}
      figures.querySelectorAll('.result-chart').forEach(e=>{observer?.unobserve(e);charts.get(e)?.dispose();charts.delete(e);});figures.replaceChildren();
      let summary=section.querySelector('[data-derived-numeric-summary]');if(!summary){summary=document.createElement('section');summary.dataset.derivedNumericSummary='true';section.querySelector('[data-result-table]').after(summary);}
      summary.innerHTML=data.numericHtml||'';
      if(derivedControls)derivedControls.hidden=!data.numericVariable?.numeric;
      if(data.numericVariable?.numeric){const note=document.createElement('p');note.textContent=numericDictionaryLabel(data.numericDictionary)+' · Convertidas: '+data.numericVariable.converted+'; pendientes excluidas: '+data.numericVariable.pending+'. '+data.numericVariable.method;summary.prepend(note);}
      render();
    };
    for(const [key,label,enabled] of available){const button=document.createElement('button');button.type='button';button.dataset.representation=key;button.textContent=label;button.disabled=!enabled;button.hidden=['histogram','polygon','ogive','box'].includes(key)&&!enabled;button.title=enabled?'Activar o quitar '+label:'Esta representación requiere otro tipo de dato o más valores.';button.addEventListener('click',()=>{if(selected.has(key))selected.delete(key);else selected.add(key);render();});if(derivedControls&&['histogram','polygon','ogive','box'].includes(key))derivedControls.append(button);else container.append(button);}render();
    if(['text','textarea','email','tel'].includes(v.original_type))textRepresentations(section,v,answerPanel,container);
    if(derivedControls)container.append(derivedControls);
    addQuestionSettings(section,v,selected,cuttable);
  }
  function addQuestionSettings(section,variable,selected,cuttable){
    const id=variable.question_id;
    const make=(tag,text)=>{const element=document.createElement(tag);if(text)element.textContent=text;return element;};
    const settings=questionSettings.get(id)||{comment:'',cut:null};
    settings.title??=VariableNames.of(variable.label);
    const heading=section.querySelector('h3');
    const panel=make('details');panel.append(make('summary','Título, comentario y corte'));
    const title=make('input'),comment=make('textarea'),commentView=make('p'),question=section.querySelector('[data-original-question]');
    title.maxLength=200;comment.maxLength=1000;title.value=settings.title;comment.value=settings.comment;
    function edit(label,input,key){
      const field=make('label',label);field.append(input);panel.append(field);
      input.addEventListener('input',()=>{settings[key]=input.value;questionSettings.set(id,settings);syncText();persist();});
    }
    function syncText(){
      heading.textContent=settings.title.trim()||variable.label;
      question.hidden=!VariableNames.differs(heading.textContent,variable.label);
      commentView.textContent=settings.comment;commentView.hidden=!settings.comment;
    }
    edit('Título para el reporte',title,'title');
    edit('Comentario',comment,'comment');
    const inclusionLabel=make('label','Incluir en el reporte'),inclusion=make('input');
    inclusion.type='checkbox';inclusion.checked=settings.included!==false;
    inclusionLabel.prepend(inclusion);panel.append(inclusionLabel);
    inclusion.addEventListener('change',()=>{settings.included=inclusion.checked;questionSettings.set(id,settings);persist();buttons();});
    section.querySelector('.result-question-heading').after(panel,commentView);
    syncText();
    if(!cuttable)return;
    const figures=section.querySelector('.result-figures');
    const original=[...figures.children];
    const showOriginal=visible=>{
      for(const element of original){
        if(element.matches('[data-result-table]'))element.hidden=!visible||!selected.has('table');
        if(element.matches('[data-result-charts]'))element.hidden=!visible;
      }
    };
    const preview=make('div'),message=make('p'),controls=make('div');
    message.setAttribute('role','status');
    figures.append(preview);panel.before(controls);controls.append(message);
    let generation=0,dispose,pendingCut;
    const editCut=make('button','Realizar cortes');
    editCut.type='button';editCut.className='button button-outline';
    controls.prepend(editCut);
    const quick=window.createReportQuickCut({getCut:()=>pendingCut??settings.cut,load:()=>cutSources(id),apply});
    controls.prepend(quick.panel);
    editCut.addEventListener('click',()=>univariateEditor({id,label:variable.label},settings.cut,{apply:(_,cut)=>apply(cut)}));
    async function apply(cut){
      const token=++generation,expectedFrame=frameId;
      dispose?.();preview.replaceChildren();
      if(!cut){
        pendingCut=null;pendingQuestionCuts.delete(section);buttons();
        settings.cut=null;questionSettings.set(id,settings);persist();showOriginal(true);message.textContent='';quick.render();return;
      }
      pendingCut=cut;quick.render();pendingQuestionCuts.add(section);buttons();
      message.textContent='Calculando corte…';
      try{
        const options=await cutSources(id);
        const numeric=options.find(source=>source.id===cut.source)?.numeric;
        const numerical=new Set(['histogram','polygon','ogive','box']);
        const representations=[...selected].filter(style=>!numerical.has(style)||numeric);
        if(numeric&&!representations.some(style=>numerical.has(style)))representations.push('histogram');
        const csrf=report.elements.namedItem('_csrf');
        const response=await fetchResults(questionEndpoint('univariado',{frameId:expectedFrame}),{method:'POST',
          headers:{'Content-Type':'application/json','X-CSRF-TOKEN':csrf.value},
          body:JSON.stringify({id,included:true,title:variable.label,comment:'',representations,sensitiveAcknowledged:false,cut})});
        const data=await json(response);
        if(token!==generation||expectedFrame!==frameId||!section.isConnected)return;
        if(!response.ok)throw Error(data.message||'No se pudo aplicar el corte. Vuelve a intentarlo.');
        settings.cut=cut;questionSettings.set(id,settings);quick.render();
        showOriginal(false);preview.innerHTML=data.html;
        preview.firstElementChild.hidden=!selected.has('table');
        const view=resultRepresentations(data.variable);
        settings.cutRepresentations=view.filter(([style,,enabled])=>enabled&&selected.has(style)).map(([style])=>style);
        if(!settings.cutRepresentations.length){settings.cutRepresentations=['table'];preview.firstElementChild.hidden=false;}
        persist();
        for(const [style,label,enabled] of view){
          if(!enabled||style==='table'||!selected.has(style))continue;
          const chart=make('div');chart.className='general-chart';
          chart.dataset.reportVariable='0';chart.dataset.representation=style;
          chart.setAttribute('role','img');chart.setAttribute('aria-label',label+' · '+VariableNames.of(variable.label));
          preview.append(chart);
        }
        dispose=window.ReportCharts(preview,{analysis:{result:{variables:[data.variable]}}});
        message.textContent='Corte aplicado a esta pregunta.';
      }catch(error){
        if(leaving||token!==generation||expectedFrame!==frameId)return;
        settings.cut=null;persist();
        showOriginal(true);message.textContent=error.message;
      }finally{
        if(token===generation){pendingCut=null;quick.render();pendingQuestionCuts.delete(section);buttons();}
      }
    }
    section._disposeCut=()=>{generation++;pendingQuestionCuts.delete(section);dispose?.();};
    section._refreshCut=()=>{if(settings.cut){showOriginal(false);void apply(settings.cut);}};
    if(settings.cut)void apply(settings.cut);
  }
  function textRepresentations(section,v,panel,container){
    let data,pending,consent=false,generation=0;const active=new Map(),nodes=new Map();const expectedFrame=frameId;
    const node=(tag,text)=>{const e=document.createElement(tag);if(text!==undefined)e.textContent=text;return e;};
    const fetchData=async rules=>{const url=new URL('/admin/espacio/'+encodeURIComponent(root.dataset.resultsRoot)+'/resultados/respuestas-pregunta',location.origin);url.searchParams.set('frameId',expectedFrame);url.searchParams.set('questionId',v.question_id);url.searchParams.set('sensitiveAcknowledged',String(consent));if(rules!==undefined)url.searchParams.set('keywordRules',rules);const response=await fetchResults(url),payload=await json(response);if(!response.ok)throw Error(payload.message||'No se pudieron cargar los textos.');return payload;};
    const load=async()=>{if(data)return data;if(!pending){const token=generation;pending=fetchData().then(value=>{if(token!==generation||frameId!==expectedFrame||!section.isConnected)throw Error('La vista cambió.');data=value;section._updateNumeric?.(data);syncAvailability();return value;}).finally(()=>{if(token===generation)pending=null;});}return pending;};
    const syncAvailability=()=>{showSensitiveWarning();const enabled=textRepresentationAvailability(data);for(const [key] of options){const button=container.querySelector('[data-text-representation="'+key+'"]');if(!button)continue;button.hidden=!['texts','matches'].includes(key)&&!!data?.numericVariable?.numeric;button.disabled=!enabled[key];button.title=enabled[key]?'Activar o quitar representación':data?'No hay coincidencias para esta representación. Usa el engranaje para gestionar sinónimos.':'Comprobando respuestas…';if(!enabled[key]){active.set(key,false);button.setAttribute('aria-pressed','false');const wrap=nodes.get(key);if(wrap)wrap.hidden=true;}}container.querySelectorAll('[data-synonym-editor]').forEach(button=>button.disabled=!data||!data.groupable);};
    function showSensitiveWarning(){if(!data?.sensitive||section.querySelector('[data-results-sensitive]'))return;const warning=node('aside'),label=node('label'),check=node('input'),message=node('p');warning.className='workspace-notice';warning.dataset.resultsSensitive=v.question_id;warning.setAttribute('role','note');warning.append(node('strong','Datos sensibles o identificativos'),node('p','Este campo puede identificar personas u organizaciones. Revisa su contenido y limita la difusión de los textos y coincidencias.'));check.type='checkbox';check.dataset.sensitiveAcknowledgement='true';check.checked=consent;label.append(check,document.createTextNode(' Entiendo la advertencia y habilito textos y coincidencias sensibles para esta pregunta.'));warning.append(label,message);section.prepend(warning);check.addEventListener('change',()=>{consent=check.checked;generation++;data=undefined;pending=undefined;active.clear();for(const wrap of nodes.values()){wrap.querySelectorAll('.result-chart').forEach(e=>{charts.get(e)?.dispose();charts.delete(e);});wrap.remove();}nodes.clear();syncAvailability();const token=generation;message.textContent=consent?'Comprobando datos sensibles…':'Textos y coincidencias bloqueados.';load().then(()=>{if(token===generation)message.textContent=consent?'Datos sensibles habilitados para esta vista. La autorización del reporte se confirma por separado.':'Textos y coincidencias bloqueados.';}).catch(error=>{if(token===generation)message.textContent=error.message;});});}
    const table=(heading,headers,rows)=>{const wrap=node('section'),title=node('h4',heading),scroll=node('div'),t=node('table'),head=node('tr'),thead=node('thead'),body=node('tbody');scroll.className='individual-answer-scroll';headers.forEach(h=>head.append(node('th',h)));thead.append(head);rows.forEach(row=>{const tr=node('tr');row.forEach(value=>tr.append(node('td',String(value))));body.append(tr);});t.append(thead,body);scroll.append(t);wrap.append(title,scroll);return wrap;};
    const options=[['texts','Textos'],['matches','Coincidencias'],['match-chart','Gráfica textos'],['match-pie','Circular textos'],['match-donut','Anillo textos']];
    async function paint(key){const token=generation;let wrap=nodes.get(key);if(wrap){wrap.hidden=!active.get(key);if(active.get(key))wrap.querySelectorAll('.result-chart').forEach(e=>charts.get(e)?.resize());return;}
      wrap=node('section','Cargando textos…');nodes.set(key,wrap);panel.append(wrap);panel.hidden=false;
      try{const result=await load();if(token!==generation||frameId!==expectedFrame||!section.isConnected)return;wrap.replaceChildren();
        if(key==='texts'){wrap.append(table('Respuestas escritas',['Respuesta'],result.rows.filter(r=>r.state==='CON_VALOR').map(r=>[r.value])));}
        else if(key==='matches'&&result.numericVariable?.numeric){const numeric=result.numericVariable;wrap.append(node('p','Base numérica: '+numeric.converted+'; pendientes excluidas: '+numeric.pending+'. Valores derivados; los originales se conservan.'));wrap.append(table('Coincidencias numéricas · '+numeric.unit,['Valor ('+numeric.unit+')','Frecuencia absoluta (fi)','Base de cálculo (n)','Porcentaje (%)'],(numeric.univariate?.frequencies||[]).map(r=>[r.value,r.count,numeric.converted,Number(r.percent).toFixed(2)])));}
        else if(!result.groupable){wrap.append(node('p','Este campo identificativo permite consultar sus textos, sin agrupación temática.'));}
        else if(key==='matches'){wrap.append(node('p',(result.dictionaryScope==='PRIVATE'?'Diccionario privado de esta pregunta':'Diccionario global')+' · revisión '+result.dictionaryRevision+'. Cada tema cuenta como máximo una vez por respuesta; los compuestos tienen prioridad.'));wrap.append(table('Menciones por respuesta',['Tema','Envíos','Base'],result.keywords.distribution.filter(r=>r.count>0).sort((a,b)=>b.count-a.count||a.label.localeCompare(b.label)).map(r=>[r.label,r.count,r.base])));}
        else{const distribution=result.keywords.distribution.filter(r=>r.count>0),style=key==='match-pie'?'pie':key==='match-donut'?'donut':'bars';wrap.append(node('h4',style==='pie'?'Circular de coincidencias':style==='donut'?'Anillo de coincidencias':'Coincidencias del diccionario por respuesta'),node('p','Cada tema cuenta como máximo una vez por respuesta. Base: '+result.base+'. Los temas pueden coincidir en un mismo envío.'));if(style!=='bars')wrap.append(node('p','Los sectores representan la distribución del total de menciones de temas, no porcentajes de envíos.'));
          if(!distribution.some(r=>r.count>0)){wrap.append(node('p','No se encontraron coincidencias con estas reglas.'));}else{const chart=node('div'),view=ReportChartOptions.mentions(distribution,style);chart.className='result-chart';if(view.height)chart.style.height=view.height+'px';wrap.append(chart);const instance=echarts.init(chart);instance.setOption(view.option);charts.set(chart,instance);}
        }
        wrap.hidden=!active.get(key);
      }catch(error){if(token!==generation)return;wrap.textContent=error.message;nodes.delete(key);active.set(key,false);container.querySelector('[data-text-representation="'+key+'"]')?.setAttribute('aria-pressed','false');}
    }
    for(const [key,label] of options){const button=node('button',label);button.type='button';button.dataset.textRepresentation=key;button.setAttribute('aria-pressed','false');button.addEventListener('click',()=>{active.set(key,!active.get(key));button.setAttribute('aria-pressed',String(active.get(key)));paint(key);});
      if(key==='matches'){const split=node('div');split.className='text-split-button';const gear=node('button','⚙');gear.type='button';gear.dataset.synonymEditor=key;gear.title='Gestionar sinónimos y coincidencias';gear.setAttribute('aria-label','Gestionar sinónimos y coincidencias');gear.addEventListener('click',()=>{const url=new URL('/admin/espacio/'+encodeURIComponent(root.dataset.resultsRoot)+'/resultados/sugerencias',location.origin);url.searchParams.set('frameId',expectedFrame);url.searchParams.set('questionId',v.question_id);url.searchParams.set('sensitiveAcknowledged',String(consent));try{sessionStorage.setItem('dictionary-return',location.pathname+location.search+'#question='+encodeURIComponent(v.question_id));}catch{}location.assign(url);});split.append(button,gear);container.append(split);}else container.append(button);
    }
    const questionRefresh=node('button','↻ Actualizar esta pregunta');questionRefresh.type='button';questionRefresh.dataset.questionRefresh='true';questionRefresh.title='Recargar coincidencias y conversiones con las reglas vigentes, sobre los mismos envíos del corte.';const refreshMessage=node('p');refreshMessage.setAttribute('role','status');section.append(questionRefresh,refreshMessage);
    questionRefresh.addEventListener('click',async()=>{if(questionRefresh.disabled)return;const previous=[...active].filter(([,on])=>on).map(([key])=>key);generation++;data=undefined;pending=undefined;for(const wrap of nodes.values()){wrap.querySelectorAll('.result-chart').forEach(e=>{charts.get(e)?.dispose();charts.delete(e);});wrap.remove();}nodes.clear();questionRefresh.disabled=true;refreshMessage.textContent='Actualizando esta pregunta…';try{await load();for(const key of previous)if(textRepresentationAvailability(data)[key]){active.set(key,true);await paint(key);}refreshMessage.textContent='Pregunta actualizada. Se conservan los mismos envíos del corte; Actualizar todos obtiene una nueva carga.';}catch(error){refreshMessage.textContent=error.message;}finally{questionRefresh.disabled=false;}});
    syncAvailability();
    // CP-C3-28: si alguien ya revisó y guardó temas para esta pregunta, dicen más que «con respuesta / sin respuesta».
    const openReviewedThemes=()=>{if(!opensReviewedThemes(data))return;panel.parentElement.prepend(panel);for(const key of ['match-chart','matches']){active.set(key,true);container.querySelector('[data-text-representation="'+key+'"]').setAttribute('aria-pressed','true');void paint(key);}};
    const check=()=>load().then(openReviewedThemes).catch(()=>{container.querySelectorAll('[data-text-representation]').forEach(button=>button.title='No se pudieron comprobar las coincidencias. Abre el engranaje para reintentar.');});
    if(typeof IntersectionObserver==='undefined')check();else{const visibility=new IntersectionObserver(entries=>{if(entries.some(e=>e.isIntersecting)){visibility.disconnect();if(section.isConnected)check();}},{rootMargin:'200px'});visibility.observe(section);}
  }
  async function update(force){
    const token=coordinator.start();controller?.abort();controller=new AbortController();const request=controller;busy=true;refresh.disabled=true;content.setAttribute('aria-busy','true');buttons();
    content.querySelectorAll('.result-question').forEach(section=>{const spinner=document.createElement('span');spinner.className='results-spinner question-refreshing';spinner.setAttribute('aria-label','Actualizando pregunta');section.querySelector('h3').append(spinner);});
    status.textContent=force?'Actualizando todos los datos…':'Cargando los datos de esta sesión…';const timeout=setTimeout(()=>request.abort(),60000);
    const url=new URL('/admin/espacio/'+encodeURIComponent(root.dataset.resultsRoot)+'/resultados/datos',location.origin);url.searchParams.set('version',root.dataset.resultsVersion);url.searchParams.set('refresh',String(force));url.searchParams.set('allVersions',root.dataset.resultsAllVersions==='true'?'true':'false');
    for(const id of (root.dataset.resultsVersions||'').split(',').filter(Boolean))url.searchParams.append('versionId',id);
    url.searchParams.set('from',root.dataset.resultsFrom||'');url.searchParams.set('until',root.dataset.resultsUntil||'');url.searchParams.set('origin',root.dataset.resultsOrigin||'TODOS');url.searchParams.set('cutId',root.dataset.resultsCut||'');
    try{
      const response=await fetchResults(url,{signal:request.signal,headers:{Accept:'application/json'}});const payload=await json(response);if(!response.ok)throw Error(payload.message||'No se pudieron cargar los datos.');if(!coordinator.current(token))return;
      dispose();content.querySelectorAll('[data-result-question]').forEach(section=>section._disposeCut?.());
      // Las respuestas abiertas se numeran por carga: el mismo número puede ser otro texto en la siguiente.
      let droppedCuts=false;
      if(frameId&&frameId!==payload.frameId)for(const settings of questionSettings.values())if(settings.cut?.source==='original-text'){settings.cut=null;droppedCuts=true;}
      content.innerHTML=payload.html;frameId=payload.frameId;restoreCuts();sessionLost=false;report.elements.frameId.value=frameId;if(save)save.elements.frameId.value=frameId;if(exportForm)exportForm.elements.frameId.value=frameId;
      if([...consultations.values()].some(view=>view.frameId!==frameId)||activeView!=='univariate'){
        for(const view of consultations.values())view.dispose();
        consultations.clear();consultationPanel.replaceChildren();
        void showView(activeView);
      }
      consultationButtons.forEach(button=>{button.disabled=false;});
      const ids=new Set(payload.result.variables.map(v=>v.question_id));for(const id of prefs.keys())if(!ids.has(id))prefs.delete(id);
      const cuttable=new Set(payload.cutQuestions);
      content.querySelectorAll('[data-result-question]').forEach(section=>{
        const variable=payload.result.variables[Number(section.dataset.variableIndex)];
        drawQuestion(section,variable,cuttable.has(variable.question_id));
      });
      const target=new URLSearchParams(location.hash.slice(1)).get('question');
      if(target){const index=payload.result.variables.findIndex(v=>v.question_id===target);const section=content.querySelector('[data-variable-index="'+index+'"]');section?.scrollIntoView({block:'start'});}
      status.textContent='Datos cargados al '+new Date(payload.cutoff).toLocaleString('es-BO',{timeZone:'America/La_Paz'})+' · Hora de Bolivia. Se conservan hasta pulsar Actualizar todos.'+(droppedCuts?' Se quitaron los cortes por respuestas originales; vuelve a elegirlos con los datos nuevos.':'');
    }catch(error){if(!coordinator.current(token))return;status.textContent=(frameId?'Se conserva la última carga. ':'')+(error.name==='AbortError'?'La carga tardó demasiado. Vuelve a intentar.':error.message);}
    finally{clearTimeout(timeout);if(coordinator.current(token)){busy=false;refresh.disabled=false;content.setAttribute('aria-busy','false');content.querySelectorAll('.question-refreshing').forEach(e=>e.remove());buttons();}}
  }
  refresh.addEventListener('click',()=>update(true));
  report.addEventListener('submit',async event=>{event.preventDefault();if(busy||sessionLost||!frameId)return;persist();busy=true;buttons();status.textContent='Preparando reporte de la carga mostrada…';try{const response=await fetchResults(report.action,{method:'POST',headers:{Accept:'application/json'},body:new URLSearchParams(new FormData(report))});const payload=await json(response);if(!response.ok)throw Error(payload.message||'No se pudo preparar el reporte.');const target=new URL(payload.url,location.origin);if(target.origin!==location.origin||!target.pathname.startsWith('/admin/reportes/'))throw Error('El destino del reporte no es válido.');location.assign(target.href);}catch(error){status.textContent=error.message;}finally{busy=false;buttons();}});
  save?.addEventListener('submit',async event=>{event.preventDefault();if(busy||sessionLost||!frameId)return;busy=true;buttons();const message=save.querySelector('[data-save-status]');message.textContent='Guardando el corte mostrado…';try{const response=await fetchResults(save.action,{method:'POST',headers:{Accept:'application/json'},body:new URLSearchParams(new FormData(save))});const payload=await json(response);if(!response.ok)throw Error(payload.message||'No se pudo guardar.');location.assign(payload.url);}catch(error){message.textContent=error.message;}finally{busy=false;buttons();}});
  exportForm?.addEventListener('submit',async event=>{event.preventDefault();if(busy||sessionLost||!frameId)return;busy=true;buttons();status.textContent='Preparando descarga de respuestas…';try{const response=await fetchResults(responseExportAction(exportForm,event.submitter),{method:'POST',body:new URLSearchParams(new FormData(exportForm))});if(!response.ok){const data=await json(response);throw Error(data.message||'No se pudo descargar.');}const type=response.headers.get('Content-Type')||'';if(!type.includes('text/csv')&&!type.includes('application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'))throw Error('La respuesta no contiene una exportación válida.');const blob=await response.blob();if(!blob.size)throw Error('El archivo descargado está vacío.');const href=URL.createObjectURL(blob),link=document.createElement('a');link.href=href;link.download=responseExportFilename(response.headers.get('Content-Disposition'),!type.includes('text/csv'));link.click();setTimeout(()=>URL.revokeObjectURL(href),1000);status.textContent='Archivo recibido para descarga. Se conservan la carga y las elecciones mostradas.';}catch(error){status.textContent=error.message;}finally{busy=false;buttons();}});
  const all=root.querySelector('[data-all-versions]');if(all){const choices=[...root.querySelectorAll('input[name=versionId]')];const sync=()=>choices.forEach(input=>{input.disabled=all.checked;if(all.checked)input.checked=true;});all.addEventListener('change',sync);sync();root.querySelector('.cut-selection').addEventListener('submit',event=>{if(!all.checked&&!choices.some(input=>input.checked)){event.preventDefault();choices[0]?.setCustomValidity('Selecciona al menos una versión.');choices[0]?.reportValidity();}});choices.forEach(input=>input.addEventListener('change',()=>choices.forEach(i=>i.setCustomValidity(''))));}
  window.addEventListener('resize',()=>charts.forEach(chart=>chart.resize()));window.addEventListener('pagehide',()=>{coordinator.invalidate();controller?.abort();dispose();});
  window.addEventListener('pageshow',event=>{leaving=false;if(event.persisted)update(false);});
  update(false);
})();
