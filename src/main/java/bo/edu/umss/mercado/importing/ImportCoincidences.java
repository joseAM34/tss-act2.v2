package bo.edu.umss.mercado.importing;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.response.StoredSubmissions;
import bo.edu.umss.mercado.response.SubmissionMatcher;
import bo.edu.umss.mercado.survey.Question;
import java.text.Normalizer;
import java.util.*;

/** Coincidencias de las filas por importar entre sí y con los envíos ya guardados de la misma encuesta. */
public final class ImportCoincidences {
    private ImportCoincidences() {}

    public record Match(Integer fileRow,String responseId,List<String> signals) {}
    public record Review(int row,List<Match> examples,int count,String hash) {
        public List<String> fields(){return examples.stream().flatMap(match->match.signals().stream()).distinct().toList();}
    }
    /** Filas del archivo y envíos guardados relacionados entre sí; {@code signals} son los datos que comparten. */
    public record Group(int number,List<Integer> rows,List<String> responseIds,List<String> signals) {
        public int size(){return rows.size()+responseIds.size();}
    }
    record Found(List<Review> reviews,List<Group> groups) {}
    private static final String ROW="fila:";

    static Found find(StoredSubmissions stored,String surveyId,CsvImportService.Batch batch,List<CsvImportService.Row> rows,List<Question> questions){
        var registered=stored.load(new StoredSubmissions.Scope(surveyId,null),batch.id());
        var all=new ArrayList<>(registered);var headers=batch.table().getFirst();var fresh=new LinkedHashSet<String>();
        for(var row:rows){
            var answers=new ArrayList<String[]>();
            for(Question question:questions)for(String value:row.validation().answers().getOrDefault(question.id(),List.of()))
                answers.add(new String[]{question.id(),question.label(),value});
            all.add(new SubmissionMatcher.Submission(ROW+row.number(),answers,StoredSubmissions.contacts(headers,row.cells())));
            fresh.add(ROW+row.number());
        }
        var links=SubmissionMatcher.links(all,fresh);
        var matches=new TreeMap<Integer,Map<String,Set<String>>>();
        for(var link:links)for(var pair:List.of(List.of(link.first(),link.second()),List.of(link.second(),link.first())))
            if(fresh.contains(pair.getFirst()))link.signals().forEach(signal->matches.computeIfAbsent(row(pair.getFirst()),k->new LinkedHashMap<>())
                    .computeIfAbsent(pair.getLast(),k->new LinkedHashSet<>()).add(signal.field()+": "+signal.value()));
        var reviews=matches.entrySet().stream().map(entry->{
            var details=entry.getValue().entrySet().stream().map(match->fresh.contains(match.getKey())
                    ?new Match(row(match.getKey()),null,List.copyOf(match.getValue())):new Match(null,match.getKey(),List.copyOf(match.getValue()))).toList();
            return new Review(entry.getKey(),details.stream().limit(12).toList(),details.size(),CanonicalJson.hash(details));
        }).toList();
        var shared=new HashMap<String,Set<String>>();
        for(var link:links)for(String key:List.of(link.first(),link.second()))link.signals().forEach(signal->shared.computeIfAbsent(key,k->new LinkedHashSet<>()).add(signal.field()));
        var components=SubmissionMatcher.groups(links.stream().map(link->List.of(link.first(),link.second())).toList());
        var groups=new ArrayList<Group>();
        components.stream().sorted(Comparator.comparing(keys->keys.stream().filter(fresh::contains).map(ImportCoincidences::row).min(Comparator.naturalOrder()).orElse(0)))
                .forEach(keys->groups.add(new Group(groups.size()+1,keys.stream().filter(fresh::contains).map(ImportCoincidences::row).sorted().toList(),
                        keys.stream().filter(key->!fresh.contains(key)).toList(),keys.stream().flatMap(key->shared.get(key).stream()).distinct().toList())));
        return new Found(reviews,List.copyOf(groups));
    }
    private static int row(String key){return Integer.parseInt(key.substring(ROW.length()));}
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
