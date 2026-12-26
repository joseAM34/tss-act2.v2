package bo.edu.umss.mercado.reporting;

import bo.edu.umss.mercado.survey.VariableNames;
import bo.edu.umss.mercado.data.CanonicalJson;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Exports only verified, frozen aggregate results. Never reads current submissions. */
public final class ReportExport {
    private ReportExport() {}
    @SuppressWarnings("unchecked")
    private static Map<String,Object> map(Object o) { return (Map<String,Object>) o; }
    @SuppressWarnings("unchecked")
    private static List<Map<String,Object>> list(Object o) { return (List<Map<String,Object>>) o; }
    @SuppressWarnings("unchecked")
    static Map<String,Object> crossSpecification(Object spec) {
        if (spec == null) return Map.of();
        Map<String,Object> data = CanonicalJson.read(CanonicalJson.json(spec), Map.class);
        for (String key : List.of("rowAxis", "columnAxis")) {
            if (data.get(key) instanceof Map<?,?> axis) axis.remove("assignments");
        }
        return data;
    }
    public static List<List<Object>> rows(Map<String,Object> report) {
        var rows = new ArrayList<List<Object>>();
        rows.add(List.of("seccion", "variable", "fila", "columna", "medida", "valor", "estado_celda"));
        var content=map(report.get("content")); var analysis=map(content.get("analysis"));
        var result=map(content.getOrDefault("display_result",analysis.get("result"))); var template=map(content.get("template"));
        for (String k:List.of("id","created_at","actor","logical_hash")) add(rows,"referencias","","","",k,report.get(k));
        for (String k:List.of("title","study_id","survey_id","version_id","instrument_version","origin","mode","protocol","scope","submission_count")) add(rows,"referencias","","","",k,result.get(k));
        for (String k:List.of("id","result_hash","source_hash")) add(rows,"analisis","","","",k,analysis.get(k));
        flatten(rows,"contexto","", "", "", "", content.get("context"));
        add(rows,"plantilla","","","","revision",content.get("template_revision_id"));
        add(rows,"plantilla","","","","titulo",template.get("title"));
        add(rows,"plantilla","","","","introduccion",template.get("introduction"));
        for (Object section:(List<?>)template.get("sections")) {
            if (section.equals("DESCRIPTIVOS")) for (var v:list(result.get("variables"))) {
                String q=v.get("label").toString();
                for (var e:v.entrySet()) if (!Set.of("numeric","distribution","advanced","univariate","quality").contains(e.getKey())) add(rows,"descriptivos",q,"","",e.getKey(),e.getValue());
                if(v.get("univariate")!=null)flatten(rows,"descriptivos",q,"","","univariate",v.get("univariate"));
                if(v.get("quality")!=null)flatten(rows,"descriptivos",q,"","","quality",v.get("quality"));
                if(v.get("advanced") instanceof Map<?,?> advanced && v.get("report_graphs") instanceof List<?> graphs){
                    for(String kind:List.of("histogram","box","time"))if(graphs.contains(kind)||kind.equals("time")&&(graphs.contains("line")||graphs.contains("area")))flatten(rows,"descriptivos",q,"","",kind,advanced.get(kind));
                }
                if (v.get("numeric")!=null) flatten(rows,"descriptivos",q,"","","numeric",v.get("numeric"));
                if (v.get("distribution")!=null) for (var option:list(v.get("distribution")))
                    flatten(rows,"descriptivos",q,option.get("label").toString(),"","",option);
            }
            if (section.equals("CRUCES")) for (var cross:list(content.getOrDefault("display_crosses",content.get("crosses")))) {
                var c=map(cross.get("result")); String q=Objects.toString(cross.get("display_title"),VariableNames.of(c.get("row_label"))+" × "+VariableNames.of(c.get("column_label")));
                add(rows,"cruce",q,"","","pregunta_filas",c.get("row_label"));add(rows,"cruce",q,"","","pregunta_columnas",c.get("column_label"));
                if(cross.get("report_comment")!=null)add(rows,"cruce",q,"","","comentario",cross.get("report_comment"));
                for (String k:List.of("id","result_hash","source_hash","spec_hash")) add(rows,"cruce",q,"","",k,cross.get(k));
                flatten(rows,"cruce",q,"","","especificacion",crossSpecification(cross.get("spec")));
                for (String k:List.of("protocol","row_question","column_question","scope","total_submissions","excluded_pairs","multiplicity","pair_states")) flatten(rows,"cruce",q,"","",k,c.get(k));
                for (String k:List.of("row_source","column_source","unique_submissions","outside_cut","multiple_memberships")) {
                    if (c.containsKey(k)) flatten(rows,"cruce",q,"","",k,c.get(k));
                }
                var table=map(c.get("table")); var rowOptions=list(c.get("row_options")); var colOptions=list(c.get("column_options"));
                var detail=bo.edu.umss.mercado.statistics.ChiSquareDetails.describe(table);
                for(String key:List.of("protocol","h0","h1","expected_formula","contribution_formula","residual_formula","notes","decision","diagnostic_sum","calculated_cells","uncalculated_cells","test_executed"))add(rows,"detalle_chi_cuadrado",q,"","",key,detail.get(key));
                for(var cell:list(detail.get("cells")))for(String key:List.of("observed","expected","difference","contribution","pearson_residual"))add(rows,"detalle_chi_cuadrado",q,rowOptions.get(((Number)cell.get("row")).intValue()).get("label").toString(),colOptions.get(((Number)cell.get("column")).intValue()).get("label").toString(),key,cell.get(key));
                Set<String> matrices=Set.of("observed","expected","row_percentages","column_percentages","total_percentages");
                for (var e:table.entrySet()) {
                    if (matrices.contains(e.getKey())) {
                        var matrix=(List<?>)e.getValue();
                        for(int r=0;r<rowOptions.size();r++) for(int col=0;col<colOptions.size();col++)
                            add(rows,"cruce",q,rowOptions.get(r).get("label").toString(),colOptions.get(col).get("label").toString(),e.getKey(),((List<?>)matrix.get(r)).get(col));
                    } else if (e.getKey().equals("row_totals") || e.getKey().equals("column_totals")) {
                        boolean byRow=e.getKey().equals("row_totals"); var options=byRow?rowOptions:colOptions;
                        for(int i=0;i<options.size();i++) add(rows,"cruce",q,byRow?options.get(i).get("label").toString():"",byRow?"":options.get(i).get("label").toString(),e.getKey(),((List<?>)e.getValue()).get(i));
                    } else flatten(rows,"cruce",q,"","",e.getKey(),e.getValue());
                }
            }
            if (section.equals("COMENTARIOS")) add(rows,"comentarios","","","","texto_administrativo",content.get("comment"));
        }
        if(content.get("advanced_charts") instanceof List<?> advanced)for(Object item:advanced){var chart=map(item);flatten(rows,"graficos_avanzados",chart.get("title").toString(),"","","",chart);}
        return rows;
    }
    private static void flatten(List<List<Object>> rows,String section,String variable,String row,String column,String key,Object value) {
        if (value instanceof Map<?,?> m) m.forEach((k,v)->flatten(rows,section,variable,row,column,key.isEmpty()?k.toString():key+"."+k,v));
        else if (value instanceof List<?> l) { for(int i=0;i<l.size();i++) flatten(rows,section,variable,row,column,key+"["+i+"]",l.get(i)); }
        else add(rows,section,variable,row,column,key,value);
    }
    private static void add(List<List<Object>> rows,String section,String variable,String row,String column,String key,Object value) {
        rows.add(List.of(section,variable,row,column,key,value==null?"":value,value==null?"SIN_VALOR":"CON_VALOR"));
    }
    public static byte[] csv(List<List<Object>> rows) {
        var out=new StringBuilder("\uFEFF");
        for(var row:rows) {
            for(int i=0;i<row.size();i++) {
                if(i>0) out.append(','); Object value=row.get(i); String s=value.toString();
                // Spreadsheet formula injection protection applies to text, not numeric negatives.
                if (!(value instanceof Number) && s.stripLeading().matches("(?s)^[=+@\\-\\t\\r\\n].*")) s="'"+s;
                out.append('"').append(s.replace("\"","\"\"")).append('"');
            }
            out.append("\r\n");
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }
    public static byte[] xlsx(List<List<Object>> rows) throws IOException {
        var bytes=new ByteArrayOutputStream();
        try(var zip=new ZipOutputStream(bytes,StandardCharsets.UTF_8)) {
            part(zip,"[Content_Types].xml","<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/></Types>");
            part(zip,"_rels/.rels","<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");
            part(zip,"xl/workbook.xml","<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets><sheet name=\"Resultados\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
            part(zip,"xl/_rels/workbook.xml.rels","<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/><Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>");
            part(zip,"xl/styles.xml","<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><fonts count=\"1\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts><fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills><borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf/></cellStyleXfs><cellXfs count=\"1\"><xf xfId=\"0\" applyAlignment=\"1\"><alignment vertical=\"top\" wrapText=\"1\"/></xf></cellXfs></styleSheet>");
            var sheet=new StringBuilder("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><cols>");
            int columns=rows.stream().mapToInt(List::size).max().orElse(1);
            for(int c=1;c<=columns;c++)sheet.append("<col min=\"").append(c).append("\" max=\"").append(c).append("\" width=\"28\" customWidth=\"1\"/>");
            sheet.append("</cols><sheetData>");
            int n=0;
            for(var row:rows) {
                sheet.append("<row r=\"").append(++n).append("\">"); int col=0;
                for(Object value:row) {
                    col++;if(value==null)continue; // celda vacía: un texto vacío se dibujaría como cero en los gráficos
                    sheet.append("<c r=\"").append(column(col)).append(n).append("\"");
                    if(value instanceof Number) sheet.append("><v>").append(value).append("</v></c>");
                    else sheet.append(" t=\"inlineStr\"><is><t xml:space=\"preserve\">").append(xml(value.toString())).append("</t></is></c>");
                }
                sheet.append("</row>");
            }
            part(zip,"xl/worksheets/sheet1.xml",sheet.append("</sheetData></worksheet>").toString());
        }
        return bytes.toByteArray();
    }
    static String column(int index) {
        var name=new StringBuilder();
        while(index>0){index--;name.append((char)('A'+index%26));index/=26;}
        return name.reverse().toString();
    }
    static String xml(String text) {
        var safe=new StringBuilder();
        text.codePoints().filter(c->c==9||c==10||c==13||c>=32&&c<=0xD7FF||c>=0xE000&&c<=0xFFFD||c>=0x10000&&c<=0x10FFFF).forEach(safe::appendCodePoint);
        return safe.toString().replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");
    }
    private static void part(ZipOutputStream zip,String name,String xml) throws IOException {
        var entry=new ZipEntry(name); entry.setTime(0); zip.putNextEntry(entry);
        zip.write(("<?xml version=\"1.0\" encoding=\"UTF-8\"?>"+xml).getBytes(StandardCharsets.UTF_8)); zip.closeEntry();
    }
}
