package bo.edu.umss.mercado.response;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.importing.CsvFile;
import bo.edu.umss.mercado.importing.CsvImportService;
import bo.edu.umss.mercado.importing.ImportAdaptationService;
import bo.edu.umss.mercado.importing.ImportCoincidences;
import bo.edu.umss.mercado.importing.ImportSuggestions;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.jdbc.core.JdbcTemplate;

/** Lee envíos guardados para compararlos, incluidas las columnas del archivo original que no son preguntas. */
public final class StoredSubmissions {
    private final JdbcTemplate jdbc;
    /** Los originales no cambian después de cargarse, así que sus encabezados tampoco. */
    private final Map<String, List<String>> headers = new ConcurrentHashMap<>();
    StoredSubmissions(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /**
     * Envíos comparables de una encuesta: las administrables por identificador, entre todas sus versiones; el catálogo
     * inicial por slug. Los de la simulación de respuestas no son participaciones y quedan fuera.
     */
    public record Scope(String surveyId, String slug) {
        private String condition() {
            return (surveyId != null ? "r.dynamic_survey_id = ?" : "r.survey_slug = ? AND r.dynamic_survey_id IS NULL")
                    + " AND NOT EXISTS (SELECT 1 FROM response_simulation_member s WHERE s.response_id = r.id)";
        }
        private String argument() { return surveyId != null ? surveyId : slug; }
    }

    Optional<Scope> scopeOf(String responseId) {
        return jdbc.query("SELECT dynamic_survey_id, survey_slug FROM survey_response WHERE id = ?",
                (rs, n) -> new Scope(rs.getString(1), rs.getString(2)), responseId).stream().findFirst();
    }

    List<Scope> scopes(boolean importedOnly) {
        return jdbc.query("SELECT DISTINCT r.dynamic_survey_id, CASE WHEN r.dynamic_survey_id IS NULL THEN r.survey_slug END FROM survey_response r"
                + (importedOnly ? " JOIN csv_import_row i ON i.response_id = r.id" : ""), (rs, n) -> new Scope(rs.getString(1), rs.getString(2)));
    }

    /** Respuestas (código, enunciado, valor) por envío. */
    Map<String, List<String[]>> answers(Scope scope) {
        var answers = new LinkedHashMap<String, List<String[]>>();
        jdbc.query("""
                SELECT a.response_id, a.question_id, a.question_label, a.answer_value FROM survey_answer a
                JOIN survey_response r ON r.id = a.response_id WHERE %s
                ORDER BY r.submitted_at, r.id, a.question_index, a.item_index
                """.formatted(scope.condition()), rs -> {
            answers.computeIfAbsent(rs.getString(1), k -> new ArrayList<>()).add(new String[]{rs.getString(2), rs.getString(3), rs.getString(4)});
        }, scope.argument());
        return answers;
    }

    /** Envíos comparables, del más antiguo al más reciente en llegar, sin los del lote indicado. */
    public List<SubmissionMatcher.Submission> load(Scope scope, String excludedBatch) {
        var contacts = new HashMap<String, List<String[]>>(); var skipped = new HashSet<String>();
        jdbc.query("SELECT i.response_id, i.batch_id, i.raw_row_json FROM csv_import_row i JOIN survey_response r ON r.id = i.response_id WHERE " + scope.condition(), rs -> {
            if (rs.getString(2).equals(excludedBatch)) { skipped.add(rs.getString(1)); return; }
            contacts.put(rs.getString(1), contacts(headers(rs.getString(2)), CanonicalJson.read(rs.getString(3), List.class)));
        }, scope.argument());
        var answers = answers(scope);
        contacts.keySet().forEach(id -> answers.putIfAbsent(id, List.of()));
        return answers.entrySet().stream().filter(e -> !skipped.contains(e.getKey()))
                .map(e -> new SubmissionMatcher.Submission(e.getKey(), e.getValue(), contacts.getOrDefault(e.getKey(), List.of()))).toList();
    }

    /** Columnas de contacto de una fila original (encabezado, valor); sus valores vacíos o anónimos se descartan al comparar. */
    public static List<String[]> contacts(List<String> headers, List<?> cells) {
        var result = new ArrayList<String[]>();
        for (int c = 0; c < headers.size() && c < cells.size(); c++)
            if (cells.get(c) instanceof String value && !value.isBlank() && ImportCoincidences.kind(headers.get(c), "") != null)
                result.add(new String[]{headers.get(c), value});
        return result;
    }

    private List<String> headers(String batchId) {
        return headers.computeIfAbsent(batchId, id -> {
            var row = jdbc.queryForMap("SELECT source_base64, source_hash, delimiter FROM csv_import_batch WHERE id = ?", id);
            byte[] bytes = Base64.getDecoder().decode((String) row.get("source_base64"));
            if (!CsvFile.hash(bytes).equals(row.get("source_hash"))) throw new IllegalStateException("El original no coincide con su huella.");
            return List.copyOf(CsvImportService.table(bytes, (String) row.get("delimiter")).getFirst());
        });
    }

    /** Todos los datos de los envíos indicados. {@code counts} dice si hoy cuentan en los resultados. */
    public Map<String, SubmissionComparison.Member> members(Collection<String> responseIds, java.util.function.Predicate<String> counts) {
        var ids = List.copyOf(new LinkedHashSet<>(responseIds)); var result = new LinkedHashMap<String, SubmissionComparison.Member>();
        for (int start = 0; start < ids.size(); start += 200) {
            var part = ids.subList(start, Math.min(start + 200, ids.size()));
            String in = " IN (" + String.join(",", Collections.nCopies(part.size(), "?")) + ")"; Object[] args = part.toArray();
            var values = new HashMap<String, Map<String, List<String>>>(); var cells = new HashMap<String, Map<String, SubmissionComparison.Cell>>();
            var labels = new HashMap<String, Map<String, String>>();
            jdbc.query("SELECT response_id, question_id, question_label, display_value FROM survey_answer WHERE response_id" + in + " ORDER BY response_id, question_index, item_index", rs -> {
                values.computeIfAbsent(rs.getString(1), k -> new LinkedHashMap<>()).computeIfAbsent(rs.getString(2), k -> new ArrayList<>()).add(rs.getString(4));
                labels.computeIfAbsent(rs.getString(1), k -> new HashMap<>()).put(rs.getString(2), rs.getString(3));
            }, args);
            jdbc.query("SELECT response_id, question_id, question_label, answer_state FROM survey_question_state WHERE response_id" + in + " ORDER BY response_id, question_index", rs -> {
                cells.computeIfAbsent(rs.getString(1), k -> new LinkedHashMap<>()).put(question(rs.getString(2)), new SubmissionComparison.Cell(rs.getString(3),
                        SubmissionComparison.text(values.getOrDefault(rs.getString(1), Map.of()).get(rs.getString(2)), rs.getString(4)), true));
            }, args);
            // Los envíos antiguos no registraron estados: se muestran solo los valores que sí tienen.
            values.forEach((id, all) -> all.forEach((question, texts) -> cells.computeIfAbsent(id, k -> new LinkedHashMap<>())
                    .putIfAbsent(question(question), new SubmissionComparison.Cell(labels.get(id).get(question), SubmissionComparison.text(texts, null), true))));
            var sources = new HashMap<String, Map<String, Object>>();
            jdbc.queryForList("SELECT i.response_id, i.batch_id, i.row_number, i.raw_row_json, i.evidence_json, b.file_name, m.mapping_json FROM csv_import_row i "
                    + "JOIN csv_import_batch b ON b.id = i.batch_id JOIN csv_import_mapping m ON m.id = i.mapping_id AND m.batch_id = i.batch_id WHERE i.response_id" + in, args)
                    .forEach(row -> sources.put((String) row.get("response_id"), row));
            jdbc.query("SELECT id, submitted_at FROM survey_response WHERE id" + in, rs -> {
                String id = rs.getString(1); var own = cells.computeIfAbsent(id, k -> new LinkedHashMap<>()); var source = sources.get(id);
                if (source == null) {
                    result.put(id, new SubmissionComparison.Member(id, id, null, null, rs.getObject(2, OffsetDateTime.class), counts.test(id), own));
                    return;
                }
                var mapping = CanonicalJson.read((String) source.get("mapping_json"), CsvImportService.Mapping.class);
                own.putAll(sourceCells(headers((String) source.get("batch_id")), CanonicalJson.read((String) source.get("raw_row_json"), List.class), mapping));
                result.put(id, new SubmissionComparison.Member(id, id, ((Number) source.get("row_number")).intValue(), (String) source.get("file_name"),
                        date((String) CanonicalJson.read((String) source.get("evidence_json"), Map.class).get("external_date")), counts.test(id), own));
            }, args);
        }
        return result;
    }

    public static String question(String id) { return "pregunta:" + id; }

    /** Columnas con datos que ninguna pregunta usa: fecha, identificador, contacto de la plataforma y otras. */
    public static Map<String, SubmissionComparison.Cell> sourceCells(List<String> headers, List<?> cells, CsvImportService.Mapping mapping) {
        var used = new HashSet<Integer>(); mapping.columns().forEach(column -> used.add(column.index()));
        var result = new LinkedHashMap<String, SubmissionComparison.Cell>();
        for (int c = 0; c < headers.size() && c < cells.size(); c++) {
            if (used.contains(c) || !(cells.get(c) instanceof String value) || value.isBlank()) continue;
            String header = Objects.toString(headers.get(c), "").strip();
            if (ImportAdaptationService.ignorable(header, List.of(value.strip()))) continue;
            result.putIfAbsent("columna:" + DuplicateReviewService.normalized(header), new SubmissionComparison.Cell(header.isEmpty() ? "Columna " + (c + 1) : header, shown(header, value.strip()), false));
        }
        return result;
    }

    /** Las horas de Forms llegan de Excel como número de serie; se muestran como fecha. */
    private static String shown(String header, String value) {
        if (!TIME_HEADERS.contains(ImportSuggestions.normalize(header))) return value;
        try { return SubmissionComparison.shown(OffsetDateTime.parse(ImportSuggestions.externalDate(value, true))); }
        catch (IllegalArgumentException | java.time.format.DateTimeParseException ex) { return value; }
    }
    private static final Set<String> TIME_HEADERS = Set.of("hora de inicio", "start time", "hora de finalizacion", "completion time", "marca temporal", "timestamp", "fecha externa");

    /** Fecha externa ya interpretada al importar, o null si la fuente no la trae. */
    public static OffsetDateTime date(String external) {
        if (external == null || external.isBlank()) return null;
        try { return OffsetDateTime.parse(external.strip()); } catch (java.time.format.DateTimeParseException ex) { return null; }
    }
}
