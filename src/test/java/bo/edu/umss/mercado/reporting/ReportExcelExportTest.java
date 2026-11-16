package bo.edu.umss.mercado.reporting;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.statistics.StatisticalMath;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.assertj.core.api.Assertions.*;

class ReportExcelExportTest {
    static {
        org.apache.poi.ss.formula.WorkbookEvaluator.registerFunction("CHIDIST",new org.apache.poi.ss.formula.functions.Fixed2ArgFunction(){public org.apache.poi.ss.formula.eval.ValueEval evaluate(int r,int c,org.apache.poi.ss.formula.eval.ValueEval a,org.apache.poi.ss.formula.eval.ValueEval b){try{double x=argument(a,r,c),df=argument(b,r,c);return new org.apache.poi.ss.formula.eval.NumberEval(org.apache.commons.math3.special.Gamma.regularizedGammaQ(df/2,x/2));}catch(Exception e){return org.apache.poi.ss.formula.eval.ErrorEval.NUM_ERROR;}}});
        org.apache.poi.ss.formula.WorkbookEvaluator.registerFunction("CHIINV",new org.apache.poi.ss.formula.functions.Fixed2ArgFunction(){public org.apache.poi.ss.formula.eval.ValueEval evaluate(int r,int c,org.apache.poi.ss.formula.eval.ValueEval a,org.apache.poi.ss.formula.eval.ValueEval b){try{return new org.apache.poi.ss.formula.eval.NumberEval(new org.apache.commons.math3.distribution.ChiSquaredDistribution(argument(b,r,c)).inverseCumulativeProbability(1-argument(a,r,c)));}catch(Exception e){return org.apache.poi.ss.formula.eval.ErrorEval.NUM_ERROR;}}});
    }
    static double argument(org.apache.poi.ss.formula.eval.ValueEval value,int r,int c)throws Exception{return org.apache.poi.ss.formula.eval.OperandResolver.coerceValueToDouble(org.apache.poi.ss.formula.eval.OperandResolver.getSingleValue(value,r,c));}
    static Map<String,Object> recalculate(byte[] bytes)throws Exception {
        try(var book=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new ByteArrayInputStream(bytes))){
            var schemaErrors=new ArrayList<org.apache.xmlbeans.XmlError>();var schemaOptions=new org.apache.xmlbeans.XmlOptions().setErrorListener(schemaErrors);
            assertThat(book.getCTWorkbook().validate(schemaOptions)).as("Esquema libro "+schemaErrors).isTrue();
            assertThat(book.getStylesSource().getCTStylesheet().validate(schemaOptions)).as("Esquema estilos "+schemaErrors).isTrue();
            var evaluator=book.getCreationHelper().createFormulaEvaluator();
            int formulas=0,charts=0;
            for(var sheet:book)for(var row:sheet)for(var cell:row)if(cell.getCellType()==org.apache.poi.ss.usermodel.CellType.FORMULA){
                formulas++;
                var value=evaluator.evaluate(cell);
                assertThat(value.getCellType()).as(sheet.getSheetName()+"!"+cell.getAddress()+" "+cell.getCellFormula()).isNotEqualTo(org.apache.poi.ss.usermodel.CellType.ERROR);
            }
            var audit=book.getSheet("Comprobacion");
            for(var row:audit)if(row.getRowNum()>0){
                String context="Comprobación "+row.getRowNum()+" "+row.getCell(0);
                assertThat(evaluator.evaluate(row.getCell(5)).getStringValue()).as(context).isIn("COINCIDE","SIN_BASE");
                var reference=row.getCell(1);var calculated=evaluator.evaluate(row.getCell(2));
                if(reference.getCellType()==org.apache.poi.ss.usermodel.CellType.STRING&&reference.getStringCellValue().isEmpty()){
                    assertThat(calculated.getCellType()).as(context+" conserva ausencia").isEqualTo(org.apache.poi.ss.usermodel.CellType.STRING);
                    assertThat(calculated.getStringValue()).as(context).isEmpty();
                }
            }
            for(var sheet:book){var drawing=((org.apache.poi.xssf.usermodel.XSSFSheet)sheet).getDrawingPatriarch();if(drawing!=null)for(var chart:drawing.getCharts()){charts++;var errors=new ArrayList<org.apache.xmlbeans.XmlError>();assertThat(chart.getCTChart().validate(new org.apache.xmlbeans.XmlOptions().setErrorListener(errors))).as("Esquema gráfico "+errors).isTrue();}}
            return m("motor","Apache POI 5.5.1; CHIDIST/CHIINV verificados con Apache Commons Math 3", "hojas",book.getNumberOfSheets(),"formulas_recalculadas",formulas,"graficos_nativos",charts,"comprobaciones",audit.getLastRowNum(),"discrepancias",0,"errores_formula",0,"verificacion_microsoft_excel","PENDIENTE: Office local sin activar");
        }
    }
    static Map<String,Object> m(Object... pairs){var out=new LinkedHashMap<String,Object>();for(int i=0;i<pairs.length;i+=2)out.put(pairs[i].toString(),pairs[i+1]);return out;}
    static Map<String,Object> option(String label,int count,int base,int mentions){return m("label",label,"count",count,"respondent_base",base,"respondent_percent",base==0?null:100d*count/base,"mention_base",mentions,"mention_percent",mentions==0?null:100d*count/mentions);}
    static Map<String,Object> variable(String label,String type,int answered,int missing,int na,List<Map<String,Object>> distribution,List<String> graphs){return m("question_id",label,"label",label,"type",type,"original_type",type,"total",answered+missing+na,"answered",answered,"missing",missing,"not_applicable",na,"applicable_base",answered+missing,"response_percent",answered+missing==0?null:100d*answered/(answered+missing),"mentions",distribution.stream().mapToInt(o->((Number)o.get("count")).intValue()).sum(),"distribution",distribution,"report_graphs",graphs);}
    static Map<String,Object> report(List<Map<String,Object>> variables,List<Map<String,Object>> crosses,List<Map<String,Object>> advanced){return m("id","synthetic-excel","created_at","2026-11-16T00:00:00Z","logical_hash","synthetic-hash","actor","test-admin","content",m("template",m("title","Ejercicios de prueba","charts",true,"sections",List.of("CONTEXTO","DESCRIPTIVOS","CRUCES")),"context",m("timezone","America/La_Paz","cutoff_utc","2026-11-16T00:00:00Z"),"analysis",m("id","synthetic-analysis","source_hash","frozen-source","result_hash","frozen-results","result",m("title","Fuente sintética","origin","NO_DECLARADO","submission_count",5,"variables",variables)),"crosses",crosses,"advanced_charts",advanced));}
    static Map<String,byte[]> unzip(byte[] bytes)throws Exception{var out=new LinkedHashMap<String,byte[]>();try(var zip=new ZipInputStream(new ByteArrayInputStream(bytes))){for(ZipEntry entry;(entry=zip.getNextEntry())!=null;)out.put(entry.getName(),zip.readAllBytes());}return out;}
    static String xml(Map<String,byte[]> entries,String name){return new String(entries.get(name),StandardCharsets.UTF_8);}
    static void validXml(Map<String,byte[]> entries)throws Exception{var f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);for(byte[] value:entries.values())f.newDocumentBuilder().parse(new ByteArrayInputStream(value));var out=new ByteArrayOutputStream();try(var zip=new ZipOutputStream(out)){for(var e:entries.entrySet()){zip.putNextEntry(new ZipEntry(e.getKey()));zip.write(e.getValue());zip.closeEntry();}}recalculate(out.toByteArray());}
    static Map<String,Object> cross(long[][] observed,boolean independent,boolean exploratory){var table=StatisticalMath.contingency(observed,independent,false,.05,exploratory);var rows=new ArrayList<Map<String,Object>>();var cols=new ArrayList<Map<String,Object>>();for(int i=0;i<observed.length;i++)rows.add(m("label","Fila "+i));for(int i=0;i<observed[0].length;i++)cols.add(m("label","Columna "+i));return m("result",m("row_label","Variable A","column_label","Variable B","row_options",rows,"column_options",cols,"table",table,"total_submissions",table.get("n")),"report_graphs",List.of("heat","grouped","stacked"));}

    @Test void nativeChartsUseWorksheetRangesAndTrustedFormulasWhileSourceStringsStayLiteral()throws Exception{
        var v=variable("Categoría < & >","radio",5,1,1,List.of(option("=HYPERLINK(\"https://example.invalid\")",2,5,5),option("No sabe",3,5,5)),List.of("columns","bars","pie","donut"));
        var bytes=ReportExcelExport.xlsx(report(List.of(v),List.of(),List.of()));var entries=unzip(bytes);validXml(entries);
        assertThat(entries.keySet()).noneMatch(k->k.contains("externalLinks")||k.endsWith(".png")||k.contains("vbaProject"));
        assertThat(xml(entries,"xl/workbook.xml")).contains("Comprobacion","Ejercicios","Datos_congelados","fullCalcOnLoad=\"1\"");
        String chart=xml(entries,"xl/charts/chart1.xml");assertThat(chart).contains("'Q001'!$A$16:$A$17","'Q001'!$B$16:$B$17","barChart").doesNotContain("externalData");
        String sheet=xml(entries,"xl/worksheets/sheet6.xml");assertThat(sheet).contains("<f>SUM($B$16:$B$17)</f>","t=\"inlineStr\"").doesNotContain("<f>HYPERLINK(");
        assertThat(xml(entries,"xl/charts/chart3.xml")).contains("pieChart");assertThat(xml(entries,"xl/charts/chart4.xml")).contains("doughnutChart");
        Files.createDirectories(Path.of(".codex-tmp/excel-export"));Files.write(Path.of(".codex-tmp/excel-export/frequencies.xlsx"),bytes);
    }
    @Test void multipleSelectionKeepsUniqueSubmissionsAndMentionDenominatorsSeparate()throws Exception{
        var v=variable("Múltiple","checkbox",3,0,0,List.of(option("A",3,3,5),option("B",2,3,5)),List.of("pie","columns"));
        var entries=unzip(ReportExcelExport.xlsx(report(List.of(v),List.of(),List.of())));validXml(entries);
        String s=xml(entries,"xl/worksheets/sheet6.xml");assertThat(s).contains("<c r=\"C7\" s=\"3\"><f>B7</f><v>3</v>","<c r=\"C12\" s=\"3\"><f>SUM($B$16:$B$17)</f><v>5.0</v>","<f>$C$7</f>","<f>$C$12</f>");
    }
    @Test void editingAnInputRecalculatesResultsAndFlagsTheDifferenceFromTheFrozenReport()throws Exception{
        byte[] bytes=ReportExcelExport.xlsx(report(List.of(variable("Ejercicio","radio",5,0,0,List.of(option("A",2,5,5),option("B",3,5,5)),List.of("columns"))),List.of(),List.of()));
        try(var book=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new ByteArrayInputStream(bytes))){
            var input=book.getSheet("Q001").getRow(15).getCell(1);input.setCellValue(3);
            var evaluator=book.getCreationHelper().createFormulaEvaluator();
            assertThat(evaluator.evaluate(book.getSheet("Q001").getRow(15).getCell(4)).getNumberValue()).isEqualTo(50d);
            assertThat(evaluator.evaluate(book.getSheet("Guia").getRow(19).getCell(1)).getStringValue()).isEqualTo("REVISAR");
        }
    }
    @Test void numericExercisesCoverWeightedQuantilesVarianceBinsAndNativeXYBox()throws Exception{
        var values=List.of(0d,6d,6d,12d,24d);var u=UnivariateSummary.calculate(values,"meses");
        var v=variable("Duración","number",5,0,0,List.of(),List.of("histogram","polygon","ogive","box"));v.put("univariate",u);v.put("mentions",0);v.put("unit","meses");
        var entries=unzip(ReportExcelExport.xlsx(report(List.of(v),List.of(),List.of())));validXml(entries);
        String s=xml(entries,"xl/worksheets/sheet6.xml");assertThat(s).contains("SUMPRODUCT(","MATCH(","SUMIFS(","SQRT(","MODA","Fi anterior");
        assertThat(entries.keySet().stream().filter(k->k.matches("xl/charts/chart[0-9]+.xml"))).hasSize(4);
        assertThat(xml(entries,"xl/charts/chart4.xml")).contains("scatterChart","Caja Q1–Q3","<c:xVal>","<c:yVal>");
        Files.createDirectories(Path.of(".codex-tmp/excel-export"));Files.write(Path.of(".codex-tmp/excel-export/numeric.xlsx"),ReportExcelExport.xlsx(report(List.of(v),List.of(),List.of())));
    }
    @Test void emptySingletonRepeatedAndNegativeNumericInputsKeepBackendSemantics()throws Exception{
        for(var values:List.of(List.<Double>of(),List.of(0d),List.of(6d,6d,6d),List.of(-3d,0d,2d,9d))){
            var v=variable("Casos límite","number",values.size(),1,1,List.of(),List.of("histogram","box"));v.put("univariate",UnivariateSummary.calculate(values,"meses"));
            validXml(unzip(ReportExcelExport.xlsx(report(List.of(v),List.of(),List.of()))));
        }
    }
    @Test void inferenceIsNeverEnabledByExportAndExpectedZerosAreKept()throws Exception{
        var suspended=cross(new long[][]{{2,1,0},{0,1,1},{0,0,0}},false,false);
        var entries=unzip(ReportExcelExport.xlsx(report(List.of(),List.of(suspended),List.of())));validXml(entries);
        String s=xml(entries,"xl/worksheets/sheet6.xml");assertThat(s).contains("INDEPENDENCIA_NO_DOCUMENTADA","conditionalFormatting","Aporte (O−E)²/E").doesNotContain("CHIDIST(","CHIINV(");
        var allowed=cross(new long[][]{{20,10},{10,20}},true,false);
        var exploratory=cross(new long[][]{{2,1},{1,2}},true,true);
        byte[] file=ReportExcelExport.xlsx(report(List.of(),List.of(allowed,exploratory,suspended,cross(new long[][]{{0,0},{0,0}},false,false)),List.of()));
        entries=unzip(file);validXml(entries);assertThat(xml(entries,"xl/worksheets/sheet6.xml")).contains("CHIDIST(","CHIINV(");
        Files.createDirectories(Path.of(".codex-tmp/excel-export"));Files.write(Path.of(".codex-tmp/excel-export/crosses.xlsx"),file);
    }
    @Test void radarAndTabulationUseFrozenBasesWithoutInventingSumsOrMissingAxes()throws Exception{
        var criteria=List.of(m("label","A","numerator",3,"base",4,"no_sabe",1,"missing",0,"not_applicable",0,"percentage",75d),m("label","B","numerator",0,"base",4,"no_sabe",1,"missing",0,"not_applicable",0,"percentage",0d));
        var radar=m("type","radar","title","Panel sintético","criteria",criteria,"available",true);
        var tab=m("type","tabulation","title","Selecciones","eligible_submissions",2,"assignments",3,"multiple",true,"cells",List.of(m("labels",List.of("A","X"),"frequency",2,"submission_percentage",100d,"mention_percentage",200d/3,"numeric_n",0,"numeric_excluded",0),m("labels",List.of("B","X"),"frequency",1,"submission_percentage",50d,"mention_percentage",100d/3,"numeric_n",0,"numeric_excluded",0)),"available",true);
        byte[] bytes=ReportExcelExport.xlsx(report(List.of(),List.of(),List.of(radar,tab)));var entries=unzip(bytes);validXml(entries);
        assertThat(xml(entries,"xl/charts/chart1.xml")).contains("radarChart","<c:max val=\"100\"/>");
        assertThat(xml(entries,"xl/worksheets/sheet7.xml")).contains("medias de grupos","$B$3","$D$3");
        Files.createDirectories(Path.of(".codex-tmp/excel-export"));Files.write(Path.of(".codex-tmp/excel-export/advanced.xlsx"),bytes);
    }
    @Test void displaySelectionAndRawTextPermissionsArePreserved()throws Exception{
        var raw=variable("EXCLUIDA","radio",1,0,0,List.of(option("X",1,1,1)),List.of());
        var safe=variable("Incluida","text",1,0,0,List.of(),List.of());safe.put("mentions",0);safe.put("text_content",List.of("NO_EXPORTAR_ORIGINAL"));safe.put("report_text_content",false);safe.put("text_counts",m("distribution",List.of(m("label","NO_EXPORTAR_TEMA","count",5))));
        var report=report(List.of(raw),List.of(),List.of());map(report.get("content")).put("display_result",m("variables",List.of(safe),"origin","NO_DECLARADO"));
        var entries=unzip(ReportExcelExport.xlsx(report));String all=String.join("\n",entries.values().stream().map(v->new String(v,StandardCharsets.UTF_8)).toList());
        assertThat(all).doesNotContain("EXCLUIDA","NO_EXPORTAR_ORIGINAL","NO_EXPORTAR_TEMA");
    }
    @SuppressWarnings("unchecked") static Map<String,Object> map(Object o){return (Map<String,Object>)o;}
    @Test @EnabledIfSystemProperty(named="excel.privateExamples",matches="true")
    void generatesPrivateWorkbooksFromPreviouslyVerifiedSnapshots()throws Exception{
        Path root=Path.of("data/private/manual-con-archivos/descargas");
        for(String name:List.of("titulados","empleadores")){
            var report=CanonicalJson.read(Files.readString(root.resolve(name+".json")),Map.class);
            assertThat(CanonicalJson.hash(report.get("content"))).isEqualTo(report.get("logical_hash"));
            byte[] bytes=ReportExcelExport.xlsx(report);validXml(unzip(bytes));Files.write(root.resolve(name+"-formulas.xlsx"),bytes);Files.writeString(root.resolve(name+"-verificacion-formulas.json"),CanonicalJson.json(recalculate(bytes)));
        }
        var synthetic=CanonicalJson.read(Files.readString(Path.of("docs/manual-usuario/descargas/reporte-demostracion.json")),Map.class);
        Files.createDirectories(Path.of(".codex-tmp/excel-export"));Files.write(Path.of(".codex-tmp/excel-export/full-demo.xlsx"),ReportExcelExport.xlsx(synthetic));
    }
}

