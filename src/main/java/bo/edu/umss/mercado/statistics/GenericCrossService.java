package bo.edu.umss.mercado.statistics;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.wrangling.GenericPreparationService;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import static bo.edu.umss.mercado.statistics.StatisticalMath.map;

@Service
public class GenericCrossService {
    public static final String PROTOCOL = "CRUCE_GENERAL_V1";
    public record Axis(String source, String sourceHash, List<String> labels, List<String> values,
                       List<List<String>> ranges, List<List<Integer>> assignments, boolean multiple,
                       @JsonInclude(JsonInclude.Include.NON_NULL) List<Integer> selectedRanges) {
        public Axis(String source, String sourceHash, List<String> labels, List<String> values,
                    List<List<String>> ranges, List<List<Integer>> assignments, boolean multiple) {
            this(source, sourceHash, labels, values, ranges, assignments, multiple, null);
        }
    }
    public record Spec(String rowQuestion, String columnQuestion, double alpha, boolean independenceDocumented,
                       String unit, String evidence, boolean structuralZeros,
                       @JsonInclude(JsonInclude.Include.NON_NULL) Axis rowAxis,
                       @JsonInclude(JsonInclude.Include.NON_NULL) Axis columnAxis) {
        public Spec(String rowQuestion, String columnQuestion, double alpha, boolean independenceDocumented,
                    String unit, String evidence, boolean structuralZeros) {
            this(rowQuestion, columnQuestion, alpha, independenceDocumented, unit, evidence, structuralZeros, null, null);
        }
    }
    public record Summary(String id, String preparationId, String createdAt) {}
    private final JdbcTemplate jdbc;
    private final GenericPreparationService preparation;
    public GenericCrossService(JdbcTemplate jdbc, GenericPreparationService preparation) { this.jdbc = jdbc; this.preparation = preparation; }
    @SuppressWarnings("unchecked")
    public Map<String, Object> source(String id) { return (Map<String, Object>) preparation.bundle(id).get("logical"); }
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> choices(String id) {
        return ((List<Map<String, Object>>) source(id).get("dictionary")).stream().filter(this::eligible).toList();
    }
    private boolean eligible(Map<String, Object> field) { return "NOMINAL".equals(field.get("treatment")) && Set.of("radio", "select").contains(field.get("type")); }
    @Transactional
    public String createOrReuse(String preparationId,Spec spec,String resultHash,String actor){
        jdbc.queryForList("SELECT id FROM survey_preparation_run WHERE id=? FOR UPDATE",preparationId);
        var matches=jdbc.queryForList("SELECT id FROM survey_general_cross WHERE preparation_id=? AND spec_hash=? AND result_hash=? ORDER BY created_at,id LIMIT 1",
                String.class,preparationId,CanonicalJson.hash(spec),resultHash);
        if(!matches.isEmpty())return matches.getFirst();
        return create(preparationId,spec,actor);
    }
    @Transactional
    @SuppressWarnings("unchecked")
    public String create(String preparationId, Spec spec, String actor) {
        if (actor == null || actor.isBlank() || actor.length() > 100) throw new IllegalArgumentException("Administrador no válido.");
        var bundle = preparation.bundle(preparationId); var result = calculate((Map<String, Object>) bundle.get("logical"), spec);
        String id = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO survey_general_cross (id, preparation_id, actor, created_at, source_hash, spec_json, spec_hash, result_json, result_hash) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, preparationId, actor, OffsetDateTime.now(ZoneOffset.UTC), bundle.get("logical_hash"), CanonicalJson.json(spec), CanonicalJson.hash(spec), CanonicalJson.json(result), CanonicalJson.hash(result));
        return id;
    }
    @SuppressWarnings("unchecked")
    public Map<String, Object> get(String id) {
        var rows = jdbc.queryForList("SELECT * FROM survey_general_cross WHERE id = ?", id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cruce no encontrado.");
        var row = rows.getFirst(); var bundle = preparation.bundle((String) row.get("preparation_id"));
        Spec spec = CanonicalJson.read((String) row.get("spec_json"), Spec.class);
        Map<String, Object> result = CanonicalJson.read((String) row.get("result_json"), Map.class);
        if (!bundle.get("logical_hash").equals(row.get("source_hash")) || !CanonicalJson.hash(spec).equals(row.get("spec_hash"))
                || !CanonicalJson.hash(result).equals(row.get("result_hash")) || !CanonicalJson.hash(calculate((Map<String, Object>) bundle.get("logical"), spec)).equals(row.get("result_hash"))) throw new IllegalStateException("El cruce no coincide con sus huellas o su conjunto fuente.");
        return map("id", id, "preparation_id", row.get("preparation_id"), "created_at", row.get("created_at").toString(), "actor", row.get("actor"),
                "source_hash", row.get("source_hash"), "spec_hash", row.get("spec_hash"), "result_hash", row.get("result_hash"), "spec", spec, "result", result);
    }
    public List<Summary> recent() { return jdbc.query("SELECT id, preparation_id, created_at FROM survey_general_cross ORDER BY created_at DESC, id DESC LIMIT 100",
            (rs, n) -> new Summary(rs.getString(1), rs.getString(2), rs.getObject(3, OffsetDateTime.class).toInstant().toString())); }
    public List<Summary> forPreparation(String preparationId) { return jdbc.query("SELECT id, preparation_id, created_at FROM survey_general_cross WHERE preparation_id = ? ORDER BY created_at DESC, id DESC LIMIT 100",
            (rs,n)->new Summary(rs.getString(1),rs.getString(2),rs.getObject(3,OffsetDateTime.class).toInstant().toString()),preparationId); }
    public List<WorkspaceAutomaticAnalysis.Association> significantForVersion(String versionId){
        var candidates=jdbc.query("""
                SELECT c.id,c.result_json FROM survey_general_cross c
                JOIN survey_preparation_run p ON p.id=c.preparation_id
                WHERE p.version_id=? ORDER BY c.created_at DESC,c.id DESC LIMIT 100
                """,(row,index)->Map.entry(row.getString(1),CanonicalJson.read(row.getString(2),Map.class)),versionId);
        return candidates.stream().filter(candidate->WorkspaceAutomaticAnalysis.association(candidate.getKey(),candidate.getValue())!=null)
                .map(candidate->WorkspaceAutomaticAnalysis.association(candidate.getKey(),(Map<?,?>)get(candidate.getKey()).get("result")))
                .filter(Objects::nonNull).limit(20).toList();
    }
    @SuppressWarnings("unchecked")
    public Map<String, Object> calculate(Map<String, Object> logical, Spec spec) {
        if (!GenericPreparationService.supportedRules(logical.get("rules_version"))) throw new IllegalArgumentException("Preparación no compatible.");
        boolean totals=GenericPreparationService.TOTAL_RULES.equals(logical.get("rules_version"));
        if (spec == null || spec.rowQuestion() == null || spec.columnQuestion() == null || spec.rowQuestion().equals(spec.columnQuestion())) throw new IllegalArgumentException("Selecciona dos preguntas distintas.");
        if(totals && spec.independenceDocumented())throw new IllegalArgumentException("El total es descriptivo. Para inferencia prepara un único estrato y revisa su independencia por separado.");
        if (!Double.isFinite(spec.alpha()) || spec.alpha() <= 0 || spec.alpha() >= 1) throw new IllegalArgumentException("Alpha debe estar entre cero y uno.");
        if (spec.unit() == null || spec.evidence() == null || spec.unit().length() > 120 || spec.evidence().length() > 2000) throw new IllegalArgumentException("Unidad o evidencia no válida.");
        if (spec.independenceDocumented() && (spec.unit().isBlank() || spec.evidence().isBlank())) throw new IllegalArgumentException("Documenta la unidad y evidencia antes de declarar independencia.");
        var dictionary = (List<Map<String, Object>>) logical.get("dictionary");
        var row = axisField(dictionary, spec.rowQuestion(), spec.rowAxis());
        var column = axisField(dictionary, spec.columnQuestion(), spec.columnAxis());
        var rowOptions = axisOptions(row, spec.rowAxis()); var columnOptions = axisOptions(column, spec.columnAxis());
        if ((long) rowOptions.size() * columnOptions.size() > 2500) throw new IllegalArgumentException("El cruce admite hasta 2500 celdas. Revisa el número de categorías.");
        var rowCodes = rowOptions.stream().map(o -> o.get("value")).toList(); var columnCodes = columnOptions.stream().map(o -> o.get("value")).toList();
        long[][] counts = new long[rowCodes.size()][columnCodes.size()];
        var states = new TreeMap<String, Integer>(); int excluded = 0, unique = 0, outside = 0;
        var matrix = (List<Map<String, Object>>) logical.get("matrix");
        boolean hasCuts = spec.rowAxis() != null || spec.columnAxis() != null;
        boolean multiple = spec.rowAxis() != null && spec.rowAxis().multiple() || spec.columnAxis() != null && spec.columnAxis().multiple();
        for (int i = 0; i < matrix.size(); i++) {
            var member = matrix.get(i);
            var answerStates = (Map<String, String>) member.get("states"); var values = (Map<String, Object>) member.get("values");
            String a = answerStates.get(spec.rowQuestion()), b = answerStates.get(spec.columnQuestion());
            if(totals && (a==null || b==null)){excluded++;states.merge("NO_RECOLECTADA_EN_VERSION",1,Integer::sum);continue;}
            if (!Set.of("CON_VALOR", "SIN_RESPUESTA", "NO_APLICA").contains(a == null ? "" : a) || !Set.of("CON_VALOR", "SIN_RESPUESTA", "NO_APLICA").contains(b == null ? "" : b)) throw new IllegalStateException("Estados no compatibles con el conjunto.");
            states.merge(a + "|" + b, 1, Integer::sum);
            if (hasCuts) {
                var rows = positions(spec.rowAxis(), i, a, rowCodes, values.get(spec.rowQuestion()));
                var columns = positions(spec.columnAxis(), i, b, columnCodes, values.get(spec.columnQuestion()));
                if (rows != null && rows.isEmpty() || columns != null && columns.isEmpty()) outside++;
                if (rows == null || columns == null || rows.isEmpty() || columns.isEmpty()) { excluded++; continue; }
                unique++;
                for (int r : rows) for (int c : columns) counts[r][c]++;
                continue;
            }
            if (!"CON_VALOR".equals(a) || !"CON_VALOR".equals(b)) { excluded++; continue; }
            int r = rowCodes.indexOf(values.get(spec.rowQuestion())), c = columnCodes.indexOf(values.get(spec.columnQuestion()));
            if (r < 0 || c < 0) throw new IllegalStateException("Categoría ajena al diccionario congelado.");
            counts[r][c]++;
        }
        var table = StatisticalMath.contingency(counts, !multiple && spec.independenceDocumented(), spec.structuralZeros(), spec.alpha());
        if (multiple) {
            table.put("status", "SELECCION_MULTIPLE");
            table.put("reason", "Cada envío puede contribuir a varias celdas. Los porcentajes de la tabla usan pertenencias.");
        }
        var result = map("protocol", PROTOCOL, "title", ((Map<String, Object>) logical.get("definition")).get("title"),
                "study_id", logical.get("study_id"), "survey_id", logical.get("survey_id"), "version_id", logical.get("version_id"), "instrument_version", logical.get("instrument_version"),
                "publication_hash", logical.get("publication_hash"), "config_id", logical.get("config_id"), "config_hash", logical.get("config_hash"), "origin", logical.get("origin"), "mode", logical.get("mode"),
                "from_date", logical.get("from_date"), "until_date", logical.get("until_date"), "timezone", logical.get("timezone"),
                "row_question", row.get("question_id"), "row_label", row.get("label"), "column_question", column.get("question_id"), "column_label", column.get("label"),
                "row_options", rowOptions, "column_options", columnOptions, "total_submissions", matrix.size(), "excluded_pairs", excluded, "pair_states", states,
                "table", table, "multiplicity", "Un contraste por cruce; sin ajuste global entre cruces exploratorios.",
                "scope", "Descriptivo de pares con valor. Declarar independencia no demuestra elegibilidad ni aprobación institucional.");
        if (hasCuts) {
            result.put("unique_submissions", unique);
            result.put("outside_cut", outside);
            result.put("multiple_memberships", multiple);
            if (spec.rowAxis() != null) result.put("row_source", spec.rowAxis().source());
            if (spec.columnAxis() != null) result.put("column_source", spec.columnAxis().source());
        }
        return result;
    }

    /** Opciones elegidas por cada envío en las filas y en las columnas del cruce, con los mismos envíos que cuenta {@link #calculate}. */
    @SuppressWarnings("unchecked")
    public List<ShuffleContrast.Dimension> selections(Map<String, Object> logical, Spec spec) {
        var dictionary = (List<Map<String, Object>>) logical.get("dictionary");
        var rowCodes = axisOptions(axisField(dictionary, spec.rowQuestion(), spec.rowAxis()), spec.rowAxis()).stream().map(o -> o.get("value")).toList();
        var columnCodes = axisOptions(axisField(dictionary, spec.columnQuestion(), spec.columnAxis()), spec.columnAxis()).stream().map(o -> o.get("value")).toList();
        var rows = new ArrayList<List<Integer>>(); var columns = new ArrayList<List<Integer>>();
        var matrix = (List<Map<String, Object>>) logical.get("matrix");
        for (int i = 0; i < matrix.size(); i++) {
            var states = (Map<String, String>) matrix.get(i).get("states"); var values = (Map<String, Object>) matrix.get(i).get("values");
            var row = positions(spec.rowAxis(), i, states.get(spec.rowQuestion()), rowCodes, values.get(spec.rowQuestion()));
            var column = positions(spec.columnAxis(), i, states.get(spec.columnQuestion()), columnCodes, values.get(spec.columnQuestion()));
            if (row == null || column == null || row.isEmpty() || column.isEmpty()) continue;
            rows.add(row); columns.add(column);
        }
        return List.of(new ShuffleContrast.Dimension(rowCodes.size(), rows), new ShuffleContrast.Dimension(columnCodes.size(), columns));
    }

    private Map<String, Object> axisField(List<Map<String, Object>> dictionary, String id, Axis axis) {
        return dictionary.stream().filter(q -> id.equals(q.get("question_id")) && (axis != null || eligible(q)))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Define los cortes para las preguntas que requieran configuración."));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> axisOptions(Map<String, Object> field, Axis axis) {
        if (axis == null) return (List<Map<String, Object>>) field.get("options");
        return java.util.stream.IntStream.range(0, axis.labels().size())
                .mapToObj(i -> map("value", Integer.toString(i), "label", axis.labels().get(i))).toList();
    }

    private List<Integer> positions(Axis axis, int index, String state, List<Object> codes, Object value) {
        if (axis != null) return axis.assignments().get(index);
        if (!"CON_VALOR".equals(state)) return null;
        int position = codes.indexOf(value);
        if (position < 0) throw new IllegalStateException("Categoría ajena al diccionario congelado.");
        return List.of(position);
    }
}
