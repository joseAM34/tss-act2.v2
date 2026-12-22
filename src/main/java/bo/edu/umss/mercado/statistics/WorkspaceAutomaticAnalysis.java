package bo.edu.umss.mercado.statistics;

import java.text.NumberFormat;
import java.util.*;

public final class WorkspaceAutomaticAnalysis {
    public record Note(String label,String text) {}
    public record Summary(List<Note> numeric,List<Note> categorical,List<Note> ratings) {}
    public record Association(String id,String label,String text) {}

    private WorkspaceAutomaticAnalysis() {}

    public static Summary summarize(Map<String,Object> result){
        var numeric=new ArrayList<Note>();
        var categorical=new ArrayList<Note>();
        var ratings=new ArrayList<Note>();
        for(var field:rows(result.get("variables"))){
            if(Boolean.TRUE.equals(field.get("coverage_only")))continue;
            String label=(String)field.get("label");
            var rating=rating(field);
            if(rating!=null)ratings.add(new Note(label,rating));
            else if(field.get("univariate") instanceof Map<?,?> summary)numeric.add(new Note(label,numeric(summary)));
            else if(!rows(field.get("distribution")).isEmpty())categorical.add(new Note(label,categorical(field)));
        }
        return new Summary(List.copyOf(numeric),List.copyOf(categorical),List.copyOf(ratings));
    }

    private static String rating(Map<?,?> field){
        var scores=StatisticalEngine.scores((String)field.get("question_id"));
        var options=rows(field.get("distribution"));
        if(scores.isEmpty()||options.isEmpty()||!Set.of("radio","select").contains(field.get("type"))
                ||options.stream().anyMatch(option->!scores.containsKey(option.get("code"))
                        &&!Set.of("NO_SABE","NO_PUEDE_VALORAR").contains(option.get("code"))))return null;
        var values=new ArrayList<Double>();
        int maximum=0;
        for(var option:options){
            var score=scores.get(option.get("code"));
            if(score==null)continue;
            maximum=Math.max(maximum,score);
            values.addAll(Collections.nCopies(count(option),score.doubleValue()));
        }
        if(values.isEmpty())return "Sin respuestas puntuables en esta escala.";
        var stats=StatisticalMath.numeric(values);
        var mean=(Number)stats.get("mean");
        var text=new StringJoiner(" ");
        text.add("Base: "+submissions(values.size())+" con puntaje.");
        text.add("Media de puntajes codificados: "+format(mean)+" de "+maximum+".");
        if(stats.get("sample_standard_deviation") instanceof Number sd)
            text.add("Desviación estándar muestral: "+format(sd)+".");
        text.add("Distancia al máximo de la escala: "+format(maximum-mean.doubleValue())+" puntos.");
        int unscored=((Number)field.get("answered")).intValue()-values.size();
        if(unscored>0)text.add(submissions(unscored)+" sin puntaje en esta escala.");
        return text.toString();
    }

    static Association association(String id,Map<?,?> result){
        var table=(Map<?,?>)result.get("table");
        if(!Boolean.TRUE.equals(table.get("reject_h0"))||!Boolean.TRUE.equals(table.get("independence_documented"))
                ||Boolean.TRUE.equals(table.get("exploratory")))return null;
        var p=(Number)table.get("p");
        var format=NumberFormat.getNumberInstance(Locale.forLanguageTag("es-BO"));
        format.setMaximumFractionDigits(4);
        var label=result.get("row_label")+" × "+result.get("column_label");
        var origin=switch(Objects.toString(result.get("origin"),"")){
            case "REAL" -> "real revisado";
            case "SINTETICO" -> "sintético";
            case "NO_DECLARADO" -> "sin verificar";
            case "SIN_SINTETICOS" -> "sin sintéticos (excluye los simulados)";
            default -> "según el corte guardado";
        };
        var text="χ² = "+WorkspaceAutomaticAnalysis.format(table.get("chi_square"))+" · p "+
                (p.doubleValue()<.0001?"< 0,0001":"= "+format.format(p))+
                " · V de Cramér = "+format.format(table.get("cramers_v"))+
                " · Base: "+table.get("n")+" pares con valor · Origen "+origin+" · α = "+format.format(table.get("alpha"))+".";
        return new Association(id,label,text);
    }

    private static String numeric(Map<?,?> summary){
        var figures=new HashMap<String,Number>();
        for(var measure:rows(summary.get("measures"))){
            if(measure.get("value") instanceof Number number)figures.put((String)measure.get("key"),number);
        }
        int n=((Number)summary.get("n")).intValue();
        if(n==0)return "Sin valores numéricos en esta selección.";
        String unit=Objects.toString(summary.get("unit"),"");
        var text=new StringJoiner(" ");
        text.add("Base: "+submissions(n)+" con valor"+(unit.isBlank()?"":" · Unidad: "+unit)+".");
        text.add("Media "+format(figures.get("mean"))+" y mediana "+format(figures.get("median"))+".");
        if(figures.containsKey("sample_standard_deviation"))
            text.add("Desviación estándar muestral: "+format(figures.get("sample_standard_deviation"))+".");
        if(figures.containsKey("cv"))text.add("Coeficiente de variación: "+format(figures.get("cv"))+" %.");
        var lower=figures.get("q1");var upper=figures.get("q3");
        if(lower!=null&&upper!=null){
            text.add("El intervalo entre el primer y tercer cuartil va de "+format(lower)+" a "+format(upper)+".");
            double iqr=upper.doubleValue()-lower.doubleValue();
            if(iqr>0){
                double minimum=lower.doubleValue()-1.5*iqr,maximum=upper.doubleValue()+1.5*iqr;
                long count=rows(summary.get("frequencies")).stream().filter(row->{
                    double value=((Number)row.get("value")).doubleValue();
                    return value<minimum||value>maximum;
                }).mapToLong(row->((Number)row.get("count")).longValue()).sum();
                text.add("Valores fuera de los límites de 1,5 veces el rango intercuartílico: "+count+".");
            }
        }
        return text.toString();
    }

    private static String categorical(Map<?,?> field){
        int n=((Number)field.get("answered")).intValue();
        if(n==0)return "Sin respuestas con valor en esta selección.";
        var ordered=rows(field.get("distribution")).stream().filter(option->count(option)>0)
                .sorted(Comparator.comparingInt(WorkspaceAutomaticAnalysis::count).reversed()).toList();
        if(ordered.isEmpty())return "Sin categorías con frecuencia disponible.";
        boolean multiple="checkbox".equals(field.get("type"));
        int maximum=count(ordered.getFirst());
        var leading=ordered.stream().takeWhile(option->count(option)==maximum).map(option->"«"+option.get("label")+"»").toList();
        var text=new StringJoiner(" ");
        text.add("Base: "+submissions(n)+" con respuesta.");
        text.add((leading.size()==1?"Opción más frecuente: ":"Opciones empatadas en primer lugar: ")+
                String.join(", ",leading)+". "+submissions(maximum)+" "+(leading.size()==1?"":"por opción ")+
                "("+format(ordered.getFirst().get("respondent_percent"))+" % de esta base).");
        if(multiple)text.add("Cada envío puede marcar varias opciones.");
        else if(ordered.size()>=2)
            text.add("Las dos opciones con mayor frecuencia reúnen "+format(100.0*(maximum+count(ordered.get(1)))/n)+" % de esta base.");
        return text.toString();
    }

    private static int count(Map<?,?> row){return ((Number)row.get("count")).intValue();}
    private static String submissions(int n){return n+(n==1?" envío":" envíos");}
    private static String format(Object value){
        if(!(value instanceof Number number))return "sin base";
        var format=NumberFormat.getNumberInstance(Locale.forLanguageTag("es-BO"));
        format.setMaximumFractionDigits(2);
        return format.format(number);
    }
    private static List<Map<?,?>> rows(Object value){
        if(!(value instanceof List<?> list))return List.of();
        var rows=new ArrayList<Map<?,?>>();
        for(Object item:list)if(item instanceof Map<?,?> row)rows.add(row);
        return rows;
    }
}
