package bo.edu.umss.mercado.reporting;

import bo.edu.umss.mercado.survey.VariableNames;
import java.io.IOException;
import java.util.*;
import static bo.edu.umss.mercado.reporting.ExcelWorkbook.*;

/** Calculations and charts from the verified report only, never current answers. */
public final class ReportExcelExport {
    private ReportExcelExport() {}
    @SuppressWarnings("unchecked") private static Map<String,Object> map(Object value){return value instanceof Map<?,?>?(Map<String,Object>)value:Map.of();}
    @SuppressWarnings("unchecked") private static List<Map<String,Object>> maps(Object value){return value instanceof List<?>?(List<Map<String,Object>>)value:List.of();}
    private static List<?> list(Object value){return value instanceof List<?> l?l:List.of();}
    private static String text(Object value){return Objects.toString(value,"");}
    private static double number(Object value){return value instanceof Number n?n.doubleValue():0;}
    private static Object div(double numerator,double denominator){return denominator>0?numerator/denominator:null;}
    private static List<String> graphs(Map<String,Object> value,String fallback){return value.containsKey("report_graphs")?list(value.get("report_graphs")).stream().map(Object::toString).toList():List.of(fallback);}
    public static byte[] xlsx(Map<String,Object> report)throws IOException{return new Builder(report).build();}

    private static final class Builder {
        final Map<String,Object> report,content,result,template;
        final ExcelWorkbook book=new ExcelWorkbook();
        final Sheet guide=book.sheet("Guia"),index=book.sheet("Indice"),references=book.sheet("Referencias"),audit=book.sheet("Comprobacion"),exercises=book.sheet("Ejercicios");
        int variables,crosses,advanced,checks,lessons;
        final boolean charts;
        Builder(Map<String,Object> report){
            this.report=report;content=map(report.get("content"));template=map(content.get("template"));
            result=map(content.getOrDefault("display_result",map(content.get("analysis")).get("result")));
            charts=Boolean.TRUE.equals(template.get("charts"));
            index.widths.put(2,90);index.widths.put(3,35);references.widths.put(2,110);exercises.widths.put(2,70);exercises.widths.put(3,95);
            index.header(1,"Hoja","Contenido","Origen / alcance","Abrir");
            audit.header(1,"Medida","Backend congelado","Cálculo Excel","Diferencia absoluta","Tolerancia","Estado");audit.frozen=true;
            exercises.header(1,"Ejercicio","Desarrollo","Fórmula utilizada (texto)","Resultado Excel","Resultado backend","Comprobación");
        }
        byte[] build()throws IOException{
            guide.row(1,"Libro de cálculo y gráficos — "+text(template.get("title")));
            String[] notes={
                "Azul: entradas congeladas editables. Verde: fórmulas. Gris: referencia del backend. Los gráficos son objetos nativos vinculados a rangos del libro.",
                "Empieza en Indice. Cada pregunta tiene su tabla, denominadores explícitos y cálculos. Ejercicios muestra el desarrollo y Comprobacion contrasta los resultados con el reporte original.",
                "Editar este libro es experimentación local: no cambia el reporte guardado. Las comprobaciones deben decir COINCIDE o SIN_BASE antes de editar; REVISAR señala una diferencia.",
                "Los conteos agregados son entradas del cálculo; no se inventan microdatos ni se reconstruye la identidad u orden de los envíos. Los envíos únicos de preguntas múltiples no se deducen sumando selecciones.",
                "Los porcentajes se expresan de 0 a 100; las frecuencias relativas de 0 a 1. No sabe es una categoría. Las ausencias y No aplica no se convierten en ceros. Una base vacía produce una celda de fórmula vacía.",
                "No se acumulan categorías nominales ni se promedian escalas de acuerdo. En múltiples, % por envío puede sumar más de 100; circular/anillo distribuyen menciones, no empresas o personas únicas.",
                "Numéricos: frecuencias ponderadas exactas, varianza muestral con n−1 y cuantiles tipo 7. Las cantidades derivadas mantienen unidad y pendientes; CV sigue la habilitación del backend.",
                "Chi-cuadrado: las frecuencias esperadas y los aportes son diagnósticos. p, crítico, V y decisión solo tienen fórmulas si el reporte ejecutó la prueba, conservando sus restricciones y el aviso exploratorio.",
                "Los estratos por origen están separados; no se atribuye comparabilidad institucional. Radar: base sustantiva propia, No sabe separado, sin índice ni relleno de una serie incompleta.",
                "Histograma, polígono y ojiva usan los intervalos congelados, sin rebinar con el algoritmo automático de Excel. La caja XY conserva los cinco números y bigotes mínimo/máximo del protocolo.",
                "En tabulaciones múltiples, las medias y bases de envíos únicos que no son reconstruibles desde los agregados se conservan como referencia, sin promediar medias de grupos ni fabricar sumas.",
                "Los textos importados son texto literal aunque comiencen por =. Solo la aplicación escribe fórmulas. No hay macros ni enlaces externos. Las hojas de referencia tienen protección accidental sin contraseña; no es cifrado.",
                "Excel recalcula al abrir. Las fórmulas se guardan en el idioma interno OOXML; Excel las presenta según su idioma. Se incluyen valores calculados en caché para lectores sin motor de cálculo."
            };for(int i=0;i<notes.length;i++){guide.row(i+3,notes[i]);guide.merges.add("A"+(i+3)+":H"+(i+3));}guide.merges.add("A1:H1");
            references.header(1,"Referencia","Valor congelado");int r=2;
            for(String key:List.of("id","created_at","actor","logical_hash"))references.row(r++,key,report.get(key));
            for(String key:List.of("title","study_id","survey_id","version_id","instrument_version","origin","mode","protocol","scope","submission_count","timezone","from_date","until_date"))references.row(r++,key,result.get(key));
            for(var e:map(content.get("analysis")).entrySet())if(Set.of("id","result_hash","source_hash").contains(e.getKey()))references.row(r++,e.getKey(),e.getValue());
            for(var e:map(content.get("context")).entrySet())references.row(r++,e.getKey(),e.getValue());references.frozen=true;
            var sections=list(template.get("sections"));
            if(sections.contains("DESCRIPTIVOS")){
                for(var v:maps(result.get("variables")))variable(v,text(result.get("origin")),true);
                for(var stratum:maps(result.get("strata")))for(var v:maps(stratum.get("variables")))variable(v,"Estrato: "+text(stratum.get("origin")),false);
                for(var a:maps(content.get("advanced_charts")))advanced(a,"");
            }
            if(sections.contains("CRUCES"))for(var c:maps(content.getOrDefault("display_crosses",content.get("crosses"))))cross(c);
            // Technical export is retained, but never includes unselected original texts.
            var safeContent=new LinkedHashMap<>(content);safeContent.put("display_result",safeResult(result));
            var safeReport=new LinkedHashMap<>(report);safeReport.put("content",safeContent);
            var raw=book.sheet("Datos_congelados");int line=1;
            for(var row:ReportExport.rows(safeReport)){for(int col=0;col<row.size();col++)raw.put(line,col+1,row.get(col),line==1?1:4);line++;}raw.frozen=true;
            guide.row(18,"Comprobaciones generadas",checks);guide.row(19,"Ejercicios desarrollados",lessons);
            guide.row(20,"Resultado antes de editar");guide.formula(20,2,"IF(COUNTIF('Comprobacion'!F2:F"+(checks+1)+",\"REVISAR\")=0,\"COINCIDE\",\"REVISAR\")","COINCIDE");
            return book.finish();
        }
        Map<String,Object> safeResult(Map<String,Object> source){var out=new LinkedHashMap<>(source);var variables=new ArrayList<Map<String,Object>>();for(var original:maps(source.get("variables"))){var v=new LinkedHashMap<>(original);if(!Boolean.TRUE.equals(v.get("report_text_content")))v.remove("text_content");if(!Boolean.TRUE.equals(v.get("report_text_table"))&&graphs(v,"").stream().noneMatch(g->g.startsWith("text-")))v.remove("text_counts");variables.add(v);}out.put("variables",variables);if(source.get("strata") instanceof List<?>)out.put("strata",maps(source.get("strata")).stream().map(this::safeResult).toList());return out;}
        void entry(Sheet sheet,String title,String origin){int r=index.lastRow+1;index.row(r,sheet.name,title,origin);index.formula(r,4,"HYPERLINK(\"#'"+sheet.name+"'!A1\",\"Abrir\")","Abrir");}
        int check(String label,Object backend,Sheet sheet,int row,int column){
            Object calculated=sheet.value(row,column);double tolerance=backend instanceof Number n?Math.max(1,Math.abs(n.doubleValue()))*1e-9:0;
            boolean same=backend instanceof Number b&&calculated instanceof Number c?Math.abs(b.doubleValue()-c.doubleValue())<=tolerance:Objects.equals(normalize(backend),normalize(calculated));
            if(!same)throw new IllegalStateException("El cálculo Excel no reproduce el reporte: "+label);
            int r=++checks+1;audit.put(r,1,sheet.name+" · "+label);audit.put(r,2,backend,4);audit.formula(r,3,sheet.at(row,column),calculated);
            Object difference=backend instanceof Number b&&calculated instanceof Number c?Math.abs(b.doubleValue()-c.doubleValue()):null;
            audit.formula(r,4,"IF(AND(ISNUMBER(B"+r+"),ISNUMBER(C"+r+")),ABS(B"+r+"-C"+r+"),\"\")",difference);audit.put(r,5,tolerance);
            audit.formula(r,6,"IF(AND(ISNUMBER(B"+r+"),ISNUMBER(C"+r+")),IF(D"+r+"<=E"+r+",\"COINCIDE\",\"REVISAR\"),IF(AND(B"+r+"=\"\",C"+r+"=\"\"),\"SIN_BASE\",IF(B"+r+"=C"+r+",\"COINCIDE\",\"REVISAR\")))",backend==null?"SIN_BASE":"COINCIDE");return r;
        }
        Object normalize(Object value){return value==null||"".equals(value)?null:value;}
        void exercise(String name,String explanation,Sheet sheet,int row,int column,Object expected){int r=++lessons+1;var cell=sheet.rows.get(row).get(column);exercises.row(r,name,explanation,cell.formula()==null?"Entrada congelada; no es un cálculo independiente":"="+cell.formula());exercises.formula(r,4,sheet.at(row,column),cell.value());exercises.put(r,5,expected,4);exercises.formula(r,6,"IF(AND(ISNUMBER(D"+r+"),ISNUMBER(E"+r+")),IF(ABS(D"+r+"-E"+r+")<=MAX(1,ABS(E"+r+"))*0.000000001,\"COINCIDE\",\"REVISAR\"),IF(D"+r+"=E"+r+",\"COINCIDE\",\"REVISAR\"))","COINCIDE");}
        void calculated(Sheet sheet,int row,int column,String formula,Object value,Object backend,String label){sheet.formula(row,column,formula,value);check(label,backend,sheet,row,column);}
        String range(int c,int first,int last){return "$"+ReportExport.column(c)+"$"+first+":$"+ReportExport.column(c)+"$"+last;}
        void variable(Map<String,Object> v,String origin,boolean draw){
            var s=book.sheet("Q%03d".formatted(++variables));String label=text(v.get("label"));entry(s,label,origin);
            s.row(1,label);s.row(2,"Origen / alcance",origin,"Pregunta",v.get("question_id"),"Unidad",v.get("unit"));
            if(v.get("original_label")!=null&&VariableNames.differs(label,v.get("original_label")))s.row(4,"Pregunta completa",v.get("original_label"));
            s.row(3,Objects.toString(v.get("method"),"Frecuencias observadas. No sabe conserva su categoría; no se puntúan escalas nominales."));
            s.header(5,"Base / medida","Backend / entrada","Excel");
            String[] keys={"total","answered","missing","not_applicable","applicable_base","response_percent","mentions"};
            String[] labels={"Envíos de la pregunta","Con valor (envíos únicos)","Sin respuesta","No aplica","Base aplicable","% con respuesta (0–100)","Menciones"};
            for(int i=0;i<keys.length;i++)s.row(6+i,labels[i],v.get(keys[i]));
            var distribution=maps(v.get("distribution"));boolean single=Set.of("radio","select").contains(text(v.get("type")))&&!Boolean.TRUE.equals(v.get("coverage_only"));
            int first=16,last=first+distribution.size()-1;double sum=distribution.stream().mapToDouble(o->number(o.get("count"))).sum();
            calculated(s,6,3,"B6",v.get("total"),v.get("total"),"Total congelado");
            calculated(s,7,3,single&&!distribution.isEmpty()?"SUM("+range(2,first,last)+")":"B7",single&&!distribution.isEmpty()?sum:v.get("answered"),v.get("answered"),"Con valor");
            for(int row:List.of(8,9))calculated(s,row,3,"B"+row,s.value(row,2),s.value(row,2),labels[row-6]);
            calculated(s,10,3,"SUM(C7:C8)",number(s.value(7,3))+number(s.value(8,3)),v.get("applicable_base"),"Base aplicable");
            calculated(s,11,3,"IF(C10>0,100*C7/C10,\"\")",div(100*number(s.value(7,3)),number(s.value(10,3))),v.get("response_percent"),"Porcentaje de respuesta");
            boolean mentionsFromCounts=!Boolean.TRUE.equals(v.get("coverage_only"))&&!distribution.isEmpty()&&v.get("mentions") instanceof Number;
            calculated(s,12,3,mentionsFromCounts?"SUM("+range(2,first,last)+")":"B12",mentionsFromCounts?sum:v.get("mentions"),v.get("mentions"),"Menciones");
            s.header(15,"Categoría","fi (entrada)","Base envíos","hi por envío","% por envío (0–100)","Base menciones","hi por mención","% menciones (0–100)");
            for(int i=0;i<distribution.size();i++){
                var o=distribution.get(i);int r=first+i;s.put(r,1,o.get("label"));s.put(r,2,o.get("count"),2);check("fi "+text(o.get("label")),o.get("count"),s,r,2);
                Object base=o.getOrDefault("respondent_base",v.get("answered")),mention=o.getOrDefault("mention_base",v.get("mentions"));
                String baseFormula=Boolean.TRUE.equals(v.get("coverage_only"))&&Objects.equals(base,v.get("total"))?"$C$6":Objects.equals(base,v.get("answered"))?"$C$7":Objects.equals(base,v.get("applicable_base"))?"$C$10":"I"+r;
                s.put(r,9,base,4);s.formula(r,3,baseFormula,base);s.put(r,10,mention,4);
                s.formula(r,6,Objects.equals(mention,v.get("mentions"))?"$C$12":"J"+r,mention);
                s.formula(r,4,"IF(C"+r+">0,B"+r+"/C"+r+",\"\")",div(number(o.get("count")),number(base)));
                Object percent=div(100*number(o.get("count")),number(base));s.formula(r,5,"IF(C"+r+">0,100*D"+r+",\"\")",percent);
                if(o.containsKey("respondent_percent"))check("% envío "+text(o.get("label")),o.get("respondent_percent"),s,r,5);
                s.formula(r,7,"IF(F"+r+">0,B"+r+"/F"+r+",\"\")",div(number(o.get("count")),number(mention)));
                s.formula(r,8,"IF(F"+r+">0,100*G"+r+",\"\")",div(100*number(o.get("count")),number(mention)));
                if(o.containsKey("mention_percent"))check("% menciones "+text(o.get("label")),o.get("mention_percent"),s,r,8);
            }
            if(!distribution.isEmpty())exercise("Porcentajes: "+label,"hi = fi/base. El porcentaje por envío y el porcentaje por mención conservan denominadores distintos.",s,first,5,s.value(first,5));
            var styles=graphs(v,"columns");
            if(charts&&draw&&!distribution.isEmpty())for(String kind:styles)if(Set.of("columns","bars","pie","donut").contains(kind))s.chart(label+" · "+kind,kind,s.ref(1,first,last),List.of(new Series("Frecuencia observada",null,s.ref(2,first,last))));
            int next=Math.max(19,last+4);
            if(v.get("univariate") instanceof Map<?,?>)numeric(s,map(v.get("univariate")),next,styles,charts&&draw);
            else if(v.get("numeric") instanceof Map<?,?>){s.row(next,"Resumen numérico congelado; la captura no incluye frecuencias suficientes para reconstruir cálculos.");int row=next+1;for(var e:map(v.get("numeric")).entrySet())s.row(row++,e.getKey(),e.getValue());}
            if(Boolean.TRUE.equals(v.get("report_text_content"))){var t=book.sheet("T%03d".formatted(variables));entry(t,"Textos seleccionados: "+label,origin);t.row(1,label);t.row(2,"Textos incluidos explícitamente en el reporte; su difusión puede identificar personas u organizaciones.");int row=4;for(Object original:list(v.get("text_content")))t.row(row++,original);}
            if(Boolean.TRUE.equals(v.get("report_text_table"))||styles.stream().anyMatch(g->g.startsWith("text-")))textCounts(v,origin,charts&&draw,styles);
            if(charts&&draw&&styles.stream().anyMatch(g->Set.of("line","area").contains(g)))time(s,map(map(v.get("advanced")).get("time")),styles);
        }
        void numeric(Sheet s,Map<String,Object> u,int start,List<String> styles,boolean draw){
            s.row(start,"Ejercicio numérico ponderado",u.get("unit"));s.row(start+1,u.get("method"));
            int header=start+3,first=header+1;var frequencies=maps(u.get("frequencies"));int last=first+frequencies.size()-1;
            s.header(header,"Valor observado","fi","hi","% (0–100)","Fi","% acumulado","Moda","Fi anterior");
            for(int i=0;i<frequencies.size();i++){
                int r=first+i;var f=frequencies.get(i);s.put(r,1,f.get("value"),2);s.put(r,2,f.get("count"),2);
                String total="SUM("+range(2,first,last)+")";s.formula(r,3,"IF("+total+">0,B"+r+"/"+total+",\"\")",div(number(f.get("count")),number(u.get("n"))));
                calculated(s,r,4,"IF("+total+">0,100*C"+r+",\"\")",div(100*number(f.get("count")),number(u.get("n"))),f.get("percent"),"% numérico");
                calculated(s,r,5,"SUM(B$"+first+":B"+r+")",f.get("cumulative"),f.get("cumulative"),"Fi numérica");
                calculated(s,r,6,"IF("+total+">0,100*E"+r+"/"+total+",\"\")",div(100*number(f.get("cumulative")),number(u.get("n"))),f.get("cumulative_percent"),"% acumulado");
                s.formula(r,7,"IF(AND(B"+r+">1,B"+r+"=MAX("+range(2,first,last)+")),\"MODA\",\"\")",number(f.get("count"))>1&&number(f.get("count"))==number(u.get("mode_frequency"))?"MODA":"");
                s.formula(r,8,i==0?"0":"E"+(r-1),i==0?0:frequencies.get(i-1).get("cumulative"));
            }
            int measures=Math.max(header+2,last+3);s.header(measures,"Medida","Backend","Excel","Unidad");
            String xs=range(1,first,Math.max(first,last)),fs=range(2,first,Math.max(first,last)),previous=range(8,first,Math.max(first,last));
            int nrow=measures+1;s.row(nrow,"n",u.get("n"));calculated(s,nrow,3,frequencies.isEmpty()?"0":"SUM("+fs+")",u.get("n"),u.get("n"),"n numérico");String n="$C$"+nrow;
            var positions=new LinkedHashMap<String,Integer>();var values=new LinkedHashMap<String,Object>();
            int row=nrow+1;for(var m:maps(u.get("measures"))){positions.put(text(m.get("key")),row++);values.put(text(m.get("key")),m.get("value"));}
            String mean="$C$"+positions.get("mean");
            s.put(header,9,"(x − media)²",1);
            for(int i=0;i<frequencies.size();i++){int r=first+i;double delta=number(frequencies.get(i).get("value"))-number(values.get("mean"));s.formula(r,9,"(A"+r+"-"+mean+")^2",delta*delta);}
            for(var m:maps(u.get("measures"))){String key=text(m.get("key"));int r=positions.get(key);Object expected=m.get("value");String formula;
                formula=switch(key){
                    case "min"->"MIN("+xs+")";case "max"->"MAX("+xs+")";
                    case "mean"->"SUMPRODUCT("+xs+","+fs+")/"+n;
                    case "median"->quantile(xs,previous,n,.5);case "q1"->quantile(xs,previous,n,.25);case "q3"->quantile(xs,previous,n,.75);case "p90"->quantile(xs,previous,n,.9);
                    case "sample_variance"->"SUMPRODUCT("+fs+","+range(9,first,Math.max(first,last))+")/("+n+"-1)";
                    case "sample_standard_deviation"->"SQRT(C"+positions.get("sample_variance")+")";
                    case "iqr"->"C"+positions.get("q3")+"-C"+positions.get("q1");
                    case "range"->"C"+positions.get("max")+"-C"+positions.get("min");
                    case "cv"->"IF("+mean+">0,100*C"+positions.get("sample_standard_deviation")+"/"+mean+",\"\")";
                    default->null;
                };
                s.row(r,m.get("label"),expected,null,m.get("unit"));
                if(formula==null){s.formula(r,3,"B"+r,expected);continue;}
                formula=expected==null?"\"\"":"IF("+n+">"+(key.startsWith("sample_")?1:0)+","+formula+",\"\")";
                calculated(s,r,3,formula,expected,expected,"Numérico: "+key);
                if(Set.of("mean","median","sample_variance","q1","p90").contains(key))exercise(text(m.get("label")),"Cálculo desde valores y frecuencias, no desde marcas de clase. Cuantiles tipo 7; varianza muestral n−1.",s,r,3,expected);
            }
            if(draw)for(String kind:styles)if(Set.of("columns","bars","pie","donut").contains(kind)&&!frequencies.isEmpty())s.chart("Frecuencias numéricas · "+u.get("unit"),kind,s.ref(1,first,last),List.of(new Series("fi",null,s.ref(2,first,last))));
            int next=Math.max(row+3,measures+18);var bins=maps(u.get("intervals"));s.row(next,"Intervalos congelados",u.get("interval_method"));s.header(next+1,"Inferior","Superior","Último cerrado","Marca de clase","fi","Fi","% acumulado","Intervalo");int bfirst=next+2;
            for(int i=0;i<bins.size();i++){
                var b=bins.get(i);int r=bfirst+i;s.row(r,b.get("lower"),b.get("upper"),b.get("closed_upper"));
                calculated(s,r,4,"A"+r+"+(B"+r+"-A"+r+")/2",b.get("midpoint"),b.get("midpoint"),"Marca de clase");
                calculated(s,r,5,"SUMIFS("+fs+","+xs+",\">=\"&A"+r+","+xs+",IF(C"+r+",\"<=\",\"<\")&B"+r+")",b.get("count"),b.get("count"),"fi intervalo");
                calculated(s,r,6,"SUM(E$"+bfirst+":E"+r+")",b.get("cumulative"),b.get("cumulative"),"Fi intervalo");
                calculated(s,r,7,"IF("+n+">0,100*F"+r+"/"+n+",\"\")",b.get("cumulative_percent"),b.get("cumulative_percent"),"% acumulado intervalo");
                s.formula(r,8,"\"[\"&A"+r+"&\", \"&B"+r+"&IF(C"+r+",\"]\",\")\")","["+b.get("lower")+", "+b.get("upper")+(Boolean.TRUE.equals(b.get("closed_upper"))?"]":")"));
            }
            if(draw&&!bins.isEmpty())for(String kind:styles){int lastBin=bfirst+bins.size()-1;if(kind.equals("histogram"))s.chart("Histograma · intervalos del protocolo","columns",s.ref(8,bfirst,lastBin),List.of(new Series("fi",null,s.ref(5,bfirst,lastBin))));if(kind.equals("polygon"))s.chart("Polígono · marcas de clase","scatterLine",s.ref(4,bfirst,lastBin),List.of(new Series("fi",s.ref(4,bfirst,lastBin),s.ref(5,bfirst,lastBin))));if(kind.equals("ogive"))s.chart("Ojiva · % acumulado","scatterLine",s.ref(2,bfirst,lastBin),List.of(new Series("% acumulado",s.ref(2,bfirst,lastBin),s.ref(7,bfirst,lastBin))));}
            if(draw&&styles.contains("box")&&number(u.get("n"))>=2)box(s,positions,values,next+bins.size()+6);
        }
        String quantile(String xs,String previous,String n,double p){String rank="(1+("+n+"-1)*"+p+")",low="INT("+rank+")",high="ROUNDUP("+rank+",0)",a="INDEX("+xs+",MATCH("+low+"-1,"+previous+",1))",b="INDEX("+xs+",MATCH("+high+"-1,"+previous+",1))";return a+"+("+b+"-"+a+")*("+rank+"-"+low+")";}
        void box(Sheet s,Map<String,Integer> pos,Map<String,Object> values,int first){
            s.row(first,"Caja XY: cinco números del protocolo; bigotes mínimo/máximo; no elimina atípicos.");
            var series=new ArrayList<Series>();String[][] keys={{"min","q1"},{"q1","q3","q3","q1","q1"},{"median","median"},{"q3","max"},{"min","min"},{"max","max"}};
            double[][] ys={{1,1},{.8,.8,1.2,1.2,.8},{.8,1.2},{1,1},{.9,1.1},{.9,1.1}};
            String[] names={"Bigote inferior","Caja Q1–Q3","Mediana","Bigote superior","Mínimo","Máximo"};int row=first+2;
            for(int i=0;i<keys.length;i++){int start=row;for(int j=0;j<keys[i].length;j++){s.formula(row,1,"C"+pos.get(keys[i][j]),values.get(keys[i][j]));s.put(row,2,ys[i][j]);row++;}series.add(new Series(names[i],s.ref(1,start,row-1),s.ref(2,start,row-1)));row++;}
            s.chart("Caja (XY) · cinco números y bigotes mínimo/máximo","scatterLine",series.getFirst().x(),series);
        }
        void textCounts(Map<String,Object> v,String origin,boolean draw,List<String> styles){var counts=map(v.get("text_counts"));var rows=maps(counts.get("distribution"));if(rows.isEmpty())return;var s=book.sheet("TXT%03d".formatted(variables));entry(s,"Menciones: "+v.get("label"),origin);s.row(1,v.get("label"));s.row(2,"Diccionario",counts.get("dictionary_scope"),"Revisión",counts.get("dictionary_revision"));s.row(3,"Una respuesta puede mencionar varios temas. Circular y anillo distribuyen menciones.");s.header(5,"Tema","Envios que lo mencionan","Base envíos","% envíos","Total menciones","% menciones");double sum=rows.stream().mapToDouble(o->number(o.get("count"))).sum();int last=5+rows.size();for(int i=0;i<rows.size();i++){int r=i+6;var item=rows.get(i);s.row(r,item.get("label"),item.get("count"),item.getOrDefault("base",counts.get("base")));s.formula(r,4,"IF(C"+r+">0,100*B"+r+"/C"+r+",\"\")",div(100*number(item.get("count")),number(item.getOrDefault("base",counts.get("base")))));s.formula(r,5,"SUM(B$6:B$"+last+")",sum);s.formula(r,6,"IF(E"+r+">0,100*B"+r+"/E"+r+",\"\")",div(100*number(item.get("count")),sum));check("Menciones de tema",item.get("count"),s,r,2);}if(draw)for(String kind:styles)if(kind.startsWith("text-")&&!kind.equals("text-content"))s.chart(text(v.get("label")),switch(kind){case "text-pie"->"pie";case "text-donut"->"donut";default->"bars";},s.ref(1,6,last),List.of(new Series("Menciones de temas",null,s.ref(2,6,last))));}
        void time(Sheet s,Map<String,Object> data,List<String> styles){var months=list(data.get("months"));var counts=list(data.get("counts"));if(months.isEmpty())return;int first=s.lastRow+4;s.row(first-2,data.get("method"));s.header(first-1,"Mes de recepción","Envíos con valor");for(int i=0;i<months.size();i++)s.row(first+i,months.get(i),counts.get(i));for(String kind:styles)if(Set.of("line","area").contains(kind))s.chart("Recepción · America/La_Paz",kind,s.ref(1,first,first+months.size()-1),List.of(new Series("Envíos con valor",null,s.ref(2,first,first+months.size()-1))));}
        void cross(Map<String,Object> saved){
            var c=map(saved.get("result"));var t=map(c.get("table"));var rows=maps(c.get("row_options"));var cols=maps(c.get("column_options"));int nr=rows.size(),nc=cols.size();if(nr==0||nc==0)return;
            var s=book.sheet("C%03d".formatted(++crosses));String title=Objects.toString(saved.get("display_title"),VariableNames.of(c.get("row_label"))+" × "+VariableNames.of(c.get("column_label")));entry(s,title,text(c.get("origin")));
            s.row(1,title);s.row(2,"Estado congelado",t.get("status"),"Motivo",t.get("reason"));s.row(3,"Diagnóstico descriptivo. Editar celdas no documenta independencia ni autoriza una prueba suspendida.");
            if(c.containsKey("unique_submissions"))s.row(4,"Envíos únicos incluidos",c.get("unique_submissions"),"Fuera de los cortes",c.get("outside_cut"));
            var full=VariableNames.lines(c.get("row_label"),c.get("column_label"));if(!full.isEmpty())s.row(5,full.toArray());
            int first=7,last=6+nr,totalRow=last+1,totalCol=nc+2;s.put(6,1,"Observadas",1);for(int j=0;j<nc;j++)s.put(6,j+2,cols.get(j).get("label"),1);s.put(6,totalCol,"Total fila",1);
            var observed=list(t.get("observed"));var rowTotals=list(t.get("row_totals"));var colTotals=list(t.get("column_totals"));
            for(int i=0;i<nr;i++){int r=first+i;s.put(r,1,rows.get(i).get("label"));for(int j=0;j<nc;j++){Object o=list(observed.get(i)).get(j);s.put(r,j+2,o,2);check("O["+i+","+j+"]",o,s,r,j+2);}calculated(s,r,totalCol,"SUM(B"+r+":"+ReportExport.column(nc+1)+r+")",rowTotals.get(i),rowTotals.get(i),"Total fila");}
            for(int j=0;j<nc;j++)calculated(s,totalRow,j+2,"SUM("+range(j+2,first,last)+")",colTotals.get(j),colTotals.get(j),"Total columna");
            calculated(s,totalRow,totalCol,"SUM("+range(totalCol,first,last)+")",t.get("n"),t.get("n"),Boolean.TRUE.equals(c.get("multiple_memberships"))?"Pertenencias a celdas":"Pares con valor");String n="$"+ReportExport.column(totalCol)+"$"+totalRow;
            var styles=graphs(saved,"heat");if(charts&&styles.contains("heat"))s.heats.add("B"+first+":"+ReportExport.column(nc+1)+last);
            int expectedStart=0;for(String metric:List.of("expected","row_percentages","column_percentages","total_percentages")){
                int heading=s.lastRow+3,start=heading+1;if(metric.equals("expected"))expectedStart=start;s.put(heading,1,metric,1);for(int j=0;j<nc;j++)s.put(heading,j+2,cols.get(j).get("label"),1);
                for(int i=0;i<nr;i++){int r=start+i;s.put(r,1,rows.get(i).get("label"));for(int j=0;j<nc;j++){String o="$"+ReportExport.column(j+2)+"$"+(first+i),rt="$"+ReportExport.column(totalCol)+"$"+(first+i),ct="$"+ReportExport.column(j+2)+"$"+totalRow;Object expected=list(list(t.get(metric)).get(i)).get(j);String formula=metric.equals("expected")?"IF("+n+">0,"+rt+"*"+ct+"/"+n+",\"\")":"IF("+(metric.equals("row_percentages")?rt:metric.equals("column_percentages")?ct:n)+">0,100*"+o+"/"+(metric.equals("row_percentages")?rt:metric.equals("column_percentages")?ct:n)+",\"\")";calculated(s,r,j+2,formula,expected,expected,metric+"["+i+","+j+"]");}}
            }
            int h=s.lastRow+3,start=h+1;s.header(h,"Fila","Columna","O","E","O−E","Aporte (O−E)²/E","Residuo Pearson","E positiva");
            double diagnostic=0;var expected=list(t.get("expected"));int k=0;
            for(int i=0;i<nr;i++)for(int j=0;j<nc;j++){
                int r=start+k++;Object o=list(observed.get(i)).get(j),e=list(expected.get(i)).get(j);Double diff=e instanceof Number?number(o)-number(e):null,contribution=e instanceof Number&&number(e)>0?diff*diff/number(e):null;
                if(contribution!=null)diagnostic+=contribution;s.row(r,rows.get(i).get("label"),cols.get(j).get("label"));s.formula(r,3,ReportExport.column(j+2)+(first+i),o);s.formula(r,4,ReportExport.column(j+2)+(expectedStart+i),e);
                s.formula(r,5,"IF(ISNUMBER(D"+r+"),C"+r+"-D"+r+",\"\")",diff);s.formula(r,6,"IF(AND(ISNUMBER(D"+r+"),D"+r+">0),E"+r+"^2/D"+r+",\"\")",contribution);s.formula(r,7,"IF(AND(ISNUMBER(D"+r+"),D"+r+">0),E"+r+"/SQRT(D"+r+"),\"\")",contribution==null?null:diff/Math.sqrt(number(e)));s.formula(r,8,"IF(AND(ISNUMBER(D"+r+"),D"+r+">0),D"+r+",\"\")",number(e)>0?e:null);
            }
            int end=start+k-1,summary=end+3;s.header(summary,"Medida","Backend / política","Excel");
            int nrow=summary+1,ar=summary+2,ac=summary+3,small=summary+4,chi=summary+5,df=summary+6,p=summary+7,critical=summary+8,v=summary+9,alpha=summary+10,allowed=summary+11,decision=summary+12;
            s.row(nrow,"n",t.get("n"));calculated(s,nrow,3,n,t.get("n"),t.get("n"),"n");
            int activeRows=(int)rowTotals.stream().filter(a->number(a)>0).count(),activeCols=(int)colTotals.stream().filter(a->number(a)>0).count();
            s.row(ar,"Filas activas",activeRows);s.formula(ar,3,"COUNTIF("+range(totalCol,first,last)+",\">0\")",activeRows);
            s.row(ac,"Columnas activas",activeCols);s.formula(ac,3,"COUNTIF(B"+totalRow+":"+ReportExport.column(nc+1)+totalRow+",\">0\")",activeCols);
            s.row(small,"Esperadas activas <5",t.get("below_five_count"));calculated(s,small,3,"COUNTIFS(D"+start+":D"+end+",\">0\",D"+start+":D"+end+",\"<5\")",t.get("below_five_count"),t.get("below_five_count"),"Esperadas <5");
            boolean executed=t.get("p") instanceof Number;
            s.row(allowed,"Prueba ejecutada por backend",executed);s.formula(allowed,3,"AND(B"+allowed+",C"+nrow+">0,C"+ar+">1,C"+ac+">1,"+(Boolean.TRUE.equals(t.get("exploratory"))?"TRUE":"C"+small+"=0")+")",executed);
            Object chiValue=executed?t.get("chi_square"):null;
            s.row(chi,"Chi-cuadrado inferencial",chiValue);calculated(s,chi,3,executed?"IF(C"+allowed+",SUM(F"+start+":F"+end+"),\"\")":"\"\"",chiValue,chiValue,"Chi-cuadrado inferencial");
            s.row(df,"Grados de libertad inferenciales",t.get("df"));calculated(s,df,3,executed?"IF(C"+allowed+",(C"+ar+"-1)*(C"+ac+"-1),\"\")":"\"\"",t.get("df"),t.get("df"),"Grados de libertad");
            s.row(alpha,"Alpha registrado",t.get("alpha"));s.formula(alpha,3,"B"+alpha,t.get("alpha"));
            s.row(p,"p (cola derecha)",t.get("p"));calculated(s,p,3,executed?"IF(C"+allowed+",CHIDIST(C"+chi+",C"+df+"),\"\")":"\"\"",t.get("p"),t.get("p"),"p");
            Object criticalValue=executed?bo.edu.umss.mercado.statistics.ChiSquareDetails.comparison(t).get("critical"):null;
            s.row(critical,"Chi-cuadrado crítico",criticalValue);calculated(s,critical,3,executed?"IF(C"+allowed+",CHIINV(C"+alpha+",C"+df+"),\"\")":"\"\"",criticalValue,criticalValue,"Crítico");
            s.row(v,"V de Cramér",t.get("cramers_v"));calculated(s,v,3,executed?"IF(C"+allowed+",SQRT(C"+chi+"/(C"+nrow+"*MIN(C"+ar+"-1,C"+ac+"-1))),\"\")":"\"\"",t.get("cramers_v"),t.get("cramers_v"),"V de Cramér");
            s.row(decision,"Rechazar H0",t.get("reject_h0"));calculated(s,decision,3,executed?"IF(C"+allowed+",C"+p+"<C"+alpha+",\"\")":"\"\"",t.get("reject_h0"),t.get("reject_h0"),"Decisión");
            s.row(decision+2,"Suma diagnóstica de aportes (no autoriza inferencia)");s.formula(decision+2,3,"IF(COUNT(F"+start+":F"+end+")>0,SUM(F"+start+":F"+end+"),\"\")",number(t.get("n"))>0?diagnostic:null);
            s.row(decision+3,Boolean.TRUE.equals(t.get("exploratory"))?"EXPLORATORIO: esperadas pequeñas; aproximación potencialmente poco fiable.":"Se conserva el estado y la habilitación del reporte; no se atribuye independencia a las filas.");
            exercise("Frecuencias esperadas: "+title,"E = total de fila × total de columna / n. Los aportes son diagnósticos cuando la prueba está suspendida.",s,expectedStart,2,list(expected.getFirst()).getFirst());
            if(executed)exercise("Chi-cuadrado: "+title,"Compara p con alpha conservando aplicabilidad y estado exploratorio. No implica causalidad.",s,p,3,t.get("p"));
            if(charts&&number(t.get("n"))>0)for(String kind:styles)if(Set.of("grouped","stacked").contains(kind)){var series=new ArrayList<Series>();for(int j=0;j<nc;j++)series.add(new Series(text(cols.get(j).get("label")),null,s.ref(j+2,first,last)));s.chart(title,kind,s.ref(1,first,last),series);}
        }
        void advanced(Map<String,Object> a,String origin){
            a=VariableNames.chart(a);var full=list(a.get("question_lines"));
            var s=book.sheet("A%03d".formatted(++advanced));String title=text(a.get("title"));entry(s,title,origin);s.row(1,title);s.row(2,a.get("method"));if(!full.isEmpty())s.row("tabulation".equals(a.get("type"))?5:3,full.toArray());
            switch(text(a.get("type"))){
                case "radar"->{var criteria=maps(a.get("criteria"));s.header(5,"Criterio","Acuerdo","Base sustantiva","No sabe","Sin respuesta","No aplica","% acuerdo (0–100)");for(int i=0;i<criteria.size();i++){int r=i+6;var item=criteria.get(i);s.row(r,item.get("label"),item.get("numerator"),item.get("base"),item.get("no_sabe"),item.get("missing"),item.get("not_applicable"));calculated(s,r,7,"IF(C"+r+">0,100*B"+r+"/C"+r+",\"\")",div(100*number(item.get("numerator")),number(item.get("base"))),item.get("percentage"),"Acuerdo por criterio");}if(!criteria.isEmpty())exercise("Acuerdo de empleadores","Numerador: acuerdo parcial/total. Denominador: respuestas sustantivas propias del criterio, excluyendo No sabe.",s,6,7,criteria.getFirst().get("percentage"));if(charts&&Boolean.TRUE.equals(a.get("available"))&&!criteria.isEmpty())s.chart(title,"radar",s.ref(1,6,5+criteria.size()),List.of(new Series("% acuerdo",null,s.ref(7,6,5+criteria.size()))));}
                case "scatter"->{var points=list(a.get("points"));s.header(5,a.get("x_label"),a.get("y_label"),"Frecuencia del par");for(int i=0;i<points.size();i++){var point=list(points.get(i));s.row(i+6,point.get(0),point.get(1),point.get(2));}int row=points.size()+8;s.row(row,"Pares con valor",a.get("n"));calculated(s,row,3,points.isEmpty()?"0":"SUM(C6:C"+(5+points.size())+")",a.get("n"),a.get("n"),"Pares del gráfico");if(charts&&Boolean.TRUE.equals(a.get("available"))&&!points.isEmpty())s.chart(title,"scatter",s.ref(1,6,5+points.size()),List.of(new Series(text(a.get("y_label")),s.ref(1,6,5+points.size()),s.ref(2,6,5+points.size()))));}
                case "tabulation"->{s.row(3,"Envíos válidos (únicos)",a.get("eligible_submissions"),"Menciones",a.get("assignments"));s.row(4,"Media general y n únicos: referencia congelada; no se reconstruyen promediando medias de grupos.",a.get("mean"),a.get("numeric_n"));s.header(6,"Combinación","Frecuencia","% envíos válidos","% menciones","n numérico","Sin valor numérico","Media congelada");var cells=maps(a.get("cells"));for(int i=0;i<cells.size();i++){int r=i+7;var cell=cells.get(i);s.row(r,String.join(" / ",list(cell.get("labels")).stream().map(Object::toString).toList()),cell.get("frequency"));calculated(s,r,3,"IF($B$3>0,100*B"+r+"/$B$3,\"\")",div(100*number(cell.get("frequency")),number(a.get("eligible_submissions"))),cell.get("submission_percentage"),"% envíos de combinación");calculated(s,r,4,"IF($D$3>0,100*B"+r+"/$D$3,\"\")",div(100*number(cell.get("frequency")),number(a.get("assignments"))),cell.get("mention_percentage"),"% menciones de combinación");s.put(r,5,cell.get("numeric_n"),2);s.formula(r,6,a.get("numeric")==null?"0":"B"+r+"-E"+r,cell.get("numeric_excluded"));s.put(r,7,cell.get("mean"),4);}int r=cells.size()+9;s.row(r,"Menciones totales",a.get("assignments"));calculated(s,r,3,cells.isEmpty()?"0":"SUM(B7:B"+(6+cells.size())+")",a.get("assignments"),a.get("assignments"),"Menciones de combinaciones");if(!cells.isEmpty())exercise("Tabulación: "+title,"Se distinguen envíos únicos de pertenencias a combinaciones; las frecuencias de selección múltiple no se deduplican por nombre o correo.",s,7,3,cells.getFirst().get("submission_percentage"));if(charts&&Boolean.TRUE.equals(a.get("available"))&&!cells.isEmpty())s.chart(title,"columns",s.ref(1,7,6+cells.size()),List.of(new Series("Frecuencia por combinación",null,s.ref(2,7,6+cells.size()))));for(var stratum:maps(a.get("strata"))){var nested=new LinkedHashMap<>(map(stratum.get("result")));nested.put("title",title+" · origen "+stratum.get("origin"));advanced(nested,text(stratum.get("origin")));}}
                default->s.row(5,"Representación sin desarrollo Excel disponible: se conserva en Datos_congelados.");
            }
        }
    }
}
