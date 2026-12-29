package bo.edu.umss.mercado.reporting;

import bo.edu.umss.mercado.statistics.GenericCrossService.Axis;
import java.util.*;
import java.util.stream.IntStream;

final class PersonalizedTabulation {
    private PersonalizedTabulation() {}

    /** Datos y variables listos para tabular, con los cortes ya aplicados. */
    record Prepared(Map<String,Object> source,List<String> questions,boolean sharedMean) {
        Map<String,Object> calculate(){return MultivariableTabulation.calculate(source,questions,sharedMean);}
        Map<String,Object> points(){return MultivariableTabulation.points(source,questions);}
    }

    @SuppressWarnings("unchecked")
    static Prepared prepare(Map<String,Object> source, ReportCustomization.Advanced setting,
                                         Map<String,Object> logical,
                                         java.util.function.BiFunction<String,ReportCrossCuts.Cut,Axis> resolve) {
        var questions=setting.questions();
        if(questions==null||questions.size()<2||questions.size()>4||new HashSet<>(questions).size()!=questions.size())
            throw new IllegalArgumentException("Selecciona de dos a cuatro preguntas distintas.");
        var cuts=setting.cuts()==null?Map.<String,ReportCrossCuts.Cut>of():setting.cuts();
        if(!questions.containsAll(cuts.keySet())||cuts.values().stream().anyMatch(Objects::isNull))
            throw new IllegalArgumentException("Los cortes deben pertenecer a las preguntas seleccionadas.");
        if(setting.mean()!=null&&!questions.contains(setting.mean()))
            throw new IllegalArgumentException("Selecciona una magnitud de la tabulación para el promedio.");
        var dictionary=new ArrayList<>((List<Map<String,Object>>)source.get("dictionary"));
        var rows=((List<List<List<Object>>>)source.get("rows")).stream().map(ArrayList::new).toList();
        var originalRows=(List<Map<String,Object>>)logical.get("matrix");
        var labels=new HashMap<Object,Object>();
        for(Object item:(List<?>)logical.get("dictionary")){
            var field=(Map<?,?>)item;
            labels.put(field.get("question_id"),field.get("label"));
        }
        var meanIds=new ArrayList<String>();
        var dimensions=new ArrayList<String>();
        boolean sharedMean=false;
        for(String id:questions){
            int position=IntStream.range(0,dictionary.size()).filter(i->id.equals(dictionary.get(i).get("id"))).findFirst().orElse(-1);
            var field=position<0?null:dictionary.get(position);
            boolean numeric=field!=null&&Boolean.TRUE.equals(field.get("numeric"));
            var cut=cuts.get(id);
            boolean mean=Objects.equals(id,setting.mean())||numeric&&cut==null;
            if(mean&&!numeric)throw new IllegalArgumentException("El promedio requiere una magnitud numérica disponible.");
            if(cut==null){
                if(field==null)throw new IllegalArgumentException("Configura una fuente y sus cortes para la pregunta.");
                if(mean)meanIds.add(id);else dimensions.add(id);
                continue;
            }
            var axis=resolve.apply(id,cut);
            var axisId=id;
            if(mean){
                if(!Set.of("numeric","original").contains(axis.source()))throw new IllegalArgumentException("El promedio requiere cortes de la fuente numérica.");
                axisId=id+"#eje-promedio";
                meanIds.add(id);
                sharedMean=true;
            }
            dimensions.add(axisId);
            var options=IntStream.range(0,axis.labels().size())
                    .mapToObj(i->Map.of("value",Integer.toString(i),"label",axis.labels().get(i))).toList();
            var axisField=new LinkedHashMap<String,Object>();
            axisField.put("id",axisId);
            axisField.put("label",labels.getOrDefault(id,id));
            axisField.put("options",options);
            axisField.put("multiple",axis.multiple());
            axisField.put("numeric",false);
            axisField.put("source",axis.source());
            axisField.put("source_hash",axis.sourceHash());
            boolean append=position<0||mean;
            if(append)dictionary.add(axisField);else dictionary.set(position,axisField);
            for(int i=0;i<rows.size();i++){
                var membership=axis.assignments().get(i);
                Object state=((Map<?,?>)originalRows.get(i).get("states")).get(id);
                List<Object> cell=membership==null?Arrays.asList("CON_VALOR".equals(state)?"SIN_VALOR_EN_LA_FUENTE":state,List.of()):
                        membership.isEmpty()?List.of("FUERA_DEL_CORTE",List.of()):
                                List.of("CON_VALOR",membership.stream().map(String::valueOf).toList());
                if(append)rows.get(i).add(cell);else rows.get(i).set(position,cell);
            }
        }
        if(meanIds.size()>1)throw new IllegalArgumentException("Selecciona una sola magnitud para el promedio.");
        dimensions.addAll(meanIds);
        var prepared=new LinkedHashMap<>(source);
        prepared.put("dictionary",dictionary);
        prepared.put("rows",rows);
        return new Prepared(prepared,dimensions,sharedMean);
    }

}
