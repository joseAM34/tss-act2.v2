package bo.edu.umss.mercado.survey;

import bo.edu.umss.mercado.data.CanonicalJson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Recetas de estructura para crear encuestas ordinarias en la base de datos.
 * No cargan respuestas, no publican al iniciar y no conceden aprobación institucional.
 */
@Component
public class OfficialSurveyTemplates {
    public record Template(String key, String title, String description, String version,
                           List<Question> questions, Map<String,String> reviewNotes) {
        public Template(String key,String title,String description,String version,List<Question> questions){this(key,title,description,version,questions,Map.of());}
        public Template {
            questions = List.copyOf(questions);
            reviewNotes = Map.copyOf(reviewNotes);
        }
    }

    private final List<Template> templates;

    public OfficialSurveyTemplates() {
        try {
            String json = new ClassPathResource("/surveys/official-templates.json", OfficialSurveyTemplates.class)
                    .getContentAsString(StandardCharsets.UTF_8);
            templates = List.copyOf(Arrays.asList(CanonicalJson.read(json, Template[].class)));
        } catch (IOException exception) {
            throw new IllegalStateException("No se pudo cargar la estructura de las encuestas predefinidas.", exception);
        }
    }

    public List<Template> all() {
        return templates;
    }

    public static boolean hasCollectionDefaults(String key){
        return "titulados-oficial".equals(key)||"empleadores-oficial".equals(key);
    }

    private record Branch(String parent, String value) {}

    private static Branch graduateBranch(String id) {
        return switch (id) {
            case "nivel_cursado", "institucion_cursada", "financiamiento_cursado", "programa_cursado" ->
                    new Branch("formacion_complementaria", "SI");
            case "area_interes", "institucion_interes" -> new Branch("interes_posgrado", "SI");
            case "nombre_organizacion", "rubro_organizacion", "otro_rubro", "sector_organizacion",
                    "departamento_trabajo", "area_organizacion", "otra_area", "cargo_actual", "otro_cargo",
                    "pertinencia_formacion_trabajo", "antiguedad_trabajo", "medio_acceso_empleo",
                    "remuneracion_mensual" -> new Branch("estado_laboral", "EMPLEADO");
            // Quien dedica su tiempo a un emprendimiento propio también tiene un trabajo actual (decisión 2026-12-19).
            case "primer_empleo_actual" -> new Branch("estado_laboral", "EMPLEADO|EMPRENDIMIENTO");
            case "origen_emprendimiento", "entregable_emprendimiento", "financiamiento_emprendimiento",
                    "satisfaccion_emprendimiento", "importancia_formacion_negocio" ->
                    new Branch("estado_laboral", "EMPRENDIMIENTO");
            case "motivo_no_trabajar", "trabajo_anterior" -> new Branch("estado_laboral", "DESEMPLEADO");
            default -> null;
        };
    }

    /**
     * CP-C1-07: preguntas que se añaden solo al preparar una versión para recolección. No forman parte de la
     * plantilla base, que reproduce el Excel oficial: así el histórico se sigue importando sin columnas inventadas.
     */
    static List<Question> collectionAdditions(String key, List<Question> questions) {
        if (!"empleadores-oficial".equals(key) || questions.stream().anyMatch(q -> q.id().equals("cargo_informante"))) return List.of();
        String section = questions.stream().filter(q -> q.id().equals("sector")).map(Question::section).findFirst()
                .orElse(questions.isEmpty() ? "Datos de la organización" : questions.getFirst().section());
        return List.of(
                new Question("cargo_informante", section, "Cargo o área de quien responde la encuesta", "select", false,
                        List.of(new Question.Option("GERENCIA", "Gerencia o dirección general"),
                                new Question.Option("RECURSOS_HUMANOS", "Recursos humanos"),
                                new Question.Option("JEFATURA_TI", "Jefatura o coordinación de sistemas/TI"),
                                new Question.Option("JEFATURA_OTRA_AREA", "Jefatura de otra área"),
                                new Question.Option("TECNICO_TI", "Personal técnico de sistemas/TI"),
                                new Question.Option("OTRO", "Otro")),
                        null, null, 0, 1, "Indique solo el cargo o área; no escriba su nombre.", null, null),
                new Question("otro_cargo_informante", section, "Si eligió Otro, indique el cargo o área", "text", false,
                        List.of(), "cargo_informante", "OTRO", 0, 1, "", null, null));
    }

    /** Id de la pregunta tras la cual se insertan las adiciones; null si se añaden al final de su sección. */
    static String collectionAnchor(String key) {
        return "empleadores-oficial".equals(key) ? "sector" : null;
    }

    /** Definición completa para recolección: obligatoriedad, condiciones y preguntas añadidas. */
    public static List<Question> collectionQuestions(String key, List<Question> questions) {
        var result = new java.util.ArrayList<Question>();
        var additions = collectionAdditions(key, questions);
        String anchor = collectionAnchor(key);
        boolean placed = additions.isEmpty();
        for (var question : questions) {
            result.add(collectionDefault(key, question, questions));
            if (!placed && question.id().equals(anchor)) { result.addAll(additions); placed = true; }
        }
        if (!placed) {
            String section = additions.getFirst().section();
            int last = -1;
            for (int i = 0; i < result.size(); i++) if (result.get(i).section().equals(section)) last = i;
            result.addAll(last + 1, additions);
        }
        return List.copyOf(result);
    }

    static Question collectionDefault(String key, Question question, List<Question> questions) {
        List<String> required=switch(key==null?"":key){
            case "titulados-oficial" -> List.of("edad","genero","formacion_complementaria","nivel_cursado","institucion_cursada");
            case "empleadores-oficial" -> List.of("nombre_organizacion","tipo_organizacion","tamano_organizacion","sector","contratacion_reciente");
            default -> List.of();
        };
        Branch branch = "titulados-oficial".equals(key) && question.dependsOn() == null
                ? graduateBranch(question.id()) : null;
        // Un borrador editado puede haber movido o eliminado el control o cambiado sus opciones.
        boolean attach = branch != null && questions.stream().takeWhile(q -> !q.id().equals(question.id()))
                .anyMatch(q -> q.id().equals(branch.parent())
                        && java.util.Arrays.stream(branch.value().split("\\|")).allMatch(v -> q.options().stream().anyMatch(o -> o.value().equals(v))));
        if (!attach && !required.contains(question.id())) return question;
        return new Question(question.id(),question.section(),question.label(),question.type(),
                question.required() || required.contains(question.id()),question.options(),
                attach ? branch.parent() : question.dependsOn(), attach ? branch.value() : question.dependsValue(),
                question.minSelections(),question.maxSelections(),question.hint(),question.min(),question.max());
    }

    public Template get(String key) {
        return templates.stream().filter(template -> template.key().equals(key)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Encuesta predefinida no encontrada."));
    }
}
