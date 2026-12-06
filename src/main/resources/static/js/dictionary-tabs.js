'use strict';
function dictionaryModeAvailability(mode){return {TERMS:mode!=='NUMERIC',NUMERIC:mode!=='TERMS'};}
if(typeof module!=='undefined')module.exports={dictionaryModeAvailability};
if(typeof document!=='undefined')(()=>{
 const root=document.querySelector('.text-manager');if(!root)return;
 if (root.dataset.embeddedDictionary === 'true' && window.parent !== window) {
   root.beginDictionaryUpdate = operation => {
     if (!['guardar', 'desactivar', 'crear-grupo'].includes(operation)) return;
     const send = phase => window.parent.postMessage({type:'report-dictionary-update', phase}, location.origin);
     send('saving');
     return saved => send(saved ? 'saved' : 'finished');
   };
 }
 const tabs=[...root.querySelectorAll('[data-dictionary-tab]')],status=root.querySelector('[data-dictionary-mode-status]');let mode='NONE',selected='TERMS';
 function show(key){if(!dictionaryModeAvailability(mode)[key])return;selected=key;for(const tab of tabs){const active=tab.dataset.dictionaryTab===key;tab.setAttribute('aria-selected',String(active));tab.tabIndex=active?0:-1;}root.querySelectorAll('[data-dictionary-panel]').forEach(p=>p.hidden=p.dataset.dictionaryPanel!==key);root.querySelectorAll('[data-scope-panel]').forEach(p=>p.hidden=p.dataset.scopePanel!==key);}
 root.setDictionaryMode=value=>{mode=['TERMS','NUMERIC'].includes(value)?value:'NONE';root.dataset.activeDictionaryMode=mode;const allowed=dictionaryModeAvailability(mode);for(const tab of tabs)tab.disabled=!allowed[tab.dataset.dictionaryTab];root.querySelectorAll('[data-mode-fields]').forEach(f=>f.disabled=!allowed[f.dataset.modeFields]);if(!allowed[selected])show(mode);else show(selected);status.textContent=mode==='NONE'?'Sin modo registrado: elige términos o cantidades. Cambiar de pestaña conserva lo escrito.':mode==='NUMERIC'?'Modo activo: datos cuantificables. Para usar agrupaciones, pulsa «Desactivar cuantificables de esta pregunta» o vacía sus equivalencias, revisa y guarda.':'Modo activo: agrupación de términos. Para usar cantidades, desactiva la agrupación o vacía el privado, revisa y guarda.';};
 for(const tab of tabs){tab.addEventListener('click',()=>show(tab.dataset.dictionaryTab));tab.addEventListener('keydown',event=>{if(!['ArrowLeft','ArrowRight','Home','End'].includes(event.key))return;event.preventDefault();const enabled=tabs.filter(t=>!t.disabled),index=enabled.indexOf(tab);const next=event.key==='Home'?enabled[0]:event.key==='End'?enabled.at(-1):enabled[(index+(event.key==='ArrowRight'?1:-1)+enabled.length)%enabled.length];next.focus();show(next.dataset.dictionaryTab);});}
 root.setDictionaryMode(root.dataset.initialDictionaryMode||'NONE');
})();
