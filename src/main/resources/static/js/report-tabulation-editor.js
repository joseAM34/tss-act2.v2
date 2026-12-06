'use strict';
window.createReportTabulationEditor=({config,engine,source,results,changed,prepare,draft,textQuestions=()=>[],numericQuestions=()=>[],questions=()=>[],openCut,loadCutSources,calculateCuts,dictionaryOpened=()=>{}})=>{
  const $=id=>document.getElementById(id),container=$('tabulation-options'),list=$('tabulation-list'),status=$('tabulation-status');let editing=null,previewSerial=0,order=[],dispose,previewTimer,visible=false,saving=false;
  const nonzero=$('tabulation-nonzero'),nonzeroOption=$('tabulation-nonzero-option');
  const group=$('tabulation-group'),groupOption=$('tabulation-group-option');
  const viewOptions=$('tabulation-view-options');
  function updateCombinationView(){
    MultivariableTabulation.updateCombinationView($('tabulation-preview'),{nonzero:!!nonzero?.checked,group:!!group?.checked});
  }
  for(const input of [nonzero,group])input?.addEventListener('change',updateCombinationView);
  const showViewOptions=visible=>{
    for(const option of [nonzeroOption,groupOption])if(option)option.hidden=!visible;
    if(viewOptions)viewOptions.hidden=!visible;
    const legacyOrigin=$('tabulation-origin-option');if(legacyOrigin)legacyOrigin.hidden=true;
  };
  const clearPreview=()=>{previewSerial++;clearTimeout(previewTimer);dispose?.();dispose=null;showViewOptions(false);$('tabulation-preview').replaceChildren();$('tabulation-hint').textContent='Selecciona una tabulación o elige sus variables para previsualizarla.';$('tabulation-hint').hidden=false;};
  const node=(tag,text='')=>{const el=document.createElement(tag);el.textContent=text;return el;},key=a=>'tabulation:'+a.questions.join('|');
  const savedPanel=$('tabulation-saved'),builder=$('tabulation-builder'),presentation=$('tabulation-presentation');
  const editButton=$('tabulation-edit');
  const toggle=$('tabulation-toggle')||node('button','Marcar todo');
  if(!toggle.isConnected){toggle.type='button';toggle.className='button button-outline';list.before(toggle);}
  let viewing=null, building=false;
  let cuts=Object.create(null),mean=null;
  const quickCuts = new Map();
  const field=id=>source()?.dictionary.find(item=>item.id===id);
  const hasTerms=id=>textQuestions().find(item=>item.question_id===id)?.text_counts?.distribution?.some(term=>term.count>0);
  const hasNumeric=id=>!!field(id)?.numeric||numericQuestions().some(item=>item.id===id);
  const defaultCut=id=>!hasNumeric(id)&&hasTerms(id)?{source:'terms'}:null;
  const defaultMean=id=>!!field(id)?.numeric&&!cuts[id];
  function selected(){
    return [...order.filter(id=>!defaultMean(id)),...order.filter(defaultMean)];
  }
  function customization(){
    const activeCuts=Object.fromEntries(order.map(id=>[id,cuts[id]||defaultCut(id)]).filter(([,cut])=>cut));
    return Object.keys(activeCuts).length?{cuts:activeCuts,...(order.includes(mean)&&activeCuts[mean]?{mean}: {})}:{};
  }
  const personalized=a=>!!a.cuts&&Object.keys(a.cuts).length>0;
  const signature=a=>JSON.stringify([a.questions,a.cuts||{},a.mean||null]);
  function showBuilder(open){
    building=open;
    if(savedPanel){savedPanel.hidden=open;builder.hidden=!open;presentation.hidden=!open;}
    else if(builder instanceof HTMLDetailsElement)builder.open=open;
    if(editButton)editButton.hidden=open||!viewing;
  }
  function syncVariables(){
    const roles=['Filas','Columnas','Capa 1','Capa 2'];
    const full=selected().length>=4;
    container.querySelectorAll('input[type="checkbox"]').forEach(check=>{
      const id=check.value,chosen=order.includes(id),cut=cuts[id];
      const index=selected().filter(id=>!defaultMean(id)).indexOf(id);
      check.checked=chosen;
      check.disabled=!chosen&&(full||!field(id)&&!cut&&!defaultCut(id));
      check.closest('.cross-candidate')?.classList.toggle('chosen',check.checked);
      const role=chosen?(defaultMean(id)?'Promedio':roles[index]+(mean===id?' y promedio':'')):'';
      const label=cut?(cut.source==='numeric'?'Cantidades extraídas':cut.source==='terms'?'Términos extraídos':'Datos de origen')
        +' · '+(cut.ranges?.length?cut.ranges.map(window.reportCrossRangeLabel)
          .filter((_, position) => !cut.selectedRanges || cut.selectedRanges.includes(position)).join(', ')
          :cut.values?cut.values.length+' seleccionados':'Todos los términos'):check.dataset.kind;
      check.closest('label').nextElementSibling.textContent=[role,label].filter(Boolean).join(' · ');
      const edit=check.closest('.cross-candidate').querySelector('[data-cut-question-id]');
      if(edit)edit.textContent=cut?'Editar cortes':'Realizar cortes';
    });
    quickCuts.forEach(refresh => refresh());
  }

  function applyCut(id, cut, average) {
    if (cut) cuts[id] = cut;
    else delete cuts[id];
    if (average) mean = id;
    else if (mean === id) mean = null;
    if (!cut && !field(id) && !defaultCut(id)) order = order.filter(value => value !== id);
    results.delete(key({questions:selected()}));
    syncVariables();
    builder.dispatchEvent(new Event('change', {bubbles:true}));
  }

  function quickCut(question) {
    const id = question.id;
    const panel = node('details');
    panel.className = 'tabulation-quick-cut';
    const summary = node('summary', 'Corte rápido');
    const message = node('p');
    message.className = 'field-hint';
    message.setAttribute('role', 'status');
    const selectAll = node('button', 'Marcar todos');
    selectAll.type = 'button';
    selectAll.className = 'button button-outline';
    selectAll.hidden = true;
    const choices = node('div');
    choices.className = 'quick-cut-choices';
    panel.append(summary, message, selectAll, choices);
    let sources, pending;

    function render() {
      if (!panel.open || !sources) return;
      const cut = cuts[id] || defaultCut(id);
      const current = cut ? sources.find(item => item.id === cut.source)
        : sources.find(item => item.id === 'original')
        || sources.find(item => item.id === 'numeric')
        || sources[0];
      if (!current) {
        selectAll.hidden = true;
        choices.replaceChildren();
        message.textContent = 'La fuente del corte ya no está disponible.';
        return;
      }
      const ranges = cut?.ranges || [];
      const byRange = ranges.length > 0;
      const unit = current?.unit ? ' ' + current.unit : '';
      const offered = byRange
        ? ranges.map((_, index) => ({value:index, label:window.reportCrossRangeLabel(ranges[index], index, ranges) + unit}))
        : current?.numeric
          ? (current.observedValues || []).map(value => ({value, label:value + unit}))
          : current.options;
      const decimalKey = window.reportCrossDecimalKey;
      const observed = new Map((current.observedValues || []).map(value => [decimalKey(value), value]));
      const explicit = byRange ? cut.selectedRanges : current.numeric
        ? cut?.values?.map(value => observed.get(decimalKey(value)) ?? value)
        : cut?.values;
      const selected = new Set(explicit ?? (byRange || (!current?.numeric && current?.id !== 'original-text')
        ? offered.map(option => option.value) : []));
      const available = new Set(offered.map(option => option.value));
      for (const value of selected) {
        if (!available.has(value)) offered.push({value, label:value + unit + ' (corte guardado)'});
      }
      const all = offered.map(option => option.value);
      selectAll.hidden = !all.length;
      selectAll.disabled = all.every(value => selected.has(value));
      message.textContent = all.length ? '' : 'No hay opciones disponibles para el corte rápido.';

      function applySelection(values) {
        if (!values.length) {
          message.textContent = 'Selecciona al menos una opción.';
          return;
        }
        const next = byRange
          ? {...cut, selectedRanges:values.length === ranges.length ? undefined : values}
          : {...cut, source:current.id, values, ranges:[]};
        applyCut(id, next, mean === id);
      }

      selectAll.onclick = () => applySelection(all);
      const focused = choices.contains(document.activeElement) ? document.activeElement.dataset.quickCutValue : undefined;
      choices.replaceChildren(...offered.map(option => {
        const button = node('button', option.label);
        button.type = 'button';
        button.dataset.quickCutValue = String(option.value);
        button.setAttribute('aria-pressed', String(selected.has(option.value)));
        button.addEventListener('click', () => {
          const next = new Set(selected);
          if (next.has(option.value)) next.delete(option.value);
          else next.add(option.value);
          applySelection(all.filter(value => next.has(value)));
        });
        return button;
      }));
      if (focused !== undefined) {
        [...choices.children].find(button => button.dataset.quickCutValue === focused)?.focus({preventScroll:true});
      }
    }

    panel.addEventListener('toggle', async () => {
      if (!panel.open) return;
      if (sources) { render(); return; }
      if (pending) return;
      message.textContent = 'Cargando opciones…';
      pending = true;
      try {
        sources = await loadCutSources(id);
        render();
      } catch (error) {
        message.textContent = error.message;
      } finally {
        pending = false;
      }
    });
    quickCuts.set(id, render);
    return panel;
  }
  function validate(){
    try{
      const ids=selected();
      if(!ids.length||ids.length<2||ids.length>4)throw Error('Selecciona de dos a cuatro preguntas.');
      const custom=customization();
      if(custom.cuts){
        const means=ids.filter(id=>defaultMean(id)||id===custom.mean);
        if(means.length>1)throw Error('Selecciona una sola magnitud para el promedio.');
        if(ids.every(defaultMean))throw Error('Añade al menos un eje.');
        status.textContent='Los cortes se calculan en el servidor.';
      }else{
        const p=MultivariableTabulation.plan(source(),ids);
        status.textContent=p.combinations+' combinaciones teóricas de hasta 2500.';
      }
      $('tabulation-add').disabled=saving;return true;
    }catch(error){status.textContent=error.message;$('tabulation-add').disabled=true;return false;}
  }
  function options(){
    const data=source();container.replaceChildren();
    quickCuts.clear();
    $('tabulation-extraction-question')?.closest('details')?.remove();
    const oldNumeric=$('tabulation-numeric');
    if(oldNumeric){document.querySelector('label[for="tabulation-numeric"]')?.remove();oldNumeric.hidden=true;}
    const catalog=questions();
    const choices=new Map(catalog.map(item=>[item.id,item]));
    for(const f of data?.dictionary||[])if(!choices.has(f.id))choices.set(f.id,{...f,configurable:true});
    for(const f of numericQuestions())if(!choices.has(f.id))choices.set(f.id,{...f,configurable:true});
    const groups=new Map();
    const group=name=>{
      if(!groups.has(name)){const panel=node('details');panel.open=true;panel.append(node('summary',name));groups.set(name,panel);container.append(panel);}
      return groups.get(name);
    };
    if([...choices.keys()].some(hasNumeric))group('Preguntas cuantificables');
    if([...choices.keys()].some(id=>defaultCut(id)))group('Preguntas con términos extraídos');
    for(const f of choices.values()){
      const card=node('div'),label=node('label'),check=node('input');
      card.className='cross-candidate tabulation-candidate';check.type='checkbox';check.value=f.id;
      const original=field(f.id), open=textQuestions().some(q=>q.question_id===f.id);
      check.dataset.kind=hasNumeric(f.id)?(open?'Cantidades extraídas':'Datos cuantificables')+' · Promedio por defecto'
        :defaultCut(f.id)?'Términos extraídos · Todas las categorías por defecto'
        :original?.multiple?'Selección múltiple':original?'Datos de origen':f.configurable?'Configura la fuente y sus cortes.':'Campo excluido de las tabulaciones.';
      check.addEventListener('change',()=>{order=order.filter(id=>id!==f.id);if(check.checked)order.push(f.id);syncVariables();validate();});
      label.append(check,node('span',f.label));card.append(label,node('small'));
      const actions=node('div');
      actions.className='tabulation-candidate-actions';
      if(openCut&&f.configurable){
        const edit=node('button','Realizar cortes');edit.type='button';edit.className='button button-outline';edit.dataset.cutQuestionId=f.id;
        edit.addEventListener('click',()=>openCut(f,cuts[f.id]||defaultCut(f.id),{allowMean:true,mean:mean===f.id,apply:applyCut}));
        actions.append(edit);
      }
      if(open){
        const dictionary=node('a','Configurar diccionario');dictionary.className='button button-outline';
        dictionary.href='/admin/diccionario?'+new URLSearchParams({analysisId:config.analysisId,questionId:f.id,sensitiveAcknowledged:'false'});
        dictionary.target='_blank';dictionary.rel='noopener';dictionary.addEventListener('click',dictionaryOpened);actions.append(dictionary);
      }
      if(actions.childElementCount)card.append(actions);
      if(loadCutSources && f.configurable)card.append(quickCut(f));
      const section=hasNumeric(f.id)?'Preguntas cuantificables':defaultCut(f.id)?'Preguntas con términos extraídos':f.group;
      (section?group(section):container).append(card);
    }
    if(draft&&data){
      const ids=draft.questions||[];
      order=[...ids];cuts=Object.assign(Object.create(null),draft.cuts);mean=draft.mean||null;
      $('tabulation-title').value=draft.title||'';$('tabulation-comment').value=draft.comment||'';
      editing=config.advanced.findIndex(a=>a.type==='tabulation'&&key(a)===draft.editingKey);
      viewing=config.advanced[editing]||null;
      if(editing<0)editing=null;
      if(ids.length||draft.title||draft.comment)showBuilder(true);
      draft=null;
    }
    syncVariables();validate();if(visible&&building)livePreview();else if(visible&&viewing)preview(viewing);
  }
  const saved=()=>config.advanced.filter(item=>item.type==='tabulation');
  function syncSelection(){
    const items=saved();
    toggle.disabled=!items.length;
    toggle.textContent=items.length&&items.every(item=>item.included)?'Desmarcar todo':'Marcar todo';
    list.querySelectorAll('input[type="checkbox"]').forEach((check,index)=>{check.checked=!!items[index]?.included;});
  }
  toggle.addEventListener('click',()=>{
    const items=saved(),include=items.some(item=>!item.included);
    items.forEach(item=>{item.included=include;});
    syncSelection();if(viewing)preview(viewing);changed();
  });
  function edit(a){
    editing=config.advanced.indexOf(a);
    order=[...a.questions];cuts=Object.assign(Object.create(null),a.cuts);mean=a.mean||null;
    $('tabulation-title').value=a.title;$('tabulation-comment').value=a.comment;
    showBuilder(true);syncVariables();validate();preview(a);
  }
  editButton?.addEventListener('click',()=>{if(viewing)edit(viewing);});
  $('tabulation-back')?.addEventListener('click',()=>{if(saving)return;showBuilder(false);if(viewing)preview(viewing);else clearPreview();});
  function renderList(){
    const items=saved();
    if(editing!==null&&config.advanced[editing]?.type!=='tabulation')editing=null;
    if(viewing&&!items.includes(viewing)){viewing=null;clearPreview();}
    if(editButton)editButton.hidden=building||!viewing;
    list.replaceChildren();
    if(!items.length)list.append(node('p','Todavía no hay tabulaciones guardadas.'));
    for(const a of items){
      const row=node('div'),label=node('label'),check=node('input');
      row.className='custom-choice';check.type='checkbox';
      check.setAttribute('aria-label','Incluir '+a.title);
      check.addEventListener('change',()=>{a.included=check.checked;syncSelection();if(viewing===a)preview(a);changed();});
      label.append(check,node('span','Incluir'));row.append(label);
      const title=node('button',a.title);title.type='button';title.dataset.tabulationKey=key(a);
      title.setAttribute('aria-pressed',String(viewing===a));
      title.addEventListener('click',()=>{
        viewing=a;
        if(!editButton){edit(a);return;}
        editButton.hidden=false;
        list.querySelectorAll('[data-tabulation-key]').forEach(button=>button.setAttribute('aria-pressed',String(button===title)));
        preview(a);
      });row.append(title);
      const remove=node('button','Quitar');remove.type='button';remove.className='remove-report-cross';
      remove.setAttribute('aria-label','Quitar '+a.title);
      remove.addEventListener('click',()=>{
        const index=config.advanced.indexOf(a);
        config.advanced.splice(index,1);
        if(editing===index)editing=null;
        else if(editing!==null&&editing>index)editing--;
        renderList();changed();
      });row.append(remove);list.append(row);
    }
    syncSelection();
  }
  async function calculate(a){
    if(personalized(a))return calculateCuts(a);
    const snapshot=source(),result=await engine.tabulate(a.questions);
    if(snapshot!==source())throw Error('Se actualizaron los datos descargados. Vuelve a calcular la tabulación.');
    return result;
  }
  function selection(){
    const ids=selected();
    const title=$('tabulation-title').value.trim()||ids.map(id=>field(id)?.label||questions().find(q=>q.id===id)?.label||id).join(' × ').slice(0,200);
    return {type:'tabulation',questions:ids,title,comment:$('tabulation-comment').value,included:config.advanced[editing]?.included??true,...customization()};
  }
  async function ensure(){
    const settings=config.advanced.filter(a=>a.type==='tabulation'&&!personalized(a));
    const keys=new Set(settings.map(key));
    for(const id of results.keys())if(!keys.has(id))results.delete(id);
    if(source())for(const a of settings.filter(a=>a.included))if(!results.has(key(a)))results.set(key(a),await calculate(a));
  }
  async function preview(a,calculated){
    if(!visible)return;
    const serial=++previewSerial;
    try{
      const result=calculated||(!personalized(a)&&results.get(key(a)))||await calculate(a);
      if(serial!==previewSerial||!visible)return;
      const chart={...result,id:key(a),title:a.title,comment:a.comment},holder=$('tabulation-preview');
      dispose?.();holder.innerHTML=MultivariableTabulation.html(chart,0,document,false);
      showViewOptions(true);
      updateCombinationView();
      const saved=config.advanced.find(item=>item.type==='tabulation'&&signature(item)===signature(a)&&item.title===a.title&&item.comment===a.comment);
      $('tabulation-hint').textContent=saved?(saved.included?'Tabulación incluida en el borrador. Registrar el reporte requiere servidor.':'Esta tabulación está excluida del reporte.'):'Vista previa de cambios pendientes. Pulsa «Añadir o actualizar tabulación» para guardar los cambios.';
      $('tabulation-hint').hidden=false;dispose=window.ReportCharts(holder,{advanced_charts:[chart]});
    }catch(error){
      if(serial!==previewSerial)return;
      dispose?.();dispose=null;showViewOptions(false);$('tabulation-preview').replaceChildren();$('tabulation-hint').textContent=error.message;
    }
  }
  function livePreview(){
    clearTimeout(previewTimer);if(!visible)return;
    previewSerial++;
    if(!validate()){clearPreview();return;}
    previewTimer=setTimeout(()=>preview(selection()),200);
  }
  for(const event of ['change','input']){
    builder.addEventListener(event,livePreview);
    presentation?.addEventListener(event,livePreview);
  }
  $('tabulation-new').addEventListener('click',()=>{editing=null;order=[];cuts=Object.create(null);mean=null;$('tabulation-title').value='';$('tabulation-comment').value='';showBuilder(true);syncVariables();clearPreview();validate();});
  $('tabulation-prepare').addEventListener('click',prepare);
  $('tabulation-add').addEventListener('click',async()=>{
    if(saving||!validate())return;if(editing===null&&config.advanced.length>=100){status.textContent='El reporte admite hasta 100 gráficos y tabulaciones avanzadas.';return;}const a=selection();
    if(config.advanced.some((item,i)=>i!==editing&&key(item)===key(a)&&item.type==='tabulation')){status.textContent='Esta combinación ya está en el reporte. Edítala desde la lista.';return;}
    const button=$('tabulation-add');saving=true;button.disabled=true;
    try{
      const r=await calculate(a);
      if(personalized(a))results.delete(key(a));else results.set(key(a),r);
      if(editing===null)config.advanced.push(a);else config.advanced[editing]=a;
      editing=null;viewing=a;showBuilder(false);renderList();await preview(a,r);changed();
    }catch(error){status.textContent=error.message;}finally{saving=false;button.disabled=false;}
  });
  options();renderList();return {options,renderList,ensure,show(){visible=true;renderList();if(building)livePreview();else if(viewing)preview(viewing);},hide(){visible=false;previewSerial++;clearTimeout(previewTimer);dispose?.();dispose=null;},draft:()=>draft||(building?{...selection(),editingKey:editing===null||!config.advanced[editing]?'':key(config.advanced[editing])}:null)};
};
