'use strict';
for(const panel of document.querySelectorAll('[data-import-coincidences]')){
  const dialog=panel.querySelector('dialog'),form=panel.closest('form');
  const choices=[...panel.querySelectorAll('[name="skippedRows"]')];
  const reviewed=panel.querySelector('[name="coincidencesReviewed"]');
  const status=panel.querySelector('[data-coincidences-status]');
  const submit=form.querySelector('[type="submit"]');
  let accepted=[];
  function syncRow(input){
    const row=input.closest('.import-coincidence-row'),button=row.querySelector('[data-omit-row]');
    row.dataset.omitted=String(input.checked);
    button.setAttribute('aria-pressed',String(input.checked));
    button.title=input.checked?'Volver a incluir':'Omitir fila';
    button.textContent=input.checked?'↶':'×';
  }
  for(const input of choices)input.nextElementSibling.addEventListener('click',()=>{
    input.checked=!input.checked;syncRow(input);
  });
  panel.querySelector('[data-coincidences-open]').addEventListener('click',()=>dialog.showModal());
  panel.querySelector('[data-coincidences-apply]').addEventListener('click',()=>{
    accepted=choices.filter(input=>input.checked).map(input=>input.value);
    reviewed.value='true';submit.disabled=false;
    status.textContent=accepted.length?'Filas señaladas para omitir: '+accepted.length+'.':'Se conservarán todas las filas.';
    dialog.close();
  });
  panel.querySelector('[data-coincidences-close]').addEventListener('click',()=>dialog.close());
  dialog.addEventListener('close',()=>choices.forEach(input=>{input.checked=accepted.includes(input.value);syncRow(input);}));
  form.addEventListener('submit',event=>{if(dialog.open||reviewed.value!=='true')event.preventDefault();});
}
