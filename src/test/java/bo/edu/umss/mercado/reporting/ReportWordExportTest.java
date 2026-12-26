package bo.edu.umss.mercado.reporting;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class ReportWordExportTest {
    @Test void categoryTablesUseDocumentTermsAndOnlyMultipleChoicesShowSelectionBases()throws Exception{
        for(String type:List.of("radio","checkbox")){
            var variable=m("label","Pregunta ficticia","type",type,"numeric",null,"distribution",List.of(m("label","Opción","count",13,"respondent_base",123,"respondent_percent",10.57,"mention_base",234,"mention_percent",5.56)));
            var content=m("template",m("title","Prueba","sections",List.of("DESCRIPTIVOS"),"charts",false),"analysis",m("result",m("variables",List.of(variable))));
            var parts=unzip(ReportWordExport.docx(m("content",content)));parseAll(parts);String document=xml(parts,"word/document.xml");
            assertThat(document).contains("Frecuencia absoluta (fi)","Frecuencia relativa (hi)","Base de cálculo (n)","0.1057","10.57").doesNotContain("Base menciones");
            if(type.equals("checkbox"))assertThat(document).contains("Total de selecciones (m)","0.0556");else assertThat(document).doesNotContain("Total de selecciones (m)","0.0556");
        }
    }
    @Test void wideTablesUseLandscapeSectionsAndReturnToPortraitWithoutRotatingText()throws Exception{
        var doc=new WordDocument();doc.heading("Inicio vertical",1);
        doc.table(List.of(List.of("A","B","C","D","E"),List.of(1,2,3,4,5)));
        doc.table(List.of(List.of("A","B","C","D","E","F"),List.of(1,2,3,4,5,6)));
        doc.paragraph("De nuevo vertical");
        var parts=unzip(doc.finish());parseAll(parts);String document=xml(parts,"word/document.xml");
        assertThat(document).contains("w:w=\"16838\" w:h=\"11906\" w:orient=\"landscape\"");
        assertThat(document).contains("<w:tblW w:w=\"14292\"").contains("<w:tblW w:w=\"9360\"");
        assertThat(document.split("<w:sectPr>",-1)).hasSize(4);
        assertThat(document.substring(document.lastIndexOf("<w:sectPr>"))).contains("w:orient=\"portrait\"");
        assertThat(document).doesNotContain("<w:textDirection");
    }
    @Test void finalWideTableKeepsItsSectionWithoutAddingAnEmptyPortraitSection()throws Exception{
        var doc=new WordDocument();doc.table(List.of(List.of("A","B","C","D","E","F")));
        String document=xml(unzip(doc.finish()),"word/document.xml");
        assertThat(document.split("<w:sectPr>",-1)).hasSize(2);
        assertThat(document.substring(document.lastIndexOf("<w:sectPr>"))).contains("w:orient=\"landscape\"");
    }
    static Map<String,Object> m(Object... pairs){var out=new LinkedHashMap<String,Object>();for(int i=0;i<pairs.length;i+=2)out.put(pairs[i].toString(),pairs[i+1]);return out;}
    static Map<String,byte[]> unzip(byte[] bytes)throws IOException{var out=new LinkedHashMap<String,byte[]>();try(var zip=new ZipInputStream(new ByteArrayInputStream(bytes))){for(ZipEntry e;(e=zip.getNextEntry())!=null;)out.put(e.getName(),zip.readAllBytes());}return out;}
    static String xml(Map<String,byte[]> parts,String name){return new String(parts.get(name),StandardCharsets.UTF_8);}
    static void parseAll(Map<String,byte[]> parts)throws Exception{var factory=DocumentBuilderFactory.newInstance();factory.setNamespaceAware(true);factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);for(var p:parts.entrySet()){if(p.getKey().endsWith(".xml")||p.getKey().endsWith(".rels"))factory.newDocumentBuilder().parse(new ByteArrayInputStream(p.getValue()));if(p.getKey().endsWith(".xlsx"))parseAll(unzip(p.getValue()));}}
    @Test void nativeChartsHaveEditableWorkbooksAndNoImages()throws Exception{
        var doc=new WordDocument();doc.heading("Prueba sintética < & >",1);doc.table(List.of(List.of("Respuesta"),List.of("Texto <script>\nsegunda línea")));
        var series=List.of(new WordDocument.Series("Envíos",Arrays.asList(3,null,5)));
        for(String kind:List.of("columns","bars","pie","donut","line","area","histogram","grouped","stacked","radar"))doc.chart("Gráfico "+kind,kind,List.of("A","B","C"),series);
        doc.chart("Dispersión","scatter",List.of(1,2,3),series);
        // More than 26 series must still yield valid spreadsheet cell references.
        var many=new ArrayList<WordDocument.Series>();for(int i=0;i<30;i++)many.add(new WordDocument.Series("Serie "+i,List.of(i)));doc.chart("Muchas series","grouped",List.of("A"),many);
        byte[] bytes=doc.finish();var parts=unzip(bytes);parseAll(parts);
        assertThat(parts.keySet()).noneMatch(k->k.contains("media/")||k.endsWith(".png"));
        assertThat(xml(parts,"word/document.xml")).contains("<w:tbl>","&lt;script&gt;","<w:br/>","<c:chart r:id=\"chart1\"");
        assertThat(xml(parts,"word/charts/chart4.xml")).contains("doughnutChart","holeSize");
        assertThat(xml(parts,"word/charts/chart1.xml")).contains("'Resultados'!$B$1","'Resultados'!$B$2:$B$4");
        String cache=xml(parts,"word/charts/chart5.xml").split("<c:numCache>")[1].split("</c:numCache>")[0];
        assertThat(cache).contains("<c:ptCount val=\"3\"/>").doesNotContain("<c:pt idx=\"1\">");
        assertThat(xml(parts,"word/charts/chart11.xml")).contains("<c:xVal>","<c:yVal>","scatterChart");
        assertThat(xml(parts,"word/charts/chart12.xml")).contains("$AE$2");
        var workbook=unzip(parts.get("word/embeddings/chart12.xlsx"));assertThat(xml(workbook,"xl/worksheets/sheet1.xml")).contains("r=\"AE2\"");
        Files.createDirectories(Path.of(".codex-tmp/word-export"));Files.write(Path.of(".codex-tmp/word-export/native-charts.docx"),bytes);
    }
    @Test void executedCrossIncludesItsCurveAndTheReportListsTheStrongestRelations()throws Exception{
        var options=List.of(m("label","Sí"),m("label","No"));
        var table=bo.edu.umss.mercado.statistics.StatisticalMath.contingency(new long[][]{{20,10},{10,20}},true,false,.05);
        var cross=m("result",m("row_label","Fila","column_label","Columna","row_options",options,"column_options",options,"table",table),"report_graphs",List.of("grouped"));
        var content=m("template",m("title","Curva","charts",true,"sections",List.of("CRUCES")),"analysis",m("result",m()),"crosses",List.of(cross));
        var reliable=new ResultConsultations.Association("a","b",.61,117,true,"Datos suficientes");var few=new ResultConsultations.Association("b","c",.9,8,false,"Poco fiable: pocos datos");
        var none=new ResultConsultations.Association("a","c",.02,117,true,"Datos suficientes");
        assertThat(ResultConsultations.strongest(List.of(reliable,none,few))).containsExactly(reliable,few);
        var found=new ResultConsultations.Associations(List.of(Map.of("id","a","label","Primer empleo"),Map.of("id","b","label","Cantidad de empleos"),Map.of("id","c","label","Otra")),List.of(reliable,none,few),List.of(reliable,few));
        byte[] bytes=ReportWordExport.docx(m("content",content),found);var parts=unzip(bytes);parseAll(parts);String document=xml(parts,"word/document.xml"),chart=xml(parts,"word/charts/chart1.xml");
        assertThat(document).contains("Curva de chi-cuadrado","Relaciones más fuertes entre preguntas","Primer empleo","0.61","3 pares. Pares con datos suficientes (todas las frecuencias esperadas son 5 o más): 2.","Poco fiable: pocos datos");
        assertThat(chart).contains("scatterChart","Zona de rechazo (α = 0.05)","χ² crítico = 3.84","χ² calculado = 6.67","<c:symbol val=\"none\"/>","<a:prstDash val=\"dash\"/>");
        assertThat(xml(unzip(parts.get("word/embeddings/chart1.xlsx")),"xl/worksheets/sheet1.xml")).doesNotContain("<t xml:space=\"preserve\"></t>");
        assertThat(xml(unzip(ReportWordExport.docx(m("content",content))),"word/document.xml")).doesNotContain("Relaciones más fuertes");
        assertThat(xml(unzip(ReportWordExport.docx(m("content",content),new ResultConsultations.Associations(List.of(),List.of(),List.of()))),"word/document.xml")).contains("No se calculan: el conjunto mezcla");
        content.put("template",m("title","Sin gráficos","charts",false,"sections",List.of("CRUCES")));
        assertThat(xml(unzip(ReportWordExport.docx(m("content",content),found)),"word/document.xml")).doesNotContain("Curva de chi-cuadrado").contains("Relaciones más fuertes");
        Files.createDirectories(Path.of(".codex-tmp/word-export"));Files.write(Path.of(".codex-tmp/word-export/curve.docx"),bytes);
    }
    @Test void tabulationBarsUseOneColorPerGroupWithTheSameCountsAsTheTable()throws Exception{
        var yes=m("value","S","label","Sí");var no=m("value","N","label","No");var a=m("value","1","label","Alta");var b=m("value","2","label","Baja");
        var cells=List.of(m("codes",List.of("1","S"),"labels",List.of("Alta","Sí"),"frequency",7),m("codes",List.of("1","N"),"labels",List.of("Alta","No"),"frequency",0),
                m("codes",List.of("2","S"),"labels",List.of("Baja","Sí"),"frequency",3),m("codes",List.of("2","N"),"labels",List.of("Baja","No"),"frequency",5));
        var tabulation=m("type","tabulation","title","Tabla de prueba","available",true,"dimensions",List.of(m("label","Nivel","options",List.of(a,b)),m("label","Trabaja","options",List.of(yes,no))),"cells",cells);
        var groups=MultivariableTabulation.groups(tabulation).orElseThrow();
        assertThat(groups).isEqualTo(new MultivariableTabulation.Groups("Trabaja",List.of("Alta","Baja"),List.of("Sí","No"),List.of(List.of(7,3),List.of(0,5))));
        var content=m("template",m("title","Barras","charts",true,"sections",List.of("DESCRIPTIVOS")),"analysis",m("result",m()),"advanced_charts",List.of(tabulation));
        var parts=unzip(ReportWordExport.docx(m("content",content)));parseAll(parts);
        assertThat(xml(parts,"word/document.xml")).contains("cada color es una respuesta de «Trabaja»");
        assertThat(xml(parts,"word/charts/chart1.xml")).contains("clustered","257DE0","F47230").doesNotContain("00B894");
        var nine=java.util.stream.IntStream.range(0,9).mapToObj(i->m("value",""+i,"label","Opción "+i)).toList();
        assertThat(MultivariableTabulation.groups(m("dimensions",List.of(m("label","A","options",nine),m("label","B","options",nine)),"cells",List.of()))).isEmpty();
        assertThat(MultivariableTabulation.groups(m("dimensions",List.of(m("label","A","options",List.of(a,b))),"cells",List.of()))).isEmpty();
    }
    @Test void respectsFrozenSelectionsAndKeepsCompoundTextCountsAndDiagnostics()throws Exception{
        var option=m("label","A & B","count",2,"respondent_base",3,"respondent_percent",66.67,"mention_base",2,"mention_percent",100);
        var text=m("label","Opinión","total",3,"answered",3,"missing",0,"not_applicable",0,"applicable_base",3,"response_percent",100,"distribution",List.of(option),"report_graphs",List.of("text-bars","text-pie","text-donut"),"report_text_content",true,"text_content",List.of("IA <y> inteligencia artificial"),"text_counts",m("base",3,"dictionary_scope","PRIVATE","dictionary_revision",7,"distribution",List.of(m("label","inteligencia artificial","count",2,"base",3))));
        var unselected=m("label","No exportar originales","distribution",List.of(option),"text_content",List.of("SECRETO_NO_SELECCIONADO"),"text_counts",m("distribution",List.of(m("label","TEMA_NO_SELECCIONADO","count",5))),"report_graphs",List.of());
        var raw=m("variables",List.of(m("label","PREGUNTA_EXCLUIDA")),"submission_count",999);
        var shown=m("variables",List.of(text,unselected),"submission_count",3,"origin","NO_DECLARADO");
        var cross=m("result",m("row_label","Fila","column_label","Columna","row_options",List.of(m("label","R")),"column_options",List.of(m("label","C")),"table",m("n",2,"observed",List.of(List.of(2)),"row_percentages",List.of(List.of(100)),"column_percentages",List.of(List.of(100)),"total_percentages",List.of(List.of(100)),"expected",List.of(List.of(2)),"status","NO_APLICABLE","reason","Datos insuficientes")),"report_graphs",List.of("heat","grouped"));
        var content=m("template",m("title","Reporte de prueba","introduction","Prueba","charts",true,"sections",List.of("CONTEXTO","DESCRIPTIVOS","CRUCES","COMENTARIOS")),"analysis",m("result",raw),"display_result",shown,"context",m("cutoff_utc","2026-10-19T08:00:00Z"),"crosses",List.of(cross),"comment","Comentario conservado");
        var bytes=ReportWordExport.docx(m("id","ficticio","content",content));var parts=unzip(bytes);parseAll(parts);String document=xml(parts,"word/document.xml");
        assertThat(document).contains("IA &lt;y&gt; inteligencia artificial","Revisión: 7","2026-10-19T08:00:00Z","Mapa de calor: tabla coloreada editable","Prueba no ejecutada","Comentario conservado").doesNotContain("SECRETO_NO_SELECCIONADO","TEMA_NO_SELECCIONADO","PREGUNTA_EXCLUIDA");
        assertThat(xml(parts,"word/charts/chart1.xml")).contains("inteligencia artificial","<c:v>2</c:v>");
        Files.createDirectories(Path.of(".codex-tmp/word-export"));Files.write(Path.of(".codex-tmp/word-export/report-synthetic.docx"),bytes);
    }
}
