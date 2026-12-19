package bo.edu.umss.mercado.importing;

import bo.edu.umss.mercado.survey.DraftSurveyService;
import bo.edu.umss.mercado.survey.SurveyPublicationService;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Adapts a survey to a source file that did not collect some of its questions. The published version is never
 * modified: a successor version without those questions is published (not activated) and the same original
 * file is registered as a new batch for it. No answer is invented for the removed questions.
 */
@Service
public class ImportAdaptationService {
    public record Adaptation(String versionId, String batchId, Set<String> removed) {}
    private final CsvImportService imports;
    private final SurveyPublicationService publications;
    private final DraftSurveyService drafts;
    private final JdbcTemplate jdbc;
    public ImportAdaptationService(CsvImportService imports, SurveyPublicationService publications, DraftSurveyService drafts, JdbcTemplate jdbc) {
        this.imports = imports; this.publications = publications; this.drafts = drafts; this.jdbc = jdbc;
    }

    /** A source column without a question, with the type inferred from its observed values. */
    public record ExtraColumn(int index, String header, String suggestedType, List<String> sample, int filled) {
        public ExtraColumn { sample = List.copyOf(sample); }
    }
    public static final List<String> EXTRA_TYPES = List.of("text", "textarea", "number", "email", "radio");

    public static List<ExtraColumn> extraColumns(List<List<String>> table, Set<Integer> used) {
        var result = new ArrayList<ExtraColumn>();
        if (table.isEmpty()) return result;
        var headers = table.getFirst();
        for (int c = 0; c < headers.size(); c++) {
            if (used.contains(c) || headers.get(c) == null || headers.get(c).isBlank() || CsvImportService.platformEmailHeader(headers.get(c))) continue;
            var values = values(table, c);
            result.add(new ExtraColumn(c, headers.get(c).strip(), infer(values), values.stream().distinct().limit(3).toList(), values.size()));
        }
        return result;
    }

    private static List<String> values(List<List<String>> table, int column) {
        var values = new ArrayList<String>();
        for (int r = 1; r < table.size(); r++) {
            var row = table.get(r);
            String v = column < row.size() && row.get(column) != null ? row.get(column).strip() : "";
            if (!v.isEmpty()) values.add(v);
        }
        return values;
    }

    static String infer(List<String> values) {
        if (values.isEmpty()) return "text";
        if (values.stream().allMatch(v -> v.matches("\\d{1,9}"))) return "number";
        if (values.stream().allMatch(v -> v.length() <= 254 && v.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+"))) return "email";
        long distinct = values.stream().distinct().count();
        if (distinct <= 12 && distinct < values.size() && values.stream().allMatch(v -> v.length() <= 200)) return "radio";
        return values.stream().anyMatch(v -> v.length() > 200 || v.contains("\n")) ? "textarea" : "text";
    }

    static String questionId(String header, Set<String> taken) {
        String base = java.text.Normalizer.normalize(header, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (base.isEmpty() || !Character.isLetter(base.charAt(0))) base = "col_" + base;
        if (base.length() > 50) base = base.substring(0, 50).replaceAll("_+$", "");
        if (Set.of("consent", "formtoken").contains(base)) base = "col_" + base;
        String id = base; int n = 2;
        while (taken.contains(id)) id = base + "_" + n++;
        taken.add(id);
        return id;
    }

    /**
     * Publishes a successor with one new question per selected source column, in a final section, and registers
     * the same original as a new batch. Options of a new choice question are the observed values, coded OBS_.
     */
    @Transactional
    public Adaptation withExtraColumns(String batchId, Map<Integer, String> types, Set<Integer> used, String actor) {
        if (types == null || types.isEmpty()) throw new IllegalArgumentException("Selecciona al menos una columna para crear su pregunta.");
        var batch = imports.batch(batchId);
        var version = publications.get(batch.versionId());
        if (!version.status().equals("PUBLICADA")) throw new ResponseStatusException(HttpStatus.GONE, "La versión está cerrada.");
        var available = new HashMap<Integer, ExtraColumn>();
        extraColumns(batch.table(), used).forEach(c -> available.put(c.index(), c));
        var taken = new HashSet<String>();
        version.content().definition().questions().forEach(q -> taken.add(q.id()));
        var added = new ArrayList<bo.edu.umss.mercado.survey.Question>();
        for (var entry : new TreeMap<>(types).entrySet()) {
            var column = available.get(entry.getKey());
            if (column == null) throw new IllegalArgumentException("La columna elegida ya está relacionada o no existe en el archivo.");
            String type = entry.getValue();
            if (!EXTRA_TYPES.contains(type)) throw new IllegalArgumentException("Tipo de pregunta no admitido para la columna «" + column.header() + "».");
            var options = new ArrayList<bo.edu.umss.mercado.survey.Question.Option>();
            if (type.equals("radio")) {
                var observed = new LinkedHashSet<>(values(batch.table(), column.index()));
                if (observed.isEmpty() || observed.size() > 100)
                    throw new IllegalArgumentException("La columna «" + column.header() + "» necesita entre 1 y 100 valores distintos para ser de selección única.");
                for (String label : observed)
                    options.add(new bo.edu.umss.mercado.survey.Question.Option("OBS_" + bo.edu.umss.mercado.data.CanonicalJson.hash(label).substring(0, 12), label));
            }
            added.add(new bo.edu.umss.mercado.survey.Question(questionId(column.header(), taken), "Columnas adicionales del archivo", column.header().length() > 2000 ? column.header().substring(0, 2000) : column.header(), type,
                    false, options, null, null, 0, 1, "", null, null));
        }
        requireNoDraft(version.surveyId());
        String successor = publications.successor(batch.versionId(), actor);
        String note = "Versión ampliada con columnas del archivo «" + batch.fileName() + "» a partir de " + version.code()
                + ": las preguntas nuevas toman el enunciado del encabezado y, si son de selección, los valores observados como opciones.";
        drafts.extendForImport(successor, drafts.get(successor).revision(), "Columnas adicionales del archivo", added, note, actor);
        publications.publish(successor, drafts.get(successor).revision(), actor);
        String newBatch = imports.upload(successor, batch.fileName(), imports.original(batchId), batch.delimiter(), batch.platform(), actor);
        var ids = new LinkedHashSet<String>(); added.forEach(q -> ids.add(q.id()));
        return new Adaptation(successor, newBatch, ids);
    }

    private void requireNoDraft(String surveyId) {
        var draft = jdbc.queryForList("SELECT draft_version_id FROM survey WHERE id = ?", String.class, surveyId);
        if (!draft.isEmpty() && draft.getFirst() != null)
            throw new IllegalArgumentException("La encuesta ya tiene un borrador en edición. Publícalo o descártalo antes de adaptar la encuesta al archivo.");
    }

    @Transactional
    public Adaptation withoutMissingQuestions(String batchId, Set<String> missing, String actor) {
        var batch = imports.batch(batchId);
        var version = publications.get(batch.versionId());
        if (!version.status().equals("PUBLICADA")) throw new ResponseStatusException(HttpStatus.GONE, "La versión está cerrada.");
        var draft = jdbc.queryForList("SELECT draft_version_id FROM survey WHERE id = ?", String.class, version.surveyId());
        if (!draft.isEmpty() && draft.getFirst() != null)
            throw new IllegalArgumentException("La encuesta ya tiene un borrador en edición. Publícalo o descártalo antes de adaptar la encuesta al archivo.");
        String successor = publications.successor(batch.versionId(), actor);
        String note = "Versión adaptada al archivo «" + batch.fileName() + "» a partir de " + version.code()
                + ": se quitaron preguntas que la fuente no recogió. No se asignaron respuestas a esas preguntas.";
        var removed = drafts.adaptForImport(successor, drafts.get(successor).revision(), missing, note, actor);
        publications.publish(successor, drafts.get(successor).revision(), actor);
        String newBatch = imports.upload(successor, batch.fileName(), imports.original(batchId), batch.delimiter(), batch.platform(), actor);
        return new Adaptation(successor, newBatch, removed);
    }
}
