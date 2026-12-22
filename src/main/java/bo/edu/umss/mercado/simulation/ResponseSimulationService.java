package bo.edu.umss.mercado.simulation;

import bo.edu.umss.mercado.response.SurveyResponseRepository;
import bo.edu.umss.mercado.survey.SurveyPublicationService;
import bo.edu.umss.mercado.survey.SurveyValidator;
import bo.edu.umss.mercado.wrangling.WranglingService;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.server.ResponseStatusException;

/**
 * Lotes de envíos simulados de una versión publicada. Cada envío se guarda como un envío normal de la versión (con su
 * captura lógica y huellas) y se clasifica SINTETICO mediante una revisión administrativa trazable. El lote conserva
 * el generador, la semilla y los parámetros; con los mismos valores y la misma versión se obtienen los mismos envíos.
 */
@Service
public class ResponseSimulationService {
    public static final int MAX_RESPONSES = 500;
    /** Intentos por envío antes de desistir cuando las reglas de la versión rechazan las combinaciones generadas. */
    static final int MAX_ATTEMPTS = 200;

    public record Batch(String id, String generator, String description, int requested, int created, int rejected,
                        long numbersUsed, Long period, String actor, OffsetDateTime createdAt, OffsetDateTime deletedAt,
                        String deletedBy, Integer deletedCount) {
        public boolean deleted() { return deletedAt != null; }
        /** El ciclo del generador se repitió dentro de los números usados: hay combinaciones que se repiten. */
        public boolean cycled() { return period != null && period < numbersUsed; }
    }

    private final JdbcTemplate jdbc;
    private final SurveyPublicationService publications;
    private final SurveyResponseRepository responses;
    private final WranglingService wrangling;
    private final SecureRandom seeds = new SecureRandom();

    public ResponseSimulationService(JdbcTemplate jdbc, SurveyPublicationService publications,
                                     SurveyResponseRepository responses, WranglingService wrangling) {
        this.jdbc = jdbc;
        this.publications = publications;
        this.responses = responses;
        this.wrangling = wrangling;
    }

    /** Semilla para Random cuando el formulario la deja vacía; queda registrada en el lote. */
    public long assignedSeed() {
        return seeds.nextInt(Integer.MAX_VALUE);
    }

    /**
     * Genera {@code count} envíos de la versión. {@code requestId} identifica el formulario: si el mismo formulario se
     * envía dos veces, se devuelve el lote ya creado en lugar de generar otro.
     */
    @Transactional
    public String simulate(String slug, String versionId, String requestId, int count, GeneratorSettings settings, String actor) {
        actor = actor(actor);
        String id = requestId(requestId);
        if (count < 1 || count > MAX_RESPONSES) {
            throw new SimulationInputException("La cantidad de envíos debe estar entre 1 y " + MAX_RESPONSES + ".");
        }
        var version = publications.lockForCapture(versionId);
        if (!version.slug().equals(slug)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Versión no encontrada en esta encuesta.");
        var existing = jdbc.queryForList("SELECT version_id FROM response_simulation WHERE id = ?", String.class, id);
        if (!existing.isEmpty()) {
            if (!existing.getFirst().equals(versionId)) throw new SimulationInputException("Vuelve a abrir la pestaña Simular para crear otro lote.");
            return id;
        }
        if (!"PUBLICADA".equals(version.status())) {
            throw new ResponseStatusException(HttpStatus.GONE, "Esta versión está cerrada y no admite nuevos envíos.");
        }
        var definition = version.content().definition();
        var now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbc.update("""
                INSERT INTO response_simulation (id, version_id, generator, seed, seed_assigned, multiplier_a, increment_c, modulus_m,
                    probability_rule, requested_count, created_count, rejected_attempts, numbers_used, actor, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'IGUALES', ?, 0, 0, 0, ?, ?)
                """, id, versionId, settings.type().name(), settings.seed(), settings.seedAssigned(), settings.multiplier(),
                settings.increment(), settings.modulus(), count, actor, now);
        String reason = "Envío generado por la simulación de respuestas (lote " + id + "; " + settings.description()
                + "; probabilidades iguales por opción).";
        var validator = new SurveyValidator();
        var r = RandomSequence.of(settings);
        int rejected = 0;
        for (int position = 1; position <= count; position++) {
            for (int attempt = 1; ; attempt++) {
                var submitted = new LinkedMultiValueMap<String, String>();
                ResponseGenerator.answers(definition, r).forEach(submitted::put);
                submitted.set("consent", "SI");
                var validation = validator.validate(definition, submitted);
                if (validation.valid()) {
                    String token = UUID.nameUUIDFromBytes(("simulacion:" + id + ":" + position).getBytes(StandardCharsets.UTF_8)).toString();
                    String responseId = responses.savePublished(versionId, token, validation);
                    jdbc.update("INSERT INTO response_simulation_member (simulation_id, response_id, position) VALUES (?, ?, ?)", id, responseId, position);
                    wrangling.classify(responseId, "SINTETICO", reason, actor);
                    break;
                }
                rejected++;
                if (attempt >= MAX_ATTEMPTS) {
                    var error = validation.errors().entrySet().iterator().next();
                    throw new SimulationInputException("Después de " + MAX_ATTEMPTS + " intentos no se obtuvo un envío válido para la posición "
                            + position + ". La versión rechaza las combinaciones generadas («" + error.getValue() + "»). No se guardó ningún envío.");
                }
            }
        }
        jdbc.update("UPDATE response_simulation SET created_count = ?, rejected_attempts = ?, numbers_used = ?, period_detected = ? WHERE id = ?",
                count, rejected, r.used(), r.period(), id);
        return id;
    }

    public List<Batch> batches(String versionId) {
        return jdbc.query("SELECT * FROM response_simulation WHERE version_id = ? ORDER BY created_at DESC, id DESC", (rs, n) -> {
            var settings = new GeneratorSettings(GeneratorType.valueOf(rs.getString("generator")), rs.getLong("seed"),
                    (Long) rs.getObject("multiplier_a", Long.class), (Long) rs.getObject("increment_c", Long.class),
                    (Long) rs.getObject("modulus_m", Long.class), rs.getBoolean("seed_assigned"));
            return new Batch(rs.getString("id"), settings.type().label(), settings.description(), rs.getInt("requested_count"),
                    rs.getInt("created_count"), rs.getInt("rejected_attempts"), rs.getLong("numbers_used"),
                    rs.getObject("period_detected", Long.class), rs.getString("actor"), rs.getObject("created_at", OffsetDateTime.class),
                    rs.getObject("deleted_at", OffsetDateTime.class), rs.getString("deleted_by"), rs.getObject("deleted_count", Integer.class));
        }, versionId);
    }

    /**
     * Elimina los envíos del lote y lo marca como eliminado; los demás envíos no cambian. Si un corte guardado incluye
     * envíos del lote, primero debe eliminarse ese corte. Los análisis y reportes ya guardados conservan sus cifras
     * congeladas.
     */
    @Transactional
    @SuppressWarnings("unchecked")
    public int delete(String slug, String batchId, String actor) {
        actor = actor(actor);
        var rows = jdbc.queryForList("SELECT version_id, deleted_at FROM response_simulation WHERE id = ?", requestId(batchId));
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lote de simulación no encontrado.");
        String versionId = (String) rows.getFirst().get("version_id");
        var version = publications.lockForCapture(versionId);
        if (!version.slug().equals(slug)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lote de simulación no encontrado.");
        jdbc.queryForList("SELECT id FROM response_simulation WHERE id = ? FOR UPDATE", batchId);
        if (jdbc.queryForObject("SELECT deleted_at FROM response_simulation WHERE id = ?", OffsetDateTime.class, batchId) != null) return 0;
        var members = jdbc.queryForList("SELECT response_id FROM response_simulation_member WHERE simulation_id = ?", String.class, batchId);
        var memberSet = new java.util.HashSet<>(members);
        var blocking = new ArrayList<String>();
        jdbc.query("SELECT name, snapshot_json FROM survey_result_cut WHERE survey_id = ? ORDER BY created_at, id", rs -> {
            var snapshot = bo.edu.umss.mercado.data.CanonicalJson.read(rs.getString(2), Map.class);
            var logical = (Map<String, Object>) snapshot.get("logical");
            var cutMembers = logical == null ? List.<Map<String, Object>>of() : (List<Map<String, Object>>) logical.getOrDefault("members", List.of());
            if (cutMembers.stream().anyMatch(m -> memberSet.contains(m.get("response_id")))) blocking.add(rs.getString(1));
        }, version.surveyId());
        if (!blocking.isEmpty()) {
            throw new SimulationInputException("El corte guardado «" + blocking.getFirst() + "» incluye envíos de este lote. "
                    + "Elimina primero ese corte desde Resultados; luego podrás eliminar el lote.");
        }
        String scope = "SELECT response_id FROM response_simulation_member WHERE simulation_id = ?";
        jdbc.update("DELETE FROM response_duplicate_decision WHERE review_id IN (SELECT id FROM response_duplicate_review WHERE response_id IN ("
                + scope + ") OR matched_response_id IN (" + scope + "))", batchId, batchId);
        jdbc.update("DELETE FROM response_duplicate_decision WHERE excluded_response_id IN (" + scope + ")", batchId);
        jdbc.update("DELETE FROM response_duplicate_review WHERE response_id IN (" + scope + ") OR matched_response_id IN (" + scope + ")", batchId, batchId);
        // Un DELETE por envío usa el índice de response_id; con «IN (subconsulta)» H2 tardaba varios segundos en 500 envíos.
        var ids = members.stream().map(id -> new Object[]{id}).toList();
        for (String table : List.of("survey_answer", "survey_question_state", "response_capture", "wrangling_correction",
                "wrangling_origin_classification", "wrangling_text_coding")) {
            jdbc.batchUpdate("DELETE FROM " + table + " WHERE response_id = ?", ids);
        }
        jdbc.update("DELETE FROM response_simulation_member WHERE simulation_id = ?", batchId);
        jdbc.batchUpdate("DELETE FROM survey_response WHERE id = ?", ids);
        jdbc.update("UPDATE response_simulation SET deleted_at = ?, deleted_by = ?, deleted_count = ? WHERE id = ?",
                OffsetDateTime.now(ZoneOffset.UTC), actor, members.size(), batchId);
        return members.size();
    }

    private static String requestId(String value) {
        try {
            if (value != null && value.length() == 36 && UUID.fromString(value).toString().equals(value)) return value;
        } catch (IllegalArgumentException ignored) {
            // Se informa abajo.
        }
        throw new SimulationInputException("Vuelve a abrir la pestaña Simular: el formulario no es válido.");
    }

    private static String actor(String actor) {
        if (actor == null || actor.isBlank() || actor.length() > 100) throw new IllegalArgumentException("Administrador no válido.");
        return actor;
    }
}
