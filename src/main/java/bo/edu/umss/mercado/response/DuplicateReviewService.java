package bo.edu.umss.mercado.response;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.importing.ImportCoincidences;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * CP-C4-38: marca envíos públicos que coinciden con otro envío de la misma encuesta en un dato de contacto
 * (correo, teléfono, LinkedIn, nombre o usuario) o en todas sus respuestas. Solo registra el aviso para revisión
 * administrativa: no borra, no fusiona y no excluye envíos, porque una coincidencia no demuestra la misma persona.
 */
@Service
public class DuplicateReviewService {
    public static final String IDENTICAL = "Todas las respuestas";
    /** Con menos preguntas respondidas, coincidir en todo es demasiado probable para avisar. */
    static final int MIN_IDENTICAL_QUESTIONS = 3;

    public record Signal(String field, String value) {}
    public record Pending(String id, String responseId, String matchedResponseId, String surveyTitle, String version,
                          OffsetDateTime submittedAt, OffsetDateTime matchedSubmittedAt, List<Signal> signals) {}

    private final JdbcTemplate jdbc;
    public DuplicateReviewService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** Registra coincidencias del envío indicado con envíos anteriores de su misma encuesta. Devuelve cuántas registró. */
    @Transactional
    public int detect(String responseId) {
        var survey = jdbc.queryForList("SELECT dynamic_survey_id FROM survey_response WHERE id = ?", String.class, responseId);
        if (survey.isEmpty() || survey.getFirst() == null) return 0;
        var answers = new LinkedHashMap<String, List<String[]>>();
        jdbc.query("""
                SELECT a.response_id, a.question_id, a.question_label, a.answer_value FROM survey_answer a
                JOIN survey_response r ON r.id = a.response_id WHERE r.dynamic_survey_id = ?
                ORDER BY a.response_id, a.question_index, a.item_index
                """, rs -> {
            answers.computeIfAbsent(rs.getString(1), k -> new ArrayList<>())
                    .add(new String[]{rs.getString(2), rs.getString(3), rs.getString(4)});
        }, survey.getFirst());
        var own = answers.getOrDefault(responseId, List.of());
        var ownSignals = signals(own);
        if (ownSignals.isEmpty()) return 0;
        int created = 0;
        var now = OffsetDateTime.now(ZoneOffset.UTC);
        for (var other : answers.entrySet()) {
            if (other.getKey().equals(responseId)) continue;
            var theirs = signals(other.getValue());
            var shared = new ArrayList<Signal>();
            ownSignals.forEach((key, shown) -> { if (theirs.containsKey(key)) shared.add(new Signal(key.field(), shown)); });
            if (shared.isEmpty()) continue;
            created += jdbc.update("""
                    INSERT INTO response_duplicate_review (id, response_id, matched_response_id, signals_json, status, created_at)
                    SELECT ?, ?, ?, ?, 'PENDIENTE', ? WHERE NOT EXISTS (SELECT 1 FROM response_duplicate_review
                    WHERE (response_id = ? AND matched_response_id = ?) OR (response_id = ? AND matched_response_id = ?))
                    """, UUID.randomUUID().toString(), responseId, other.getKey(), CanonicalJson.json(shared), now,
                    responseId, other.getKey(), other.getKey(), responseId);
        }
        return created;
    }

    /** Clave comparable → valor mostrado. */
    static Map<Signal, String> signals(List<String[]> answers) {
        var result = new LinkedHashMap<Signal, String>();
        var all = new TreeMap<String, List<String>>();
        for (var answer : answers) {
            all.computeIfAbsent(answer[0], k -> new ArrayList<>()).add(answer[2]);
            String kind = ImportCoincidences.kind(answer[0], answer[1]);
            String comparable = ImportCoincidences.signalValue(kind, answer[2]);
            if (comparable != null) result.putIfAbsent(new Signal(kind, comparable), answer[2].strip());
        }
        if (all.size() >= MIN_IDENTICAL_QUESTIONS)
            result.put(new Signal(IDENTICAL, CanonicalJson.hash(all)), all.size() + " preguntas con el mismo valor");
        return result;
    }

    public long pendingCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM response_duplicate_review WHERE status = 'PENDIENTE'", Long.class);
    }

    public List<Pending> pending() {
        return jdbc.query("""
                SELECT d.id, d.response_id, d.matched_response_id, d.signals_json, v.title, v.version_code,
                       r.submitted_at, m.submitted_at AS matched_at
                FROM response_duplicate_review d
                JOIN survey_response r ON r.id = d.response_id JOIN survey_response m ON m.id = d.matched_response_id
                LEFT JOIN survey_version v ON v.id = r.publication_version_id
                WHERE d.status = 'PENDIENTE' ORDER BY d.created_at DESC, d.id LIMIT 200
                """, (rs, i) -> new Pending(rs.getString("id"), rs.getString("response_id"), rs.getString("matched_response_id"),
                Objects.toString(rs.getString("title"), "Encuesta"), Objects.toString(rs.getString("version_code"), ""),
                local(rs.getObject("submitted_at", OffsetDateTime.class)), local(rs.getObject("matched_at", OffsetDateTime.class)),
                Arrays.stream(CanonicalJson.read(rs.getString("signals_json"), Signal[].class)).toList()));
    }

    /** Hora de recepción en Bolivia, como el resto de filtros y reportes. */
    private static OffsetDateTime local(OffsetDateTime value) {
        return value == null ? null : value.atZoneSameInstant(java.time.ZoneId.of("America/La_Paz")).toOffsetDateTime();
    }

    @Transactional
    public void decide(String id, String status, String actor) {
        if (!Set.of("DUPLICADO", "DISTINTOS").contains(status))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Decisión no válida.");
        int updated = jdbc.update("UPDATE response_duplicate_review SET status = ?, reviewed_by = ?, reviewed_at = ? WHERE id = ? AND status = 'PENDIENTE'",
                status, actor, OffsetDateTime.now(ZoneOffset.UTC), id);
        if (updated == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "Esta coincidencia ya fue revisada o no existe.");
    }
}
