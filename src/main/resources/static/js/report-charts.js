'use strict';
function wrapChartAxis(text,width=42){
  const lines=[''];for(const word of String(text).split(/\s+/)){const last=lines.length-1;if(lines[last]&&lines[last].length+word.length+1>width)lines.push(word);else lines[last]+=(lines[last]?' ':'')+word;}return lines.join('\n');
}
const ReportChartOptions={
  labels:{'text-bars':'Barras de coincidencias','text-pie':'Circular de coincidencias','text-donut':'Anillo de coincidencias',columns:'Columnas verticales',bars:'Barras horizontales',pie:'Circular',donut:'Anillo',heat:'Mapa de calor',grouped:'Barras agrupadas',stacked:'Barras apiladas',polygon:'Polígono de frecuencias',ogive:'Ojiva acumulada',histogram:'Histograma',box:'Caja',line:'Envíos con valor por mes de recepción',area:'Envíos con valor por mes de recepción'},
  variable(v,style){
    if(style==='polygon'||style==='ogive'){
      const bins=(v.univariate||v.quality).intervals,points=style==='polygon'?bins.map(b=>[b.midpoint,b.count]):bins.length?[[bins[0].lower,0],...bins.map(b=>[b.upper,b.cumulative])]:[];
      return {animation:false,aria:{enabled:true},tooltip:{trigger:'axis',renderMode:'richText',valueFormatter:value=>Array.isArray(value)?Number(value[0]).toFixed(2)+'; '+value[1]:value},grid:{containLabel:true,left:20,right:20,bottom:65},xAxis:{type:'value',name:v.unit,axisLabel:{formatter:value=>Number(value).toFixed(2)}},yAxis:{type:'value',name:style==='polygon'?'Frecuencia (fi)':'Frecuencia acumulada (Fi)',minInterval:1,min:0},series:[{type:'line',smooth:false,connectNulls:false,data:points}]};
    }
    if(style.startsWith('text-')){const distribution=v.text_counts.distribution.filter(row=>row.count>0);if(!distribution.length)return {animation:false,title:{text:'Sin coincidencias para esta fuente',left:'center',top:'center',textStyle:{fontSize:14}},series:[]};return this.variable({distribution},style.slice(5));}
    if(['histogram','box','line','area'].includes(style)){
      const base={animation:false,aria:{enabled:true},tooltip:{trigger:'axis',renderMode:'richText',...(style==='box'?{valueFormatter:value=>Array.isArray(value)?value.map(n=>Number(n).toFixed(2)).join(', '):Number(value).toFixed(2)}:{})},grid:{containLabel:true,left:20,right:20,bottom:80}};
      if(style==='box')return {...base,xAxis:{type:'category',data:[globalThis.VariableNames?.of(v.label)??v.label],axisLabel:{width:120,overflow:'truncate'}},yAxis:{type:'value',name:v.unit,axisLabel:{formatter:value=>Number(value).toFixed(2)}},series:[{type:'boxplot',data:[v.advanced.box.values]}]};
      if(style==='histogram')return {...base,xAxis:{type:'category',data:v.advanced.histogram.bins.map(b=>'['+Number(b.lower).toFixed(2)+', '+Number(b.upper).toFixed(2)+(b.closed_upper?']':')')),axisLabel:{rotate:25,width:100,overflow:'truncate'}},yAxis:{type:'value',name:'Envíos',minInterval:1},series:[{type:'bar',barCategoryGap:0,data:v.advanced.histogram.bins.map(b=>b.count)}]};
      return {...base,xAxis:{type:'category',name:'Mes de recepción',data:v.advanced.time.months,axisLabel:{rotate:25}},yAxis:{type:'value',name:'Envíos con valor',minInterval:1},series:[{type:'line',smooth:false,connectNulls:false,...(style==='area'?{areaStyle:{opacity:.2}}:{}),data:v.advanced.time.counts}]};
    }
    const labels=v.numeric?['Mínimo','Mediana','Máximo']:v.distribution.map(o=>o.label),values=v.numeric?['min','median','max'].map(k=>v.numeric[k]):v.distribution.map(o=>o.count);
    const base={animation:false,aria:{enabled:true}};
    if(style==='pie'||style==='donut')return {...base,tooltip:{trigger:'item',renderMode:'richText'},legend:{type:'scroll',bottom:0},series:[{type:'pie',stillShowZeroSum:false,radius:style==='donut'?['35%','62%']:'62%',center:['50%','43%'],label:{formatter:'{b}: {c}'},data:labels.map((name,i)=>({name,value:values[i]}))}]};
    const category={type:'category',data:labels,axisLabel:{rotate:style==='bars'?0:25,width:100,overflow:'truncate'}},numeric={type:'value',name:v.numeric?v.unit:'Envíos',...(v.numeric?{axisLabel:{formatter:value=>Number(value).toFixed(2)}}:{}),minInterval:v.numeric?0:1};
    return {...base,tooltip:{trigger:'axis',renderMode:'richText',...(v.numeric?{valueFormatter:value=>Number(value).toFixed(2)}:{})},grid:{containLabel:true,left:15,right:20,bottom:80},xAxis:style==='bars'?numeric:category,yAxis:style==='bars'?category:numeric,series:[{type:'bar',colorBy:v.numeric?'series':'data',data:values}]};
  },
  // Menciones por tema en pantalla: de mayor a menor, con todos los nombres y alto según la cantidad de temas.
  mentions(distribution,style){
    const rows=distribution.filter(row=>row.count>0).sort((a,b)=>b.count-a.count||a.label.localeCompare(b.label));
    const option=this.variable({distribution:rows},style);
    if(style!=='bars')return {option,height:null};
    Object.assign(option.yAxis,{inverse:true,axisLabel:{width:210,overflow:'truncate',interval:0}});
    Object.assign(option.xAxis,{nameLocation:'middle',nameGap:28});
    option.grid={containLabel:true,left:15,right:45,top:10,bottom:45};
    Object.assign(option.series[0],{colorBy:'series',barMaxWidth:18,label:{show:true,position:'right'}});
    return {option,height:rows.length*26+90};
  },
  // Orden fijo, comprobado para daltonismo; por eso hay como máximo ocho grupos.
  palette:['#257de0','#f47230','#00b894','#f2a600','#ee7fac','#008a17','#6a4ce2','#ec4647'],
  // Un color por grupo: las columnas de la tabulación o, si pasan de ocho categorías, otra dimensión que quepa.
  tabulationGroups(a){
    const axis=a.dimensions.length<2?undefined:[1,0,2,3].find(i=>a.dimensions[i]?.options.length<=8);
    if(axis===undefined)return null;
    const {label,options}=a.dimensions[axis],labels=new Map(),counts=new Map(),others=values=>values.filter((_,i)=>i!==axis);
    for(const cell of a.cells){
      const key=JSON.stringify(others(cell.codes));
      if(!labels.has(key))labels.set(key,others(cell.labels).join(' / '));
      counts.set(cell.codes[axis]+'|'+key,cell.frequency);
    }
    return {color:label,labels:[...labels.values()],names:options.map(option=>option.label),
      values:options.map(option=>[...labels.keys()].map(key=>counts.get(String(option.value)+'|'+key)??null))};
  },
  // La leyenda se reparte en las filas que necesita; si pasan de cuatro, se recorre con flechas.
  groupLegend(names,width,top){
    const short=name=>name.length>40?name.slice(0,39).trimEnd()+'…':name;
    let rows=1,used=0;for(const name of names){const item=short(name).length*7+45;if(used&&used+item>width-10){rows++;used=0;}used+=item;}
    const scroll=rows>4;
    return {bottom:top+(scroll?1:rows)*24,option:{type:scroll?'scroll':'plain',top,left:'center',formatter:short}};
  },
  // Color de las cifras sobre cada tono de la paleta.
  paletteInk:['#fff','#17324d','#17324d','#17324d','#17324d','#fff','#fff','#fff'],
  // Desde el cuarto grupo cambia también la forma: mezclados, esos tonos se confunden.
  pointSymbols:['circle','circle','circle','diamond','triangle','rect','path://M0,0H10L5,9Z','path://M3,0H6V3H9V6H6V9H3V6H0V3H3Z'],
  // Las mismas dimensiones que en las barras: el color admite ocho opciones; si no caben, va la otra dimensión.
  pointAxes(a){
    const color=a.dimensions.length<2?-1:[1,0].find(i=>a.dimensions[i].options.length<=8)??-1;
    return {color,x:color===0?1:0};
  },
  // Un punto por envío. Los que coinciden en categoría y valor se abren hacia los lados para que se vean todos.
  tabulationPoints(a,width=640){
    const {color,x}=this.pointAxes(a),field=a.dimensions[x],names=field.options.map(option=>option.label),unit=a.numeric.unit||'unidad declarada';
    const number=value=>new Intl.NumberFormat('es-BO',{maximumFractionDigits:2}).format(value);
    const slot=Math.max(40,(width-90)/names.length),rows=new Map(),groups=new Map();
    for(const point of a.points.points){
      const key=point.codes[x]+'|'+point.value;
      if(!rows.has(key))rows.set(key,{category:point.codes[x],value:point.value,n:0,parts:[]});
      const row=rows.get(key),group=color<0?0:point.codes[color];row.n+=point.n;row.parts.push([group,point.n]);
    }
    for(const row of rows.values()){
      const step=Math.min(11,slot*.84/Math.max(1,row.n-1))/slot;let position=-(row.n-1)/2;
      for(const [group,n] of row.parts.sort((one,other)=>one[0]-other[0])){
        if(!groups.has(group))groups.set(group,[]);
        for(let i=0;i<n;i++)groups.get(group).push({value:[row.category+step*position++,row.value],category:row.category});
      }
    }
    const values=a.points.points.map(point=>point.value),low=Math.min(...values),high=Math.max(...values);
    const present=[...groups.keys()].sort((one,other)=>one-other),label=group=>color<0?'Envíos':a.dimensions[color].options[group].label,mean='Promedio de cada categoría';
    const title=color<0?'':wrapChartAxis('Color: '+a.dimensions[color].label,Math.max(30,Math.floor(width/7.5))),legend=this.groupLegend([...present.map(label),mean],width,title?6+title.split('\n').length*18:0);
    const short=text=>text.length>60?text.slice(0,59).trimEnd()+'…':text;
    return {animation:false,aria:{enabled:true},
      tooltip:{trigger:'item',renderMode:'richText',confine:true,formatter:({seriesName,data})=>[names[data.category],seriesName+(data.n?' ('+data.n+' envíos)':''),number(data.value[1])+' '+unit].join('\n')},
      title:{text:title,left:'center',top:0,padding:0,textStyle:{fontSize:13,lineHeight:18,fontWeight:600,color:'#17324d'}},legend:legend.option,
      grid:{containLabel:true,left:25,right:20,top:legend.bottom+30,bottom:15},
      xAxis:[{type:'category',data:names,axisTick:{show:false},axisLabel:{interval:0,width:Math.floor(slot-10),overflow:'break',lineHeight:16,color:'#17324d',formatter:(name,i)=>short(name)+'\n'+(a.points.means[x][i].n?'Promedio: '+number(a.points.means[x][i].mean):'Sin envíos')}},{type:'value',show:false,min:-.5,max:names.length-.5}],
      yAxis:{type:'value',name:unit.charAt(0).toUpperCase()+unit.slice(1),nameTextStyle:{align:'left'},axisLine:{show:false},axisTick:{show:false},scale:low>2*(high-low)},
      series:[...present.map(group=>({name:label(group),type:'scatter',xAxisIndex:1,symbolSize:group<3?10:12,symbol:this.pointSymbols[group],itemStyle:{color:this.palette[group],borderColor:'#fff',borderWidth:1},data:groups.get(group)})),
        {name:mean,type:'scatter',xAxisIndex:1,symbol:'rect',symbolSize:[slot*.84,2],z:5,itemStyle:{color:'#17324d'},
          data:a.points.means[x].flatMap(({n,mean:value},category)=>n?[{value:[category,value],category,n}]:[])}]};
  },
  // a.scale llega solo cuando se recorren los valores de Z en pantalla: la misma escala para todos.
  advanced(a,metric='frequency',width=640){
    a=globalThis.VariableNames?.chart(a)??a;
    if(metric==='points')return this.tabulationPoints(a,width);
    if(a.type==='tabulation'&&metric==='mean'){
      const groups=new Map();for(const c of a.cells){const key=JSON.stringify(c.codes.slice(1));if(!groups.has(key))groups.set(key,{name:c.labels.slice(1).join(' / ')||a.numeric.label,type:'scatter',symbolSize:12,dimensions:['Categoría','Media','Base numérica'],data:[]});groups.get(key).data.push([c.labels[0],c.mean,c.numeric_n]);}
      // Junto a los puntos por envío, cada grupo conserva su color; en los reportes no cambia.
      return {animation:false,aria:{enabled:true},...(a.points?{color:this.palette}:{}),tooltip:{trigger:'axis',renderMode:'richText',valueFormatter:value=>Array.isArray(value)?[value[0],value[1]==null?'Sin base':Number(value[1]).toFixed(2),value[2]].join(' / '):value},legend:{type:'scroll',bottom:0},grid:{containLabel:true,left:20,right:20,bottom:100},xAxis:{type:'category',name:wrapChartAxis(a.dimensions[0].label),data:a.dimensions[0].options.map(o=>o.label),axisLabel:{rotate:25,width:100,overflow:'truncate'}},yAxis:{type:'value',name:'Media ('+(a.numeric.unit||'unidad declarada')+')',...a.scale?.mean},series:[...groups.values()]};
    }
    const groups=a.type==='tabulation'?this.tabulationGroups(a):null;
    if(groups){
      // Cada barra necesita unos 13 px y cada etiqueta unos 45; si no caben, se desliza.
      const stacked=metric==='stacked',crowd=Math.max(stacked?0:groups.labels.length*groups.names.length*13,groups.labels.length*45)/width,scroll=crowd>1;
      const tallest=stacked?a.scale?.stacked.max??Math.max(...groups.labels.map((_,row)=>groups.values.reduce((sum,values)=>sum+(values[row]||0),0))):0;
      const title=wrapChartAxis('Color: '+groups.color,Math.max(30,Math.floor(width/7.5))),legend=this.groupLegend(groups.names,width,6+title.split('\n').length*18);
      return {animation:false,aria:{enabled:true},color:this.palette,tooltip:{trigger:'axis',renderMode:'richText',confine:true,axisPointer:{type:'shadow'}},
        title:{text:title,left:'center',top:0,padding:0,textStyle:{fontSize:13,lineHeight:18,fontWeight:600,color:'#17324d'}},legend:legend.option,
        grid:{containLabel:true,left:70,right:20,top:legend.bottom+30,bottom:scroll?70:30},...(scroll?{dataZoom:[{type:'slider',bottom:10,start:0,end:Math.max(5,100/crowd)}]}:{}),
        xAxis:{type:'category',data:groups.labels,axisLabel:{rotate:25,interval:scroll?'auto':0,width:110,overflow:'truncate'}},yAxis:{type:'value',name:'Frecuencia de envíos',nameTextStyle:{align:'left'},minInterval:1,...a.scale?.[stacked?'stacked':'frequency']},
        series:stacked?groups.names.map((name,i)=>({name,type:'bar',stack:'envios',barMaxWidth:80,itemStyle:{borderColor:'#fff',borderWidth:1},
          // La cifra va dentro del tramo solo si cabe; las demás están en la tabla y al pasar el cursor.
          label:{show:true,color:this.paletteInk[i],fontWeight:600,formatter:({value})=>value>=tallest*.07?String(value):''},data:groups.values[i].map(value=>value||{value,itemStyle:{borderWidth:0}})})):
          groups.names.map((name,i)=>({name,type:'bar',barMaxWidth:46,barGap:'8%',itemStyle:{borderRadius:[4,4,0,0]},data:groups.values[i]}))};
    }
    if(a.type==='tabulation')return {animation:false,aria:{enabled:true},tooltip:{trigger:'axis',renderMode:'richText'},grid:{containLabel:true,left:20,right:20,bottom:100},dataZoom:[{type:'slider',start:0,end:Math.min(100,20/a.cells.length*100)}],xAxis:{type:'category',data:a.cells.map(c=>c.labels.join(' / ')),axisLabel:{rotate:25,width:110,overflow:'truncate'}},yAxis:{type:'value',name:'Frecuencia de envíos',minInterval:1,...a.scale?.frequency},series:[{type:'bar',data:a.cells.map(c=>c.frequency)}]};
    const base={animation:false,aria:{enabled:true},tooltip:{renderMode:'richText',valueFormatter:value=>Array.isArray(value)?value.map((n,i)=>a.type==='scatter'&&i===2?String(n):Number(n).toFixed(2)).join(', '):Number(value).toFixed(2)}};
    if(a.type==='scatter')return {...base,grid:{left:100,right:30,top:30,bottom:100,containLabel:true},xAxis:{type:'value',axisLabel:{formatter:value=>Number(value).toFixed(2)},name:wrapChartAxis(a.x_label+' ('+a.x_unit+')'),nameTextStyle:{fontSize:11,lineHeight:15},nameLocation:'middle',nameGap:35},yAxis:{type:'value',axisLabel:{formatter:value=>Number(value).toFixed(2)},name:wrapChartAxis(a.y_label+' ('+a.y_unit+')',34),nameTextStyle:{fontSize:11,lineHeight:15},nameLocation:'middle',nameGap:55},series:[{type:'scatter',symbolSize:9,dimensions:['X','Y','Frecuencia'],data:a.points}]};
    return {...base,radar:{axisLabel:{formatter:value=>Number(value).toFixed(2)},indicator:a.criteria.map(c=>({name:c.label,min:0,max:100})),radius:'58%',axisName:{width:120,overflow:'truncate'}},series:[{type:'radar',data:[{name:'% acuerdo sustantivo',value:a.criteria.map(c=>c.percentage)}]}]};
  },
  cross(c,style){
    const base={animation:false,aria:{enabled:true},tooltip:{renderMode:'richText'},grid:{left:15,right:20,bottom:85,containLabel:true}};
    const columns=c.column_options.map(o=>o.label),rows=c.row_options.map(o=>o.label);
    if(style==='heat'){
      const cells=c.table.observed.flatMap((row,r)=>row.map((n,col)=>[col,r,n]));
      return {...base,xAxis:{type:'category',data:columns,axisLabel:{rotate:25,interval:0,width:110,overflow:'break'}},yAxis:{type:'category',data:rows,axisLabel:{interval:0,width:140,overflow:'break'}},visualMap:{min:0,max:Math.max(1,...cells.map(cell=>cell[2])),orient:'horizontal',left:'center',bottom:0},series:[{type:'heatmap',data:cells,label:{show:true}}]};
    }
    return {...base,legend:{type:'scroll',bottom:0},xAxis:{type:'category',data:rows,axisLabel:{rotate:25,width:100,overflow:'truncate'}},yAxis:{type:'value',name:'Pares con valor',minInterval:1},series:columns.map((name,i)=>({name,type:'bar',...(style==='stacked'?{stack:'observados'}:{}),data:c.table.observed.map(row=>row[i])}))};
  }
};
if(typeof module!=='undefined')module.exports=ReportChartOptions;
if(typeof window!=='undefined')window.ReportCharts=(main,content,report)=>{
 const charts=[],exports=[];
 main.querySelectorAll('[data-report-variable]').forEach(element=>{
  const v=(content.display_result||content.analysis.result).variables[Number(element.dataset.reportVariable)],style=element.dataset.representation||'columns',chart=echarts.init(element);
  chart.setOption(ReportChartOptions.variable(v,style));charts.push(chart);
  exports.push({element,chart,title:v.label+' · '+ReportChartOptions.labels[style],note:`Base con valor: ${v.answered}; sin respuesta: ${v.missing}; no aplica: ${v.not_applicable}; base aplicable: ${v.applicable_base}. ${v.numeric?'Unidad: '+v.unit+'. ':''}${['line','area'].includes(style)?v.advanced.time.method:style==='histogram'?v.advanced.histogram.method:style==='box'?v.advanced.box.method:'Conteos o resumen preparado; cifras y bases en la tabla.'} ${v.type==='checkbox'?'Selección múltiple: un envío puede aportar varias menciones.':''}`});
 });
 main.querySelectorAll('[data-report-cross]').forEach(element=>{
  const saved=(content.display_crosses||content.crosses)[Number(element.dataset.reportCross)],c=saved.result,style=element.dataset.representation||'heat',chart=echarts.init(element);
  chart.setOption(ReportChartOptions.cross(c,style));charts.push(chart);
  exports.push({element,chart,title:(saved.display_title||`${c.row_label} × ${c.column_label}`)+' · '+ReportChartOptions.labels[style],note:`Conteos observados. Pares: ${c.table.n}; excluidos: ${c.excluded_pairs}; total: ${c.total_submissions}. Chi-cuadrado: ${c.table.status}. Protocolo: ${c.protocol}. Huella del cruce: ${saved.result_hash}. Bases y diagnóstico en la tabla del reporte.`});
 });
 main.querySelectorAll('[data-report-advanced]').forEach(element=>{
  const frozen=content.advanced_charts[Number(element.dataset.reportAdvanced)],a=globalThis.VariableNames?.chart(frozen)??frozen,chart=echarts.init(element);chart.setOption(ReportChartOptions.advanced(a,element.dataset.tabulationMetric,element.clientWidth||undefined));charts.push(chart);
  const bases=a.type==='tabulation'?'Envíos con categorías válidas: '+a.eligible_submissions+'; excluidos: '+a.excluded_submissions+'; menciones: '+a.assignments:a.type==='radar'?a.criteria.map(c=>c.label+': acuerdo '+c.numerator+'/'+c.base+'; No sabe '+c.no_sabe).join('; '):'Pares con valor: '+a.n+'; excluidos: '+a.excluded;
  exports.push({element,chart,title:a.title+(a.type==='tabulation'?' · '+({mean:'Media por combinación',points:'Un punto por envío'}[element.dataset.tabulationMetric]||'Frecuencia de envíos'):''),note:a.method+' '+bases});
 });
 if(report&&window.ReportDownloads)window.ReportDownloads.attach(main,report,exports);
 const resize=()=>charts.forEach(c=>c.resize());window.addEventListener('resize',resize);
 const dispose=()=>{window.removeEventListener('resize',resize);charts.forEach(c=>c.dispose());};
 dispose.resize=resize;
 return dispose;
};
