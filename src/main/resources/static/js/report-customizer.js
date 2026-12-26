'use strict';
(() => {
  const root=document.querySelector('[data-report-customizer]');if(!root)return;
  const $=id=>document.getElementById(id),bootstrap=JSON.parse($('custom-bootstrap').value),config=bootstrap.configuration;
  const templateEditor=bootstrap.templateEditor||{},editingTemplate=!!templateEditor.editing;
  const draftStore=window.ReportDrafts.createReportDraftStore(()=>window.localStorage,{owner:root.dataset.draftOwner,analysisId:config.analysisId,cutoff:bootstrap.cutoff,mode:editingTemplate?'template':'report',templateId:templateEditor.id||'',templateHash:templateEditor.hash||'',...(bootstrap.draftContext?{context:bootstrap.draftContext}:{})});
  let recovered=draftStore.load(),localDirty=false,localFinished=false;
  let adjustedDraft=false;
  if(recovered.status==='restored'){
    const saved=recovered.value.configuration;
    if(JSON.stringify(saved.questions.map(q=>q.id))===JSON.stringify(config.questions.map(q=>q.id))){
      Object.assign(config,saved);localDirty=true;
      adjustedDraft=window.ReportDrafts.reconcileReportQuestions(config,bootstrap.result.variables,true);
      for(const item of recovered.value.ui?.crossLabels||[])if((config.crossIds.includes(item.id)||(recovered.value.ui?.localCrosses||[]).some(c=>c.id===item.id))&&!bootstrap.crosses.some(c=>c.id===item.id))bootstrap.crosses.push({id:item.id,result:{row_label:item.row,column_label:item.column}});
      for(const item of recovered.value.ui?.localCrosses||[])if(!bootstrap.crosses.some(c=>c.id===item.id))bootstrap.crosses.push({id:item.id,result:{row_label:bootstrap.crossChoices?.find(q=>q.id===item.row)?.label||item.row,column_label:bootstrap.crossChoices?.find(q=>q.id===item.column)?.label||item.column}});
    }else{draftStore.clear();recovered={status:'invalid'};}
  }
  const draftStatus=$('custom-draft-status');
  if(root.dataset.recoveryOnly==='true'&&recovered.status!=='restored'){location.replace(editingTemplate?(templateEditor.id?'/admin/plantillas-reportes/'+encodeURIComponent(templateEditor.id)+'/editar':'/admin/plantillas-reportes/nueva'):'/admin/reportes/nuevo');return;}
  draftStatus.textContent=recovered.status==='restored'?'Se recuperó tu personalización local. La vista previa se verificará de nuevo.':recovered.status==='unavailable'?'No se puede acceder al respaldo local. Los cambios solo permanecerán en esta página.':'Los cambios se respaldan automáticamente en este navegador.';
  if(adjustedDraft)draftStatus.textContent='Se recuperó el borrador y se ajustaron las representaciones que ya no están disponibles.';
  const PREVIEW_TIMEOUT_MS=90000;
  const form=$('custom-form'),csrf=form.querySelector('[name=_csrf]');
  let dictionaryOpened=false;let screen='',question=null,cross=null,advancedIndex=null,timer,sequence=0,controller,latest=null,expectedHash='',generating=false,applying=false;
  const renderedPreviews=new Map();
  const comparisonViewState={open:false,nonzero:true,group:true};
  function addComparisonView(holder,result,setting){
    if(result?.table&&window.MultivariableTabulation?.comparisonView){
      const state=setting?.nonzero!=null||setting?.group!=null
        ?{...comparisonViewState,nonzero:setting.nonzero??true,group:setting.group??true}:comparisonViewState;
      holder.prepend(MultivariableTabulation.comparisonView(result,state));
    }
  }
  function clearRenderedPreviews(){for(const entry of renderedPreviews.values()){entry.dispose();entry.nodes.forEach(n=>n.remove());}renderedPreviews.clear();}
  // Bounded, page-memory cache. Never persisted to storage or trusted for generation.
  const previewCache=new Map();
  let rejectedPreviewKey='';
  const previewKey=()=>JSON.stringify([config,cross]);
  const offlineEngine=window.ReportOffline.createEngine();let localCrossSource=null,localCompatibilityGeneration=0,localTabulationSource=null,tabulationEditor;
  const compatibilityCache=new Map();let compatibilityController,compatibilityKey='';
  const tabulationResults=new Map();
  const preparation=window.ReportLocal.createReportPreparation({
    usable:()=>document.visibilityState==='visible'&&navigator.onLine,
    download:async(configuration,signal)=>{const packet=await post('/admin/reportes/personalizar/preparar',configuration,signal,bytes=>{
      $('report-preparation-status').textContent='Descargando datos del reporte: '+(bytes/1024/1024).toFixed(1)+' MB recibidos…';
    });
      if(packet.crossSource?.analysisId!==config.analysisId||packet.crossSource.sourceHash!==packet.content.analysis.source_hash)throw Error('La fuente de cálculo no corresponde a la captura.');
      await offlineEngine.source(packet.crossSource);localCrossSource=packet.crossSource;
      if(packet.tabulationSource){
        if(packet.tabulationSource.analysisId!==config.analysisId||packet.tabulationSource.sourceHash!==packet.content.analysis.source_hash)throw Error('La fuente de tabulación no corresponde a la captura.');
        await offlineEngine.tabulationSource(packet.tabulationSource);localTabulationSource=packet.tabulationSource;tabulationResults.clear();
      }
      updateReportMetadata(packet.content.display_result,packet.advancedOptions);
      compatibilityController?.abort();compatibilityController=null;compatibilityKey='';compatibilityCache.clear();localCompatibilityGeneration++;
      const ids=new Set(localCrossSource.dictionary.map(q=>q.id));
      for(const choice of bootstrap.crossChoices||[])if(choice.eligible&&!ids.has(choice.id)){choice.eligible=false;choice.reason='Campo identificativo excluido de los cálculos locales.';}
      return packet;
    },
    report(state,detail){
      $('report-preparation-status').closest('.report-preparation-bar').hidden=state==='ready';
      const messages={paused:'Preparación pausada. Se reanudará al volver con conexión.',downloading:'Descargando representaciones y datos del reporte…',ready:'Datos preparados en esta pestaña: puedes editar títulos, selección y gráficos descargados sin conexión.',error:'No se completó la preparación. Lo ya cargado se conserva; puedes reintentar.'};
      $('report-preparation-status').textContent=messages[state]+(state==='error'&&detail?' Motivo: '+detail:'');
      $('report-preparation-retry').disabled=state==='downloading';
      if(state==='ready')restoreLocalCrosses();
    }
  });
  function prepareReport(force=false){
    if(!force&&window.ReportLocal.reportLocalCoverage(workingPacket(),config))return;
    const request=window.ReportLocal.reportPreparationConfiguration(config,bootstrap.crosses||[]);
    preparation.request(request);
  }
  $('report-preparation-retry').addEventListener('click',()=>prepareReport(true));
  const sessionNotice=$('report-session-notice');
  const editorSession=window.ReportSession.createReportSession({
    owner:root.dataset.draftOwner,endpoint:sessionNotice.dataset.sessionUrl,fetcher:(...args)=>fetch(...args),
    updateToken:token=>{csrf.value=token;},
    report(state){
      const messages={required:'La sesión o los permisos necesitan verificarse. Tu trabajo sigue abierto; no recargues esta página.',
        unavailable:localCrossSource?'Servidor no disponible. Puedes crear comparaciones con los datos descargados. Registrar el reporte requiere reconectar; conserva esta pestaña abierta.':'Servidor no disponible. Puedes continuar con lo ya cargado. Descarga los datos de cálculo al reconectar para crear comparaciones sin conexión; conserva esta pestaña abierta.',
        checking:'Verificando la sesión sin salir del editor…',
        different:'Se inició sesión con otra cuenta. Vuelve a la cuenta que abrió este reporte; no se enviaron tus cambios.',
        restored:'Sesión verificada. Puedes continuar y volver a pulsar Guardar o Generar cuando estés listo.'};
      sessionNotice.hidden=false;$('report-session-message').textContent=messages[state];
      $('report-session-login').hidden=!['required','different'].includes(state);
      $('report-session-reconnect').disabled=state==='checking';
      if(['required','different','unavailable'].includes(state)){preparation.pause();expectedHash='';$('custom-generate').disabled=true;}
    }
  });
  async function reconnectEditor(){if(await editorSession.reconnect()){expectedHash='';compatibilityCache.clear();preparation.resume();refresh();if(screen==='cruce-nuevo'){renderCandidates();if(pair.length===2)previewPair();}}}
  $('report-session-reconnect').addEventListener('click',reconnectEditor);
  const hasCrossPreview=id=>latest?.catalog?.crosses?.some(c=>c.id===id);
  const workingPacket=()=>MultivariableTabulation.packet(window.ReportOffline.packetWithCrosses(preparation.packet(),bootstrap.crosses,config),tabulationResults,config);
  async function restoreLocalCrosses(){
    try{
      for(const item of recovered.value?.ui?.localCrosses||[]){
        if(bootstrap.crosses.some(c=>c.id===item.id&&c.result?.table))continue;
        const setting=config.crossSettings.find(c=>c.id===item.id);
        const calculated=await offlineEngine.calculate({analysisId:config.analysisId,row:item.row,column:item.column,representations:setting?.representations||['table','heat'],assumeIndependent:config.assumeIndependent,exploratorySmallCounts:config.exploratorySmallCounts});
        const index=bootstrap.crosses.findIndex(c=>c.id===item.id);const saved={...calculated,id:item.id};
        if(index<0)bootstrap.crosses.push(saved);else bootstrap.crosses[index]=saved;
      }
      renderCrossList();refresh();if(screen==='cruce-nuevo'){renderCandidates();if(pair.length===2)previewPair();}
    }catch(error){$('report-preparation-status').closest('.report-preparation-bar').hidden=false;$('report-preparation-status').textContent='No se pudo reconstruir una comparación local: '+error.message;}
  }
  async function syncLocalCrosses(){
    for(const id of [...config.crossIds]){
      const local=bootstrap.crosses.find(c=>c.id===id&&c.local);
      if(!local){if(id.startsWith('local-'))throw Error('Descarga los datos para reconstruir la comparación pendiente antes de registrar.');continue;}
      const setting=config.crossSettings.find(c=>c.id===id);
      const pair={...local.localPair,representations:setting?.representations||['table','heat'],assumeIndependent:config.assumeIndependent,exploratorySmallCounts:config.exploratorySmallCounts};
      const calculated=await offlineEngine.calculate(pair);
      status('Verificando comparación calculada en este dispositivo…');
      const verified=await post('/admin/reportes/personalizar/cruces/vista-previa',pair,AbortSignal.timeout(PREVIEW_TIMEOUT_MS));
      if(verified.cross.source_hash!==calculated.source_hash||!OfflineStatistics.equivalent(calculated.result.table,verified.cross.result.table)||calculated.result.excluded_pairs!==verified.cross.result.excluded_pairs)
        throw Error('El cálculo local no coincide con el servidor. Se conserva el borrador y no se registra este cruce.');
      const saved={...await post('/admin/reportes/personalizar/cruces',{pair,expectedHash:verified.hash}),localVerified:true};
      bootstrap.crosses=bootstrap.crosses.filter(c=>c.id!==id&&c.id!==saved.id);bootstrap.crosses.push(saved);
      config.crossIds=[...new Set(config.crossIds.map(value=>value===id?saved.id:value))];
      config.crossSettings=[...new Map(config.crossSettings.map(c=>{const setting=c.id===id?{...c,id:saved.id}:c;return [setting.id,setting];})).values()];
      if(cross===id)cross=saved.id;expectedHash='';saveDraft();
    }
  }

  config.crossSettings=config.crossSettings||[];config.advanced=config.advanced||[];
  const appliedConsultations=new Set(recovered.value?.ui?.appliedConsultations||[]);
  let addedConsultations=0, pendingConsultations=0;
  for(const attachment of editingTemplate?[]:bootstrap.analysisAttachments||[]){
    if(appliedConsultations.has(attachment.id))continue;
    if(attachment.crossId){
      const existing=config.crossSettings.find(item=>item.id===attachment.crossId);
      if(!config.crossIds.includes(attachment.crossId)&&(!existing||attachment.presentation)){
        if(config.crossIds.length>=10){pendingConsultations++;continue;}
        config.crossIds.push(attachment.crossId);
      }
      const style=attachment.presentation;
      if(!existing||style){
        const setting={id:attachment.crossId,title:attachment.title,comment:style?.comment||'',representations:style?.representations||['table','heat']};
        if(style?.assumeIndependent!=null)setting.assumeIndependent=style.assumeIndependent;
        if(style?.exploratorySmallCounts!=null)setting.exploratorySmallCounts=style.exploratorySmallCounts;
        if(style?.nonzero!=null)setting.nonzero=style.nonzero;
        if(style?.group!=null)setting.group=style.group;
        if(existing)Object.assign(existing,setting);else config.crossSettings.push(setting);
        addedConsultations++;
      }
    }else if(attachment.tabulation){
      const incoming=attachment.tabulation;
      const existing=config.advanced.find(item=>item.type===incoming.type&&JSON.stringify(item.questions)===JSON.stringify(incoming.questions));
      if(existing){
        if(JSON.stringify(existing.cuts||{})!==JSON.stringify(incoming.cuts||{})||(existing.mean??null)!==(incoming.mean??null)){
          pendingConsultations++;continue;
        }
        if(attachment.presentation){Object.assign(existing,incoming);addedConsultations++;}
      }else{
        if(config.advanced.length>=100){pendingConsultations++;continue;}
        config.advanced.push(incoming);addedConsultations++;
      }
    }
    appliedConsultations.add(attachment.id);
  }
  config.questions.forEach(item=>item.representations=item.representations||['table','columns']);
  config.crossSettings.forEach(item=>item.representations=item.representations||['table','heat']);
  let pair=[],pairHash='',pairPreview=null,pairSequence=0,pairController,pairSaving=false,newDispose;
  let pairRepresentations=['table','heat'];
  const axisCuts = new Map();
  const crossQuickCuts = new Map();
  const univariateRepresentations = ['table','columns','bars'];
  const numericCutRepresentations = ['histogram','polygon','ogive','box'];
  const numericQuestionCut = (cut, variable) => cut?.source === 'numeric'
    || cut?.source === 'original' && variable.treatment === 'MAGNITUD_ENTERA';
  const originalQuestionRepresentations = new Map();
  let questionCutPanel;
  let replacingCross = null;
  const cutDialog=$('cross-cut-dialog');
  const dictionaryDialog = $('report-dictionary-dialog');
  const dictionaryFrame = $('report-dictionary-frame');
  const dictionaryClose = $('report-dictionary-close');
  const dictionaryStatus = $('report-dictionary-status');
  const dictionaryPage = $('report-dictionary-page');
  let dictionaryQuestion, dictionaryWrites = 0, dictionarySaved = false;
  function dictionaryButton(id) {
    const button = node('button', 'Configurar diccionario');
    button.type = 'button';
    button.className = 'button button-outline';
    button.dataset.dictionaryQuestion = id;
    button.addEventListener('click', () => {
      const params = new URLSearchParams({analysisId:config.analysisId, questionId:id});
      dictionaryQuestion = id;
      dictionaryWrites = 0;
      dictionarySaved = false;
      dictionaryFrame.hidden = true;
      dictionaryPage.hidden = true;
      dictionaryPage.href = '/admin/diccionario?' + params;
      dictionaryStatus.textContent = 'Cargando editor…';
      dictionaryStatus.hidden = false;
      dictionaryFrame.src = '/admin/diccionario/editor?' + params;
      dictionaryDialog.showModal();
    });
    return button;
  }
  dictionaryFrame.addEventListener('load', () => {
    if (!dictionaryDialog.open || !dictionaryFrame.hasAttribute('src')) return;
    let loaded = false;
    try {
      loaded = !!dictionaryFrame.contentDocument?.querySelector('[data-embedded-dictionary="true"]');
    } catch {}
    dictionaryFrame.hidden = !loaded;
    dictionaryStatus.hidden = loaded;
    dictionaryPage.hidden = loaded;
    if (!loaded) dictionaryStatus.textContent = 'No se pudo abrir el editor aquí. Abre el diccionario en otra pestaña para revisar la sesión o recuperar el diccionario.';
  });
  dictionaryPage.addEventListener('click', () => { dictionaryOpened = true; });
  window.addEventListener('message', event => {
    if (!dictionaryDialog.open || event.origin !== location.origin || event.source !== dictionaryFrame.contentWindow
        || event.data?.type !== 'report-dictionary-update') return;
    const phase = event.data.phase;
    if (phase === 'saving') dictionaryWrites++;
    else if (phase === 'saved' || phase === 'finished') {
      dictionarySaved ||= phase === 'saved';
      dictionaryWrites = Math.max(0, dictionaryWrites - 1);
    } else return;
    dictionaryClose.disabled = dictionaryWrites > 0;
  });
  dictionaryClose.addEventListener('click', () => dictionaryDialog.close());
  dictionaryDialog.addEventListener('cancel', event => {
    if (dictionaryWrites) event.preventDefault();
  });
  dictionaryDialog.addEventListener('close', async () => {
    const id = dictionaryQuestion;
    dictionaryFrame.removeAttribute('src');
    if (!dictionarySaved) return;
    await refreshDictionaryMetadata();
    const section = screen === 'cruce-nuevo' ? $('cross-candidates') : screen === 'pregunta' ? $('question-cuts') : $('tabulation-options');
    if (!dictionaryDialog.open) [...section.querySelectorAll('[data-dictionary-question]')]
      .find(button => button.dataset.dictionaryQuestion === id)?.focus({preventScroll:true});
  });
  const loadCutSources = async question => {
    const params = new URLSearchParams({analysisId:config.analysisId, question});
    const response = await fetch('/admin/reportes/personalizar/cruces/cortes?' + params, {
      headers:{Accept:'application/json'}, signal:AbortSignal.timeout(PREVIEW_TIMEOUT_MS)
    });
    if (!response.ok) throw Error('No se pudieron cargar los cortes. Comprueba tu conexión y sesión.');
    if (!response.headers.get('Content-Type')?.includes('application/json')) throw Error('Inicia sesión para configurar los cortes.');
    return (await response.json()).sources;
  };
  function applyCrossCut(question, cut) {
    if (cut) axisCuts.set(question, cut); else axisCuts.delete(question);
    pairHash = ''; pairPreview = null; pairSequence++; pairController?.abort();
    saveDraft(); drawNewCross(); renderCandidates(); previewPair();
  }
  const cutEditor = cutDialog && window.createReportCrossCutEditor?.(cutDialog, loadCutSources, (question, cut) => {
    applyCrossCut(question, cut);
    Array.from($('cross-candidates').querySelectorAll('[data-cut-question-id]'))
      .find(button => button.dataset.cutQuestionId === question)?.focus();
  });
  const pairCuts = () => ({rowCut:axisCuts.get(pair[0]), columnCut:axisCuts.get(pair[1])});
  const crossName=item=>VariableNames.of(item.result.row_label)+' × '+VariableNames.of(item.result.column_label);
  const crossSetting=id=>{
    let setting=config.crossSettings.find(item=>item.id===id);
    if(!setting){const original=bootstrap.crosses.find(item=>item.id===id);setting={id,title:crossName(original).slice(0,200),comment:''};config.crossSettings.push(setting);}
    setting.representations=setting.representations||['table','heat'];return setting;
  };
  config.crossIds.forEach(crossSetting);
  function representationButtons(container,values,choices,onChange){
    container.replaceChildren();container.className='report-representations';
    const icons={table:'▦',columns:'▥',bars:'☰',pie:'◕',donut:'◎',heat:'▩',grouped:'▥',stacked:'▤',line:'⌁',area:'◩',histogram:'▥',box:'⊞',scatter:'⁙',radar:'⬡'};
    for(const group of [...new Set(choices.map(item=>item[3]))]){
      const field=node('fieldset');field.append(node('legend',group));const buttons=node('div');buttons.className='representation-buttons';
      choices.filter(item=>item[3]===group).forEach(([id,label,reason])=>{
        const button=node('button');button.type='button';button.dataset.representation=id;button.disabled=!!reason&&!values.includes(id);button.title=reason?(values.includes(id)?'Esta representación ya no es compatible; pulsa para desmarcarla. '+reason:reason):label;button.setAttribute('aria-pressed',String(values.includes(id)));
        const icon=node('span',icons[id]||icons[id.replace('text-','')]||icons.table);icon.className='representation-icon';icon.setAttribute('aria-hidden','true');button.append(icon,node('span',label));
        button.addEventListener('click',()=>{const index=values.indexOf(id);if(index<0&&reason)return;if(index<0)values.push(id);else values.splice(index,1);button.disabled=!!reason&&!values.includes(id);button.setAttribute('aria-pressed',String(values.includes(id)));onChange();});if(reason){const hint=node('span');hint.className='representation-unavailable';hint.title=reason;hint.tabIndex=0;hint.setAttribute('aria-label',label+': '+reason);button.setAttribute('aria-label',label+': '+reason);hint.append(button);buttons.append(hint);}else buttons.append(button);
      });field.append(buttons);const unavailable=choices.filter(item=>item[3]===group&&item[2]);
      if(unavailable.length){const details=node('details');details.append(node('summary','¿Por qué hay opciones en gris?'));unavailable.forEach(([,label,reason])=>details.append(node('p',label+': '+reason)));field.append(details);}container.append(field);
    }
    const help=node('p','Puedes activar varias representaciones. Resaltado: seleccionado; apagado: disponible; gris: no disponible.');help.className='representation-help';container.append(help);
  }
  const crossChoices=[['table','Tabla',null,'Datos'],['heat','Mapa de calor',null,'Comparaciones'],['grouped','Barras agrupadas',null,'Comparaciones'],['stacked','Barras apiladas',null,'Comparaciones']];
  function questionCuts(q, variable) {
    const host = $('question-cuts');
    const choice = bootstrap.crossChoices?.find(item => item.id === q.id);
    if (!cutEditor || !choice?.configurable) {
      questionCutPanel = null;
      host.replaceChildren();
      return;
    }
    if (questionCutPanel?.question !== q) {
      const apply = cut => {
        if (cut) {
          if (!q.cut) originalQuestionRepresentations.set(q.id, q.representations);
          q.cut = cut;
          q.representations = q.representations.filter(rep => univariateRepresentations.includes(rep)
            || numericQuestionCut(cut, variable) && numericCutRepresentations.includes(rep));
          if (!q.representations.some(rep => rep === 'table' ? config.tables : config.charts))
            q.representations.push(config.tables || !config.charts ? 'table' : 'columns');
        } else {
          delete q.cut;
          const original = originalQuestionRepresentations.get(q.id);
          if (original) {
            q.representations = original;
            originalQuestionRepresentations.delete(q.id);
            window.ReportDrafts.reconcileReportQuestions(config, bootstrap.result.variables);
          }
        }
        questionButtons();
        invalidate();
      };
      const edit = node('button');
      edit.type = 'button';
      edit.className = 'button button-outline';
      edit.addEventListener('click', () => cutEditor(choice, q.cut, {apply: (_, cut) => apply(cut)}));
      const actions = node('div');
      actions.className = 'tabulation-candidate-actions';
      actions.append(edit);
      if (variable.text_available && !variable.sensitive_text) actions.append(dictionaryButton(q.id));
      const quick = window.createReportQuickCut({
        getCut: () => q.cut,
        load: () => loadCutSources(q.id),
        apply,
      });
      host.replaceChildren(actions, quick.panel);
      questionCutPanel = {question:q, edit, quick};
    }
    questionCutPanel.edit.textContent = q.cut ? 'Editar cortes' : 'Realizar cortes';
    questionCutPanel.quick.render();
  }
  function questionButtons(){
    const q=active(),variable=bootstrap.result.variables.find(v=>v.question_id===question),exclusive=['radio','select','coverage'].includes(variable.type)&&!variable.numeric,advanced=variable.advanced||{},sensitiveLocked=variable.sensitive_text&&!q.sensitiveAcknowledged,textReason=sensitiveLocked?'Confirma la advertencia de datos sensibles.':variable.text_counts?.distribution?.some(row=>row.count>0)?null:'Requiere coincidencias del diccionario en respuestas abiertas.';
    questionCuts(q,variable);
    representationButtons($('question-representations'),q.representations,[['text-content','Textos',sensitiveLocked?'Confirma la advertencia de datos sensibles.':variable.text_available||variable.text_counts?null:'Requiere respuestas abiertas.','Respuestas abiertas'],['text-table','Tabla de coincidencias',textReason,'Respuestas abiertas'],['text-bars','Barras de coincidencias',textReason,'Respuestas abiertas'],['text-pie','Circular de coincidencias',textReason,'Respuestas abiertas'],['text-donut','Anillo de coincidencias',textReason,'Respuestas abiertas'],['table','Tabla',null,'Datos'],['columns','Columnas',null,'Comparar cantidades'],['bars','Barras',null,'Comparar cantidades'],['pie','Circular',exclusive?null:'Requiere categorías de selección única.','Partes de un total'],['donut','Anillo',exclusive?null:'Requiere categorías de selección única.','Partes de un total'],['line','Líneas',advanced.time?null:'Requiere fechas de recepción congeladas.','Evolución de recepción'],['area','Áreas',advanced.time?null:'Requiere fechas de recepción congeladas.','Evolución de recepción'],['histogram','Histograma',advanced.histogram?null:'Requiere al menos un valor numérico.','Distribución'],['polygon','Polígono de frecuencias',(variable.univariate||variable.quality)?.intervals?.length?null:'Requiere valores numéricos.','Distribución'],['ogive','Ojiva acumulada',(variable.univariate||variable.quality)?.intervals?.length?null:'Requiere valores numéricos.','Distribución'],['box','Caja',advanced.box?null:'Requiere al menos dos valores numéricos.','Distribución']].map(choice=>{
      const item=[...choice],id=item[0],derived=variable.converted!=null;
      if(q.cut){
        if(univariateRepresentations.includes(id))item[3]='Frecuencias del corte';
        else if(numericCutRepresentations.includes(id))item[2]=numericQuestionCut(q.cut,variable)?null:'Requiere un corte de fuente numérica.';
        else item[2]='Esta representación no está disponible con un corte activo.';
        return item;
      }
      if(id==='text-content')item[3]='Datos de respuestas abiertas';
      else if(id.startsWith('text-')){item[3]='Datos de respuestas abiertas';if(derived)item[2]='Esta pregunta utiliza cantidades extraídas; las coincidencias de términos no están activas.';}
      else if(['histogram','polygon','ogive','box'].includes(id)){item[3]=derived?'Datos de respuestas abiertas':'Datos originales';if(item[2])item[2]=derived?'Las conversiones revisadas no contienen suficientes valores válidos para esta representación.':'Requiere datos numéricos originales compatibles o cantidades extraídas y revisadas. '+item[2];}
      else if(['table','columns','bars','pie','donut'].includes(id))item[3]='Datos originales';
      return item;
    }),invalidate);
    if(variable.sensitive_text){const warning=node('aside');warning.className='workspace-notice';warning.setAttribute('role','note');warning.append(node('strong','Datos sensibles o identificativos'),node('p','Este campo puede identificar personas u organizaciones. Sus textos y coincidencias pueden revelar esa información en el reporte y sus archivos descargados. Revisa el contenido y limita su distribución.'));const label=node('label'),check=node('input');check.type='checkbox';check.dataset.sensitiveAcknowledgement='true';check.checked=!!q.sensitiveAcknowledged;check.addEventListener('change',()=>{q.sensitiveAcknowledged=check.checked;if(!check.checked)q.representations=q.representations.filter(r=>!r.startsWith('text-'));previewCache.clear();clearRenderedPreviews();questionButtons();invalidate();});label.append(check,document.createTextNode(' Entiendo la advertencia y habilito textos y coincidencias sensibles para esta pregunta.'));warning.append(label);$('question-representations').prepend(warning);}if((variable.text_available||variable.text_counts)&&!sensitiveLocked){for(const key of ['text-content']){const button=$('question-representations').querySelector('[data-representation="'+key+'"]'),split=node('div'),gear=node('a','⚙');split.className='report-text-split';gear.className='button button-outline';gear.dataset.dictionaryGear=key;gear.href='/admin/diccionario?analysisId='+encodeURIComponent(config.analysisId)+'&questionId='+encodeURIComponent(question)+'&sensitiveAcknowledged='+String(!!q.sensitiveAcknowledged);gear.target='_blank';gear.rel='noopener';gear.title='Alimentar diccionario universal (abre otra pestaña)';gear.setAttribute('aria-label','Alimentar diccionario universal para '+variable.label);gear.addEventListener('click',()=>dictionaryOpened=true);button.replaceWith(split);split.append(button,gear);}const help=node('p','Textos incluye el contenido original de las respuestas. El engranaje permite alimentar el diccionario en otra pestaña.');help.className='representation-help';$('question-representations').querySelector('[data-representation=text-content]').closest('fieldset').append(help);}
  }
  const node=(tag,text)=>{const n=document.createElement(tag);if(text!==undefined)n.textContent=text;return n;};
  const status=(message,error=false)=>{$('custom-status').textContent=message;$('custom-status').dataset.error=String(error);if(error&&message.includes('/admin/diccionario/recuperar')){const link=node('a',' Abrir recuperación del diccionario');link.href='/admin/diccionario/recuperar';link.target='_blank';link.rel='noopener';$('custom-status').append(link);}if($('custom-retry'))$('custom-retry').hidden=!error;};
  $('custom-retry')?.addEventListener('click',()=>{rejectedPreviewKey='';preparation.clear();previewCache.clear();clearRenderedPreviews();refresh();});
  const questions=()=>config.questions;
  const active=()=>questions().find(q=>q.id===question);
  const input=(id,value,change,checked=false)=>{const element=$(id);element[checked?'checked':'value']=value;element.addEventListener(checked?'change':'input',()=>{change(element[checked?'checked':'value']);invalidate();});};
  if(config.exploratorySmallCounts==null)config.exploratorySmallCounts=true;
  if(config.assumeIndependent==null)config.assumeIndependent=true;
  input('assume-independent',config.assumeIndependent,value=>{config.assumeIndependent=value;previewCache.clear();clearRenderedPreviews();pairHash='';pairPreview=null;pairSequence++;pairController?.abort();if(screen==='cruce-nuevo'){renderCandidates();if(pair.length===2)previewPair();}},true);
  const independenceButtons=[...root.querySelectorAll('[data-cross-independence]')];
  const independenceSetting=button=>button.closest('[data-custom-screen="cruce-editar"]')&&cross?crossSetting(cross):null;
  const syncIndependenceButtons=()=>independenceButtons.forEach(button=>{const enabled=independenceSetting(button)?.assumeIndependent??$('assume-independent').checked;button.setAttribute('aria-pressed',String(enabled));button.replaceChildren();const icon=node('span','χ²');icon.className='representation-icon';icon.setAttribute('aria-hidden','true');button.append(icon,node('span','Independencia'));button.title='Asumir independencia de las observaciones: '+(enabled?'activada':'desactivada');button.setAttribute('aria-label',button.title);});
  independenceButtons.forEach(button=>button.addEventListener('click',()=>{
    const check=$('assume-independent'),setting=independenceSetting(button);
    if(setting){
      setting.assumeIndependent=!(setting.assumeIndependent??check.checked);
      syncIndependenceButtons();previewCache.clear();clearRenderedPreviews();invalidate();
    }else{
      check.checked=!check.checked;check.dispatchEvent(new Event('change',{bubbles:true}));
    }
  }));
  $('assume-independent').addEventListener('change',syncIndependenceButtons);syncIndependenceButtons();
  const assumptionsDialog=$('analysis-assumptions');
  if(assumptionsDialog){
    const noticeKey='umss:analysis-assumptions:'+JSON.stringify([root.dataset.draftOwner,config.analysisId,bootstrap.cutoff]);
    const remember=()=>{try{sessionStorage.setItem(noticeKey,'seen');}catch{}};
    const dismiss=()=>{remember();assumptionsDialog.close();};
    $('analysis-assumptions-continue').addEventListener('click',dismiss);
    $('analysis-assumptions-review').addEventListener('click',()=>{dismiss();const controls=$('analysis-controls');controls.open=true;controls.scrollIntoView({block:'center'});$('assume-independent').focus();});
    assumptionsDialog.addEventListener('cancel',remember);
    let seen=false;try{seen=sessionStorage.getItem(noticeKey)==='seen';}catch{}
    if(!config.assumeIndependent)$('analysis-assumptions-message').textContent='Este reporte tiene desactivado el supuesto de independencia. Se conserva tu elección; puedes cambiarla en Revisar controles.';
    if(!seen)assumptionsDialog.showModal();
  }
  input('reportTitle',config.title,value=>config.title=value);
  input('custom-introduction',config.introduction,value=>config.introduction=value);
  input('custom-comment',config.comment,value=>config.comment=value);
  input('custom-context',config.context,value=>config.context=value,true);
  input('custom-tables',config.tables,value=>config.tables=value,true);
  input('custom-charts',config.charts,value=>config.charts=value,true);
  input('question-title','',value=>{if(active())active().title=value;});
  input('question-comment','',value=>{if(active())active().comment=value;});
  input('edit-cross-title','',value=>{if(cross)crossSetting(cross).title=value;});
  input('edit-cross-comment','',value=>{if(cross)crossSetting(cross).comment=value;});
  input('advanced-title','',value=>{if(advancedIndex!==null)config.advanced[advancedIndex].title=value;});
  input('advanced-comment','',value=>{if(advancedIndex!==null)config.advanced[advancedIndex].comment=value;});
  const advancedKey=item=>item.type+':'+item.questions.join('|');
  function renderAdvancedList(){
    const lists = {scatter:$('scatter-list'), radar:$('advanced-list')};
    Object.values(lists).forEach(container => container.replaceChildren());
    config.advanced.forEach((item,index)=>{
      const container = lists[item.type];
      if(!container)return;
      const row=node('div');row.className='custom-choice';const label=node('label'),check=node('input');check.type='checkbox';check.checked=item.included;check.setAttribute('aria-label','Incluir '+item.title);check.addEventListener('change',()=>{item.included=check.checked;invalidate();});label.append(check,node('span','Incluir'));
      const button=node('button',item.title);button.type='button';button.dataset.advanced=String(index);button.setAttribute('aria-pressed',String(index===advancedIndex));button.addEventListener('click',()=>{advancedIndex=advancedIndex===index?null:index;renderAdvancedList();render();});row.append(label,button);
      container.append(row);
    });
    if (!lists.scatter.childElementCount) lists.scatter.append(node('p','No hay dispersiones añadidas.'));
    if (!lists.radar.childElementCount) lists.radar.append(node('p','No hay radares añadidos.'));
  }
  function addAdvanced(type,ids,title){
    const key=type+':'+ids.join('|');let index=config.advanced.findIndex(item=>advancedKey(item)===key);
    if(index<0){config.advanced.push({type,questions:ids,title:title.slice(0,200),comment:'',included:true});index=config.advanced.length-1;}else config.advanced[index].included=true;
    advancedIndex=index;renderAdvancedList();invalidate();$(type==='scatter'?'scatter-status':'advanced-status').textContent='Gráfico añadido a la configuración. Revisa su vista previa y sus bases.';
  }
  const advancedOptions=bootstrap.advancedOptions||{numeric:[],radar:[]};
  function updateReportMetadata(result,options){
    for(const v of result?.variables||[]){const original=bootstrap.result.variables.find(q=>q.question_id===v.question_id);if(!original)continue;for(const key of ['numeric','converted','quality','univariate','advanced','unit','pending','method','text_counts','text_available','sensitive_text']){if(v[key]===undefined)delete original[key];else original[key]=v[key];}}
    if(options){Object.assign(advancedOptions,options);renderAdvancedOptions();}
    tabulationEditor?.options();
    crossQuickCuts.clear();
    if(screen==='cruce-nuevo')renderCandidates();
    if(window.ReportDrafts.reconcileReportQuestions(config,bootstrap.result.variables)){
      draftStatus.textContent='Se ajustaron las representaciones que ya no están disponibles tras actualizar el diccionario.';
    }
    if(screen==='pregunta'){questionCutPanel=null;questionButtons();}
  }
  function renderAdvancedOptions(){
    for(const id of ['scatter-x','scatter-y']){const selected=$(id).value;$(id).replaceChildren();advancedOptions.numeric.forEach(item=>{const option=node('option',VariableNames.of(item.label)+' ('+item.unit+')');option.value=item.id;$(id).append(option);});if(advancedOptions.numeric.some(item=>item.id===selected))$(id).value=selected;else if(id==='scatter-y'&&advancedOptions.numeric.length>1)$(id).selectedIndex=1;}
    $('add-scatter').disabled=advancedOptions.numeric.length<2;$('radar-options').replaceChildren();
    $('scatter-status').textContent=advancedOptions.numeric.length<2?'Se necesitan dos preguntas numéricas disponibles en este conjunto.':'';
    advancedOptions.radar.forEach(item=>{const button=node('button',item.title);button.type='button';button.className='button button-outline';button.addEventListener('click',()=>addAdvanced('radar',item.questions,item.title));$('radar-options').append(button);});
    if(!advancedOptions.radar.length)$('radar-options').append(node('p','No hay paneles compatibles de cinco criterios de empleadores con su escala original en este conjunto.'));
  }
  renderAdvancedOptions();
  $('add-scatter').addEventListener('click',()=>{const x=$('scatter-x').value,y=$('scatter-y').value;if(!x||!y||x===y){$('scatter-status').textContent='Selecciona dos magnitudes distintas.';return;}addAdvanced('scatter',[x,y],[x,y].map(id=>VariableNames.of(advancedOptions.numeric.find(item=>item.id===id).label)).join(' × '));});
  const questionKinds=()=>[...root.querySelectorAll('[data-question-kind]:checked')].map(input=>input.dataset.questionKind);
  const visibleQuestionIds=()=>reportVisibleQuestions(questions(),bootstrap.result.variables,questionKinds());
  function applyQuestionFilters(){
    const visible=new Set(visibleQuestionIds());
    $('custom-questions').querySelectorAll('[data-question]').forEach(button=>button.closest('.custom-choice').hidden=!visible.has(button.dataset.question));
    $('questions-visible-status').textContent=visible.size+' de '+questions().length+' preguntas visibles. Las ocultas conservan su selección.';
    $('questions-select-visible').disabled=visible.size===0;$('questions-deselect-visible').disabled=visible.size===0;
  }
  root.querySelectorAll('[data-question-kind]').forEach(input=>input.addEventListener('change',()=>{applyQuestionFilters();if(question&&!visibleQuestionIds().includes(question)){question=null;render();}}));
  for(const [id,included] of [['questions-select-visible',true],['questions-deselect-visible',false]])$(id).addEventListener('click',()=>{
    reportIncludeVisible(questions(),visibleQuestionIds(),included);
    $('custom-questions').querySelectorAll('input[name=questions]').forEach(check=>check.checked=questions().find(q=>q.id===check.value).included);
    invalidate();
  });
  const hiddenCrosses=new Set();
  const crossLimit=10;
  const crossList=$('custom-crosses');
  function crossListControl(id,tag){
    const existing=$(id);
    if(existing)return existing;
    const control=node(tag);
    control.id=id;
    crossList.before(control);
    return control;
  }
  const crossToggle=crossListControl('toggle-report-crosses','button');
  crossToggle.type='button';
  crossToggle.className='button button-outline';
  crossToggle.setAttribute('aria-controls',crossList.id);
  const crossSelectionStatus=crossListControl('cross-selection-status','p');
  crossSelectionStatus.setAttribute('role','status');
  function syncCrossSelection(){
    const checks=[...$('custom-crosses').querySelectorAll('input[name="crossIds"]')];
    const atLimit=config.crossIds.length>=crossLimit;
    checks.forEach(check=>{
      check.checked=config.crossIds.includes(check.value);
      check.disabled=atLimit&&!check.checked;
    });
    const clear=atLimit||checks.every(check=>check.checked);
    crossToggle.textContent=clear&&checks.length?'Desmarcar todo':'Marcar todo';
    crossToggle.disabled=!checks.length;
    crossSelectionStatus.textContent=checks.length>crossLimit&&atLimit
      ?'Diez comparaciones incluidas. Desmarca alguna para elegir otra.':'';
  }
  crossToggle.addEventListener('click',()=>{
    const visible=bootstrap.crosses.filter(item=>!hiddenCrosses.has(item.id)).map(item=>item.id);
    const selected=new Set(config.crossIds);
    if(selected.size>=crossLimit||visible.every(id=>selected.has(id))){
      visible.forEach(id=>selected.delete(id));
    }else{
      for(const id of visible){
        if(selected.size>=crossLimit)break;
        if(!selected.has(id)){crossSetting(id);selected.add(id);}
      }
    }
    config.crossIds=[...selected];
    syncCrossSelection();
    invalidate();
  });
  const list=(container,items,isCross)=>{
    items.forEach(item=>{
    const id=item.id,row=node('div');row.className='custom-choice';
      const label=node('label'),check=node('input');check.type='checkbox';check.setAttribute('aria-label','Incluir '+(isCross?crossName(item):item.title));
      check.name=isCross?'crossIds':'questions';check.value=id;check.checked=isCross?config.crossIds.includes(id):item.included;
      check.addEventListener('change',()=>{if(isCross){config.crossIds=config.crossIds.filter(value=>value!==id);if(check.checked){crossSetting(id);config.crossIds.push(id);}syncCrossSelection();}else item.included=check.checked;invalidate();});label.append(check);if(isCross)label.append(node('span','Incluir'));
      const button=node('button',isCross?crossName(item):item.title);button.type='button';button.dataset[isCross?'cross':'question']=id;button.setAttribute('aria-pressed','false');
      button.addEventListener('click',()=>{if(isCross){cross=cross===id?null:id;if(cross&&!hasCrossPreview(cross))refresh();}else question=question===id?null:id;render();});row.append(label,button);
      if(isCross){const remove=node('button','Quitar');remove.type='button';remove.className='remove-report-cross';remove.setAttribute('aria-label','Quitar del reporte '+(config.crossSettings.find(c=>c.id===id)?.title||crossName(item)));remove.addEventListener('click',()=>{hiddenCrosses.add(id);config.crossIds=config.crossIds.filter(value=>value!==id);if(cross===id)cross=null;previewCache.clear();clearRenderedPreviews();renderCrossList();invalidate();render();});row.append(remove);}
      container.append(row);
    });
    if(!isCross)applyQuestionFilters();
  };
  const renderCrossList=()=>{
    const container=$('custom-crosses');container.replaceChildren();
    const visible=bootstrap.crosses.filter(item=>!hiddenCrosses.has(item.id));list(container,visible,true);
    syncCrossSelection();
    if(!visible.length)container.append(node('p','No hay comparaciones visibles. Puedes crear una o volver a mostrar las quitadas.'));
    if(hiddenCrosses.size){const restore=node('button','Volver a mostrar comparaciones quitadas ('+hiddenCrosses.size+')');restore.type='button';restore.className='restore-report-cross';restore.addEventListener('click',()=>{hiddenCrosses.clear();renderCrossList();render();});container.append(restore);}
  };
  list($('custom-questions'),questions(),false);renderCrossList();
  tabulationEditor=window.createReportTabulationEditor({
    config,engine:offlineEngine,source:()=>localTabulationSource,results:tabulationResults,
    changed:()=>{advancedIndex=null;invalidate();},prepare:()=>prepareReport(true),draft:recovered.value?.ui?.tabulation,
    questions:()=>bootstrap.crossChoices||[],numericQuestions:()=>advancedOptions.numeric||[],openCut:cutEditor,loadCutSources,
    calculateCuts:setting=>post('/admin/reportes/personalizar/tabulaciones/vista-previa?'+new URLSearchParams({analysisId:config.analysisId}),
      setting,AbortSignal.timeout(PREVIEW_TIMEOUT_MS)),
    textQuestions:()=>bootstrap.result.variables.filter(v=>v.text_available&&!v.sensitive_text),dictionaryButton
  });
  function saveDraft(){
    if(localFinished)return;localDirty=true;
    const knownCrosses=new Set(bootstrap.crosses.map(c=>c.id));
    const definitions=new Map((recovered.value?.ui?.localCrosses||[]).filter(c=>knownCrosses.has(c.id)).map(c=>[c.id,c]));
    for(const c of bootstrap.crosses.filter(c=>c.local))definitions.set(c.id,{id:c.id,row:c.localPair.row,column:c.localPair.column});
    const result=draftStore.save(config,{appliedConsultations:[...appliedConsultations],tabulation:tabulationEditor?.draft(),localCrosses:[...definitions.values()],templateName:$('presentation-template-name').value,saveTemplate:$('save-presentation-template').checked,hiddenCrosses:[...hiddenCrosses],crossLabels:bootstrap.crosses.filter(c=>c.id.startsWith('local-')||config.crossIds.includes(c.id)).map(c=>({id:c.id,row:c.result.row_label,column:c.result.column_label})),pair:[...pair],pairCuts:pair.filter(id=>axisCuts.has(id)).map(id=>({id,...axisCuts.get(id)})),pairRepresentations:[...pairRepresentations],pairTitle:$('new-cross-title').value,pairComment:$('new-cross-comment').value});
    if(result.status==='saved'){
      const url=new URL('/admin/reportes/recuperar',location.origin);url.search=new URLSearchParams({analysisId:config.analysisId,editing:String(editingTemplate),templateId:templateEditor.id||'',templateHash:templateEditor.hash||''});url.hash=location.hash;
      if(bootstrap.draftContext)url.searchParams.set('borrador',bootstrap.draftContext);
      if(url.href!==location.href)window.history.replaceState(null,'',url);
    }
    draftStatus.textContent=result.status==='saved'?'Cambios respaldados en este navegador · '+new Date(result.updatedAt).toLocaleTimeString('es-BO'):result.status==='conflict'?'Otra pestaña cambió la copia local. Esta pestaña conserva tus cambios en memoria; evita cerrarla hasta guardar.':'No se pudo guardar la copia local. Evita cerrar esta página hasta guardar en el servidor.';
  }
  function invalidate(){saveDraft();expectedHash='';$('custom-generate').disabled=true;sequence++;controller?.abort();status('Actualizando vista previa…');clearTimeout(timer);timer=setTimeout(refresh,250);}
  async function post(url,body,signal,progress){
    const sessionError=()=>Object.assign(Error('Verifica la sesión desde el aviso. Tu trabajo permanece abierto y no se confirmó el guardado.'),{sessionRequired:true});
    const connectionError=()=>Object.assign(Error('Servidor no disponible. Esta operación necesita conexión con Spring Boot; vuelve a iniciarlo y pulsa «Verificar sesión y continuar». Tus elecciones se conservan.'),{connectionUnavailable:true});
    if(editorSession.blocked())throw sessionError();
    if(editorSession.unavailable())throw connectionError();
    let response;
    try{response=await fetch(url,{method:'POST',credentials:'same-origin',cache:'no-store',signal,headers:{'Content-Type':'application/json','X-CSRF-TOKEN':csrf.value,Accept:'application/json'},body:JSON.stringify(body)});}
    catch(error){if(error.name==='AbortError')throw error;editorSession.markUnavailable();throw connectionError();}
    if(response.status===401||response.status===403||response.redirected){editorSession.require();throw sessionError();}
    if(response.status>=500){editorSession.markUnavailable();throw connectionError();}
    if(response.redirected||!response.headers.get('Content-Type')?.includes('application/json'))throw Error('La sesión expiró o la respuesta no se pudo verificar. Inicia sesión o vuelve a intentar.');
    let data;
    if(progress&&response.ok&&response.body){
      const reader=response.body.getReader(),decoder=new TextDecoder();let text='',bytes=0;
      try{while(true){const chunk=await reader.read();if(chunk.done)break;bytes+=chunk.value.byteLength;if(bytes>24*1024*1024){await reader.cancel();throw Error('El paquete supera el límite local de 24 MB. Puedes seguir usando la vista con conexión.');}text+=decoder.decode(chunk.value,{stream:true});progress(bytes);}text+=decoder.decode();data=JSON.parse(text);}finally{reader.releaseLock();}
    }else data=await response.json().catch(()=>({}));
    if(!response.ok)throw Object.assign(Error(data.message||data.detail||('El servidor rechazó la solicitud (HTTP '+response.status+'). Revisa la configuración del reporte.')),{status:response.status});return data;
  }
  async function refresh(){
    clearTimeout(timer);if(generating||applying||document.visibilityState!=='visible')return;const token=++sequence;controller?.abort();controller=new AbortController();expectedHash='';$('custom-generate').disabled=true;
    const crossReportError=$('cross-report-error');
    if(crossReportError)crossReportError.hidden=true;
    try{await tabulationEditor.ensure();}catch(error){status(error.message,true);return;}
    if(token!==sequence)return;
    tabulationEditor.renderList();
    const local=window.ReportLocal.projectReportLocal(workingPacket(),config);
    if(local){latest=local;$('custom-generate').disabled=!navigator.onLine||editorSession.blocked()||editorSession.unavailable();status('Vista local de la captura descargada. La configuración se verificará al generar.');render();return;}
    if(config.crossIds.some(id=>id.startsWith('local-'))){status('Preparando datos para reconstruir las comparaciones pendientes del borrador…');prepareReport();return;}
    if(!navigator.onLine){latest=null;status('Esta combinación necesita datos que todavía no se descargaron. Tu personalización se conserva; vuelve con conexión para prepararla.',true);render();return;}
    preparation.pause();
    status('Preparando la vista previa. Puede tardar hasta 90 segundos…');
    const requestController=controller,timeout=setTimeout(()=>requestController.abort(),PREVIEW_TIMEOUT_MS);
    try{
      const key=previewKey();
      const data=previewCache.get(key)||await post('/admin/reportes/personalizar/vista-previa'+(cross?'?focusCross='+encodeURIComponent(cross):''),window.ReportDrafts.reportServerConfiguration(config),controller.signal);
      if(token===sequence){if(previewCache.size>=6)previewCache.delete(previewCache.keys().next().value);previewCache.set(key,data);}
      if(token!==sequence)return;latest=data;for(const v of data.catalog?.display_result?.variables||[]){const original=bootstrap.result.variables.find(q=>q.question_id===v.question_id);if(original&&!v.cut_source){if(v.text_counts)original.text_counts=v.text_counts;else delete original.text_counts;}}if(screen==='pregunta')questionButtons();expectedHash=data.hash;$('custom-generate').disabled=false;status('Vista previa verificada con el corte congelado.');render();prepareReport();
    }catch(error){if(token!==sequence)return;if(!error.sessionRequired)latest=null;expectedHash='';status(error.name==='AbortError'?'La vista previa superó el tiempo de espera. Puedes volver a intentar; se conserva el mismo corte de datos.':error.message+(error.sessionRequired&&latest?' La vista mostrada corresponde a la última revisión cargada.':''),true);
      if(error.status===400){rejectedPreviewKey=previewKey();if(crossReportError){crossReportError.textContent='Configuración del reporte: '+error.message;crossReportError.hidden=false;}}
      render();}
    finally{clearTimeout(timeout);}
  }
  function render(){
    const containers=['full-preview','question-list-preview','question-editor-preview','cross-list-preview','edit-cross-preview','scatter-preview','advanced-list-preview','advanced-editor-preview','text-preview'];containers.forEach(id=>$(id).replaceChildren());
    root.querySelectorAll('[data-question]').forEach(button=>{button.setAttribute('aria-pressed',String(button.dataset.question===question));button.textContent=questions().find(q=>q.id===button.dataset.question).title;});
    root.querySelectorAll('[data-cross]').forEach(button=>{button.setAttribute('aria-pressed',String(button.dataset.cross===cross));button.textContent=config.crossSettings.find(item=>item.id===button.dataset.cross)?.title||crossName(bootstrap.crosses.find(item=>item.id===button.dataset.cross));});
    $('custom-edit-cross').hidden=!cross;
    $('custom-edit-question').hidden=!question;$('question-hint').hidden=!!question;$('cross-hint').hidden=!!cross;
    const advancedSelection=config.advanced[advancedIndex];
    $('edit-advanced').hidden=advancedSelection?.type!=='radar';$('advanced-hint').hidden=advancedSelection?.type==='radar';
    $('edit-scatter').hidden=advancedSelection?.type!=='scatter';$('scatter-hint').hidden=advancedSelection?.type==='scatter';
    if(!latest)return;
    const draw=(container,html,content)=>{
      const source=node('div');source.innerHTML=html;
      const result=content.display_result||content.analysis.result;
      const sources=[...source.querySelectorAll('[data-report-variable],[data-report-cross],[data-report-advanced]')].map(e=>e.hasAttribute('data-report-variable')?result.variables[Number(e.dataset.reportVariable)]:e.hasAttribute('data-report-cross')?(content.display_crosses||content.crosses)[Number(e.dataset.reportCross)]:content.advanced_charts[Number(e.dataset.reportAdvanced)]);
      const key=JSON.stringify([html,sources]);let entry=renderedPreviews.get(key);
      if(entry){renderedPreviews.delete(key);renderedPreviews.set(key,entry);container.replaceChildren(...entry.nodes);entry.dispose.resize?.();return;}
      container.replaceChildren(...source.childNodes);
      entry={nodes:[...container.childNodes],dispose:window.ReportCharts(container,content)};renderedPreviews.set(key,entry);
      while(renderedPreviews.size>8){const oldest=renderedPreviews.keys().next().value,removed=renderedPreviews.get(oldest);removed.dispose();removed.nodes.forEach(n=>n.remove());renderedPreviews.delete(oldest);}
    };
    if(screen==='reporte')draw($('full-preview'),latest.html,latest.content);
    if(screen==='preguntas'||screen==='pregunta'){
      if(!question)return;const source=node('div');source.innerHTML=latest.catalogHtml;
      const section=[...source.querySelectorAll('[data-question-id]')].find(item=>item.dataset.questionId===question);
      const target=$(screen==='preguntas'?'question-list-preview':'question-editor-preview');if(section)draw(target,section.outerHTML,latest.catalog);else target.append(node('p','Activa una representación para previsualizar esta pregunta.'));
    }
    if((screen==='cruces'||screen==='cruce-editar')&&cross){
      const result=(latest.catalog.display_crosses||latest.catalog.crosses||[]).find(item=>item.id===cross)?.result;
      root.dataset.crossExploratory=String(!!result?.table?.exploratory);
      const source=node('div');source.innerHTML=latest.catalogHtml;
      const section=[...source.querySelectorAll('[data-cross-id]')].find(item=>item.dataset.crossId===cross);
      const target=$(screen==='cruces'?'cross-list-preview':'edit-cross-preview');
      if(section){draw(target,section.outerHTML,latest.catalog);addComparisonView(target,result,config.crossSettings.find(item=>item.id===cross));}
      else target.append(node('p','Activa una representación para previsualizar esta comparación.'));
    }
    if(['avanzados','avanzado','dispersion'].includes(screen)&&advancedSelection){
      const source=node('div');source.innerHTML=latest.catalogHtml;const key=advancedKey(advancedSelection),section=[...source.querySelectorAll('[data-advanced-id]')].find(item=>item.dataset.advancedId===key);
      const target={avanzados:'advanced-list-preview',avanzado:'advanced-editor-preview',dispersion:'scatter-preview'};
      if(section)draw($(target[screen]),section.outerHTML,latest.catalog);
    }
    if(screen==='presentacion'){
      const t=latest.content.template,p=$('text-preview');p.append(node('h3',t.title));if(config.context)p.append(node('p','Contexto y fuentes incluidos · corte '+bootstrap.cutoff));
      p.append(node('h3','Introducción'),node('p',t.introduction||'Sin introducción.'),node('h3','Comentario general'),node('p',latest.content.comment||'Sin comentarios.'));
    }
  }
  function checkCandidatePairs(){
    if(!pair.length||document.visibilityState!=='visible')return;
    if(pair.some(id=>axisCuts.has(id)) || !(bootstrap.crossChoices||[]).find(choice=>choice.id===pair[0])?.eligible)return;
    const key=pair[0]+'|'+!!config.assumeIndependent+'|'+!!config.exploratorySmallCounts;
    if(compatibilityCache.has(key)||compatibilityKey===key)return;
    if(localCrossSource){
      compatibilityKey=key;const token=++localCompatibilityGeneration;
      offlineEngine.compatibility({analysisId:config.analysisId,row:pair[0],assumeIndependent:config.assumeIndependent,exploratorySmallCounts:config.exploratorySmallCounts}).then(choices=>{
        if(token!==localCompatibilityGeneration)return;compatibilityCache.set(key,new Map(choices.map(c=>[c.id,c])));compatibilityKey='';if(screen==='cruce-nuevo')renderCandidates();
      }).catch(error=>{if(token!==localCompatibilityGeneration)return;compatibilityKey='';$('new-cross-status').textContent=error.message;});return;
    }
    if(!navigator.onLine||editorSession.unavailable()||editorSession.blocked())return;
    compatibilityController?.abort();compatibilityController=new AbortController();compatibilityKey=key;
    const request=compatibilityController;
    post('/admin/reportes/personalizar/cruces/compatibilidad',{analysisId:config.analysisId,row:pair[0],column:'',assumeIndependent:config.assumeIndependent,exploratorySmallCounts:config.exploratorySmallCounts},request.signal).then(result=>{
      if(request!==compatibilityController)return;
      compatibilityCache.set(key,new Map(result.choices.map(choice=>[choice.id,choice])));compatibilityKey='';
      if(screen==='cruce-nuevo')renderCandidates();
    }).catch(()=>{if(request!==compatibilityController)return;compatibilityKey='';compatibilityCache.set(key,new Map((bootstrap.crossChoices||[]).map(choice=>[choice.id,{status:'ERROR_COMPROBACION',executed:false}])));if(screen==='cruce-nuevo')renderCandidates();});
  }
  function renderCandidates(){
    checkCandidatePairs();
    const container=$('cross-candidates');
    const focusPanel = document.activeElement?.closest('.report-quick-cut');
    const focusQuestion = container.contains(focusPanel) ? focusPanel.dataset.cutQuestion : undefined;
    const focusValue = document.activeElement?.dataset.quickCutValue;
    container.replaceChildren();
    const choices=bootstrap.crossChoices||[];
    for(const group of [...new Set(choices.map(item=>item.group))]){
      const details=node('details');details.open=true;details.append(node('summary',group));
      for(const choice of choices.filter(item=>item.group===group)){
        const chosen=pair.includes(choice.id),base=choices.find(item=>item.id===pair[0]);
        const cut=axisCuts.get(choice.id);
        const cells=base&&base.id!==choice.id&&base.options*choice.options>2500;
        const configurable=choice.configurable??choice.eligible;
        const disabled=pairSaving||!(choice.eligible||configurable&&cutEditor)||(!chosen&&pair.length===2);
        const card=node('div');card.className='cross-candidate '+(chosen?'chosen':disabled?'unavailable':pair.length?'compatible':'');
        const label=node('label'),check=node('input');check.type='checkbox';check.checked=chosen;check.disabled=disabled;check.dataset.candidate=choice.id;
        check.addEventListener('change',()=>{pairHash='';pairPreview=null;pairSequence++;pairController?.abort();newDispose?.();newDispose=null;$('new-cross-preview').replaceChildren();if(check.checked)pair.push(choice.id);else pair=pair.filter(id=>id!==choice.id);$('new-cross-title').value=pair.map(id=>VariableNames.of(choices.find(item=>item.id===id).label)).join(' × ').slice(0,200);saveDraft();renderCandidates();previewPair();});
        const name=VariableNames.of(choice.label);
        label.append(check,node('span',name));
        card.append(label);
        if(VariableNames.differs(name,choice.label)){const original=node('small',choice.label);original.className='original-question';card.append(original);}
        if (configurable) {
          const description = cut ? (cut.source === 'terms' ? 'Términos extraídos' : cut.source === 'numeric' ? 'Cantidades extraídas' : 'Datos de origen')
            + ' · ' + (cut.ranges?.length ? cut.ranges.map(window.reportCrossRangeLabel)
              .filter((_, index) => !cut.selectedRanges || cut.selectedRanges.includes(index)).join(', ')
              : cut.values ? cut.values.length+' seleccionados' : 'Todas las categorías')
            : choice.eligible ? 'Datos de origen' : 'Configura los cortes para usar este eje.';
          card.append(node('small',(chosen?(pair[0]===choice.id?'Filas · ':'Columnas · '):'')+description));
          const edit=node('button',cut?'Editar cortes':'Realizar cortes');
          edit.type='button';edit.className='button button-outline';edit.dataset.cutQuestionId=choice.id;
          edit.disabled=pairSaving;
          edit.addEventListener('click',()=>cutEditor(choice,cut));
          const actions = node('div');
          actions.className = 'tabulation-candidate-actions';
          if(cutEditor)actions.append(edit);
          if (bootstrap.result.variables.some(variable => variable.question_id === choice.id
              && variable.text_available && !variable.sensitive_text)) actions.append(dictionaryButton(choice.id));
          if (actions.childElementCount) card.append(actions);
          if (window.createReportQuickCut) {
            if (!crossQuickCuts.has(choice.id)) {
              const quick = window.createReportQuickCut({
                getCut: () => axisCuts.get(choice.id),
                load: () => loadCutSources(choice.id),
                apply: next => applyCrossCut(choice.id, next),
                disabled: () => pairSaving,
                implicitSelection: choice.eligible,
              });
              quick.panel.dataset.cutQuestion = choice.id;
              crossQuickCuts.set(choice.id, quick);
            }
            const quick = crossQuickCuts.get(choice.id);
            card.append(quick.panel);
            quick.render();
          }
        } else card.append(node('small','Campo excluido de los cruces.'));
        const compatible=(choice.eligible&&!cells)||!!cut;
        const candidateResult=pair.length===2&&chosen&&pairPreview?{executed:pairPreview.cross.result.table.p!=null,status:pairPreview.cross.result.table.status,belowFive:pairPreview.cross.result.table.below_five_count,exploratory:!!pairPreview.cross.result.table.exploratory}:compatibilityCache.get(pair[0]+'|'+!!config.assumeIndependent+'|'+!!config.exploratorySmallCounts)?.get(choice.id);
        const verified=compatible&&candidateResult?.executed;
        const badge=node('span',verified?'✓✓':compatible?'✓':'⊘');badge.className='cross-test-compatibility';badge.dataset.compatible=String(compatible);badge.setAttribute('role','img');const reason=compatible?'Tipo compatible con chi-cuadrado; las frecuencias esperadas se comprueban al elegir el par.':cells?'El cruce supera las 2500 celdas admitidas.':choice.reason;const explanation=!compatible?reason:candidateResult?.exploratory?'Comparación exploratoria: hay esperadas menores de 5; la aproximación puede dar conclusiones poco fiables.':verified?'Prueba aplicable con la pregunta seleccionada: controles de chi-cuadrado superados.':candidateResult?.status==='FRECUENCIAS_INSUFICIENTES'?'Tipo compatible, pero este par tiene '+candidateResult.belowFive+' celdas con frecuencia esperada menor de 5.':candidateResult?.status==='INDEPENDENCIA_NO_DOCUMENTADA'?'Tipo compatible; falta activar o documentar la independencia de las observaciones.':candidateResult?.status==='ERROR_COMPROBACION'?'No se pudo comprobar este par; vuelve a abrir el editor para reintentar.':candidateResult?'Tipo compatible; la prueba no es aplicable a este par ('+candidateResult.status+').':pair.length?'Tipo compatible; comprobando este par.':'Tipo compatible; selecciona una pregunta para comprobar el par.';
        badge.dataset.exploratory=String(!!candidateResult?.exploratory);badge.dataset.verified=String(!!verified);badge.title=explanation;badge.setAttribute('aria-label',explanation);badge.tabIndex=0;
        if(!pair.some(id=>axisCuts.has(id))&&!cut)card.append(badge);
        details.append(card);
      }container.append(details);
    }
    $('cross-pair-status').textContent=pair.length+'/2 preguntas seleccionadas';$('add-report-cross').disabled=pair.length!==2||!pairHash||pairSaving||!pairRepresentations.length;
    if (focusQuestion) {
      const panel = crossQuickCuts.get(focusQuestion)?.panel;
      const option = [...(panel?.querySelectorAll('[data-quick-cut-value]') || [])]
        .find(button => button.dataset.quickCutValue === focusValue);
      (option || panel?.querySelector('summary'))?.focus({preventScroll:true});
    }
  }
  function drawNewCross(){
    newDispose?.();newDispose=null;const container=$('new-cross-preview');container.replaceChildren();if(!pairPreview||screen!=='cruce-nuevo')return;
    root.dataset.crossExploratory=String(!!pairPreview.cross.result.table.exploratory);container.innerHTML=pairPreview.html;const heading=container.querySelector('h3');if(heading)heading.textContent=$('new-cross-title').value.trim()||'Nueva comparación';
    const comment=$('new-cross-comment').value;if(comment.trim()){const p=node('p',comment);p.className='report-prose';heading?.after(p);}
    newDispose=window.ReportCharts(container,{analysis:{result:{variables:[]}},crosses:[pairPreview.cross]});
    addComparisonView(container,pairPreview.cross.result);
  }
  async function previewPair(){
    if(pair.length!==2){$('new-cross-status').textContent='Selecciona dos preguntas compatibles.';return;}
    const pendingAxes=pair.flatMap((id,index)=>!axisCuts.has(id)&&!bootstrap.crossChoices.find(choice=>choice.id===id)?.eligible?[index===0?'Filas':'Columnas']:[]);
    if(pendingAxes.length){
      $('new-cross-status').textContent='Falta configurar '+pendingAxes.join(' y ')+'. Usa «Corte rápido» o «Realizar cortes» en '+(pendingAxes.length===1?'esa pregunta':'ambas preguntas')+'.';
      return;
    }
    const cuts=pairCuts();
    if(localCrossSource&&!cuts.rowCut&&!cuts.columnCut){
      const token=++pairSequence;pairController?.abort();pairHash='';$('new-cross-status').textContent='Calculando en este dispositivo…';
      try{
        const snapshot=await offlineEngine.calculate({analysisId:config.analysisId,row:pair[0],column:pair[1],representations:[...pairRepresentations],assumeIndependent:config.assumeIndependent,exploratorySmallCounts:config.exploratorySmallCounts});
        if(token!==pairSequence)return;pairPreview={cross:snapshot,html:window.ReportOffline.crossHTML(snapshot)};pairHash='local';
        $('new-cross-status').textContent='Calculado sin servidor. Puedes añadirlo al borrador; se verificará al registrar el reporte.';drawNewCross();renderCandidates();
      }catch(error){if(token===pairSequence){pairHash='';$('new-cross-status').textContent=error.message;renderCandidates();}}return;
    }
    if(!navigator.onLine||editorSession.unavailable()||editorSession.blocked()){pairHash='';$('add-report-cross').disabled=true;$('new-cross-status').textContent='Crear una comparación nueva necesita conexión con el servidor. Se conservan tus preguntas seleccionadas; las comparaciones descargadas siguen disponibles.';return;}
    if(pair.length!==2){$('new-cross-status').textContent='Selecciona dos preguntas compatibles.';return;}
    const token=++pairSequence;pairController?.abort();pairController=new AbortController();$('new-cross-status').textContent='Calculando desde el conjunto congelado…';
    const requestController=pairController,timeout=setTimeout(()=>requestController.abort(),PREVIEW_TIMEOUT_MS);
    try{
      const result=await post('/admin/reportes/personalizar/cruces/vista-previa',{analysisId:config.analysisId,row:pair[0],column:pair[1],representations:pairRepresentations,assumeIndependent:config.assumeIndependent,exploratorySmallCounts:config.exploratorySmallCounts,...cuts},pairController.signal);
      if(token!==pairSequence)return;pairPreview=result;pairHash=result.hash;$('new-cross-status').textContent='Cruce verificado. Revisa su tabla y diagnóstico antes de añadirlo.';drawNewCross();renderCandidates();
    }catch(error){if(token!==pairSequence)return;pairHash='';$('new-cross-status').textContent=error.name==='AbortError'?'La consulta tardó demasiado. Cambia una selección para volver a intentar.':error.message;renderCandidates();}
    finally{clearTimeout(timeout);}
  }
  for(const id of ['new-cross-title','new-cross-comment'])$(id).addEventListener('input',drawNewCross);
  $('add-report-cross').addEventListener('click',async()=>{
    if(pairSaving||!pairHash||pair.length!==2)return;
    const previousLocal=window.ReportDrafts.reportLocalCrossForPair(bootstrap.crosses,pairPreview?.cross);
    if(config.crossIds.length>=crossLimit&&!replacingCross&&(!previousLocal||!config.crossIds.includes(previousLocal.id))){$('new-cross-status').textContent='Ya hay diez comparaciones incluidas. Quita una antes de añadir otra.';return;}
    pairSaving=true;renderCandidates();const title=$('new-cross-title').value.trim(),comment=$('new-cross-comment').value;
    const representations=[...pairRepresentations],request={pair:{analysisId:config.analysisId,row:pair[0],column:pair[1],representations,assumeIndependent:config.assumeIndependent,exploratorySmallCounts:config.exploratorySmallCounts,...pairCuts()},expectedHash:pairHash};
    try{
      let saved;
      if(pairPreview?.cross.local){saved={...pairPreview.cross,id:previousLocal?.id||'local-'+crypto.randomUUID()};}
      else saved=await post('/admin/reportes/personalizar/cruces',request);
      const existingIndex=bootstrap.crosses.findIndex(item=>item.id===saved.id);if(existingIndex<0)bootstrap.crosses.unshift(saved);else bootstrap.crosses[existingIndex]=saved;
      if(replacingCross&&replacingCross!==saved.id){
        config.crossIds=config.crossIds.filter(id=>id!==replacingCross);
        config.crossSettings=config.crossSettings.filter(setting=>setting.id!==replacingCross);
      }
      replacingCross=null;
      if(!config.crossIds.includes(saved.id))config.crossIds.push(saved.id);
      config.crossSettings=config.crossSettings.filter(item=>item.id!==saved.id);config.crossSettings.push({id:saved.id,title:title||crossName(saved).slice(0,200),comment,representations});
      hiddenCrosses.delete(saved.id);cross=saved.id;renderCrossList();invalidate();location.hash='cruces';
    }catch(error){pairHash='';$('new-cross-status').textContent=error.message+' Vuelve a seleccionar las preguntas para revisar la vista previa.';}
    finally{pairSaving=false;renderCandidates();}
  });
  $('edit-saved-cross-cuts')?.addEventListener('click', () => {
    const original = bootstrap.crosses.find(item => item.id === cross);
    const spec = original?.spec;
    if (!spec?.rowQuestion || !spec?.columnQuestion) return;
    const setting = crossSetting(cross);
    replacingCross = original.id;
    pair = [spec.rowQuestion, spec.columnQuestion];
    axisCuts.clear();
    for (const [id, axis] of [[spec.rowQuestion, spec.rowAxis], [spec.columnQuestion, spec.columnAxis]]) {
      if (axis) axisCuts.set(id, {source:axis.source, values:axis.values,
        ranges:axis.ranges.map(([minimum, maximum])=>({minimum, maximum})), selectedRanges:axis.selectedRanges});
    }
    pairRepresentations = [...setting.representations];
    $('new-cross-title').value = setting.title;
    $('new-cross-comment').value = setting.comment;
    location.hash = 'cruce-nuevo';
  });
  function route(){
    const next=(location.hash.slice(1)||'reporte');if(!['reporte','personalizar','preguntas','pregunta','cruces','cruce-nuevo','cruce-editar','dispersion','avanzados','avanzado','tabulaciones','presentacion'].includes(next)){location.hash='reporte';return;}
    if(next==='preguntas'&&screen!=='pregunta')question=null;if(next==='cruces'&&!['cruces','cruce-editar','cruce-nuevo'].includes(screen))cross=null;
    if(next==='pregunta'&&!question){location.hash='preguntas';return;}
    if(next==='cruce-editar'&&!cross){location.hash='cruces';return;}
    if(next!=='cruce-nuevo'){pairController?.abort();pairSequence++;newDispose?.();newDispose=null;replacingCross=null;}
    else if(screen!=='cruce-nuevo'){pairHash='';pairPreview=null;$('new-cross-preview').replaceChildren();$('new-cross-status').textContent='Selecciona dos preguntas compatibles.';renderCandidates();
      representationButtons($('new-cross-representations'),pairRepresentations,crossChoices,()=>{saveDraft();pairHash='';pairPreview=null;pairSequence++;pairController?.abort();newDispose?.();newDispose=null;$('new-cross-preview').replaceChildren();renderCandidates();if(pairRepresentations.length)previewPair();else $('new-cross-status').textContent='Activa al menos una representación.';});if(pair.length===2)previewPair();}
    if(['avanzados','dispersion'].includes(next)&&screen!=='avanzado')advancedIndex=null;if(next==='avanzado'&&advancedIndex===null){location.hash='avanzados';return;}
    screen=next;root.querySelectorAll('[data-custom-screen]').forEach(section=>section.hidden=section.dataset.customScreen!==screen);
    const titles={tabulaciones:'Tabulaciones cruzadas',reporte:'Generar reporte',personalizar:'Personalizar reporte',preguntas:'Preguntas y gráficos',pregunta:'Configurar esta pregunta',cruces:'Comparaciones del reporte','cruce-nuevo':'Crear comparación','cruce-editar':'Editar comparación',dispersion:'Dispersión',avanzados:'Gráficos avanzados',avanzado:'Configurar gráfico avanzado',presentacion:'Presentación y comentarios'};
    $('custom-heading').textContent=screen==='reporte'&&editingTemplate?(templateEditor.id?'Editar plantilla':'Crear plantilla'):titles[screen];$('custom-back').hidden=screen==='reporte';$('custom-back').href=screen==='personalizar'?'#reporte':screen==='pregunta'?'#preguntas':'#personalizar';
    if(screen==='pregunta'){const q=active();$('question-title').value=q.title;$('question-comment').value=q.comment;$('question-original').textContent=bootstrap.result.variables.find(v=>v.question_id===question).label;questionButtons();}
    if(screen==='cruce-editar'){const setting=crossSetting(cross);$('edit-cross-title').value=setting.title;$('edit-cross-comment').value=setting.comment;syncIndependenceButtons();const editCuts=$('edit-saved-cross-cuts');if(editCuts)editCuts.hidden=!cutEditor||!bootstrap.crosses.find(item=>item.id===cross)?.spec?.rowQuestion;representationButtons($('edit-cross-representations'),setting.representations,crossChoices,invalidate);if(!hasCrossPreview(cross))refresh();}
    const inCrossEditor=screen.startsWith('cruce-')||screen==='dispersion';
    if(inCrossEditor)$('custom-back').href='#cruces';
    $('custom-back').textContent=inCrossEditor?'← Comparaciones':screen==='pregunta'?'← Preguntas y gráficos':screen==='personalizar'?'← Volver al reporte':'← Personalizar';
    if(screen==='avanzados'||screen==='dispersion')renderAdvancedList();
    if(screen==='avanzado'){
      const setting=config.advanced[advancedIndex], scatter=setting.type==='scatter';
      $('advanced-title').value=setting.title;$('advanced-comment').value=setting.comment;
      $('custom-back').href=$('back-advanced-editor').href=scatter?'#dispersion':'#avanzados';
      $('custom-back').textContent=scatter?'← Dispersión':'← Gráficos avanzados';
    }
    if(screen==='tabulaciones')tabulationEditor.show();else tabulationEditor.hide();
    render();
    if(!root.querySelector('dialog[open]'))$('custom-heading').focus({preventScroll:true});
    window.scrollTo(0,0);
  }
  $('save-presentation-template').addEventListener('change',()=>{$('presentation-template-name').disabled=!$('save-presentation-template').checked;});
  $('apply-presentation-template')?.addEventListener('click',async()=>{
    const button=$('apply-presentation-template');if(generating||applying)return;applying=true;button.disabled=true;$('presentation-template-status').textContent='Aplicando plantilla al corte seleccionado…';expectedHash='';sequence++;controller?.abort();clearTimeout(timer);$('custom-generate').disabled=true;
    try{
      const data=await post('/admin/reportes/personalizar/plantillas/aplicar',{templateId:$('presentation-template').value,analysisId:config.analysisId});
      for(const item of data.crosses)if(!bootstrap.crosses.some(c=>c.id===item.id))bootstrap.crosses.push(item);
      Object.assign(config,window.ReportDrafts.reportTemplateConfiguration(data.configuration,config));hiddenCrosses.clear();
      config.crossSettings=config.crossSettings||[];config.advanced=config.advanced||[];
      config.questions.forEach(q=>q.representations=q.representations||['table','columns']);
      config.crossSettings.forEach(c=>c.representations=c.representations||['table','heat']);
      for(const [id,key,checked] of [['reportTitle','title',false],['custom-introduction','introduction',false],['custom-comment','comment',false],['custom-context','context',true],['custom-tables','tables',true],['custom-charts','charts',true]])$(id)[checked?'checked':'value']=config[key];
      $('assume-independent').checked=!!config.assumeIndependent;syncIndependenceButtons();
      compatibilityController?.abort();compatibilityController=null;compatibilityCache.clear();compatibilityKey='';localCompatibilityGeneration++;pairHash='';pairPreview=null;pairSequence++;pairController?.abort();
      question=null;cross=null;advancedIndex=null;$('custom-questions').replaceChildren();list($('custom-questions'),questions(),false);renderCrossList();renderAdvancedList();applying=false;invalidate();button.disabled=false;$('presentation-template-status').textContent='Plantilla aplicada. Revisa la vista previa antes de generar.';

    }catch(error){applying=false;$('presentation-template-status').textContent=error.message;button.disabled=false;refresh();}
  });
  form.addEventListener('submit',async event=>{
    event.preventDefault();if(generating||applying||$('custom-generate').disabled||screen!=='reporte')return;
    if(!navigator.onLine){status('Sin conexión. El reporte todavía no está registrado en el servidor.',true);return;}
    generating=true;preparation.pause();form.inert=true;root.setAttribute('aria-busy','true');$('custom-generate').disabled=true;let hash=expectedHash;
    try{
      await syncLocalCrosses();hash=expectedHash;
      const serialized=JSON.stringify(config),snapshot=window.ReportDrafts.reportServerConfiguration(config);
      if(!hash){status('Verificando la revisión exacta antes de registrar…');const verified=await post('/admin/reportes/personalizar/vista-previa',snapshot,AbortSignal.timeout(PREVIEW_TIMEOUT_MS));
        for(const setting of config.advanced.filter(a=>a.type==='tabulation'&&a.included)){
          const key='tabulation:'+setting.questions.join('|'),local=tabulationResults.get(key),remote=verified.content.advanced_charts.find(a=>a.id===key);
          if(local&&!MultivariableTabulation.equivalent(local,remote))throw Error('La tabulación local no coincide con el servidor. El borrador se conserva y no se registra el reporte.');
        }hash=verified.hash;}
      if(JSON.stringify(config)!==serialized)throw Error('La configuración cambió durante la verificación. Revisa y vuelve a generar; no se registró esta revisión.');
      if(editingTemplate){const saved=await post('/admin/plantillas-reportes/guardar',{configuration:snapshot,expectedHash:hash,templateId:templateEditor.id||'',templateHash:templateEditor.hash||'',name:$('presentation-template-name').value});localFinished=true;draftStore.clear();location.assign(saved.url);return;}const data=await post(form.action,{configuration:snapshot,expectedHash:hash,saveTemplate:$('save-presentation-template').checked,templateName:$('presentation-template-name').value});localFinished=true;draftStore.clear();location.assign(data.url);}
    catch(error){status(error.message,true);expectedHash='';const local=window.ReportLocal.projectReportLocal(workingPacket(),config);if(local)latest=local;else if(!error.sessionRequired)latest=null;render();$('custom-generate').disabled=!local||!navigator.onLine||editorSession.blocked()||editorSession.unavailable();}
    finally{generating=false;form.inert=false;root.removeAttribute('aria-busy');}
  });
  if(editingTemplate){$('save-presentation-template').checked=true;$('save-presentation-template').closest('label').hidden=true;$('presentation-template-name').disabled=false;$('presentation-template-name').value=templateEditor.name||'';$('custom-generate').textContent=templateEditor.id?'Guardar cambios de plantilla':'Guardar plantilla';}
  if(recovered.status==='restored'){
    const ui=recovered.value.ui||{};
    if(typeof ui.templateName==='string')$('presentation-template-name').value=ui.templateName;
    if(!editingTemplate){$('save-presentation-template').checked=!!ui.saveTemplate;$('presentation-template-name').disabled=!ui.saveTemplate;}
    for(const id of ui.hiddenCrosses||[])hiddenCrosses.add(id);renderCrossList();
    pair=(ui.pair||[]).filter(id=>(bootstrap.crossChoices||[]).some(c=>c.id===id)).slice(0,2);
    for(const {id,...cut} of ui.pairCuts||[])if(pair.includes(id))axisCuts.set(id,cut);
    pairRepresentations=ui.pairRepresentations||['table','heat'];$('new-cross-title').value=ui.pairTitle||'';$('new-cross-comment').value=ui.pairComment||'';
  }
  for(const event of ['input','change'])root.addEventListener(event,({target})=>{
    if(!['tabulation-nonzero','tabulation-group'].includes(target.id)&&!target.closest('[data-combination-view],#cross-cut-dialog'))saveDraft();
  });
  async function refreshDictionaryMetadata() {
    sequence++;controller?.abort();clearTimeout(timer);preparation.clear();previewCache.clear();clearRenderedPreviews();
    try {
      const metadata=await post('/admin/reportes/personalizar/preparar?metadataOnly=true',{analysisId:config.analysisId},AbortSignal.timeout(PREVIEW_TIMEOUT_MS));
      updateReportMetadata(metadata.result,metadata.options);
      if(screen==='cruce-nuevo'){
        pairHash='';pairPreview=null;pairSequence++;pairController?.abort();
        drawNewCross();renderCandidates();previewPair();
      }
      invalidate();
      prepareReport(true);
    } catch(error) {
      status('No se pudieron actualizar las opciones del diccionario. Tus elecciones se conservan. '+error.message,true);
    }
  }
  window.addEventListener('focus',()=>{if(dictionaryOpened){dictionaryOpened=false;refreshDictionaryMetadata();}});
  window.addEventListener('focus',()=>{if(editorSession.blocked())reconnectEditor();});
  document.addEventListener('visibilitychange',()=>{
    if(document.visibilityState!=='visible'){preparation.pause();sequence++;controller?.abort();compatibilityController?.abort();compatibilityKey='';pairSequence++;pairController?.abort();clearTimeout(timer);}
    else if(rejectedPreviewKey!==previewKey()){preparation.resume();refresh();}
  });
  window.addEventListener('online',()=>{preparation.resume();refresh();});
  window.addEventListener('offline',()=>{editorSession.markUnavailable();preparation.pause();sequence++;controller?.abort();refresh();});
  window.addEventListener('hashchange',route);
  window.addEventListener('pagehide',()=>{preparation.pause();compatibilityController?.abort();if(localDirty)saveDraft();previewCache.clear();clearRenderedPreviews();controller?.abort();clearTimeout(timer);newDispose?.();pairController?.abort();});
  window.addEventListener('pageshow',event=>{if(event.persisted){preparation.resume();refresh();}});
  if(addedConsultations||pendingConsultations){saveDraft();draftStatus.textContent=[addedConsultations?('Consultas del análisis incluidas en el borrador: '+addedConsultations+'.'):'',pendingConsultations?('Consultas pendientes por límite o configuración repetida: '+pendingConsultations+'.'):''].filter(Boolean).join(' ');}
  route();refresh();
})();
