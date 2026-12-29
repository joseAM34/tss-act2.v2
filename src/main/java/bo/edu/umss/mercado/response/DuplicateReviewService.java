package bo.edu.umss.mercado.response;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.data.CaptureTimeline;
import bo.edu.umss.mercado.importing.ImportCoincidences;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;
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
 * <li>Las filas importadas no se rechazan: se avisa antes de confirmar la importación y las coincidencias quedan
 * registradas aquí ({@link #register}). Los envíos relacionados se revisan juntos, como un {@link Group}.</li>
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
    public static final String ONE_COUNTS = "Al menos un envío de cada grupo de repetidos debe contar en los resultados.";
    /** Con menos preguntas respondidas, coincidir en todo es demasiado probable para avisar o rechazar. */
    static final int MIN_IDENTICAL_QUESTIONS = 3;
    /** «Casi todas»: al menos 10 preguntas respondidas por alguno de los dos y el 90 % o más con el mismo valor. */
    static final int MIN_SIMILAR_QUESTIONS = 10;
    static final double SIMILAR_SHARE = 0.9;

    public record Signal(String field, String value) {}
    /** Coincidencia registrada entre dos envíos, con su última decisión. */
    private record Pair(String id, String responseId, String matchedResponseId, String signalsJson, String status, String excludedResponseId,
                        String reviewedBy, OffsetDateTime reviewedAt, String surveyTitle, String surveyId) {
        boolean pending() { return status.equals("PENDIENTE"); }
        List<Signal> signals() { return List.of(CanonicalJson.read(signalsJson, Signal[].class)); }
        List<String> ends() { return List.of(matchedResponseId, responseId); }
    }
    /** Envíos relacionados entre sí, con todos sus datos lado a lado y la última decisión registrada. */
    public record Group(String surveyTitle, List<Signal> signals, SubmissionComparison.Comparison comparison, boolean pending,
                        String reviewedBy, OffsetDateTime reviewedAt) {
        public int size() { return comparison.members().size(); }
        public List<String> fields() { return signals.stream().map(Signal::field).distinct().toList(); }
    }
    public record Groups(int pendingTotal, int reviewedTotal, List<Group> pending, List<Group> reviewed) {}
    /** Situación de unos envíos concretos: grupos relacionados, cuántos faltan decidir y cuántos envíos no cuentan. */
    public record Situation(int groups, int submissions, int pendingGroups, int uncounted) {}
    /** Grupos que se muestran con todos sus datos en cada lista; el resto se cuenta y aparece al resolver los primeros. */
    static final int SHOWN_GROUPS = 40;

    private final JdbcTemplate jdbc;
    private final StoredSubmissions stored;
    public DuplicateReviewService(JdbcTemplate jdbc) { this.jdbc = jdbc; this.stored = new StoredSubmissions(jdbc); }
    public StoredSubmissions stored() { return stored; }

    /** Registra coincidencias del envío indicado con los demás envíos de su misma encuesta. Devuelve cuántas registró. */
    @Transactional
    public int detect(String responseId) {
        var scope = stored.scopeOf(responseId);
        if (scope.isEmpty()) return 0;
        var submissions = stored.load(scope.get(), null);
        var own = submissions.stream().filter(s -> s.key().equals(responseId)).findFirst();
        if (own.isEmpty()) return 0;
        var ownSignals = signals(own.get(), MIN_IDENTICAL_QUESTIONS);
        int created = 0;
        var now = CaptureTimeline.now();
        for (var other : submissions) {
            if (other.key().equals(responseId)) continue;
            var theirs = signals(other, MIN_IDENTICAL_QUESTIONS);
            var shared = new ArrayList<Signal>();
            ownSignals.forEach((key, shown) -> { if (theirs.containsKey(key)) shared.add(new Signal(key.field(), shown)); });
            if (shared.stream().noneMatch(s -> s.field().equals(IDENTICAL))) {
                var similar = similarity(own.get().answers(), other.answers());
                if (similar != null) shared.add(similar);
            }
            if (!shared.isEmpty()) created += insert(responseId, other.key(), shared, now);
        }
        return created;
    }

    /**
     * Registra las coincidencias en las que participa alguno de los envíos recién importados de una encuesta.
     * Solo deja avisos pendientes: no cambia qué envíos cuentan.
     */
    @Transactional
    public int register(Collection<String> responseIds) {
        if (responseIds.isEmpty()) return 0;
        var scope = stored.scopeOf(responseIds.iterator().next());
        return scope.isEmpty() ? 0 : register(stored.load(scope.get(), null), Set.copyOf(responseIds));
    }

    /** Busca coincidencias entre todos los envíos guardados y registra las que faltaban. Devuelve cuántos grupos pendientes hay. */
    @Transactional
    public int scan(boolean importedSurveysOnly) {
        for (var scope : stored.scopes(importedSurveysOnly)) {
            var submissions = stored.load(scope, null);
            register(submissions, submissions.stream().map(SubmissionMatcher.Submission::key).collect(Collectors.toSet()));
        }
        return pendingGroupCount();
    }

    private int register(List<SubmissionMatcher.Submission> submissions, Set<String> fresh) {
        int created = 0;
        var now = CaptureTimeline.now();
        for (var link : SubmissionMatcher.links(submissions, fresh)) created += insert(link.second(), link.first(), link.signals(), now);
        return created;
    }

    private int insert(String responseId, String matchedId, List<Signal> signals, OffsetDateTime now) {
        return jdbc.update("""
                INSERT INTO response_duplicate_review (id, response_id, matched_response_id, signals_json, status, created_at)
                SELECT ?, ?, ?, ?, 'PENDIENTE', ? WHERE NOT EXISTS (SELECT 1 FROM response_duplicate_review
                WHERE (response_id = ? AND matched_response_id = ?) OR (response_id = ? AND matched_response_id = ?))
                """, UUID.randomUUID().toString(), responseId, matchedId, CanonicalJson.json(signals), now, responseId, matchedId, matchedId, responseId);
    }

    /** Otro envío de la misma encuesta con exactamente las mismas respuestas, si las respondidas son al menos tres. */
    public Optional<String> identicalTo(String responseId) {
        var answers = stored.scopeOf(responseId).map(stored::answers).orElse(Map.of());
        String own = identity(answers.getOrDefault(responseId, List.of()));
        if (own == null) return Optional.empty();
        return answers.entrySet().stream().filter(e -> !e.getKey().equals(responseId))
                .filter(e -> own.equals(identity(e.getValue()))).map(Map.Entry::getKey).findFirst();
    }

    /** Clave comparable → valor mostrado. */
    static Map<Signal, String> signals(SubmissionMatcher.Submission submission, int minIdentical) {
        var result = new LinkedHashMap<Signal, String>();
        for (var answer : submission.answers()) add(result, ImportCoincidences.kind(answer[0], answer[1]), answer[2]);
        for (var contact : submission.contacts()) add(result, ImportCoincidences.kind(contact[0], ""), contact[1]);
        var all = grouped(submission.answers());
        if (all.size() >= minIdentical) result.put(new Signal(IDENTICAL, CanonicalJson.hash(all)), all.size() + " preguntas con el mismo valor");
        return result;
    }
    private static void add(Map<Signal, String> signals, String kind, String value) {
        String comparable = ImportCoincidences.signalValue(kind, value);
        if (comparable != null) signals.putIfAbsent(new Signal(kind, comparable), value.strip());
    }

    /** Huella de todas las respuestas; mayúsculas y espacios repetidos no distinguen un texto de otro. */
    static String identity(List<String[]> answers) {
        var all = grouped(answers);
        return all.size() >= MIN_IDENTICAL_QUESTIONS ? CanonicalJson.hash(all) : null;
    }

    static TreeMap<String, List<String>> grouped(List<String[]> answers) {
        var all = new TreeMap<String, List<String>>();
        for (var answer : answers) all.computeIfAbsent(answer[0], k -> new ArrayList<>()).add(normalized(answer[2]));
        all.values().forEach(Collections::sort);
        return all;
    }

    static String normalized(String value) {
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

    /** Grupos con alguna coincidencia sin decidir. Es lo que anuncia la barra de administración. */
    public int pendingGroupCount() { return pendingGroupCount(null); }

    /** Lo mismo, solo para una encuesta. */
    public int pendingGroupCount(String surveyId) {
        if (jdbc.queryForObject("SELECT COUNT(*) FROM response_duplicate_review WHERE status = 'PENDIENTE'", Long.class) == 0) return 0;
        var pairs = surveyId == null ? pairs() : pairs().stream().filter(p -> surveyId.equals(p.surveyId())).toList();
        return (int) byGroup(pairs).values().stream().filter(own -> own.stream().anyMatch(Pair::pending)).count();
    }

    public Situation situation(Collection<String> responseIds) {
        var ids = Set.copyOf(responseIds);
        var groups = byGroup(pairs()).entrySet().stream().filter(e -> e.getKey().stream().anyMatch(ids::contains)).toList();
        return new Situation(groups.size(), groups.stream().mapToInt(e -> e.getKey().size()).sum(),
                (int) groups.stream().filter(e -> e.getValue().stream().anyMatch(Pair::pending)).count(),
                (int) groups.stream().flatMap(e -> excluded(e.getValue()).stream()).filter(ids::contains).distinct().count());
    }

    /** Envíos que hoy no cuentan por un duplicado confirmado. */
    public Set<String> excluded() { return excluded(pairs()); }

    @Transactional(readOnly = true)
    public Groups groups() {
        var all = byGroup(pairs()).entrySet().stream().toList();
        var pending = all.stream().filter(e -> e.getValue().stream().anyMatch(Pair::pending)).toList();
        var reviewed = all.stream().filter(e -> e.getValue().stream().noneMatch(Pair::pending)).toList();
        return new Groups(pending.size(), reviewed.size(), detailed(pending), detailed(reviewed));
    }

    private List<Group> detailed(List<Map.Entry<List<String>, List<Pair>>> groups) {
        var shown = groups.stream().limit(SHOWN_GROUPS).toList();
        var out = shown.stream().flatMap(e -> excluded(e.getValue()).stream()).collect(Collectors.toSet());
        var members = stored.members(shown.stream().flatMap(e -> e.getKey().stream()).toList(), id -> !out.contains(id));
        return shown.stream().map(e -> {
            var latest = e.getValue().stream().filter(p -> p.reviewedAt() != null).max(Comparator.comparing(Pair::reviewedAt));
            return new Group(e.getValue().getFirst().surveyTitle(), e.getValue().stream().flatMap(p -> p.signals().stream()).distinct().toList(),
                    SubmissionComparison.of(e.getKey().stream().map(members::get).toList()), e.getValue().stream().anyMatch(Pair::pending),
                    latest.map(Pair::reviewedBy).orElse(null), latest.map(p -> local(p.reviewedAt())).orElse(null));
        }).toList();
    }

    /** Envíos de cada grupo → coincidencias que lo forman. */
    private static Map<List<String>, List<Pair>> byGroup(Collection<Pair> pairs) {
        var groupOf = new HashMap<String, List<String>>(); var result = new LinkedHashMap<List<String>, List<Pair>>();
        SubmissionMatcher.groups(pairs.stream().map(Pair::ends).toList()).forEach(members -> members.forEach(id -> groupOf.put(id, members)));
        pairs.forEach(pair -> result.computeIfAbsent(groupOf.get(pair.responseId()), k -> new ArrayList<>()).add(pair));
        return result;
    }

    private static Set<String> excluded(Collection<Pair> pairs) {
        return pairs.stream().filter(p -> p.status().equals("DUPLICADO")).map(Pair::excludedResponseId).collect(Collectors.toSet());
    }

    private List<Pair> pairs() {
        return jdbc.query("""
                SELECT d.id, d.response_id, d.matched_response_id, d.signals_json, d.status, d.reviewed_by, d.reviewed_at, v.title, r.dynamic_survey_id,
                       (SELECT x.excluded_response_id FROM response_duplicate_decision x WHERE x.review_id = d.id
                        ORDER BY x.revision_order DESC LIMIT 1) AS excluded_id
                FROM response_duplicate_review d JOIN survey_response r ON r.id = d.response_id
                LEFT JOIN survey_version v ON v.id = r.publication_version_id
                ORDER BY d.created_at DESC, r.submitted_at, d.id
                """, (rs, i) -> new Pair(rs.getString("id"), rs.getString("response_id"), rs.getString("matched_response_id"),
                rs.getString("signals_json"), rs.getString("status"), rs.getString("excluded_id"),
                rs.getString("reviewed_by"), rs.getObject("reviewed_at", OffsetDateTime.class), Objects.toString(rs.getString("title"), "Encuesta"), rs.getString("dynamic_survey_id")));
    }

    /**
     * Decide un grupo completo: qué envíos cuentan y cuáles no. Deben indicarse todos los envíos del grupo, para no
     * decidir sobre uno que no se mostró. Devuelve cuántos envíos del grupo dejan de contar.
     */
    @Transactional
    public int decideGroup(Collection<String> members, Collection<String> counted, String actor) {
        var current = byGroup(pairs()).keySet().stream().filter(ids -> ids.stream().anyMatch(members::contains)).toList();
        if (current.size() != 1 || !Set.copyOf(current.getFirst()).equals(Set.copyOf(members)))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este grupo cambió desde que lo abriste. Revísalo de nuevo antes de decidir.");
        if (!Set.copyOf(members).containsAll(counted)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La selección no corresponde al grupo.");
        return choose(members.stream().distinct().collect(Collectors.toMap(id -> id, counted::contains)), actor);
    }

    /** El envío respondido al último entre los indicados, si todos registran fecha y no hay empate. */
    public Optional<String> mostRecent(Collection<String> members) {
        var found = stored.members(members, id -> true).values();
        return found.isEmpty() ? Optional.empty() : Optional.ofNullable(SubmissionComparison.of(List.copyOf(found)).mostRecent()).map(SubmissionComparison.Member::key);
    }

    /**
     * Aplica qué envíos cuentan (true) y cuáles no, como decisiones sobre las coincidencias registradas. Cada envío que no
     * cuenta queda vinculado con otro más cercano a uno que sí cuenta; los grupos siempre conservan al menos un envío.
     */
    @Transactional
    public int choose(Map<String, Boolean> counts, String actor) {
        int uncounted = 0;
        var groups = byGroup(pairs());
        // Un envío solo puede dejar de contar si está relacionado con otro.
        if (counts.entrySet().stream().anyMatch(e -> !e.getValue() && groups.keySet().stream().noneMatch(ids -> ids.contains(e.getKey()))))
            throw new IllegalArgumentException(ONE_COUNTS);
        for (var group : groups.entrySet()) {
            if (group.getKey().stream().noneMatch(counts::containsKey)) continue;
            var ids = group.getValue().stream().map(Pair::id).toList();
            jdbc.queryForList("SELECT id FROM response_duplicate_review WHERE id IN (" + String.join(",", Collections.nCopies(ids.size(), "?")) + ") FOR UPDATE", ids.toArray());
            var before = excluded(group.getValue());
            var distance = new HashMap<String, Integer>(); var queue = new ArrayDeque<String>();
            for (String id : group.getKey()) if (counts.getOrDefault(id, !before.contains(id))) { distance.put(id, 0); queue.add(id); }
            if (queue.isEmpty()) throw new IllegalArgumentException(ONE_COUNTS);
            while (!queue.isEmpty()) {
                String near = queue.remove();
                for (var pair : group.getValue()) if (pair.ends().contains(near)) {
                    String other = pair.responseId().equals(near) ? pair.matchedResponseId() : pair.responseId();
                    if (distance.putIfAbsent(other, distance.get(near) + 1) == null) queue.add(other);
                }
            }
            for (var pair : group.getValue()) {
                if (pair.ends().stream().noneMatch(counts::containsKey)) continue;
                int own = distance.get(pair.responseId()), matched = distance.get(pair.matchedResponseId());
                String excludedId = own == 0 && matched == 0 ? null : own >= matched ? pair.responseId() : pair.matchedResponseId();
                String decision = excludedId == null ? "DISTINTOS" : "DUPLICADO";
                if (!pair.status().equals(decision) || !Objects.equals(pair.excludedResponseId(), excludedId)) record(pair.id(), decision, excludedId, actor);
            }
            uncounted += (int) group.getKey().stream().filter(id -> distance.get(id) > 0).count();
        }
        return uncounted;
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
        record(id, decision, excludedId, actor);
    }

    private void record(String id, String decision, String excludedId, String actor) {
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
