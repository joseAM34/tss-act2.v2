package bo.edu.umss.mercado.reporting;

import bo.edu.umss.mercado.statistics.ChiSquareDetails;
import bo.edu.umss.mercado.statistics.ShuffleContrast;
import bo.edu.umss.mercado.statistics.ShuffleContrast.Dimension;
import java.util.*;
import java.util.stream.IntStream;
import org.apache.commons.statistics.distribution.ChiSquaredDistribution;

/**
 * Letras X, Y, Z, W de una tabulación y, para Relacionamiento, la relación entre sus preguntas: observadas y esperadas por capa, χ² y barajado.
 * Va aparte del resultado de {@link MultivariableTabulation#calculate}: no cambia su huella ni lo que se guarda en los reportes.
 */
final class TabulationRelation {
    private static final List<String> LETTERS=List.of("X","Y","Z","W");
    private static final List<String> ROLES=List.of("filas","columnas","capas","un cubo por opción");
    private TabulationRelation() {}

    @SuppressWarnings("unchecked")
    private static List<Map<String,Object>> dictionary(PersonalizedTabulation.Prepared prepared){return (List<Map<String,Object>>)prepared.source().get("dictionary");}
    private static List<Integer> positions(PersonalizedTabulation.Prepared prepared){
        var dictionary=dictionary(prepared);
        return prepared.questions().stream().map(id->IntStream.range(0,dictionary.size()).filter(i->id.equals(dictionary.get(i).get("id"))).findFirst().orElseThrow()).toList();
    }
    /** Orden de las letras: primero las categorías (filas, columnas, capas y cubos) y al final la magnitud del promedio. */
    static List<Map<String,Object>> letters(PersonalizedTabulation.Prepared prepared){
        var fields=positions(prepared).stream().map(dictionary(prepared)::get).toList();var ids=prepared.questions();
        int categorical=ids.size()-(Boolean.TRUE.equals(fields.getLast().get("numeric"))?1:0);
        // Si el promedio es de una pregunta que ya forma grupos, es la misma variable y conserva su letra.
        int shared=prepared.sharedMean()?ids.indexOf(ids.getLast()+"#eje-promedio"):-1;
        return IntStream.range(0,shared<0?ids.size():categorical).mapToObj(i->map("letter",LETTERS.get(i),"label",fields.get(i).get("label"),
            "role",i>=categorical?"promedio":ROLES.get(i)+(i==shared?" y promedio":""))).toList();
    }
    /** Entre categorías compara el cubo; con una magnitud, solo si esta cambia de un grupo a otro. */
    @SuppressWarnings("unchecked")
    static Map<String,Object> of(PersonalizedTabulation.Prepared prepared,boolean oneStratum){
        var letters=letters(prepared);
        if(!oneStratum)return map("letters",letters,"available",false,"reason","Este corte mezcla versiones u orígenes de los envíos. Elige una sola versión y un solo origen para comparar estas preguntas. Sus tablas y gráficos se pueden ver en Tabulaciones.");
        var source=prepared.source();var dictionary=dictionary(prepared);var positions=positions(prepared);
        boolean numeric=Boolean.TRUE.equals(dictionary.get(positions.getLast()).get("numeric"));
        int categorical=positions.size()-(numeric?1:0);
        var fields=positions.subList(0,categorical).stream().map(dictionary::get).toList();
        var options=fields.stream().map(field->((List<Map<String,Object>>)field.get("options")).stream().map(o->o.get("value").toString()).toList()).toList();
        var selections=new ArrayList<List<List<Integer>>>();for(int i=0;i<categorical;i++)selections.add(new ArrayList<>());
        var grouped=new ArrayList<List<List<Integer>>>();var values=new ArrayList<Double>();
        for(var row:(List<List<List<Object>>>)source.get("rows")){
            var selected=IntStream.range(0,categorical).mapToObj(i->MultivariableTabulation.selected(row.get(positions.get(i)),options.get(i))).toList();
            if(selected.stream().anyMatch(List::isEmpty))continue;
            for(int i=0;i<categorical;i++)selections.get(i).add(selected.get(i));
            if(!numeric)continue;
            var magnitude=row.get(positions.getLast());
            Double value="CON_VALOR".equals(magnitude.getFirst())?MultivariableTabulation.number(magnitude.get(1),source):null;
            if(value==null)continue;
            var keys=new ArrayList<List<Integer>>(List.of(List.of()));
            for(var chosen:selected){var next=new ArrayList<List<Integer>>();for(var key:keys)for(int option:chosen){var longer=new ArrayList<>(key);longer.add(option);next.add(longer);}keys=next;}
            grouped.add(keys);
            values.add(value);
        }
        var result=map("letters",letters,"available",true);
        if(!numeric)result.put("cube",cube(fields,selections));
        else{
            // Numeradas por sus opciones y no por orden de llegada, para que el resultado no dependa de cómo se guardaron los envíos.
            var combinations=grouped.stream().flatMap(List::stream).distinct()
                .sorted((a,b)->Arrays.compare(a.toArray(Integer[]::new),b.toArray(Integer[]::new))).toList();
            result.put("magnitude",ShuffleContrast.magnitude(new Dimension(combinations.size(),
                grouped.stream().map(keys->keys.stream().map(combinations::indexOf).toList()).toList()),values,ShuffleContrast.SHUFFLES));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private static Map<String,Object> cube(List<Map<String,Object>> fields,List<List<List<Integer>>> selections){
        boolean multiple=fields.stream().anyMatch(field->Boolean.TRUE.equals(field.get("multiple")));
        var dimensions=new ArrayList<Dimension>();var axes=new ArrayList<Map<String,Object>>();
        for(int i=0;i<fields.size();i++){
            var options=(List<Map<String,Object>>)fields.get(i).get("options");
            // Una opción que nadie eligió no aporta casillas: se quita del cubo y se nombra aparte.
            var used=selections.get(i).stream().flatMap(List::stream).distinct().sorted().toList();
            dimensions.add(new Dimension(used.size(),selections.get(i).stream().map(chosen->chosen.stream().map(used::indexOf).toList()).toList()));
            axes.add(map("label",fields.get(i).get("label"),"options",used.stream().map(o->options.get(o).get("label")).toList(),
                "unused",IntStream.range(0,options.size()).filter(o->!used.contains(o)).mapToObj(o->options.get(o).get("label")).toList()));
        }
        var cube=ShuffleContrast.cube(dimensions);
        var result=map("n",cube.n(),"multiple",multiple,"dimensions",axes,"observed",Arrays.stream(cube.observed()).boxed().toList(),
            "expected",Arrays.stream(cube.expected()).boxed().toList(),"cells",cube.observed().length,
            "empty",Arrays.stream(cube.observed()).filter(count->count==0).count(),"below_five",Arrays.stream(cube.expected()).filter(value->value<5).count());
        // Con muchas selecciones múltiples cada mezcla recorre miles de casillas: se hacen menos y la pantalla dice cuántas.
        boolean heavy=Arrays.stream(cube.observed()).sum()+cube.observed().length>10_000;
        var shuffled=ShuffleContrast.categories(dimensions,heavy?ShuffleContrast.MAP_SHUFFLES:ShuffleContrast.SHUFFLES);
        result.put("shuffle",shuffled);
        if("CALCULADO".equals(shuffled.get("status"))){
            result.put("chi_square",cube.statistic());
            // Con selección múltiple un envío está en varias casillas y la curva teórica no sirve; el barajado sí.
            if(!multiple){
                int df=cube.observed().length-1-Arrays.stream(cube.sizes()).map(size->size-1).sum();
                result.put("df",df);result.put("p",ChiSquaredDistribution.of(df).survivalProbability(cube.statistic()));
                result.put("alpha",ShuffleContrast.ALPHA);result.put("curve",ChiSquareDetails.curve(result));
                // La V de Cramér mide la fuerza de la relación entre dos preguntas; con más no está definida.
                if(cube.sizes().length==2)result.put("cramers_v",Math.sqrt(cube.statistic()/(cube.n()*(Arrays.stream(cube.sizes()).min().orElseThrow()-1))));
            }
        }
        return result;
    }
    private static Map<String,Object> map(Object... pairs){var m=new LinkedHashMap<String,Object>();for(int i=0;i<pairs.length;i+=2)m.put((String)pairs[i],pairs[i+1]);return m;}
}
