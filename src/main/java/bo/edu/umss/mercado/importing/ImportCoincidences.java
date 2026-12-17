package bo.edu.umss.mercado.importing;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.survey.Question;
import java.text.Normalizer;
import java.util.*;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;

public final class ImportCoincidences {
    private ImportCoincidences() {}

    public record Match(Integer fileRow,String responseId,List<String> signals) {}
    public record Review(int row,List<Match> examples,int count,String hash) {
        public List<String> fields(){return examples.stream().flatMap(match->match.signals().stream()).distinct().toList();}
    }
    private record Signal(String kind,String value) {}
    private record Source(Integer row,String responseId,Map<Signal,String> signals) {}

    static List<Review> find(JdbcTemplate jdbc,CsvImportService.Batch batch,List<CsvImportService.Row> rows,List<Question> questions,
                             Function<String,CsvImportService.Batch> readBatch){
        var registered=new LinkedHashMap<String,Map<String,Object>>();
        jdbc.query("""
                SELECT r.id,a.question_id,a.question_label,a.answer_value,imported.batch_id,imported.raw_row_json
                FROM survey_response r LEFT JOIN survey_answer a ON a.response_id=r.id
                LEFT JOIN csv_import_row imported ON imported.response_id=r.id
                WHERE r.dynamic_survey_id=(SELECT survey_id FROM survey_version WHERE id=?)
                AND NOT EXISTS (SELECT 1 FROM csv_import_row own WHERE own.response_id=r.id AND own.batch_id=?)
                ORDER BY r.id,a.question_index,a.item_index
                """,rs->{
            var response=registered.computeIfAbsent(rs.getString("id"),id->new LinkedHashMap<>());
            String question=rs.getString("question_id");
            if(question!=null){
                add(signals(response),kind(question,rs.getString("question_label")),rs.getString("answer_value"));
            }
            if(rs.getString("batch_id")!=null){
                response.put("raw",rs.getString("raw_row_json"));response.put("batch",rs.getString("batch_id"));
            }
        },batch.versionId(),batch.id());

        var index=new HashMap<Signal,List<Source>>();
        var priorHeaders=new HashMap<String,List<String>>();
        registered.forEach((id,data)->{
            if(data.get("batch") instanceof String previous){
                var headers=priorHeaders.computeIfAbsent(previous,key->readBatch.apply(key).table().getFirst());
                var raw=CanonicalJson.read((String)data.get("raw"),List.class);
                for(int column=0;column<headers.size();column++){
                    if(column<raw.size()&&raw.get(column) instanceof String value)add(signals(data),kind(headers.get(column),""),value);
                }
            }
            index(index,new Source(null,id,signals(data)));
        });
        var incoming=new ArrayList<Source>();
        var headers=batch.table().getFirst();
        for(var row:rows){
            var signals=new LinkedHashMap<Signal,String>();
            for(Question question:questions){
                var values=row.validation().answers().getOrDefault(question.id(),List.of());
                for(String value:values)add(signals,kind(question.id(),question.label()),value);
            }
            for(int column=0;column<headers.size();column++)add(signals,kind(headers.get(column),""),row.cells().get(column));
            var source=new Source(row.number(),null,signals);
            incoming.add(source);index(index,source);
        }
        var reviews=new ArrayList<Review>();
        for(var source:incoming){
            var matches=new LinkedHashMap<Source,Set<String>>();
            for(var signal:source.signals().keySet())for(var target:index.getOrDefault(signal,List.of())){
                if(!source.row().equals(target.row()))matches.computeIfAbsent(target,ignored->new LinkedHashSet<>())
                        .add(signal.kind()+": "+source.signals().get(signal));
            }
            if(matches.isEmpty())continue;
            var details=matches.entrySet().stream().map(entry->{
                var match=entry.getKey();
                return new Match(match.row(),match.responseId(),List.copyOf(entry.getValue()));
            }).toList();
            reviews.add(new Review(source.row(),details.stream().limit(12).toList(),details.size(),CanonicalJson.hash(details)));
        }
        return List.copyOf(reviews);
    }

    @SuppressWarnings("unchecked")
    private static Map<Signal,String> signals(Map<String,Object> response){
        return (Map<Signal,String>)response.computeIfAbsent("signals",ignored->new LinkedHashMap<>());
    }
    private static void index(Map<Signal,List<Source>> index,Source source){
        for(var signal:source.signals().keySet())index.computeIfAbsent(signal,ignored->new ArrayList<>()).add(source);
    }
    private static void add(Map<Signal,String> signals,String kind,String value){
        String normalized=signalValue(kind,value);
        if(normalized!=null)signals.putIfAbsent(new Signal(kind,normalized),value.strip());
    }
    /** Valor comparable de un dato de contacto, o null si no permite comparar (vacío, anónimo, formato inválido). */
    public static String signalValue(String kind,String value){
        if(kind==null||value==null||value.isBlank())return null;
        if(Set.of("no aplica","n a","sin nombre","anonimo","anonymous","no sabe","no proporcionado","ninguno","no tengo").contains(normalize(value)))return null;
        return switch(kind){
            case "Correo electrónico","Usuario" -> {
                String email=value.strip().toLowerCase(Locale.ROOT);
                yield "Correo electrónico".equals(kind)&&!email.matches("[^\\s@]+@[^\\s@]+")?null:email;
            }
            case "Teléfono" -> {
                String digits=value.replaceAll("\\D+","");
                yield digits.length()<7?null:digits.substring(digits.length()-Math.min(8,digits.length()));
            }
            case "LinkedIn" -> {
                String path=value.strip().toLowerCase(Locale.ROOT).replaceAll("[?#].*$","").replaceAll("/+$","");
                int at=path.indexOf("/in/");
                String text=at>=0?path.substring(at):normalize(value);
                yield text.isBlank()?null:text;
            }
            default -> {String text=normalize(value);yield text.isBlank()?null:text;}
        };
    }
    /** Clasifica una pregunta o encabezado como dato de contacto comparable; null si no lo es. */
    public static String kind(String id,String label){
        String key=normalize(Objects.toString(id,"")),title=normalize(Objects.toString(label,""));
        for(String field:List.of(key,title)){
            // Columnas auxiliares de Forms (Puntos:, Comentarios:) no son datos del participante.
            if(field.startsWith("puntos ")||field.startsWith("comentarios ")||field.startsWith("comentario "))return null;
            if(Set.of("email","e mail","correo","correo electronico","direccion de correo electronico","correo de contacto","correo institucional",
                    "email contacto","email de contacto","correo contacto").contains(field))return "Correo electrónico";
            if(Set.of("usuario","nombre de usuario","username","user name").contains(field))return "Usuario";
            if(Set.of("nombre","nombres","nombre completo","nombre y apellido","nombre y apellidos","nombres y apellidos","nombre del participante","nombre del encuestado").contains(field))return "Nombre";
            if(Set.of("telefono","telefono contacto","celular","whatsapp","numero de celular","numero de telefono").contains(field)
                    ||field.startsWith("numero telefonico de contacto")||field.startsWith("telefono de contacto"))return "Teléfono";
            if(Set.of("linkedin","linkedin contacto","link de linkedin","perfil de linkedin").contains(field))return "LinkedIn";
        }
        return null;
    }
    private static String normalize(String value){
        return Normalizer.normalize(value,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+"," ").strip();
    }
}
