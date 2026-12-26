package bo.edu.umss.mercado.reporting;

import bo.edu.umss.mercado.survey.VariableNames;
import java.io.IOException;
import java.util.*;

/** Uses only ReportService.get's verified snapshot, never live responses or dictionaries. */
public final class ReportWordExport {
    private ReportWordExport(){}
    @SuppressWarnings("unchecked") private static Map<String,Object> map(Object o){return o instanceof Map<?,?>?(Map<String,Object>)o:Map.of();}
    @SuppressWarnings("unchecked") private static List<Map<String,Object>> maps(Object o){return o instanceof List<?>?(List<Map<String,Object>>)o:List.of();}
    private static List<?> list(Object o){return o instanceof List<?> l?l:List.of();}
    private static String s(Object o){return Objects.toString(o,"Sin datos");}
    private static List<?> row(Object... values){return Arrays.asList(values);}
    private static boolean yes(Object o){return Boolean.TRUE.equals(o);}
    private static List<String> graphs(Map<String,Object> item,String defaultGraph){return item.containsKey("report_graphs")?list(item.get("report_graphs")).stream().map(Object::toString).toList():List.of(defaultGraph);}
    public static byte[] docx(Map<String,Object> report)throws IOException{return docx(report,null);}
    /** «associations» se calcula desde el mismo conjunto congelado del reporte; null para no incluir esa parte. */
    public static byte[] docx(Map<String,Object> report,ResultConsultations.Associations associations)throws IOException{
        var doc=new WordDocument();var content=map(report.get("content"));var template=map(content.get("template"));var analysis=map(content.get("analysis"));var result=map(content.getOrDefault("display_result",analysis.get("result")));var context=map(content.get("context"));
        doc.heading(template.get("title"),1);doc.paragraph(template.get("introduction"));
        doc.paragraph("Corte: "+s(context.get("cutoff_utc"))+" · Recepción: "+Objects.toString(context.get("from_date"),"sin inicio")+" a "+Objects.toString(context.get("until_date"),"sin final")+" · "+s(context.get("timezone")));
        doc.paragraph("Generado: "+s(report.get("created_at"))+" · Por: "+s(report.get("actor")));
        doc.paragraph(s(result.get("title"))+" · Versión: "+s(result.get("instrument_version"))+" · Origen: "+s(result.get("origin"))+" · Modo: "+s(result.get("mode")));
        doc.paragraph("Reporte de envíos seleccionados. No implica aprobación institucional ni representatividad poblacional. Las modificaciones en Word no alteran el reporte guardado en la aplicación.");
        for(Object section:list(template.get("sections"))){
            switch(section.toString()){
                case "CONTEXTO"->{doc.heading("Contexto y fuentes",2);doc.paragraph("Envíos: "+s(result.get("submission_count"))+" · Protocolo: "+s(result.get("protocol")));details(doc,context);}
                case "DESCRIPTIVOS"->{
                    doc.heading("Resultados descriptivos",2);
                    for(var variable:maps(result.get("variables")))variable(doc,variable,yes(template.get("charts")));
                    for(var stratum:maps(result.get("strata"))){doc.heading("Resultados separados por origen: "+s(stratum.get("origin")),2);doc.paragraph("Envíos: "+s(stratum.get("submission_count")));for(var v:maps(stratum.get("variables"))){doc.heading(v.get("label"),3);base(doc,v);distribution(doc,v);profile(doc,v);}}
                    for(var advanced:maps(content.get("advanced_charts")))advanced(doc,advanced,yes(template.get("charts")));
                }
                case "CRUCES"->{doc.heading("Cruces seleccionados",2);for(var cross:maps(content.getOrDefault("display_crosses",content.get("crosses"))))cross(doc,cross,yes(template.get("charts")));
                    if(associations!=null&&!Boolean.FALSE.equals(map(content.get("presentation")).get("tables")))associations(doc,associations);}
                case "COMENTARIOS"->{doc.heading("Comentarios e interpretación",2);doc.paragraph("Texto administrativo; las cifras proceden de fuentes calculadas.");doc.paragraph(content.get("comment"));}
                default->{}
            }
        }
        doc.heading("Referencias del reporte",2);
        doc.table(List.of(row("Referencia","Valor"),row("Reporte",report.get("id")),row("Huella del reporte",report.get("logical_hash")),row("Análisis",analysis.get("id")),row("Huella de resultados",analysis.get("result_hash")),row("Huella de fuente",analysis.get("source_hash")),row("Conjunto preparado",content.get("preparation_id")),row("Revisión de plantilla",content.get("template_revision_id"))));
        return doc.finish();
    }
    private static void base(WordDocument doc,Map<String,Object> v){
        if(v.containsKey("cut_source")){doc.paragraph(v.get("method"));return;}
        if(v.containsKey("converted"))doc.paragraph("Valores derivados de equivalencias revisadas · Convertidas: "+v.get("converted")+" · Pendientes excluidas: "+v.get("pending")+". Los originales se conservan; una respuesta sin equivalencia no cuenta como cero.");
        doc.paragraph("Total: "+s(v.get("total"))+" · Con valor: "+s(v.get("answered"))+" · Sin respuesta: "+s(v.get("missing"))+" · No aplica: "+s(v.get("not_applicable"))+" · Base aplicable: "+s(v.get("applicable_base"))+" · % respuesta: "+s(v.get("response_percent")));
        if(v.get("source_versions")!=null)doc.paragraph("Versiones que aportan esta pregunta: "+v.get("source_versions"));
        if(v.get("unit")!=null)doc.paragraph("Unidad: "+v.get("unit"));
    }
    private static void distribution(WordDocument doc,Map<String,Object> v){
        var rows=new ArrayList<List<?>>();
        if(v.get("univariate") instanceof Map<?,?>){
            if(v.containsKey("cut_source")) frequencyTable(doc,v);
            var u=map(v.get("univariate"));doc.paragraph("Base numérica n = "+u.get("n"));
            for(var group:UnivariatePresentation.groups(u)){doc.heading(group.title(),4);rows=new ArrayList<>();rows.add(row("Medida","Fórmula","Resultado","Unidad"));for(var m:group.measures())rows.add(row(m.label(),m.formula(),m.display(),m.unit()));doc.table(rows);}
            doc.paragraph(UnivariatePresentation.QUANTILES);doc.paragraph(u.get("method"));
            doc.paragraph(FrequencyPresentation.CUMULATIVE_HELP);
            rows=new ArrayList<>();rows.add(row("Valor observado (xi)","Frecuencia absoluta (fi)","Frecuencia relativa (hi)","Porcentaje (%)","Frecuencia acumulada (Fi)","Porcentaje acumulado (%)"));for(var f:maps(u.get("frequencies")))rows.add(row(f.get("value"),f.get("count"),f.get("relative"),f.get("percent"),f.get("cumulative"),f.get("cumulative_percent")));doc.heading("Frecuencias por valor",4);doc.table(rows);
            doc.heading("Frecuencias por intervalos",4);doc.paragraph(u.get("interval_method"));rows=new ArrayList<>();rows.add(row("Intervalo","Marca de clase","Frecuencia absoluta (fi)","Frecuencia relativa (hi)","Porcentaje (%)","Frecuencia acumulada (Fi)","Porcentaje acumulado (%)"));for(var f:maps(u.get("intervals")))rows.add(row("["+s(f.get("lower"))+", "+s(f.get("upper"))+(yes(f.get("closed_upper"))?"]":")"),f.get("midpoint"),f.get("count"),f.get("relative"),f.get("percent"),f.get("cumulative"),f.get("cumulative_percent")));doc.table(rows);return;
        }
        if(v.get("numeric") instanceof Map<?,?>){var n=map(v.get("numeric"));rows.add(row("Medida","Valor","Base numérica"));for(String k:List.of("min","max","mean","median","sample_standard_deviation"))rows.add(row(switch(k){case "min"->"Mínimo";case "max"->"Máximo";case "mean"->"Media";case "median"->"Mediana";default->"Desviación estándar muestral";},n.get(k),n.get("n")));}
        else {frequencyTable(doc,v);return;}
        doc.table(rows);
    }
    private static void frequencyTable(WordDocument doc,Map<String,Object> v){
        var rows=new ArrayList<List<?>>();
        boolean multiple="checkbox".equals(v.get("type"));
        rows.add(multiple?row("Opción / estado","Frecuencia absoluta (fi)","Base de cálculo (n)","Frecuencia relativa (hi)","Porcentaje (%)","Total de selecciones (m)","Frecuencia relativa por selección","Porcentaje por selección (%)"):row("Opción / estado","Frecuencia absoluta (fi)","Base de cálculo (n)","Frecuencia relativa (hi)","Porcentaje (%)"));
        for(var f:FrequencyPresentation.rows(v))rows.add(multiple?row(f.label(),f.count(),f.base(),f.relativeText(),f.percentText(),f.selections(),f.selectionRelativeText(),f.selectionPercentText()):row(f.label(),f.count(),f.base(),f.relativeText(),f.percentText()));
        doc.paragraph(FrequencyPresentation.HELP);
        if(multiple)doc.paragraph(FrequencyPresentation.MULTIPLE_HELP);
        doc.table(rows);
    }
    private static void variable(WordDocument doc,Map<String,Object> v,boolean charts)throws IOException{
        doc.heading(v.get("label"),3);if(v.get("original_label")!=null&&VariableNames.differs(v.get("label"),v.get("original_label")))doc.paragraph("Pregunta: "+v.get("original_label"));base(doc,v);
        if(yes(v.get("coverage_only")))doc.paragraph("La cobertura indica qué envíos contienen respuesta; no describe el contenido de los textos.");
        // Equivalent tables remain available, like the expandable tables in the HTML report.
        distribution(doc,v);profile(doc,v);if(v.get("report_comment")!=null)doc.paragraph(v.get("report_comment"));
        var reps=graphs(v,"columns");boolean mentions=yes(v.get("report_text_table"))||reps.stream().anyMatch(r->r.startsWith("text-"));
        if(yes(v.get("sensitive_text"))&&(yes(v.get("report_text_content"))||mentions))doc.paragraph("ADVERTENCIA: datos sensibles o identificativos incluidos mediante confirmación administrativa explícita. Limita la distribución de este documento.");
        if(yes(v.get("report_text_content"))&&v.get("text_content") instanceof List<?> texts){doc.heading("Respuestas escritas",4);var rows=new ArrayList<List<?>>();rows.add(row("Respuesta"));for(Object t:texts)rows.add(row(t));doc.table(rows);}
        if(mentions&&v.get("text_counts") instanceof Map<?,?>){var counts=map(v.get("text_counts"));doc.heading("Coincidencias en respuestas abiertas",4);doc.paragraph("Diccionario: "+s(counts.get("dictionary_scope"))+" · Revisión: "+s(counts.get("dictionary_revision"))+" · Base: "+s(counts.get("base"))+" respuestas con valor.");doc.paragraph("Cada tema cuenta una vez por respuesta. Los compuestos tienen prioridad. Una respuesta puede mencionar varios temas. Circular y anillo distribuyen menciones de temas; no porcentajes de envíos.");var rows=new ArrayList<List<?>>();rows.add(row("Tema","Envíos","Base"));for(var o:maps(counts.get("distribution")))if(positive(o.get("count")))rows.add(row(o.get("label"),o.get("count"),o.get("base")));doc.table(rows);if(rows.size()==1)doc.paragraph("Sin coincidencias para esta fuente.");}
        // The snapshot may contain unselected enriched texts: never iterate those unless selected above.
        for(String rep:reps){
            if(rep.equals("polygon")||rep.equals("ogive")){
                if(charts){var bins=maps(map(v.getOrDefault("univariate",v.get("quality"))).get("intervals"));var xs=new ArrayList<Object>();var ys=new ArrayList<Object>();
                    if(rep.equals("ogive")&&!bins.isEmpty()){xs.add(bins.getFirst().get("lower"));ys.add(0);}
                    for(var b:bins){xs.add(b.get(rep.equals("polygon")?"midpoint":"upper"));ys.add(b.get(rep.equals("polygon")?"count":"cumulative"));}
                    doc.heading(ReportCustomization.label(rep),4);doc.chart(s(v.get("label"))+" ("+s(v.get("unit"))+")","scatterLine",xs,List.of(new WordDocument.Series(rep.equals("polygon")?"Frecuencia":"Frecuencia acumulada",ys)));}
                continue;
            }
            if(rep.equals("box")){var box=map(map(v.get("advanced")).get("box"));doc.heading("Caja: resumen editable",4);doc.paragraph("Word conserva los cinco valores en una tabla editable; no se exporta una imagen ni un diagrama de caja nativo.");doc.paragraph(box.get("method"));var rows=new ArrayList<List<?>>();rows.add(row("Medida","Valor"));var values=list(box.get("values"));var labels=List.of("Mínimo","Q1","Mediana","Q3","Máximo");for(int i=0;i<values.size();i++)rows.add(row(labels.get(i),values.get(i)));doc.table(rows);continue;}
            if(!charts)continue;
            var labels=new ArrayList<Object>();var values=new ArrayList<Object>();String kind=rep.startsWith("text-")?rep.substring(5):rep;
            if(rep.startsWith("text-")){for(var o:maps(map(v.get("text_counts")).get("distribution")))if(positive(o.get("count"))){labels.add(o.get("label"));values.add(o.get("count"));}}
            else if(rep.equals("histogram")){var histogram=map(map(v.get("advanced")).get("histogram"));doc.paragraph(histogram.get("method"));for(var b:maps(histogram.get("bins"))){labels.add("["+s(b.get("lower"))+", "+s(b.get("upper"))+(yes(b.get("closed_upper"))?"]":")"));values.add(b.get("count"));}var rows=new ArrayList<List<?>>();rows.add(row("Intervalo","Envíos"));for(int i=0;i<labels.size();i++)rows.add(row(labels.get(i),values.get(i)));doc.table(rows);}
            else if(rep.equals("line")||rep.equals("area")){var time=map(map(v.get("advanced")).get("time"));doc.paragraph(time.get("method"));labels.addAll(list(time.get("months")));values.addAll(list(time.get("counts")));var rows=new ArrayList<List<?>>();rows.add(row("Mes de recepción (America/La_Paz)","Envíos con valor"));for(int i=0;i<labels.size();i++)rows.add(row(labels.get(i),values.get(i)));doc.table(rows);}
            else if(v.get("numeric") instanceof Map<?,?> n){labels.addAll(List.of("Mínimo","Mediana","Máximo"));for(String k:List.of("min","median","max"))values.add(n.get(k));}
            else for(var o:maps(v.get("distribution"))){labels.add(o.get("label"));values.add(o.get("count"));}
            doc.heading(ReportCustomization.label(rep),4);doc.chart(s(v.get("label")),kind,labels,List.of(new WordDocument.Series((rep.equals("polygon")||rep.equals("histogram"))?"Frecuencia (fi)":(rep.equals("line")||rep.equals("area"))?"Envíos con valor":rep.equals("ogive")?"Frecuencia acumulada (Fi)":rep.startsWith("text-")?"Envíos que mencionan el tema":v.get("numeric")!=null?"Valor ("+s(v.get("unit"))+")":"Envíos",values)));
        }
    }
    private static void outliers(WordDocument doc,Map<String,Object> profile){
        doc.heading("Posibles valores atípicos",4);doc.paragraph("Regla de 1,5·RIC; los valores se conservan y no se consideran errores confirmados. La caja conserva bigotes mínimo/máximo.");
        var rows=new ArrayList<List<?>>();rows.add(row("Valor","Frecuencia"));for(var o:maps(profile.get("outliers")))rows.add(row(o.get("value"),o.get("count")));if(rows.size()>1)doc.table(rows);else doc.paragraph("Ningún valor fuera de los límites de 1,5·RIC.");
    }
    private static boolean positive(Object o){return o instanceof Number n&&n.doubleValue()>0;}
    private static void profile(WordDocument doc,Map<String,Object> v){
        if(!(v.get("quality") instanceof Map<?,?>))return;var profile=map(v.get("quality"));if(v.containsKey("univariate")){outliers(doc,profile);return;}doc.heading("Análisis descriptivo y validación",4);doc.paragraph(profile.get("method"));
        var measures=new ArrayList<List<?>>();measures.add(row("Medida","Resultado"));for(var m:maps(profile.get("measures")))measures.add(row(m.get("label"),m.get("value")));doc.table(measures);
        if(!"NUMERIC".equals(profile.get("kind"))){var frequencies=new ArrayList<List<?>>();frequencies.add(row("Opción","fi","Base envíos","hi por envío","% por envío","Base menciones","hi por mención"));for(var f:maps(profile.get("categorical")))frequencies.add(row(f.get("label"),f.get("count"),f.get("base"),f.get("relative"),f.get("percentage"),f.get("mention_base"),f.get("mention_relative")));doc.table(frequencies);return;}
        doc.paragraph("Unidad: "+s(v.get("unit"))+" · Base numérica: "+s(profile.get("n")));doc.paragraph(profile.get("cv_reason"));
        var frequencies=new ArrayList<List<?>>();frequencies.add(row("Valor","fi","hi = fi/n","%","Fi","% acumulado"));for(var f:maps(profile.get("frequencies")))frequencies.add(row(f.get("value"),f.get("count"),f.get("relative"),f.get("percentage"),f.get("cumulative"),f.get("cumulative_percent")));doc.heading("Frecuencias de valores observados",4);doc.table(frequencies);
        var intervals=new ArrayList<List<?>>();intervals.add(row("Inferior incluido","Superior","Superior incluido","Marca de clase","fi","hi","%","Fi","% acumulado"));for(var b:maps(profile.get("intervals")))intervals.add(row(b.get("lower"),b.get("upper"),b.get("closed_upper"),b.get("midpoint"),b.get("count"),b.get("relative"),b.get("percentage"),b.get("cumulative"),b.get("cumulative_percent")));doc.heading("Intervalos de histograma, polígono y ojiva",4);doc.table(intervals);
        doc.paragraph("Porcentajes sobre n; redondeo de presentación a dos decimales. La suma visible de frecuencias relativas puede diferir de 1.");
        var outliers=maps(profile.get("outliers"));if(!outliers.isEmpty()){doc.heading("Valores fuera de 1,5·RIC; se conservan en los cálculos",4);var rows=new ArrayList<List<?>>();rows.add(row("Valor","Frecuencia"));for(var o:outliers)rows.add(row(o.get("value"),o.get("count")));doc.table(rows);}
    }
    private static void cross(WordDocument doc,Map<String,Object> saved,boolean charts)throws IOException{
        var c=map(saved.get("result"));var table=map(c.get("table"));String title=Objects.toString(saved.get("display_title"),VariableNames.of(c.get("row_label"))+" × "+VariableNames.of(c.get("column_label")));
        doc.heading(title,3);for(String line:VariableNames.lines(c.get("row_label"),c.get("column_label")))doc.paragraph(line);if(saved.get("report_comment")!=null)doc.paragraph(saved.get("report_comment"));
        boolean multiple=Boolean.TRUE.equals(c.get("multiple_memberships"));
        doc.paragraph("Total: "+s(c.get("total_submissions"))+(multiple?" · Pertenencias a celdas: ":" · Pares con valor: ")+s(table.get("n"))+" · Excluidos: "+s(c.get("excluded_pairs")));
        if(c.containsKey("unique_submissions"))doc.paragraph("Envíos únicos incluidos: "+s(c.get("unique_submissions"))+" · Fuera de los cortes: "+s(c.get("outside_cut")));
        var detail=bo.edu.umss.mercado.statistics.ChiSquareDetails.describe(table);
        if(Boolean.TRUE.equals(table.get("independence_assumed")))doc.paragraph("Independencia de las observaciones asumida para este ejercicio; no verificada en la recolección.");
        var comparison=bo.edu.umss.mercado.statistics.ChiSquareDetails.comparison(table);
        doc.heading("Resultado de la comparación",4);
        if(Boolean.TRUE.equals(table.get("exploratory")))doc.paragraph("ADVERTENCIA: resultado exploratorio con esperadas menores de 5. La aproximación puede ser poco fiable y producir falsos positivos; no es una conclusión confirmatoria.");
        if(Boolean.TRUE.equals(comparison.get("executed"))){
            doc.table(List.of(row("Medida","Valor"),row("χ² calculado",table.get("chi_square")),row("Grados de libertad",table.get("df")),row("Nivel de significancia (α)",table.get("alpha")),row("χ² crítico (valor de la tabla)",comparison.get("critical"))),false,Boolean.TRUE.equals(table.get("exploratory")));
            doc.paragraph(comparison.get("comparison"));
        }else doc.paragraph("Comparación no disponible: la prueba no se ha ejecutado.");
        doc.paragraph(comparison.get("message"));
        if(charts)curve(doc,table);

        doc.heading("Hipótesis de chi-cuadrado de Pearson",4);doc.paragraph(detail.get("h0"));doc.paragraph(detail.get("h1"));
        var columns=maps(c.get("column_options"));var rows=maps(c.get("row_options"));
        for(String metric:List.of("observed","row_percentages","column_percentages","total_percentages","expected")){
            doc.heading(switch(metric){case "observed"->"Conteos observados";case "row_percentages"->"% sobre total de cada fila";case "column_percentages"->"% sobre total de cada columna";case "total_percentages"->multiple?"% sobre pertenencias a celdas":"% sobre pares con valor";default->"Frecuencias esperadas (diagnóstico)";},4);
            doc.table(matrix(rows,columns,list(table.get(metric))));
        }
        doc.paragraph("Totales de fila: "+s(table.get("row_totals"))+" · Totales de columna: "+s(table.get("column_totals")));
        doc.heading("Aportes por celda y residuos de Pearson",4);
        var diagnostics=new ArrayList<List<?>>();diagnostics.add(row("Fila","Columna","O","E","O − E","(O − E)² / E","Residuo de Pearson"));
        for(var cell:maps(detail.get("cells")))diagnostics.add(row(rows.get(((Number)cell.get("row")).intValue()).get("label"),columns.get(((Number)cell.get("column")).intValue()).get("label"),cell.get("observed"),cell.get("expected"),cell.get("difference"),cell.get("contribution"),cell.get("pearson_residual")));doc.table(diagnostics);
        doc.table(List.of(row("Detalle","Valor"),row("Suma diagnóstica de aportes calculables",detail.get("diagnostic_sum")),row("Celdas calculables",detail.get("calculated_cells")),row("Celdas no calculables",detail.get("uncalculated_cells"))));
        doc.paragraph(detail.get("decision"));
        doc.paragraph("Aplicabilidad: "+s(table.get("status"))+" · Motivo: "+s(table.get("reason"))+" · Alpha: "+s(table.get("alpha")));
        for(String metric:List.of("min_expected","below_five_count","chi_square","df","p","cramers_v","reject_h0"))doc.paragraph(metric+": "+s(table.get(metric)));
        if(table.get("p")==null)doc.paragraph("Prueba no ejecutada; la ausencia de p no significa ausencia de asociación.");
        doc.paragraph(c.get("multiplicity"));doc.paragraph("Estados de pares: "+s(c.get("pair_states")));doc.paragraph("Protocolo: "+s(c.get("protocol"))+" · Huella del cruce: "+s(saved.get("result_hash")));details(doc,ReportExport.crossSpecification(saved.get("spec")));
        if(!charts||!positive(table.get("n")))return;
        for(String rep:graphs(saved,"heat")){
            if(rep.equals("heat")){doc.heading("Mapa de calor: tabla coloreada editable",4);doc.paragraph("Los colores representan magnitudes de los conteos observados; Word utiliza celdas editables en lugar de una imagen.");doc.table(matrix(rows,columns,list(table.get("observed"))),true);continue;}
            var series=new ArrayList<WordDocument.Series>();var observed=list(table.get("observed"));for(int col=0;col<columns.size();col++){var values=new ArrayList<Object>();for(Object r:observed)values.add(list(r).get(col));series.add(new WordDocument.Series(s(columns.get(col).get("label")),values));}doc.heading(ReportCustomization.label(rep),4);doc.chart(title,rep,rows.stream().map(r->r.get("label")).toList(),series);
        }
    }
    private static String two(Object value){return WordDocument.tableValue(value).toString();}
    /** Curva nativa y editable. Las líneas verticales son dos puntos con la misma X. */
    private static void curve(WordDocument doc,Map<String,Object> table)throws IOException{
        var curve=bo.edu.umss.mercado.statistics.ChiSquareDetails.curve(table);if(curve.isEmpty())return;
        double critical=(Double)curve.get("critical"),peak=(Double)curve.get("peak");boolean beyond=yes(curve.get("beyond"));
        var xs=new ArrayList<Object>();var density=new ArrayList<Object>();var rejection=new ArrayList<Object>();var limit=new ArrayList<Object>();var result=new ArrayList<Object>();
        for(Object point:list(curve.get("points"))){double x=((Number)list(point).get(0)).doubleValue();Object y=list(point).get(1);xs.add(x);density.add(y);rejection.add(x>=critical?y:null);limit.add(null);result.add(null);}
        for(double y:new double[]{0,peak}){xs.add(critical);density.add(null);rejection.add(null);limit.add(y);result.add(null);}
        for(double y:new double[]{0,peak}){xs.add(beyond?curve.get("limit"):curve.get("statistic"));density.add(null);rejection.add(null);limit.add(null);result.add(y);}
        doc.heading("Curva de chi-cuadrado",4);
        doc.paragraph("Si el χ² calculado queda a la derecha del crítico, dentro de la zona de rechazo, hay evidencia de relación entre las dos preguntas. Si queda antes, no alcanza para afirmarlo."+(beyond?" Aquí el χ² calculado es mucho mayor que la escala y se dibuja en el borde derecho.":""));
        doc.chart("Curva de chi-cuadrado (gl = "+curve.get("df")+")","curve",xs,List.of(new WordDocument.Series("Curva χ² si no hubiera relación",density,"126F67",false),new WordDocument.Series("Zona de rechazo (α = "+two(curve.get("alpha"))+")",rejection,"F47230",false),
                new WordDocument.Series("χ² crítico = "+two(critical),limit,"BF6A14",true),new WordDocument.Series("χ² calculado = "+two(curve.get("statistic"))+(beyond?" (queda más a la derecha)":""),result,"17324D",false)));
    }
    private static void associations(WordDocument doc,ResultConsultations.Associations found){
        doc.heading("Relaciones más fuertes entre preguntas",3);
        if(found.questions().isEmpty()){doc.paragraph("No se calculan: el conjunto mezcla versiones u orígenes de los envíos, o no tiene preguntas de una sola respuesta.");return;}
        long reliable=found.pairs().stream().filter(ResultConsultations.Association::reliable).count();
        doc.paragraph("Se compararon "+found.questions().size()+" preguntas de una sola respuesta, "+found.pairs().size()+" pares. Pares con datos suficientes (todas las frecuencias esperadas son 5 o más): "+reliable+".");
        if(found.strongest().isEmpty()){doc.paragraph("Ningún par llega a una relación de 0,10.");return;}
        doc.paragraph("La V de Cramér va de 0 (sin relación) a 1 (muy relacionadas). Primero van los pares con datos suficientes y una relación de 0,10 o más; después, los poco fiables. Se asume que las observaciones son independientes, sin haberlo comprobado en la recolección. Al comparar tantos pares, algunos parecen relacionados solo por casualidad; relación no significa causa.");
        var labels=new HashMap<Object,Object>();found.questions().forEach(question->labels.put(question.get("id"),question.get("label")));
        var rows=new ArrayList<List<?>>();rows.add(row("Pregunta","Relacionada con","V de Cramér","Envíos con ambas respuestas","Confianza"));
        for(var pair:found.strongest())rows.add(row(labels.get(pair.row()),labels.get(pair.column()),pair.v(),pair.n(),pair.note()));
        doc.table(rows);
    }
    private static List<List<?>> matrix(List<Map<String,Object>> rows,List<Map<String,Object>> columns,List<?> matrix){var out=new ArrayList<List<?>>();var header=new ArrayList<Object>();header.add("Filas / columnas");columns.forEach(c->header.add(c.get("label")));out.add(header);for(int r=0;r<rows.size();r++){var row=new ArrayList<Object>();row.add(rows.get(r).get("label"));if(r<matrix.size())row.addAll(list(matrix.get(r)));out.add(row);}return out;}
    private static void advanced(WordDocument doc,Map<String,Object> a,boolean charts)throws IOException{
        a=VariableNames.chart(a);doc.heading(a.get("title"),3);for(Object line:list(a.get("question_lines")))doc.paragraph(line);doc.paragraph(a.get("comment"));doc.paragraph(a.get("method"));
        if("scatter".equals(a.get("type"))){doc.paragraph("X: "+s(a.get("x_label"))+" ("+s(a.get("x_unit"))+") · Y: "+s(a.get("y_label"))+" ("+s(a.get("y_unit"))+") · Pares con valor: "+s(a.get("n"))+" · Excluidos: "+s(a.get("excluded")));var rows=new ArrayList<List<?>>();rows.add(row("X","Y","Frecuencia"));var xs=new ArrayList<Object>();var ys=new ArrayList<Object>();for(Object p:list(a.get("points"))){var point=list(p);rows.add(point);xs.add(point.get(0));ys.add(point.get(1));}doc.table(rows);doc.paragraph("Posiciones de pares con valor; las coordenadas repetidas conservan su frecuencia en la tabla. No prueba causalidad ni independencia.");if(charts&&yes(a.get("available")))doc.chart(s(a.get("title")),"scatter",xs,List.of(new WordDocument.Series(s(a.get("y_label")),ys)));}
        else if("radar".equals(a.get("type"))){var rows=new ArrayList<List<?>>();rows.add(row("Criterio","Acuerdo","Base sustantiva","No sabe","Sin respuesta","No aplica","% acuerdo"));var labels=new ArrayList<Object>();var values=new ArrayList<Object>();for(var c:maps(a.get("criteria"))){rows.add(row(c.get("label"),c.get("numerator"),c.get("base"),c.get("no_sabe"),c.get("missing"),c.get("not_applicable"),c.get("percentage")));labels.add(c.get("label"));values.add(c.get("percentage"));}doc.table(rows);doc.paragraph("Acuerdo parcial/total sobre base sustantiva propia de cada criterio. No sabe permanece separado; no se obtiene un índice global ni se rellenan series incompletas.");if(charts&&yes(a.get("available")))doc.chart(s(a.get("title")),"radar",labels,List.of(new WordDocument.Series("% acuerdo sustantivo",values)));}
        else if("tabulation".equals(a.get("type"))){
            doc.paragraph("Envíos totales: "+a.get("total_submissions")+" · Con categorías válidas: "+a.get("eligible_submissions")+" · Excluidos: "+a.get("excluded_submissions")+" · Menciones de combinaciones: "+a.get("assignments"));
            boolean numeric=a.get("numeric")!=null;
            if(numeric)doc.paragraph("Media general: "+s(WordDocument.tableValue(a.get("mean")))+" · Base numérica de envíos únicos: "+a.get("numeric_n")+" · Sin valor numérico: "+a.get("numeric_excluded"));
            var rows=new ArrayList<List<?>>();var header=new ArrayList<Object>();for(var d:maps(a.get("dimensions")))header.add(d.get("label"));header.addAll(row("Frecuencia de envíos","% envíos válidos","% menciones"));if(numeric)header.addAll(row("Base numérica","Sin valor numérico","Media ("+map(a.get("numeric")).get("unit")+")"));rows.add(header);
            var labels=new ArrayList<Object>();var values=new ArrayList<Object>();for(var c:maps(a.get("cells"))){var r=new ArrayList<Object>(list(c.get("labels")));labels.add(String.join(" / ",r.stream().map(Object::toString).toList()));values.add(c.get("frequency"));r.addAll(row(c.get("frequency"),c.get("submission_percentage"),c.get("mention_percentage")));if(numeric)r.addAll(row(c.get("numeric_n"),c.get("numeric_excluded"),c.get("mean")));rows.add(r);}doc.table(rows);
            doc.paragraph("Estados excluidos (pueden coincidir en un mismo envío): "+a.get("exclusions")+" · Estados numéricos: "+a.get("numeric_exclusions"));
            if(charts&&yes(a.get("available"))){
                var groups=MultivariableTabulation.groups(a);
                if(groups.isEmpty())doc.chart(s(a.get("title")),"bar",labels,List.of(new WordDocument.Series("Frecuencia de envíos",values)));
                else{
                    var colored=new ArrayList<WordDocument.Series>();
                    for(int i=0;i<groups.get().names().size();i++)colored.add(new WordDocument.Series(groups.get().names().get(i),groups.get().values().get(i),WordDocument.PALETTE.get(i),false));
                    doc.paragraph("En el gráfico, cada color es una respuesta de «"+groups.get().color()+"» y la altura es la cantidad de envíos.");
                    doc.chart(s(a.get("title")),"grouped",groups.get().labels(),colored);
                }
            }
            if(charts&&yes(a.get("available"))&&numeric)doc.chart(s(a.get("title"))+" · Media ("+map(a.get("numeric")).get("unit")+")","bar",labels,List.of(new WordDocument.Series("Media",maps(a.get("cells")).stream().map(c->c.get("mean")).toList())));
            for(var stratum:maps(a.get("strata"))){var projected=new LinkedHashMap<>(map(stratum.get("result")));projected.put("title","Resultados separados por origen: "+stratum.get("origin"));projected.put("comment","");advanced(doc,projected,false);}
        }
        if(!yes(a.get("available")))doc.paragraph("Sin datos suficientes para dibujar esta serie; se conserva su tabla sin completar valores con ceros.");
    }
    private static void details(WordDocument doc,Map<String,Object> values){var rows=new ArrayList<List<?>>();rows.add(row("Referencia","Valor"));flatten(rows,"",values);doc.table(rows);}
    private static void flatten(List<List<?>> rows,String prefix,Object value){if(value instanceof Map<?,?> m)m.forEach((k,v)->flatten(rows,prefix.isEmpty()?k.toString():prefix+"."+k,v));else if(value instanceof List<?> l){for(int i=0;i<l.size();i++)flatten(rows,prefix+"["+i+"]",l.get(i));}else rows.add(row(prefix,value));}
}
