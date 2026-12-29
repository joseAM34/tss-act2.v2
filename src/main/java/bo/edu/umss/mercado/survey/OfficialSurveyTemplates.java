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
            case "area_interes", "institucion_interes", "financiamiento_futuro" -> new Branch("interes_posgrado", "SI");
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
     * CP-C1-07 y CP-C3-24: preguntas que se añaden solo al preparar una versión para recolección. No forman parte de la
     * plantilla base, que reproduce el Excel oficial: así el histórico se sigue importando sin columnas inventadas.
     */
    static List<Question> collectionAdditions(String key, List<Question> questions) {
        if ("titulados-oficial".equals(key)) return futureFunding(questions);
        if (!"empleadores-oficial".equals(key) || has(questions, "cargo_informante")) return List.of();
        String section = questions.stream().filter(q -> q.id().equals("sector")).map(Question::section).findFirst()
                .orElse(questions.isEmpty() ? "Datos de la organización" : questions.getFirst().section());
        return List.of(
                new Question("cargo_informante", section, "Cargo o área de quien responde la encuesta", "select", true,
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

    /** CP-C3-24: el Excel oficial solo registra cómo se pagó lo ya cursado; esto pregunta por el posgrado futuro. */
    private static List<Question> futureFunding(List<Question> questions) {
        var control = questions.stream().filter(q -> q.id().equals("interes_posgrado")
                && q.options().stream().anyMatch(o -> o.value().equals("SI"))).findFirst();
        if (control.isEmpty() || has(questions, "financiamiento_futuro")) return List.of();
        return List.of(new Question("financiamiento_futuro", control.get().section(),
                "¿Cuál sería la principal fuente de financiamiento para sus futuros estudios de posgrado?", "radio", true,
                List.of(new Question.Option("RECURSOS_PROPIOS", "Recursos propios"),
                        new Question.Option("BECA_TOTAL", "Beca que cubra todo el costo"),
                        new Question.Option("BECA_PARCIAL", "Beca que cubra una parte del costo"),
                        new Question.Option("CREDITO_EDUCATIVO", "Préstamo o crédito educativo"),
                        new Question.Option("PATROCINIO_EMPRESARIAL", "Apoyo de la organización donde trabaja"),
                        new Question.Option("NO_SABE", "Todavía no lo sabe")),
                "interes_posgrado", "SI", 0, 1, "Seleccione la fuente principal que estima utilizar.", null, null));
    }

    private static boolean has(List<Question> questions, String id) {
        return questions.stream().anyMatch(q -> q.id().equals(id));
    }

    /** Id de la pregunta tras la cual se insertan las adiciones; null si se añaden al final de su sección. */
    static String collectionAnchor(String key, List<Question> questions) {
        if ("empleadores-oficial".equals(key)) return "sector";
        if (!"titulados-oficial".equals(key)) return null;
        // La pregunta depende del interés en un posgrado: nunca puede quedar antes de ese control.
        var ids = questions.stream().map(Question::id).toList();
        return ids.indexOf("institucion_interes") > ids.indexOf("interes_posgrado") ? "institucion_interes" : "interes_posgrado";
    }

    private static final int MAX_YEARS = 80;

    /**
     * CP-C4-32: en la recolección los años y el desempleo se piden como números. El desempleo cambia de identificador
     * porque deja de ser un texto con unidad libre y pasa a ser una cantidad en meses.
     */
    private static Question numeric(Question question) {
        if (!question.type().equals("text")) return question;
        return switch (question.id()) {
            case "anios_vida_profesional" -> new Question(question.id(), question.section(), question.label(), "number",
                    question.required(), List.of(), question.dependsOn(), question.dependsValue(), 0, 1,
                    "Escriba solo el número de años completos. Si lleva menos de un año, escriba 0.", 0, MAX_YEARS);
            case "tiempo_desempleado" -> new Question("meses_desempleado", question.section(),
                    "DE LA CANTIDAD DE TIEMPO RESPONDIDA EN LA PREGUNTA ANTERIOR, ¿CUÁNTOS MESES EN TOTAL SE HA ENCONTRADO DESEMPLEADO?",
                    "number", question.required(), List.of(), question.dependsOn(), question.dependsValue(), 0, 1,
                    "Escriba solo el número de meses; un año tiene 12. Si nunca estuvo desempleado, escriba 0.", 0, MAX_YEARS * 12);
            default -> question;
        };
    }

    private static final Map<Question, String> UNITS = collectionUnits();

    private static Map<Question, String> collectionUnits() {
        var units = new java.util.HashMap<Question, String>();
        for (var question : new OfficialSurveyTemplates().get("titulados-oficial").questions()) {
            if (question.id().equals("anios_vida_profesional")) units.put(numeric(question), "años completos");
            if (question.id().equals("tiempo_desempleado")) units.put(numeric(question), "meses completos");
        }
        return Map.copyOf(units);
    }

    /** Unidad de las magnitudes de recolección; vacía si la pregunta se editó, porque ya no consta qué mide. */
    public static String collectionUnit(Question question) {
        return UNITS.getOrDefault(question, "");
    }

    /** Definición completa para recolección: obligatoriedad, condiciones y preguntas añadidas. */
    public static List<Question> collectionQuestions(String key, List<Question> questions) {
        var result = new java.util.ArrayList<Question>();
        var additions = collectionAdditions(key, questions);
        String anchor = collectionAnchor(key, questions);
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

    /**
     * Inversa de {@link #collectionQuestions}: las mismas preguntas como las trae el archivo oficial. Deshace solo lo que
     * añadió la recolección; una pregunta que el administrador editó se conserva como está. {@code withUnemployment}
     * repone el tiempo de desempleo original si la versión ya no lo pide de ninguna forma.
     */
    public List<Question> sourceQuestions(String key, List<Question> current, boolean withUnemployment) {
        if (!hasCollectionDefaults(key)) return current;
        var base = get(key).questions();
        var additions = collectionAdditions(key, base);
        var result = new java.util.ArrayList<Question>();
        for (var question : current) {
            if (additions.stream().anyMatch(added -> added.id().equals(question.id()) && sameAsk(added, question))) continue;
            result.add(base.stream().filter(b -> sameAsk(b, question) || sameAsk(numeric(b), question)).findFirst()
                    .map(b -> asSource(b, question)).orElse(question));
        }
        if (withUnemployment && "titulados-oficial".equals(key) && !has(result, "tiempo_desempleado") && !has(result, "meses_desempleado")) {
            var ids = result.stream().map(Question::id).toList();
            int years = ids.indexOf("anios_vida_profesional");
            if (years >= 0) base.stream().filter(b -> b.id().equals("tiempo_desempleado")).findFirst()
                    .ifPresent(b -> result.add(years + 1, inSection(b, result.get(years).section())));
        }
        // Una pregunta propia puede depender de una que solo existe en la recolección: en ese caso no se cambia nada.
        var seen = new java.util.HashSet<String>();
        for (var question : result) {
            if (question.dependsOn() != null && !seen.contains(question.dependsOn())) return current;
            seen.add(question.id());
        }
        return List.copyOf(result);
    }

    /** La misma pregunta, aunque se le hayan añadido opciones observadas o cambiado su obligatoriedad. */
    private static boolean sameAsk(Question source, Question question) {
        return source.id().equals(question.id()) && source.label().equals(question.label()) && source.type().equals(question.type())
                && question.options().containsAll(source.options());
    }

    private static Question asSource(Question source, Question question) {
        int maximum = source.maxSelections() == source.options().size() ? Math.max(1, question.options().size()) : source.maxSelections();
        return new Question(source.id(), question.section(), source.label(), source.type(), source.required(), question.options(),
                source.dependsOn(), source.dependsValue(), source.minSelections(), maximum, source.hint() == null ? "" : source.hint(), source.min(), source.max());
    }

    private static Question inSection(Question q, String section) {
        return new Question(q.id(), section, q.label(), q.type(), q.required(), q.options(), q.dependsOn(), q.dependsValue(),
                q.minSelections(), q.maxSelections(), q.hint() == null ? "" : q.hint(), q.min(), q.max());
    }

    /** Preguntas de una versión que solo se piden al recibir respuestas nuevas: un archivo oficial no las trae. */
    public static java.util.Set<String> collectionOnly(String key, List<Question> questions) {
        var ids = new java.util.LinkedHashSet<String>();
        if (!hasCollectionDefaults(key)) return ids;
        ids.addAll("titulados-oficial".equals(key) ? List.of("financiamiento_futuro", "meses_desempleado")
                : List.of("cargo_informante", "otro_cargo_informante"));
        ids.retainAll(questions.stream().map(Question::id).toList());
        return ids;
    }

    static Question collectionDefault(String key, Question original, List<Question> questions) {
        // Un borrador que ya pide meses no debe recibir una segunda pregunta con el mismo identificador.
        Question question = "titulados-oficial".equals(key)
                && !(original.id().equals("tiempo_desempleado") && has(questions, "meses_desempleado")) ? numeric(original) : original;
        List<String> required=switch(key==null?"":key){
            case "titulados-oficial" -> List.of("edad","genero","formacion_complementaria","nivel_cursado","institucion_cursada","financiamiento_futuro");
            // CP-C1-07 y CP-C4-33: sin el cargo ni el nivel demandado la ficha de la organización queda incompleta.
            case "empleadores-oficial" -> List.of("nombre_organizacion","tipo_organizacion","tamano_organizacion","sector","cargo_informante",
                    "contratacion_reciente","nivel_formacion_demandado");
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
