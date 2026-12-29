package bo.edu.umss.mercado.reporting;

import bo.edu.umss.mercado.statistics.TextFieldPolicy;
import java.util.*;
import java.util.stream.IntStream;

/** Descriptive membership counts; never treats checkbox mentions as independent observations. */
public final class MultivariableTabulation {
    @SuppressWarnings("unchecked")
    static Map<String,Object> withMargins(Map<String,Object> result){
        var enriched=new LinkedHashMap<>(result);
        var layers=(List<Map<String,Object>>)result.get("layers");
        enriched.put("layers",layers.stream().map(layer->{
            var matrix=(List<Map<String,Object>>)layer.get("matrix");
            int columns=matrix.isEmpty()?0:((List<?>)matrix.getFirst().get("counts")).size();
            long[] columnTotals=new long[columns];
            var rowTotals=new ArrayList<Long>();
            for(var row:matrix){
                var counts=(List<Number>)row.get("counts");
                long rowTotal=0;
                for(int column=0;column<columns;column++){
                    long count=counts.get(column).longValue();
                    rowTotal+=count;
                    columnTotals[column]+=count;
                }
                rowTotals.add(rowTotal);
            }
            var withTotals=new LinkedHashMap<>(layer);
            withTotals.put("row_totals",rowTotals);
            withTotals.put("column_totals",Arrays.stream(columnTotals).boxed().toList());
            withTotals.put("total",Arrays.stream(columnTotals).sum());
            return withTotals;
        }).toList());
        var strata=(List<Map<String,Object>>)result.get("strata");
        enriched.put("strata",strata.stream().map(stratum->map("origin",stratum.get("origin"),
                "result",withMargins((Map<String,Object>)stratum.get("result")))).toList());
        return enriched;
    }
    @SuppressWarnings("unchecked")
    public static List<Map<String,Object>> displayedCells(Map<String,Object> result,boolean nonzero,boolean group){
        var cells=((List<Map<String,Object>>)result.get("cells")).stream()
                .filter(cell->!nonzero||((Number)cell.get("frequency")).longValue()!=0).toList();
        int dimensions=((List<?>)result.get("dimensions")).size();
        int[][] spans=new int[cells.size()][dimensions];
        int[] anchors=new int[dimensions];
        List<?> previous=List.of();
        for(int row=0;row<cells.size();row++){
            var codes=(List<?>)cells.get(row).get("codes");
            boolean samePrefix=group&&row>0;
            for(int axis=0;axis<dimensions;axis++){
                samePrefix=samePrefix&&Objects.equals(previous.get(axis),codes.get(axis));
                if(samePrefix)spans[anchors[axis]][axis]++;
                else{
                    anchors[axis]=row;
                    spans[row][axis]=1;
                }
            }
            previous=codes;
        }
        var display=new ArrayList<Map<String,Object>>();
        for(int row=0;row<cells.size();row++){
            var cell=new LinkedHashMap<>(cells.get(row));
            cell.put("spans",Arrays.stream(spans[row]).boxed().toList());
            display.add(cell);
        }
        return display;
    }
    /** Barras con un color por grupo: cada etiqueta es una combinación de las demás dimensiones. */
    record Groups(String color,List<String> labels,List<String> names,List<List<Object>> values) {}
    /** Mismo criterio que el gráfico web: el color son las columnas o, si pasan de ocho categorías, otra dimensión que quepa. */
    @SuppressWarnings("unchecked")
    static Optional<Groups> groups(Map<String,Object> result){
        var dimensions=(List<Map<String,Object>>)result.get("dimensions");
        if(dimensions.size()<2)return Optional.empty();
        var axis=java.util.stream.IntStream.of(1,0,2,3).filter(i->i<dimensions.size()&&((List<?>)dimensions.get(i).get("options")).size()<=8).findFirst();
        if(axis.isEmpty())return Optional.empty();
        int color=axis.getAsInt();
        var options=(List<Map<String,Object>>)dimensions.get(color).get("options");
        var codes=options.stream().map(option->Objects.toString(option.get("value"))).toList();
        var labels=new LinkedHashMap<List<Object>,String>();var counts=new HashMap<List<Object>,Object>();
        for(var cell:(List<Map<String,Object>>)result.get("cells")){
            var key=new ArrayList<Object>((List<?>)cell.get("codes"));var names=new ArrayList<Object>((List<?>)cell.get("labels"));
            Object group=key.remove(color);names.remove(color);
            labels.putIfAbsent(key,String.join(" / ",names.stream().map(Object::toString).toList()));
            counts.put(List.of(key,group.toString()),cell.get("frequency"));
        }
        var values=codes.stream().map(code->labels.keySet().stream().map(key->counts.get(List.of(key,code))).toList()).toList();
        return Optional.of(new Groups(Objects.toString(dimensions.get(color).get("label")),List.copyOf(labels.values()),
                options.stream().map(option->Objects.toString(option.get("label"))).toList(),values));
    }
    private MultivariableTabulation() {}
    public static final String PROTOCOL="TABULACION_MULTIVARIABLE_V1";
    public static final String METHOD="Cada envío cuenta una vez por combinación distinta. % envíos usa los envíos con todas las categorías válidas; puede sumar más de 100% con selección múltiple. % menciones usa el total de pertenencias a combinaciones. La media general usa envíos únicos con valor numérico válido, no medias de grupos. No sabe conserva su categoría. Sin inferencia ni chi-cuadrado multivariable.";
    private static Map<String,Object> map(Object... pairs){var m=new LinkedHashMap<String,Object>();for(int i=0;i<pairs.length;i+=2)m.put((String)pairs[i],pairs[i+1]);return m;}
    @SuppressWarnings("unchecked")
    public static Map<String,Object> source(Map<String,Object> logical){
        var fields=((List<Map<String,Object>>)logical.get("dictionary")).stream().filter(q->!TextFieldPolicy.sensitive(Objects.toString(q.getOrDefault("original_type",q.get("type")),""),Objects.toString(q.get("label"),"")))
            .filter(q->"MAGNITUD_ENTERA".equals(q.get("treatment"))||"NOMINAL".equals(q.get("treatment"))&&Set.of("radio","select","checkbox").contains(q.get("type")))
            .map(q->map("id",q.get("question_id"),"label",q.get("label"),"numeric","MAGNITUD_ENTERA".equals(q.get("treatment")),"multiple","checkbox".equals(q.get("type")),"unit",q.get("unit"),"options",q.getOrDefault("options",List.of()))).toList();
        var rows=new ArrayList<Object>();
        for(var row:(List<Map<String,Object>>)logical.get("matrix")){
            var states=(Map<String,Object>)row.get("states");var values=(Map<String,Object>)row.get("values");var cells=new ArrayList<Object>();
            for(var f:fields){String id=(String)f.get("id");Object state=states.get(id),value="CON_VALOR".equals(state)?values.get(id):null;
                // Decimal strings keep SHA-256 identical across Java (1.0) and JSON.stringify (1).
                if(Boolean.TRUE.equals(f.get("numeric")))value=value instanceof Number n&&Double.isFinite(n.doubleValue())?n.toString():null;
                cells.add(Arrays.asList(state,value));}rows.add(cells);
        }
        return map("protocol",PROTOCOL,"numeric_encoding","DECIMAL_STRING_V1","dictionary",fields,"rows",rows,"origins",((List<Map<String,Object>>)logical.get("matrix")).stream().map(r->Objects.toString(r.get("origin"),"NO_REGISTRADO")).toList(),"totals",bo.edu.umss.mercado.wrangling.GenericPreparationService.TOTAL_RULES.equals(logical.get("rules_version")),"context",map("origin",logical.get("origin"),"mode",logical.get("mode"),"instrument_version",logical.get("instrument_version")));
    }
    @SuppressWarnings("unchecked")
    public static Map<String,Object> calculate(Map<String,Object> source,List<String> ids){
        return calculate(source,ids,false);
    }
    @SuppressWarnings("unchecked")
    static Map<String,Object> calculate(Map<String,Object> source,List<String> ids,boolean sharedMean){
        if(!PROTOCOL.equals(source.get("protocol")))throw new IllegalArgumentException("Protocolo de tabulación desconocido.");
        if(ids==null||ids.size()<2||ids.size()>(sharedMean?5:4)||new HashSet<>(ids).size()!=ids.size())throw new IllegalArgumentException("Selecciona de dos a cuatro variables distintas en total.");
        var dictionary=(List<Map<String,Object>>)source.get("dictionary");var fields=new ArrayList<Map<String,Object>>();var positions=new ArrayList<Integer>();
        int numeric=-1;long combinations=1;
        for(String id:ids){int position=-1;for(int j=0;j<dictionary.size();j++)if(id.equals(dictionary.get(j).get("id")))position=j;
            if(position<0)throw new IllegalArgumentException("Variable no disponible para tabulación.");
            var f=dictionary.get(position);if(Boolean.TRUE.equals(f.get("numeric"))){if(numeric>=0)throw new IllegalArgumentException("Solo se admite una magnitud numérica.");numeric=fields.size();}
            else {int count=((List<?>)f.get("options")).size();if(count==0||count>2500||combinations>2500/count)throw new IllegalArgumentException("La tabulación admite hasta 2500 combinaciones teóricas.");combinations*=count;}
            fields.add(f);positions.add(position);
        }
        if(numeric>=0&&numeric!=fields.size()-1)throw new IllegalArgumentException("La magnitud numérica debe ir al final.");
        int categorical=fields.size()-(numeric>=0?1:0);if(categorical<1)throw new IllegalArgumentException("Selecciona al menos una variable categórica.");
        var categories=fields.subList(0,categorical);var allowedValues=new ArrayList<Set<String>>();for(var f:categories){var allowed=new HashSet<String>();for(var o:(List<Map<String,Object>>)f.get("options"))allowed.add(Objects.toString(o.get("value")));allowedValues.add(allowed);}var cells=new ArrayList<Map<String,Object>>();expand(categories,0,new ArrayList<>(),new ArrayList<>(),cells);
        var lookup=new HashMap<List<String>,Map<String,Object>>();for(var c:cells)lookup.put((List<String>)c.get("codes"),c);
        int eligible=0,assignments=0,numericN=0;double numericSum=0;var exclusions=new LinkedHashMap<String,Integer>();var numericExclusions=new LinkedHashMap<String,Integer>();
        var rows=(List<List<List<Object>>>)source.get("rows");
        for(var row:rows){var selections=new ArrayList<List<String>>();boolean valid=true;
            for(int i=0;i<categorical;i++){var cell=row.get(positions.get(i));String state=Objects.toString(cell.get(0),Boolean.TRUE.equals(source.get("totals"))?"NO_RECOLECTADA_EN_VERSION":"ESTADO_NO_REGISTRADO");var allowed=allowedValues.get(i);
                Object raw=cell.get(1);var selected=new LinkedHashSet<String>();if("CON_VALOR".equals(state)){for(Object v:raw instanceof List<?> l?l:raw==null?List.of():List.of(raw)){String code=v.toString();if(!allowed.contains(code))throw new IllegalArgumentException("Categoría ajena al diccionario congelado.");selected.add(code);}}
                if(selected.isEmpty()){valid=false;String reason=fields.get(i).get("id")+":"+("CON_VALOR".equals(state)?"SIN_VALOR_VALIDO":state);exclusions.merge(reason,1,Integer::sum);}selections.add(new ArrayList<>(selected));
            }
            if(!valid)continue;eligible++;Double number=null;
            if(numeric>=0){var c=row.get(positions.get(numeric));number="CON_VALOR".equals(c.get(0))?number(c.get(1),source):null;if(number!=null){numericSum+=number;numericN++;}else numericExclusions.merge(Objects.toString(c.get(0),Boolean.TRUE.equals(source.get("totals"))?"NO_RECOLECTADA_EN_VERSION":"ESTADO_NO_REGISTRADO").equals("CON_VALOR")?"SIN_VALOR_NUMERICO_VALIDO":Objects.toString(c.get(0),Boolean.TRUE.equals(source.get("totals"))?"NO_RECOLECTADA_EN_VERSION":"ESTADO_NO_REGISTRADO"),1,Integer::sum);}
            var keys=new ArrayList<List<String>>();product(selections,0,new ArrayList<>(),keys);
            for(var key:keys){var c=lookup.get(key);c.put("frequency",(int)c.get("frequency")+1);assignments++;if(number!=null){c.put("numeric_n",(int)c.get("numeric_n")+1);c.put("sum",(double)c.get("sum")+number);}}
        }
        for(var c:cells){int frequency=(int)c.get("frequency"),n=(int)c.get("numeric_n");double sum=(double)c.remove("sum");c.put("submission_percentage",eligible==0?null:frequency*100.0/eligible);c.put("mention_percentage",assignments==0?null:frequency*100.0/assignments);c.put("numeric_excluded",numeric>=0?frequency-n:0);c.put("mean",n==0?null:sum/n);}
        var layers=new ArrayList<Map<String,Object>>();
        if(categorical>=2){var grouped=new LinkedHashMap<List<String>,List<Map<String,Object>>>();for(var c:cells){var codes=(List<String>)c.get("codes");grouped.computeIfAbsent(codes.subList(2,codes.size()),k->new ArrayList<>()).add(c);}
            for(var entry:grouped.entrySet()){var matrix=new ArrayList<Map<String,Object>>();for(var option:(List<Map<String,Object>>)categories.getFirst().get("options")){String code=option.get("value").toString();matrix.add(map("label",option.get("label"),"counts",entry.getValue().stream().filter(c->((List<?>)c.get("codes")).getFirst().equals(code)).map(c->c.get("frequency")).toList()));}
                var labels=new ArrayList<String>();for(int i=0;i<entry.getKey().size();i++)labels.add(categories.get(i+2).get("label")+": "+((List<?>)entry.getValue().getFirst().get("labels")).get(i+2));layers.add(map("label",String.join(" · ",labels),"matrix",matrix));}
        }
        var strata=new ArrayList<Map<String,Object>>();
        if(Boolean.TRUE.equals(source.get("totals"))&&source.get("origins") instanceof List<?> origins){
            for(var origin:new LinkedHashSet<>(origins)){var subset=new LinkedHashMap<>(source);var selected=new ArrayList<Object>();for(int i=0;i<rows.size();i++)if(Objects.equals(origin,origins.get(i)))selected.add(rows.get(i));subset.put("rows",selected);subset.remove("origins");strata.add(map("origin",origin,"result",calculate(subset,ids,sharedMean)));}
        }
        return map("type","tabulation","protocol",PROTOCOL,"strata",strata,"totals",Boolean.TRUE.equals(source.get("totals")),"context",source.getOrDefault("context",Map.of()),"dimensions",categories,"numeric",numeric<0?null:fields.get(numeric),"cells",cells,"layers",layers,"theoretical_combinations",combinations,"total_submissions",rows.size(),"eligible_submissions",eligible,"excluded_submissions",rows.size()-eligible,"assignments",assignments,"multiple",categories.stream().anyMatch(f->Boolean.TRUE.equals(f.get("multiple"))),"exclusions",exclusions,"numeric_exclusions",numericExclusions,"numeric_n",numericN,"numeric_excluded",numeric>=0?eligible-numericN:0,"mean",numericN==0?null:numericSum/numericN,"available",eligible>0,"method",METHOD);
    }
    @SuppressWarnings("unchecked") private static void expand(List<Map<String,Object>> fields,int i,List<String> codes,List<String> labels,List<Map<String,Object>> out){if(i==fields.size()){out.add(map("codes",List.copyOf(codes),"labels",List.copyOf(labels),"frequency",0,"numeric_n",0,"sum",0.0));return;}for(var option:(List<Map<String,Object>>)fields.get(i).get("options")){codes.add(option.get("value").toString());labels.add(option.get("label").toString());expand(fields,i+1,codes,labels,out);codes.removeLast();labels.removeLast();}}
    /**
     * Un punto por envío para la dispersión de una o dos categorías y una magnitud. Los envíos iguales van juntos con su
     * cantidad y ordenados por categoría y valor: sin identificadores ni orden de recepción. No forma parte del resultado
     * de {@link #calculate}, así que no cambia su huella ni lo que se guarda en los reportes.
     */
    @SuppressWarnings("unchecked")
    static Map<String,Object> points(Map<String,Object> source,List<String> ids){
        var dictionary=(List<Map<String,Object>>)source.get("dictionary");
        var positions=ids.stream().map(id->IntStream.range(0,dictionary.size()).filter(i->id.equals(dictionary.get(i).get("id"))).findFirst().orElseThrow()).toList();
        int categorical=ids.size()-1,numeric=positions.getLast();
        if(categorical<1||categorical>2||!Boolean.TRUE.equals(dictionary.get(numeric).get("numeric")))return Map.of();
        var options=positions.subList(0,categorical).stream().map(p->((List<Map<String,Object>>)dictionary.get(p).get("options")).stream().map(o->o.get("value").toString()).toList()).toList();
        var counts=new TreeMap<List<Integer>,TreeMap<Double,Integer>>(Comparator.<List<Integer>>comparingInt(List::getFirst).thenComparingInt(List::getLast));
        var sums=options.stream().map(o->new double[o.size()]).toList();var bases=options.stream().map(o->new int[o.size()]).toList();
        for(var row:(List<List<List<Object>>>)source.get("rows")){
            var selected=IntStream.range(0,categorical).mapToObj(i->selected(row.get(positions.get(i)),options.get(i))).toList();
            var magnitude=row.get(numeric);Double value="CON_VALOR".equals(magnitude.getFirst())?number(magnitude.get(1),source):null;
            if(value==null||selected.stream().anyMatch(List::isEmpty))continue;
            for(int i=0;i<categorical;i++)for(int option:selected.get(i)){sums.get(i)[option]+=value;bases.get(i)[option]++;}
            for(int first:selected.getFirst())for(int last:categorical==1?List.of(first):selected.getLast())
                counts.computeIfAbsent(categorical==1?List.of(first):List.of(first,last),k->new TreeMap<>()).merge(value,1,Integer::sum);
        }
        var points=new ArrayList<Map<String,Object>>();
        counts.forEach((codes,values)->values.forEach((value,n)->points.add(map("codes",codes,"value",value,"n",n))));
        var means=IntStream.range(0,categorical).mapToObj(i->IntStream.range(0,options.get(i).size())
            .mapToObj(o->map("n",bases.get(i)[o],"mean",bases.get(i)[o]==0?null:sums.get(i)[o]/bases.get(i)[o])).toList()).toList();
        return map("points",points,"means",means);
    }
    static List<Integer> selected(List<Object> cell,List<String> options){
        if(!"CON_VALOR".equals(cell.getFirst())||cell.get(1)==null)return List.of();
        return (cell.get(1) instanceof List<?> many?many:List.of(cell.get(1))).stream().map(v->options.indexOf(v.toString())).distinct().toList();
    }
    private static void product(List<List<String>> fields,int i,List<String> codes,List<List<String>> out){if(i==fields.size()){out.add(List.copyOf(codes));return;}for(String code:fields.get(i)){codes.add(code);product(fields,i+1,codes,out);codes.removeLast();}}
    static Double number(Object value,Map<String,Object> source){
        double n;if(value instanceof Number number)n=number.doubleValue();
        else if("DECIMAL_STRING_V1".equals(source.get("numeric_encoding"))&&value instanceof String text&&text.matches("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?")){try{n=Double.parseDouble(text);}catch(NumberFormatException e){return null;}}
        else return null;return Double.isFinite(n)?n:null;
    }
}
