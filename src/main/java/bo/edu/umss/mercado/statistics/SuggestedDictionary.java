package bo.edu.umss.mercado.statistics;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;

/**
 * CP-C3-28: agrupación preparada por el equipo para las preguntas abiertas de tecnología de la encuesta a empleadores.
 * Es una propuesta: nunca se aplica sola, el administrador la revisa y la guarda.
 */
public final class SuggestedDictionary {
    private static final Set<String> QUESTIONS = Set.of("herramientas_tecnologicas", "areas_emergentes");
    private static final String RULES = load();

    private SuggestedDictionary() {}

    /** Reglas propuestas para la pregunta, o vacío si no hay ninguna preparada. */
    public static String rules(Map<String, Object> logical, String questionId) {
        if (!(logical.get("dictionary") instanceof List<?> questions)) return "";
        return questions.stream().map(q -> (Map<?, ?>) q).filter(q -> questionId.equals(q.get("question_id")))
                .map(q -> Objects.toString(q.get("original_id"), questionId)).anyMatch(QUESTIONS::contains) ? RULES : "";
    }

    private static String load() {
        try {
            return TextMentions.canonicalize(new ClassPathResource("/dictionaries/herramientas-tecnologicas.txt",
                    SuggestedDictionary.class).getContentAsString(StandardCharsets.UTF_8));
        } catch (IOException exception) {
            throw new IllegalStateException("No se pudo cargar la agrupación de herramientas.", exception);
        }
    }
}
