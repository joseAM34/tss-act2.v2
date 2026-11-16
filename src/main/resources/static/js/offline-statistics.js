'use strict';
// Motor local v1. No red, almacenamiento ni decisiones de aprobación institucional.
const OfflineStatistics=(()=>{
  function logGamma(z){
    const c=[676.5203681218851,-1259.1392167224028,771.32342877765313,-176.61502916214059,12.507343278686905,-0.13857109526572012,9.9843695780195716e-6,1.5056327351493116e-7];
    if(z<.5)return Math.log(Math.PI)-Math.log(Math.sin(Math.PI*z))-logGamma(1-z);
    z--;let x=.99999999999980993;for(let i=0;i<c.length;i++)x+=c[i]/(z+i+1);
    const t=z+c.length-.5;return .5*Math.log(2*Math.PI)+(z+.5)*Math.log(t)-t+Math.log(x);
  }
  function gammaQ(a,x){
    if(x===0)return 1;
    const scale=Math.exp(a*Math.log(x)-x-logGamma(a)),eps=2e-15;
    if(x<a+1){let d=1/a,sum=d;for(let n=1;n<10000;n++){d*=x/(a+n);sum+=d;if(Math.abs(d)<Math.abs(sum)*eps)return Math.max(0,Math.min(1,1-sum*scale));}}
    else{const tiny=1e-300;let b=x+1-a,c=1/tiny,d=1/b,h=d;
      for(let i=1;i<10000;i++){const an=-i*(i-a);b+=2;d=an*d+b;if(Math.abs(d)<tiny)d=tiny;c=b+an/c;if(Math.abs(c)<tiny)c=tiny;d=1/d;const delta=d*c;h*=delta;if(Math.abs(delta-1)<eps)return Math.max(0,Math.min(1,scale*h));}}
    throw Error('El cálculo de probabilidad no convergió.');
  }
  function contingency(observed,independent=false,structural=false,alpha=.05,exploratory=false){
    if(!Number.isFinite(alpha)||alpha<=0||alpha>=1||!Array.isArray(observed))throw Error('Tabla o alpha no válido.');
    const rows=observed.length,cols=rows?observed[0].length:0;
    if(rows*cols>2500||observed.some(r=>!Array.isArray(r)||r.length!==cols||r.some(n=>!Number.isSafeInteger(n)||n<0)))throw Error('Tabla no rectangular, negativa o demasiado grande.');
    const rt=observed.map(r=>r.reduce((a,b)=>a+b,0)),ct=Array.from({length:cols},(_,j)=>observed.reduce((a,r)=>a+r[j],0)),n=rt.reduce((a,b)=>a+b,0);
    if(!Number.isSafeInteger(n))throw Error('Conteos fuera del rango entero seguro.');
    const expected=observed.map((r,i)=>r.map((_,j)=>n?rt[i]/n*ct[j]:null));
    const ar=rt.flatMap((v,i)=>v?[i]:[]),ac=ct.flatMap((v,i)=>v?[i]:[]),active=ar.map(i=>ac.map(j=>observed[i][j]));
    const es=ar.flatMap(i=>ac.map(j=>expected[i][j])),below=es.filter(e=>e<5).length;
    const t={status:'CALCULADO',reason:'',observed,expected,row_totals:rt,column_totals:ct,n,
      row_percentages:observed.map((r,i)=>r.map(v=>rt[i]?100*v/rt[i]:null)),column_percentages:observed.map(r=>r.map((v,j)=>ct[j]?100*v/ct[j]:null)),total_percentages:observed.map(r=>r.map(v=>n?100*v/n:null)),
      removed_rows:rt.flatMap((v,i)=>v?[]:[i]),removed_columns:ct.flatMap((v,i)=>v?[]:[i]),active_rows:ar,active_columns:ac,active_observed:active,
      min_expected:es.length?Math.min(...es):null,below_five_count:below,expected_policy:'TODAS_ESPERADAS_GE_5',chi_square:null,df:null,p:null,cramers_v:null,reject_h0:null,alpha,continuity_correction:false,independence_documented:false,structural_zeros:structural};
    const stop=(status,reason)=>Object.assign(t,{status,reason});
    if(!n)return stop('SIN_DATOS','SIN_PARES_VALIDOS');
    if(ar.length<2||ac.length<2)return stop('SIN_VARIACION','MENOS_DE_DOS_CATEGORIAS_ACTIVAS');
    if(!independent)return stop('INDEPENDENCIA_NO_DOCUMENTADA','FALTA_UNIDAD_Y_EVIDENCIA_DE_INDEPENDENCIA');
    if(structural)return stop('ESTRUCTURA_INCOMPATIBLE','CEROS_ESTRUCTURALES_DECLARADOS');
    if(below&&!exploratory)return stop('FRECUENCIAS_INSUFICIENTES','ALGUNA_ESPERADA_MENOR_5');
    let chi=0;for(const i of ar)for(const j of ac)chi+=(observed[i][j]-expected[i][j])**2/expected[i][j];
    const df=(ar.length-1)*(ac.length-1),p=gammaQ(df/2,chi/2),v=Math.sqrt(chi/n/Math.min(ar.length-1,ac.length-1));
    if(![chi,p,v].every(Number.isFinite))return stop('ERROR_CALCULO','RESULTADO_NO_FINITO');
    Object.assign(t,{chi_square:chi,df,p,cramers_v:v,reject_h0:p<alpha,independence_assumed:true});
    if(below)Object.assign(t,{status:'EXPLORATORIO',reason:'ESPERADAS_MENORES_5_APROXIMACION_NO_FIABLE',exploratory:true,expected_policy:'EXPLORATORIO_CON_ADVERTENCIA'});
    return t;
  }
  function calculate(source,pair){
    if(source?.protocol!=='CRUCES_LOCALES_V1'||source.analysisId!==pair.analysisId)throw Error('Fuente local incompatible con el análisis.');
    const ri=source.dictionary.findIndex(q=>q.id===pair.row),ci=source.dictionary.findIndex(q=>q.id===pair.column);
    if(ri<0||ci<0||ri===ci)throw Error('Selecciona dos preguntas nominales distintas y descargadas.');
    const r=source.dictionary[ri],c=source.dictionary[ci];
    if(r.options.length*c.options.length>2500)throw Error('El cruce admite hasta 2500 celdas.');
    const counts=r.options.map(()=>c.options.map(()=>0)),states={};let excluded=0;
    for(const member of source.rows){
      const [a,x]=member[ri],[b,y]=member[ci];
      if(source.totals&&(a==null||b==null)){excluded++;states.NO_RECOLECTADA_EN_VERSION=(states.NO_RECOLECTADA_EN_VERSION||0)+1;continue;}
      if(!['CON_VALOR','SIN_RESPUESTA','NO_APLICA'].includes(a)||!['CON_VALOR','SIN_RESPUESTA','NO_APLICA'].includes(b))throw Error('Estado ausente o no compatible con la captura.');
      const key=a+'|'+b;states[key]=(states[key]||0)+1;
      if(a!=='CON_VALOR'||b!=='CON_VALOR'){excluded++;continue;}
      const i=r.options.findIndex(o=>o.value===x),j=c.options.findIndex(o=>o.value===y);
      if(i<0||j<0)throw Error('Categoría ajena al diccionario congelado.');counts[i][j]++;
    }
    const table=contingency(counts,!!pair.assumeIndependent,false,.05,!!pair.exploratorySmallCounts);
    return {local:true,localPair:{...pair},source_hash:source.sourceHash,id:'preview',result:{...source.context,protocol:'CRUCE_GENERAL_V1',row_question:r.id,row_label:r.label,column_question:c.id,column_label:c.label,row_options:r.options,column_options:c.options,total_submissions:source.rows.length,excluded_pairs:excluded,pair_states:states,table},report_tables:(pair.representations||[]).includes('table'),report_graphs:(pair.representations||[]).filter(r=>r!=='table')};
  }
  function compatibility(source,pair){
    const base=source.dictionary.find(q=>q.id===pair.row);if(!base)return [];
    return source.dictionary.filter(q=>q.id!==pair.row&&base.options.length*q.options.length<=2500).map(q=>{
      const t=calculate(source,{...pair,column:q.id}).result.table;
      return {id:q.id,executed:t.p!==null,status:t.status,reason:t.reason,belowFive:t.below_five_count,exploratory:!!t.exploratory};
    });
  }
  function equivalent(a,b){
    if(a.status!==b.status||JSON.stringify(a.observed)!==JSON.stringify(b.observed)||a.n!==b.n||a.df!==b.df||a.below_five_count!==b.below_five_count||a.reject_h0!==b.reject_h0)return false;
    return ['chi_square','p','cramers_v'].every(k=>a[k]===null||b[k]===null?a[k]===b[k]:Number.isFinite(a[k])&&Number.isFinite(b[k])&&Math.abs(a[k]-b[k])<=1e-10+1e-8*Math.abs(b[k]));
  }
  function criticalValue(df,alpha){
    if(!Number.isInteger(df)||df<1||!Number.isFinite(alpha)||alpha<=0||alpha>=1)throw Error('Grados de libertad o alpha no válido.');
    let low=0,high=Math.max(1,df);
    while(gammaQ(df/2,high/2)>alpha){high*=2;if(!Number.isFinite(high))throw Error('No se pudo acotar el valor crítico.');}
    for(let i=0;i<160;i++){
      const middle=(low+high)/2;
      if(gammaQ(df/2,middle/2)>alpha)low=middle;else high=middle;
      if(high-low<=1e-13*Math.max(1,high))break;
    }
    return (low+high)/2;
  }
  function describe(table){
    const cells=[];let sum=0,usable=0;
    table.observed.forEach((row,i)=>row.forEach((observed,j)=>{
      const expected=table.expected[i][j],difference=expected==null?null:observed-expected;
      const residual=expected!=null&&expected>0?difference/Math.sqrt(expected):null;
      const contribution=residual==null?null:residual*residual;
      if(contribution!=null){if(!Number.isFinite(contribution))throw Error('Detalle de chi-cuadrado no finito.');sum+=contribution;usable++;}
      cells.push({row:i,column:j,observed,expected,difference,contribution,pearson_residual:residual});
    }));
    const executed=table.p!=null;
    return {cells,diagnostic_sum:usable?sum:null,calculated_cells:usable,uncalculated_cells:cells.length-usable,executed,
      critical:executed?criticalValue(table.df,table.alpha):null};
  }
  return {contingency,calculate,compatibility,equivalent,criticalValue,describe};
})();
if(typeof module!=='undefined')module.exports=OfflineStatistics;
if(typeof window!=='undefined')window.OfflineStatistics=OfflineStatistics;
