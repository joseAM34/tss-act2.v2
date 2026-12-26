package bo.edu.umss.mercado.survey;

import bo.edu.umss.mercado.data.CanonicalJson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.core.io.ClassPathResource;

/**
 * Nombre corto de cada pregunta de los cuestionarios oficiales de titulados y empleadores.
 * Es solo presentación: se asigna por el texto exacto de la pregunta y nunca entra en datos, cálculos ni huellas.
 * Una pregunta editada o de otra encuesta no tiene nombre y conserva su propio texto.
 */
public final class VariableNames {
    private static final Map<String, String> NAMES = load();
    private static final String JSON = CanonicalJson.json(NAMES);

    private VariableNames() {}

    /** Nombre corto, o el mismo texto si la pregunta no es de los cuestionarios oficiales. */
    public static String of(Object label) {
        String text = Objects.toString(label, "");
        return NAMES.getOrDefault(key(text), text);
    }

    /** Nombres por texto de pregunta, para que el navegador use los mismos. */
    public static String json() {
        return JSON;
    }

    /** Falso si solo cambian signos o mayúsculas: en ese caso repetir la pregunta no aporta. */
    public static boolean differs(Object title, Object label) {
        return !letters(title).equals(letters(label));
    }

    /** «Nombre: pregunta completa» de cada texto que tiene un nombre distinto. */
    public static List<String> lines(Object... labels) {
        var lines = new ArrayList<String>();
        for (Object label : labels) {
            String name = of(label);
            if (differs(name, label)) lines.add(name + ": " + key(label.toString()));
        }
        return lines.stream().distinct().toList();
    }

    /** Copia de una dispersión, radar o tabulación con nombres cortos y, aparte, las preguntas completas. */
    public static Map<String, Object> chart(Map<String, Object> chart) {
        var named = named(chart);
        var labels = new ArrayList<Object>();
        for (String axis : List.of("x_label", "y_label")) if (chart.get(axis) != null) labels.add(chart.get(axis));
        for (String group : List.of("criteria", "dimensions"))
            for (var item : maps(chart.get(group))) labels.add(item.get("label"));
        if (chart.get("numeric") instanceof Map<?, ?> numeric) labels.add(numeric.get("label"));
        named.put("question_lines", lines(labels.stream().filter(Objects::nonNull).toArray()));
        return named;
    }

    private static Map<String, Object> named(Map<String, Object> chart) {
        var named = new LinkedHashMap<>(chart);
        for (String axis : List.of("x_label", "y_label")) named.computeIfPresent(axis, (key, label) -> of(label));
        named.computeIfPresent("criteria", (key, items) -> maps(items).stream().map(VariableNames::item).toList());
        named.computeIfPresent("dimensions", (key, items) -> maps(items).stream().map(VariableNames::item).toList());
        if (chart.get("numeric") instanceof Map<?, ?> numeric) named.put("numeric", item(map(numeric)));
        named.computeIfPresent("layers", (key, items) -> maps(items).stream()
                .map(layer -> layer(layer, maps(chart.get("dimensions")))).toList());
        named.computeIfPresent("strata", (key, items) -> maps(items).stream().map(stratum -> {
            var copy = new LinkedHashMap<>(stratum);
            if (stratum.get("result") instanceof Map<?, ?> result) copy.put("result", named(map(result)));
            return (Object) copy;
        }).toList());
        return named;
    }

    private static Map<String, Object> item(Map<String, Object> item) {
        var copy = new LinkedHashMap<>(item);
        copy.computeIfPresent("label", (key, label) -> of(label));
        return copy;
    }

    /** El rótulo de una capa empieza cada parte con la pregunta: «pregunta: respuesta · pregunta: respuesta». */
    private static Map<String, Object> layer(Map<String, Object> layer, List<Map<String, Object>> dimensions) {
        var copy = new LinkedHashMap<>(layer);
        String text = Objects.toString(layer.get("label"), "");
        for (var dimension : dimensions.subList(Math.min(2, dimensions.size()), dimensions.size()))
            text = text.replace(dimension.get("label") + ": ", of(dimension.get("label")) + ": ");
        copy.put("label", text);
        return copy;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> maps(Object value) {
        return value == null ? List.of() : (List<Map<String, Object>>) value;
    }

    private static String key(String label) {
        return label.replaceAll("(?U)\\s+", " ").strip();
    }

    private static String letters(Object text) {
        return Objects.toString(text, "").replaceAll("(?U)[^\\p{L}\\p{N}]+", " ").strip().toLowerCase(Locale.ROOT);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> load() {
        Map<String, Map<String, String>> source;
        try {
            source = CanonicalJson.read(new ClassPathResource("/surveys/variable-names.json", VariableNames.class)
                    .getContentAsString(StandardCharsets.UTF_8), Map.class);
        } catch (IOException exception) {
            throw new IllegalStateException("No se pudieron cargar los nombres de las variables.", exception);
        }
        var templates = new OfficialSurveyTemplates();
        var names = new LinkedHashMap<String, String>();
        source.forEach((template, byId) -> {
            var base = templates.get(template).questions();
            var questions = new ArrayList<>(base);
            questions.addAll(OfficialSurveyTemplates.collectionQuestions(template, base));
            for (var question : questions) {
                String name = byId.get(question.id());
                if (name != null) names.put(key(question.label()), name);
            }
        });
        return Map.copyOf(names);
    }
}
