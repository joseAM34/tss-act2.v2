package bo.edu.umss.mercado.simulation;

import bo.edu.umss.mercado.survey.Question;
import bo.edu.umss.mercado.survey.SurveyDefinition;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Genera las respuestas de un envío simulado, pregunta por pregunta en el orden de la versión, con números r de una
 * {@link RandomSequence}. Reglas:
 * <ul>
 * <li>Una pregunta que no aplica según las respuestas anteriores (saltos) queda sin respuesta.</li>
 * <li>Opción única: cada opción tiene la misma probabilidad, índice ⌊r·n⌋.</li>
 * <li>Selección múltiple: la cantidad k es uniforme entre el mínimo (al menos 1) y el máximo permitidos; luego se
 *     eligen k opciones distintas, cada una con la misma probabilidad entre las que quedan.</li>
 * <li>Número entero: uniforme entre el mínimo y el máximo de la pregunta; sin mínimo se usa 0 y sin máximo,
 *     mínimo + 100.</li>
 * <li>Texto, correo, teléfono o dirección web: vacío si es opcional; si es obligatorio, un texto fijo marcado como
 *     simulado (no usa números r).</li>
 * </ul>
 * Las reglas entre preguntas de la versión se comprueban después con el validador del servidor.
 */
public final class ResponseGenerator {
    static final String TEXT = "Respuesta simulada";
    static final String EMAIL = "simulado@ejemplo.invalid";
    static final String PHONE = "+591 70000000";
    static final String URL = "https://ejemplo.invalid";
    /** Rango usado cuando la pregunta numérica no declara máximo. */
    static final int DEFAULT_SPAN = 100;
    /** Mayor entero que acepta el validador (nueve dígitos). */
    static final long MAX_NUMBER = 999_999_999L;

    private ResponseGenerator() {
    }

    public static Map<String, List<String>> answers(SurveyDefinition survey, RandomSequence r) {
        var answers = new LinkedHashMap<String, List<String>>();
        for (Question q : survey.questions()) {
            if (!q.applicable(answers)) continue;
            var values = values(q, r);
            if (!values.isEmpty()) answers.put(q.id(), values);
        }
        return answers;
    }

    static List<String> values(Question q, RandomSequence r) {
        int n = q.options().size();
        if (n > 0 && q.type().equals("checkbox")) {
            int low = Math.max(1, q.minSelections());
            int high = Math.min(n, q.maxSelections() <= 0 ? n : q.maxSelections());
            if (high < low) return List.of();
            int k = low + r.index(high - low + 1);
            var remaining = new ArrayList<>(q.options());
            var chosen = new ArrayList<String>(k);
            for (int i = 0; i < k; i++) chosen.add(remaining.remove(r.index(remaining.size())).value());
            return List.copyOf(chosen);
        }
        if (n > 0) return List.of(q.options().get(r.index(n)).value());
        if (q.type().equals("number")) {
            long low = q.min() == null ? 0 : Math.max(0, q.min());
            long high = Math.min(MAX_NUMBER, q.max() == null ? low + DEFAULT_SPAN : q.max());
            if (high < low) return List.of();
            return List.of(Long.toString(low + (long) Math.min(high - low, Math.floor(r.next() * (high - low + 1)))));
        }
        if (!q.required()) return List.of();
        return switch (q.type()) {
            case "email" -> List.of(EMAIL);
            case "tel" -> List.of(PHONE);
            case "url" -> List.of(URL);
            default -> List.of(text(q));
        };
    }

    /** «Respuesta simulada», repetido o recortado para cumplir la longitud mínima y máxima de la pregunta. */
    static String text(Question q) {
        int limit = Question.lengthLimit(q.type());
        int target = Math.max(TEXT.length(), q.min() == null ? 0 : q.min());
        target = Math.min(target, Math.min(limit, q.max() == null ? limit : q.max()));
        if (target <= 0) return TEXT;
        var text = new StringBuilder(TEXT);
        while (text.length() < target) text.append(" respuesta simulada");
        String result = text.substring(0, target);
        return result.endsWith(" ") ? result.substring(0, target - 1) + "." : result;
    }
}
