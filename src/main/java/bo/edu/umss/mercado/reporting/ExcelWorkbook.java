package bo.edu.umss.mercado.reporting;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** OOXML workbook with trusted formulas and editable, range-linked native charts. */
final class ExcelWorkbook {
    static final String MAIN="http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    static final String REL="http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private final List<Sheet> sheets=new ArrayList<>();
    record Cell(Object value,String formula,int style) {}
    record Ref(Sheet sheet,int column,int first,int last) {
        String formula(){return quote(sheet.name)+"!$"+ReportExport.column(column)+"$"+first+(first==last?"":":$"+ReportExport.column(column)+"$"+last);}
        List<Object> values(){var out=new ArrayList<>();for(int r=first;r<=last;r++)out.add(sheet.value(r,column));return out;}
    }
    record Series(String name,Ref x,Ref y) {}
    record Chart(String title,String kind,Ref categories,List<Series> series,int row) {}
    static final class Sheet {
        final String name;
        final TreeMap<Integer,TreeMap<Integer,Cell>> rows=new TreeMap<>();
        final List<Chart> charts=new ArrayList<>();
        final List<String> heats=new ArrayList<>();
        final List<String> merges=new ArrayList<>();
        final Map<Integer,Integer> widths=new HashMap<>();
        boolean frozen;
        int lastRow;
        Sheet(String name){this.name=name;}
        void put(int r,int c,Object value){put(r,c,value,value instanceof Number?2:0);}
        void put(int r,int c,Object value,int style){cell(r,c,new Cell(value,null,style));}
        void formula(int r,int c,String formula,Object cached){cell(r,c,new Cell(cached,formula,3));}
        private void cell(int r,int c,Cell cell){if(r<1||r>1_048_576||c<1||c>16384)throw new IllegalArgumentException("El cálculo supera los límites de una hoja Excel.");rows.computeIfAbsent(r,k->new TreeMap<>()).put(c,cell);lastRow=Math.max(lastRow,r);}
        Object value(int r,int c){var cell=rows.getOrDefault(r,new TreeMap<>()).get(c);return cell==null?null:cell.value;}
        void row(int r,Object... values){for(int c=0;c<values.length;c++)put(r,c+1,values[c]);}
        void header(int r,Object... values){for(int c=0;c<values.length;c++)put(r,c+1,values[c],1);}
        Ref ref(int column,int first,int last){return new Ref(this,column,first,last);}
        String at(int row,int col){return quote(name)+"!"+ReportExport.column(col)+row;}
        void chart(String title,String kind,Ref categories,List<Series> series){
            if(categories==null||categories.values().isEmpty()||series.isEmpty())return;
            if(series.stream().flatMap(s->s.y.values().stream()).noneMatch(Number.class::isInstance))return;
            charts.add(new Chart(title,kind,categories,series,2+charts.size()*22));
        }
    }
    Sheet sheet(String name){if(name.length()>31||sheets.stream().anyMatch(s->s.name.equalsIgnoreCase(name)))throw new IllegalArgumentException("Nombre de hoja Excel inválido o repetido.");var sheet=new Sheet(name);sheets.add(sheet);return sheet;}
    static String quote(String name){return "'"+name.replace("'","''")+"'";}
    static String x(Object value){return ReportExport.xml(Objects.toString(value,""));}
    byte[] finish()throws IOException{
        var parts=new LinkedHashMap<String,String>();
        var types=new StringBuilder("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>");
        types.append(type("/xl/workbook.xml","spreadsheetml.sheet.main+xml")).append(type("/xl/styles.xml","spreadsheetml.styles+xml"));
        parts.put("_rels/.rels",rels("<Relationship Id=\"workbook\" Type=\""+REL+"/officeDocument\" Target=\"xl/workbook.xml\"/>"));
        var workbook=new StringBuilder("<workbook xmlns=\""+MAIN+"\" xmlns:r=\""+REL+"\"><bookViews><workbookView/></bookViews><sheets>");
        var links=new StringBuilder();int chartId=0;
        for(int i=0;i<sheets.size();i++){
            Sheet s=sheets.get(i);int id=i+1;
            workbook.append("<sheet name=\"").append(x(s.name)).append("\" sheetId=\"").append(id).append("\" r:id=\"sheet").append(id).append("\"/>");
            links.append("<Relationship Id=\"sheet").append(id).append("\" Type=\"").append(REL).append("/worksheet\" Target=\"worksheets/sheet").append(id).append(".xml\"/>");
            types.append(type("/xl/worksheets/sheet"+id+".xml","spreadsheetml.worksheet+xml"));
            parts.put("xl/worksheets/sheet"+id+".xml",sheetXml(s));
            if(!s.charts.isEmpty()){
                parts.put("xl/worksheets/_rels/sheet"+id+".xml.rels",rels("<Relationship Id=\"drawing\" Type=\""+REL+"/drawing\" Target=\"../drawings/drawing"+id+".xml\"/>"));
                var drawing=new StringBuilder("<xdr:wsDr xmlns:xdr=\"http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing\" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\">");
                var chartLinks=new StringBuilder();int local=0;
                for(Chart chart:s.charts){int number=++chartId;int relationship=++local;
                    parts.put("xl/charts/chart"+number+".xml",chartXml(chart));
                    types.append(type("/xl/charts/chart"+number+".xml","drawingml.chart+xml"));
                    chartLinks.append("<Relationship Id=\"chart").append(relationship).append("\" Type=\"").append(REL).append("/chart\" Target=\"../charts/chart").append(number).append(".xml\"/>");
                    drawing.append(anchor(chart,number,relationship));
                }
                parts.put("xl/drawings/drawing"+id+".xml",drawing.append("</xdr:wsDr>").toString());
                parts.put("xl/drawings/_rels/drawing"+id+".xml.rels",rels(chartLinks.toString()));
                types.append(type("/xl/drawings/drawing"+id+".xml","drawing+xml"));
            }
        }
        links.append("<Relationship Id=\"styles\" Type=\"").append(REL).append("/styles\" Target=\"styles.xml\"/>");
        workbook.append("</sheets><calcPr calcId=\"191029\" calcMode=\"auto\" fullCalcOnLoad=\"1\" forceFullCalc=\"1\"/></workbook>");
        parts.put("xl/workbook.xml",workbook.toString());parts.put("xl/_rels/workbook.xml.rels",rels(links.toString()));
        parts.put("xl/styles.xml",styles());parts.put("[Content_Types].xml",types.append("</Types>").toString());
        var out=new ByteArrayOutputStream();try(var zip=new ZipOutputStream(out,StandardCharsets.UTF_8)){for(var entry:parts.entrySet()){var part=new ZipEntry(entry.getKey());part.setTime(0);zip.putNextEntry(part);zip.write(("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"+entry.getValue()).getBytes(StandardCharsets.UTF_8));zip.closeEntry();}}return out.toByteArray();
    }
    private static String type(String path,String type){return "<Override PartName=\""+path+"\" ContentType=\"application/vnd.openxmlformats-officedocument."+type+"\"/>";}
    private static String rels(String content){return "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"+content+"</Relationships>";}
    private static String sheetXml(Sheet s){
        var out=new StringBuilder("<worksheet xmlns=\""+MAIN+"\" xmlns:r=\""+REL+"\"><sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"4\" topLeftCell=\"A5\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews><sheetFormatPr defaultRowHeight=\"20\"/><cols>");
        for(int c=1;c<=26;c++)out.append("<col min=\"").append(c).append("\" max=\"").append(c).append("\" width=\"").append(s.widths.getOrDefault(c,c==1?54:c<=10?19:12)).append("\" customWidth=\"1\"/>");
        out.append("</cols><sheetData>");
        for(var row:s.rows.entrySet()){
            int height=row.getKey()<=3?42:24;
            for(var item:row.getValue().entrySet())if(item.getValue().value instanceof String str){int width=s.widths.getOrDefault(item.getKey(),item.getKey()==1?54:item.getKey()<=10?19:12);if(s.merges.contains("A"+row.getKey()+":H"+row.getKey()))width=187;height=Math.max(height,Math.min(240,20*((str.length()+Math.max(1,width-3)-1)/Math.max(1,width-3))));}
            out.append("<row r=\"").append(row.getKey()).append("\" ht=\"").append(height).append("\" customHeight=\"1\">");
            for(var item:row.getValue().entrySet()){
                Cell c=item.getValue();Object v=c.value;out.append("<c r=\"").append(ReportExport.column(item.getKey())).append(row.getKey()).append("\" s=\"").append(c.style).append("\"");
                boolean numeric=v instanceof Number&&Double.isFinite(((Number)v).doubleValue());
                if(c.formula!=null){out.append(numeric?">":v instanceof Boolean?" t=\"b\">":" t=\"str\">").append("<f>").append(x(c.formula)).append("</f><v>").append(x(v instanceof Boolean b?b?1:0:v)).append("</v></c>");}
                else if(numeric)out.append("><v>").append(x(v)).append("</v></c>");
                else if(v instanceof Boolean b)out.append(" t=\"b\"><v>").append(b?1:0).append("</v></c>");
                else out.append(" t=\"inlineStr\"><is><t xml:space=\"preserve\">").append(x(v)).append("</t></is></c>");
            }out.append("</row>");
        }
        out.append("</sheetData>");
        if(s.frozen)out.append("<sheetProtection sheet=\"1\" objects=\"1\" scenarios=\"1\"/>");
        if(!s.merges.isEmpty()){out.append("<mergeCells count=\"").append(s.merges.size()).append("\">");for(String merge:s.merges)out.append("<mergeCell ref=\"").append(merge).append("\"/>");out.append("</mergeCells>");}
        int priority=0;for(String heat:s.heats)out.append("<conditionalFormatting sqref=\"").append(heat).append("\"><cfRule type=\"colorScale\" priority=\"").append(++priority).append("\"><colorScale><cfvo type=\"min\"/><cfvo type=\"max\"/><color rgb=\"FFF2F7FB\"/><color rgb=\"FF2473A6\"/></colorScale></cfRule></conditionalFormatting>");
        out.append("<pageMargins left=\"0.3\" right=\"0.3\" top=\"0.5\" bottom=\"0.5\" header=\"0.2\" footer=\"0.2\"/>");
        if(!s.charts.isEmpty())out.append("<drawing r:id=\"drawing\"/>");return out.append("</worksheet>").toString();
    }
    private static String styles(){return "<styleSheet xmlns=\""+MAIN+"\"><numFmts count=\"1\"><numFmt numFmtId=\"164\" formatCode=\"0.0000000000\"/></numFmts><fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><color rgb=\"FFFFFFFF\"/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts><fills count=\"6\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF19344A\"/></patternFill></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFE8F1FD\"/></patternFill></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFE7F4E8\"/></patternFill></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFEEEEEE\"/></patternFill></fill></fills><borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs><cellXfs count=\"5\">"+style(0,0,0)+style(1,2,0)+style(0,3,0)+style(0,4,164)+style(0,5,0)+"</cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>";}
    private static String style(int font,int fill,int number){return "<xf xfId=\"0\" fontId=\""+font+"\" fillId=\""+fill+"\" borderId=\"0\" numFmtId=\""+number+"\" applyAlignment=\"1\" applyFill=\"1\" applyNumberFormat=\"1\"><alignment vertical=\"top\" wrapText=\"1\"/></xf>";}
    private static String anchor(Chart chart,int id,int relationship){return "<xdr:twoCellAnchor><xdr:from><xdr:col>11</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>"+chart.row+"</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from><xdr:to><xdr:col>23</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>"+(chart.row+20)+"</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to><xdr:graphicFrame macro=\"\"><xdr:nvGraphicFramePr><xdr:cNvPr id=\""+id+"\" name=\""+x(chart.title)+"\"/><xdr:cNvGraphicFramePr/></xdr:nvGraphicFramePr><xdr:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/></xdr:xfrm><a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/chart\"><c:chart xmlns:c=\"http://schemas.openxmlformats.org/drawingml/2006/chart\" xmlns:r=\""+REL+"\" r:id=\"chart"+relationship+"\"/></a:graphicData></a:graphic></xdr:graphicFrame><xdr:clientData/></xdr:twoCellAnchor>";}
    private static String chartXml(Chart chart){
        String kind=chart.kind;boolean pie=Set.of("pie","donut").contains(kind),scatter=kind.startsWith("scatter"),radar=kind.equals("radar");
        String tag=pie?kind.equals("pie")?"pieChart":"doughnutChart":scatter?"scatterChart":radar?"radarChart":kind.equals("line")?"lineChart":kind.equals("area")?"areaChart":"barChart";
        var out=new StringBuilder("<c:chartSpace xmlns:c=\"http://schemas.openxmlformats.org/drawingml/2006/chart\" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\"><c:lang val=\"es-BO\"/><c:chart><c:title><c:tx><c:rich><a:bodyPr/><a:lstStyle/><a:p><a:r><a:t>"+x(chart.title)+"</a:t></a:r></a:p></c:rich></c:tx><c:overlay val=\"0\"/></c:title><c:autoTitleDeleted val=\"0\"/><c:plotArea><c:layout/><c:"+tag+">");
        if(tag.equals("barChart"))out.append("<c:barDir val=\"").append(kind.equals("bars")?"bar":"col").append("\"/><c:grouping val=\"").append(kind.equals("stacked")?"stacked":"clustered").append("\"/>");
        if(Set.of("lineChart","areaChart").contains(tag))out.append("<c:grouping val=\"standard\"/>");
        if(scatter)out.append("<c:scatterStyle val=\"").append(kind.equals("scatterLine")?"lineMarker":"marker").append("\"/>");
        if(radar)out.append("<c:radarStyle val=\"marker\"/>");out.append("<c:varyColors val=\"").append(pie?1:0).append("\"/>");
        for(int i=0;i<(pie?1:chart.series.size());i++){Series series=chart.series.get(i);out.append("<c:ser><c:idx val=\"").append(i).append("\"/><c:order val=\"").append(i).append("\"/><c:tx><c:v>").append(x(series.name)).append("</c:v></c:tx>");
            if(scatter)out.append("<c:marker><c:symbol val=\"circle\"/><c:size val=\"4\"/></c:marker>");
            out.append(scatter?"<c:xVal>":"<c:cat>").append(reference(scatter?series.x:chart.categories,scatter)).append(scatter?"</c:xVal><c:yVal>":"</c:cat><c:val>").append(reference(series.y,true)).append(scatter?"</c:yVal>":"</c:val>");
            if(kind.equals("scatterLine"))out.append("<c:smooth val=\"0\"/>");out.append("</c:ser>");
        }
        if(kind.equals("donut"))out.append("<c:holeSize val=\"55\"/>");if(!pie)out.append("<c:axId val=\"10\"/><c:axId val=\"20\"/>");out.append("</c:").append(tag).append('>');
        if(!pie){out.append(axis(10,20,scatter,false,kind.equals("bars")?"l":"b"));out.append(axis(20,10,true,radar,kind.equals("bars")?"b":"l"));}
        return out.append("</c:plotArea><c:legend><c:legendPos val=\"b\"/><c:layout/><c:overlay val=\"0\"/></c:legend><c:plotVisOnly val=\"1\"/><c:dispBlanksAs val=\"gap\"/></c:chart></c:chartSpace>").toString();
    }
    private static String reference(Ref ref,boolean numeric){String tag=numeric?"num":"str";var values=ref.values();var out=new StringBuilder("<c:"+tag+"Ref><c:f>"+x(ref.formula())+"</c:f><c:"+tag+"Cache>");if(numeric)out.append("<c:formatCode>General</c:formatCode>");out.append("<c:ptCount val=\"").append(values.size()).append("\"/>");for(int i=0;i<values.size();i++){Object v=values.get(i);if(v==null||numeric&&!(v instanceof Number))continue;out.append("<c:pt idx=\"").append(i).append("\"><c:v>").append(x(v)).append("</c:v></c:pt>");}return out.append("</c:").append(tag).append("Cache></c:").append(tag).append("Ref>").toString();}
    private static String axis(int id,int other,boolean numeric,boolean radar,String position){String tag=numeric?"valAx":"catAx";return "<c:"+tag+"><c:axId val=\""+id+"\"/><c:scaling><c:orientation val=\"minMax\"/>"+(radar?"<c:max val=\"100\"/><c:min val=\"0\"/>":"")+"</c:scaling><c:delete val=\"0\"/><c:axPos val=\""+position+"\"/><c:numFmt formatCode=\"General\" sourceLinked=\"1\"/><c:tickLblPos val=\"nextTo\"/><c:crossAx val=\""+other+"\"/><c:crosses val=\"autoZero\"/>"+(numeric?"<c:crossBetween val=\"between\"/>":"<c:auto val=\"1\"/><c:lblAlgn val=\"ctr\"/><c:lblOffset val=\"100\"/>")+"</c:"+tag+">";}
}
