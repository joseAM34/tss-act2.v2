package bo.edu.umss.mercado.response;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.data.CaptureTimeline;
import bo.edu.umss.mercado.importing.ImportCoincidences;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * CP-C4-38: control de envíos duplicados.
 * <ul>
 * <li>Un envío público idéntico a otro de la misma encuesta (todas sus respuestas iguales) se rechaza antes de
 * guardarse: no aporta información nueva, así que no es otra participación ({@link #identicalTo}).</li>
 * <li>Coincidir en un dato de contacto (correo, teléfono, LinkedIn, nombre o usuario) o en casi todas las respuestas
 * solo se marca para revisión administrativa: puede ser una corrección u otra persona de la misma organización.</li>
 * <li>Si el administrador confirma un duplicado, ese envío deja de contar en los conjuntos que se preparen después
 * de la decisión ({@link #confirmedAt}). Nada se borra ni se fusiona y cada decisión queda como revisión.</li>
 * </ul>
 */
@Service
public class DuplicateReviewService {
    public static final String IDENTICAL = "Todas las respuestas";
    public static final String SIMILAR = "Casi todas las respuestas";
    public static final String IDENTICAL_REJECTED = "Ya existe un envío con exactamente las mismas respuestas en esta encuesta, "
            + "así que este no se guardó para evitar un duplicado.";
    /** Con menos preguntas respondidas, coincidir en todo es demasiado probable para avisar o rechazar. */
    static final int MIN_IDENTICAL_QUESTIONS = 3;
    /** «Casi todas»: al menos 10 preguntas respondidas por alguno de los dos y el 90 % o más con el mismo valor. */
    static final int MIN_SIMILAR_QUESTIONS = 10;
    static final double SIMILAR_SHARE = 0.9;

    public record Signal(String field, String value) {}
    public record Review(String id, String responseId, String matchedResponseId, String surveyTitle, String version,
                         OffsetDateTime submittedAt, OffsetDateTime matchedSubmittedAt, List<Signal> signals,
                         String status, String excludedResponseId, String reviewedBy, OffsetDateTime reviewedAt) {
        /** Para mostrar qué envío dejó de contar. */
        public boolean previousExcluded() { return matchedResponseId.equals(excludedResponseId); }
    }

    private final JdbcTemplate jdbc;
    public DuplicateReviewService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** Registra coincidencias del envío indicado con envíos anteriores de su misma encuesta. Devuelve cuántas registró. */
    @Transactional
    public int detect(String responseId) {
        var answers = scopedAnswers(responseId);
        var own = answers.get(responseId);
        if (own == null) return 0;
        var ownSignals = signals(own);
        int created = 0;
        var now = CaptureTimeline.now();
        for (var other : answers.entrySet()) {
            if (other.getKey().equals(responseId)) continue;
            var theirs = signals(other.getValue());
            var shared = new ArrayList<Signal>();
            ownSignals.forEach((key, shown) -> { if (theirs.containsKey(key)) shared.add(new Signal(key.field(), shown)); });
            if (shared.stream().noneMatch(s -> s.field().equals(IDENTICAL))) {
                var similar = similarity(own, other.getValue());
                if (similar != null) shared.add(similar);
            }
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

    /** Otro envío de la misma encuesta con exactamente las mismas respuestas, si las respondidas son al menos tres. */
    public Optional<String> identicalTo(String responseId) {
        var answers = scopedAnswers(responseId);
        String own = identity(answers.getOrDefault(responseId, List.of()));
        if (own == null) return Optional.empty();
        return answers.entrySet().stream().filter(e -> !e.getKey().equals(responseId))
                .filter(e -> own.equals(identity(e.getValue()))).map(Map.Entry::getKey).findFirst();
    }

    /** Respuestas (pregunta, etiqueta, valor) de los envíos de la misma encuesta que el indicado, incluido él. */
    private Map<String, List<String[]>> scopedAnswers(String responseId) {
        var rows = jdbc.queryForList("SELECT dynamic_survey_id, survey_slug FROM survey_response WHERE id = ?", responseId);
        if (rows.isEmpty()) return Map.of();
        Object survey = rows.getFirst().get("dynamic_survey_id");
        // Las encuestas administrables se comparan entre todas sus versiones; el catálogo inicial, por su slug.
        // Los envíos de la simulación de respuestas no son participaciones: no rechazan ni marcan a un envío real.
        String scope = (survey != null ? "r.dynamic_survey_id = ?" : "r.survey_slug = ? AND r.dynamic_survey_id IS NULL")
                + " AND NOT EXISTS (SELECT 1 FROM response_simulation_member s WHERE s.response_id = r.id)";
        var answers = new LinkedHashMap<String, List<String[]>>();
        answers.put(responseId, new ArrayList<>());
        jdbc.query("""
                SELECT a.response_id, a.question_id, a.question_label, a.answer_value FROM survey_answer a
                JOIN survey_response r ON r.id = a.response_id WHERE %s
                ORDER BY a.response_id, a.question_index, a.item_index
                """.formatted(scope), rs -> {
            answers.computeIfAbsent(rs.getString(1), k -> new ArrayList<>())
                    .add(new String[]{rs.getString(2), rs.getString(3), rs.getString(4)});
        }, survey != null ? survey : rows.getFirst().get("survey_slug"));
        return answers;
    }

    /** Clave comparable → valor mostrado. */
    static Map<Signal, String> signals(List<String[]> answers) {
        var result = new LinkedHashMap<Signal, String>();
        for (var answer : answers) {
            String kind = ImportCoincidences.kind(answer[0], answer[1]);
            String comparable = ImportCoincidences.signalValue(kind, answer[2]);
            if (comparable != null) result.putIfAbsent(new Signal(kind, comparable), answer[2].strip());
        }
        String identity = identity(answers);
        if (identity != null) result.put(new Signal(IDENTICAL, identity), grouped(answers).size() + " preguntas con el mismo valor");
        return result;
    }

    /** Huella de todas las respuestas; mayúsculas y espacios repetidos no distinguen un texto de otro. */
    static String identity(List<String[]> answers) {
        var all = grouped(answers);
        return all.size() >= MIN_IDENTICAL_QUESTIONS ? CanonicalJson.hash(all) : null;
    }

    private static TreeMap<String, List<String>> grouped(List<String[]> answers) {
        var all = new TreeMap<String, List<String>>();
        for (var answer : answers) all.computeIfAbsent(answer[0], k -> new ArrayList<>()).add(normalized(answer[2]));
        all.values().forEach(Collections::sort);
        return all;
    }

    private static String normalized(String value) {
        return value == null ? "" : value.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /** Señal «casi todas las respuestas» cuando coinciden al menos el 90 % de las preguntas respondidas por alguno. */
    static Signal similarity(List<String[]> own, List<String[]> theirs) {
        var a = grouped(own);
        var b = grouped(theirs);
        var union = new TreeSet<>(a.keySet());
        union.addAll(b.keySet());
        if (union.size() < MIN_SIMILAR_QUESTIONS) return null;
        long same = union.stream().filter(q -> Objects.equals(a.get(q), b.get(q))).count();
        if (same == union.size() || same < SIMILAR_SHARE * union.size()) return null;
        return new Signal(SIMILAR, same + " de " + union.size() + " preguntas con el mismo valor");
    }

    public long pendingCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM response_duplicate_review WHERE status = 'PENDIENTE'", Long.class);
    }

    public List<Review> pending() {
        return reviews("d.status = 'PENDIENTE' ORDER BY d.created_at DESC, d.id");
    }

    public List<Review> reviewed() {
        return reviews("d.status <> 'PENDIENTE' ORDER BY d.reviewed_at DESC, d.id");
    }

    private List<Review> reviews(String condition) {
        return jdbc.query("""
                SELECT d.id, d.response_id, d.matched_response_id, d.signals_json, d.status, d.reviewed_by, d.reviewed_at,
                       v.title, v.version_code, r.submitted_at, m.submitted_at AS matched_at,
                       (SELECT x.excluded_response_id FROM response_duplicate_decision x WHERE x.review_id = d.id
                        ORDER BY x.revision_order DESC LIMIT 1) AS excluded_id
                FROM response_duplicate_review d
                JOIN survey_response r ON r.id = d.response_id JOIN survey_response m ON m.id = d.matched_response_id
                LEFT JOIN survey_version v ON v.id = r.publication_version_id
                WHERE %s LIMIT 200
                """.formatted(condition), (rs, i) -> new Review(rs.getString("id"), rs.getString("response_id"), rs.getString("matched_response_id"),
                Objects.toString(rs.getString("title"), "Encuesta"), Objects.toString(rs.getString("version_code"), ""),
                local(rs.getObject("submitted_at", OffsetDateTime.class)), local(rs.getObject("matched_at", OffsetDateTime.class)),
                Arrays.stream(CanonicalJson.read(rs.getString("signals_json"), Signal[].class)).toList(),
                rs.getString("status"), rs.getString("excluded_id"), rs.getString("reviewed_by"), local(rs.getObject("reviewed_at", OffsetDateTime.class))));
    }

    /** Hora de recepción en Bolivia, como el resto de filtros y reportes. */
    private static OffsetDateTime local(OffsetDateTime value) {
        return value == null ? null : value.atZoneSameInstant(java.time.ZoneId.of("America/La_Paz")).toOffsetDateTime();
    }

    /**
     * Registra una decisión como nueva revisión. {@code excluded} indica qué envío del par deja de contar si es duplicado:
     * NUEVO (el que originó el aviso, por omisión) o ANTERIOR. Se puede cambiar de opinión; nunca se borra un envío.
     */
    @Transactional
    public void decide(String id, String decision, String excluded, String actor) {
        if (!Set.of("DUPLICADO", "DISTINTOS").contains(decision))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Decisión no válida.");
        var rows = jdbc.queryForList("SELECT response_id, matched_response_id FROM response_duplicate_review WHERE id = ? FOR UPDATE", id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La coincidencia no existe.");
        String excludedId = null;
        if (decision.equals("DUPLICADO")) {
            excludedId = switch (Objects.toString(excluded, "NUEVO")) {
                case "NUEVO" -> (String) rows.getFirst().get("response_id");
                case "ANTERIOR" -> (String) rows.getFirst().get("matched_response_id");
                default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indica qué envío deja de contar.");
            };
        }
        var latest = jdbc.queryForList("SELECT decision, excluded_response_id FROM response_duplicate_decision WHERE review_id = ? ORDER BY revision_order DESC LIMIT 1", id);
        if (!latest.isEmpty() && decision.equals(latest.getFirst().get("decision")) && Objects.equals(excludedId, latest.getFirst().get("excluded_response_id")))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Esa decisión ya está registrada.");
        var now = CaptureTimeline.now();
        jdbc.update("INSERT INTO response_duplicate_decision (id, review_id, decision, excluded_response_id, actor, created_at) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID().toString(), id, decision, excludedId, actor, now);
        jdbc.update("UPDATE response_duplicate_review SET status = ?, reviewed_by = ?, reviewed_at = ? WHERE id = ?", decision, actor, now, id);
    }

    /** Cuántos envíos de la versión excluye hoy un duplicado confirmado (para avisarlo junto a los resultados). */
    public long confirmedCount(String versionId) {
        var survey = jdbc.queryForList("SELECT survey_id FROM survey_version WHERE id = ?", String.class, versionId);
        if (survey.isEmpty()) return 0;
        var excluded = confirmedAt(survey.getFirst(), CaptureTimeline.now()).keySet();
        if (excluded.isEmpty()) return 0;
        return jdbc.queryForList("SELECT id FROM survey_response WHERE publication_version_id = ?", String.class, versionId)
                .stream().filter(excluded::contains).count();
    }

    /**
     * Envíos de la encuesta que un duplicado confirmado excluye en el corte indicado, con la referencia de la decisión.
     * Usa la última decisión de cada coincidencia registrada hasta el corte, así un corte pasado se reproduce igual.
     */
    public Map<String, Map<String, Object>> confirmedAt(String surveyId, OffsetDateTime cutoff) {
        var latest = new LinkedHashMap<String, Map<String, Object>>();
        jdbc.queryForList("""
                SELECT x.id, x.review_id, x.decision, x.excluded_response_id, x.actor FROM response_duplicate_decision x
                JOIN response_duplicate_review d ON d.id = x.review_id JOIN survey_response r ON r.id = d.response_id
                WHERE r.dynamic_survey_id = ? AND x.created_at <= ? ORDER BY x.revision_order DESC
                """, surveyId, cutoff).forEach(row -> latest.putIfAbsent((String) row.get("review_id"), row));
        var excluded = new TreeMap<String, Map<String, Object>>();
        for (var row : latest.values()) {
            if (!"DUPLICADO".equals(row.get("decision"))) continue;
            var content = new TreeMap<String, Object>();
            content.put("decision", "DUPLICADO"); content.put("excluded_response_id", row.get("excluded_response_id")); content.put("actor", row.get("actor"));
            var reference = new LinkedHashMap<String, Object>();
            reference.put("id", row.get("id")); reference.put("review_id", row.get("review_id")); reference.put("hash", CanonicalJson.hash(content));
            excluded.putIfAbsent((String) row.get("excluded_response_id"), reference);
        }
        return excluded;
    }
}
