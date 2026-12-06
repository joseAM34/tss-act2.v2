package bo.edu.umss.mercado.reporting;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.data.CaptureStore;
import bo.edu.umss.mercado.statistics.*;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class ReportCrossCuts {
    public record Cut(String source, List<String> values, List<Range> ranges,
                      @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) Boolean fixedBounds,
                      @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) List<Integer> selectedRanges) {
        public Cut(String source,List<String> values,List<Range> ranges){this(source,values,ranges,null,null);}
        public Cut(String source,List<String> values,List<Range> ranges,Boolean fixedBounds){this(source,values,ranges,fixedBounds,null);}
    }
    public record Range(String minimum, String maximum) {}
    private record Source(List<Object> values, Map<String, String> options, Map<String, String> labels,
                          boolean numeric, boolean multiple, String unit, String hash) {}

    private final CaptureStore captures;
    private final TextDictionaryService dictionary;
    private final ReportTextProjection projection;

    public ReportCrossCuts(CaptureStore captures, TextDictionaryService dictionary, ReportTextProjection projection) {
        this.captures = captures;
        this.dictionary = dictionary;
        this.projection = projection;
    }

    static boolean available(Map<String, Object> field) {
        return !TextMentions.normalize(Objects.toString(field.get("label"), "")).contains("linkedin")
                && !TextFieldPolicy.sensitive(field.getOrDefault("original_type", field.get("type")), field.get("label"))
                && ("MAGNITUD_ENTERA".equals(field.get("treatment")) || categorical(field) || open(field));
    }

    private static boolean open(Map<String, Object> field) {
        return Set.of("text", "textarea").contains(Objects.toString(field.getOrDefault("original_type", field.get("type")), ""));
    }

    private static boolean categorical(Map<String, Object> field) {
        return Set.of("radio", "select", "checkbox").contains(Objects.toString(field.get("type"), ""));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Source> sources(Map<String, Object> logical, String id) {
        return sources(logical,id,null);
    }
    @SuppressWarnings("unchecked")
    private Map<String, Source> sources(Map<String, Object> logical, String id, Map<String,Map<String,Object>> frozen) {
        var field = ((List<Map<String, Object>>) logical.get("dictionary")).stream()
                .filter(q -> Objects.equals(id, q.get("question_id")) && available(q)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Pregunta no disponible para cortes."));
        var rows = (List<Map<String, Object>>) logical.get("matrix");
        var result = new LinkedHashMap<String, Source>();
        if (categorical(field) || "MAGNITUD_ENTERA".equals(field.get("treatment"))) {
            var options = new LinkedHashMap<String, String>();
            for (var option : (List<Map<String, Object>>) field.getOrDefault("options", List.of())) {
                options.put(option.get("value").toString(), option.get("label").toString());
            }
            result.put("original", new Source(values(rows, id), options, options,
                    "MAGNITUD_ENTERA".equals(field.get("treatment")), "checkbox".equals(field.get("type")),
                    Objects.toString(field.get("unit"), ""), CanonicalJson.hash(field)));
        } else if (open(field)) {
            var selections = frozen==null?dictionary.selections(logical):frozen;
            var selected = selections.get(id);
            var original = originals(logical, rows, field, id);
            var options = new LinkedHashMap<String, String>();
            var labels = new LinkedHashMap<String, String>();
            var codes = new LinkedHashMap<String, String>();
            var coded = new ArrayList<Object>();
            for (String text : original) {
                if (text == null) { coded.add(null); continue; }
                String code = codes.computeIfAbsent(text, value -> {
                    String key = Integer.toString(labels.size() + 1);
                    options.put(key, value);
                    labels.put(key, "Respuesta original " + (labels.size() + 1));
                    return key;
                });
                coded.add(code);
            }
            result.put("original-text", new Source(coded, options, labels, false, false, "", CanonicalJson.hash(coded)));
            if (selected != null) {
                String rules = (String) selected.get("rules");
                if (!CanonicalJson.hash(rules).equals(selected.get("hash"))) throw new IllegalStateException("Diccionario alterado.");
                var terms = new LinkedHashMap<String, String>();
                TextMentions.parse(rules).forEach(term -> terms.put(term.label(), term.label()));
                if (!terms.isEmpty()) {
                    var matches = TextMentions.matchedThemes(original, rules).stream().map(themes -> (Object) themes).toList();
                    result.put("terms", new Source(matches, terms, terms, false, true, "", (String) selected.get("hash")));
                }
                if (selected.get("numeric") instanceof Map<?, ?> numeric && numeric.get("definition") instanceof Map<?, ?> definition
                        && Boolean.TRUE.equals(definition.get("enabled")) && definition.get("mappings") instanceof Map<?, ?> mappings && !mappings.isEmpty()) {
                    var converted = projection.numericLogical(logical, Map.of(id, selected));
                    result.put("numeric", new Source(values((List<Map<String, Object>>) converted.get("matrix"), id),
                            Map.of(), Map.of(), true, false, Objects.toString(definition.get("unit"), ""), (String) numeric.get("hash")));
                }
            }
        }
        return result;
    }

    private List<Object> values(List<Map<String, Object>> rows, String id) {
        return rows.stream().map(row -> "CON_VALOR".equals(((Map<?, ?>) row.get("states")).get(id))
                ? ((Map<?, ?>) row.get("values")).get(id) : null).map(value -> (Object) value).toList();
    }

    @SuppressWarnings("unchecked")
    private List<String> originals(Map<String, Object> logical, List<Map<String, Object>> rows, Map<String, Object> field, String id) {
        var hashes = new HashMap<Object, Object>();
        for (var member : (List<Map<String, Object>>) logical.get("members")) hashes.put(member.get("response_id"), member.get("capture_hash"));
        var inputs = new HashMap<String, CaptureStore.Input>();
        var ids = rows.stream().filter(row -> "CON_VALOR".equals(((Map<?, ?>) row.get("states")).get(id)))
                .map(row -> (String) row.get("response_id")).distinct().toList();
        if (!ids.isEmpty()) captures.inputs(ids).forEach(input -> inputs.put(input.responseId(), input));
        return rows.stream().map(row -> {
            if (!"CON_VALOR".equals(((Map<?, ?>) row.get("states")).get(id))) return null;
            var input = inputs.get(row.get("response_id"));
            if (input == null || !Objects.equals(hashes.get(input.responseId()), input.captureHash())) {
                throw new IllegalStateException("La respuesta abierta no coincide con la captura congelada.");
            }
            return String.join(" · ", input.answers().getOrDefault((String) field.get("original_id"), List.of()));
        }).toList();
    }

    public List<Map<String, Object>> options(Map<String, Object> logical, String id) {
        return sources(logical, id).entrySet().stream().map(entry -> {
            var source = entry.getValue();
            var observed = new TreeSet<BigDecimal>();
            if (source.numeric()) {
                for (Object value : source.values()) {
                    if (value != null) observed.add(decimal(value.toString()));
                }
            }
            var option = new LinkedHashMap<String, Object>();
            option.put("id", entry.getKey());
            option.put("numeric", source.numeric());
            option.put("unit", source.unit());
            option.put("sourceHash", source.hash());
            option.put("minimum", observed.isEmpty() ? null : observed.first().toPlainString());
            option.put("maximum", observed.isEmpty() ? null : observed.last().toPlainString());
            option.put("options", source.options().entrySet().stream().map(o -> Map.of("value", o.getKey(), "label", o.getValue())).toList());
            if (source.numeric()) option.put("observedValues", observed.stream().map(BigDecimal::toPlainString).toList());
            return (Map<String, Object>) option;
        }).toList();
    }

    public GenericCrossService.Axis resolve(Map<String, Object> logical, String id, Cut cut) {
        return resolve(logical,id,cut,null);
    }
    GenericCrossService.Axis resolve(Map<String,Object> logical,String id,Cut cut,Map<String,Map<String,Object>> frozen) {
        return cut == null ? null : resolveWithValues(logical, id, cut, frozen).axis();
    }

    record ResolvedCut(GenericCrossService.Axis axis, List<Object> numericValues, String unit) {}

    ResolvedCut resolveWithValues(Map<String,Object> logical,String id,Cut cut,Map<String,Map<String,Object>> frozen) {
        var source = sources(logical, id,frozen).get(cut.source());
        if (source == null) throw new IllegalArgumentException("La fuente seleccionada no está disponible.");
        var values = cut.values() == null
                ? ("terms".equals(cut.source()) ? List.copyOf(source.labels().keySet()) : List.<String>of())
                : cut.values();
        var ranges = cut.ranges() == null ? List.<Range>of() : cut.ranges();
        var selectedRanges = cut.selectedRanges();
        if (selectedRanges != null && (selectedRanges.isEmpty()
                || new HashSet<>(selectedRanges).size() != selectedRanges.size()
                || selectedRanges.stream().anyMatch(index -> index == null || index < 0 || index >= ranges.size()))) {
            throw new IllegalArgumentException("Selecciona al menos un rango disponible sin repetir.");
        }
        if (values.size() + ranges.size() == 0 || values.size() + ranges.size() > 2500
                || (!values.isEmpty() && !ranges.isEmpty()) || values.stream().anyMatch(Objects::isNull)
                || ranges.stream().anyMatch(Objects::isNull) || new HashSet<>(values).size() != values.size()) {
            throw new IllegalArgumentException("Selecciona categorías, valores exactos o rangos sin repetir.");
        }
        var labels = new ArrayList<String>();
        var intervals = new ArrayList<List<BigDecimal>>();
        if (source.numeric()) {
            var bounds = bounds(source);
            boolean fixed=Boolean.TRUE.equals(cut.fixedBounds());
            for (var range : ranges) addInterval(intervals, bounds, decimal(range.minimum()), decimal(range.maximum()),fixed);
            for (String value : values) addInterval(intervals, bounds, decimal(value), decimal(value),fixed);
            for (int i = 0; i < intervals.size(); i++) {
                var interval = intervals.get(i);
                var earlier = intervals.subList(0, i);
                boolean openLow = earlier.stream().anyMatch(other -> other.getLast().equals(interval.getFirst()));
                boolean openHigh = earlier.stream().anyMatch(other -> other.getFirst().equals(interval.getLast()));
                String low = interval.getFirst().toPlainString(), high = interval.getLast().toPlainString();
                String label = low.equals(high) ? low : (openLow ? "> " : "≥ ") + low + " y " + (openHigh ? "< " : "≤ ") + high;
                labels.add(label + (source.unit().isBlank() ? "" : " " + source.unit()));
            }
        } else {
            if (!ranges.isEmpty() || !source.labels().keySet().containsAll(values)) throw new IllegalArgumentException("Selecciona categorías disponibles.");
            values.forEach(value -> labels.add(source.labels().get(value)));
        }
        var activePositions = new HashMap<Integer, Integer>();
        var activeLabels = new ArrayList<String>();
        for (int i = 0; i < labels.size(); i++) {
            if (selectedRanges == null || selectedRanges.contains(i)) {
                activePositions.put(i, activeLabels.size());
                activeLabels.add(labels.get(i));
            }
        }
        var assignments = source.values().stream().map(value -> {
            var positions = new ArrayList<Integer>();
            if (value == null) return null;
            if (source.numeric()) {
                BigDecimal number = decimal(value.toString());
                for (int i = 0; i < intervals.size(); i++) {
                    var bounds = intervals.get(i);
                    if (number.compareTo(bounds.getFirst()) >= 0 && number.compareTo(bounds.getLast()) <= 0) {
                        if (activePositions.containsKey(i)) positions.add(activePositions.get(i));
                        break;
                    }
                }
            } else {
                var selected = value instanceof Collection<?> list ? list : List.of(value);
                for (int i = 0; i < values.size(); i++) if (selected.contains(values.get(i))) positions.add(i);
            }
            return List.copyOf(positions);
        }).toList();
        var axis = new GenericCrossService.Axis(cut.source(), source.hash(), activeLabels, values,
                ranges.stream().map(r -> List.of(r.minimum(), r.maximum())).toList(), assignments, source.multiple(), selectedRanges);
        return new ResolvedCut(axis, source.numeric() ? source.values() : null, source.unit());
    }

    private List<BigDecimal> bounds(Source source) {
        if (!source.numeric()) return List.of();
        BigDecimal minimum = null, maximum = null;
        for (Object value : source.values()) {
            if (value == null) continue;
            var number = decimal(value.toString());
            if (minimum == null || number.compareTo(minimum) < 0) minimum = number;
            if (maximum == null || number.compareTo(maximum) > 0) maximum = number;
        }
        return minimum == null ? List.of() : List.of(minimum, maximum);
    }

    private static BigDecimal decimal(String value) {
        if (value == null || value.length() > 64 || !value.matches("[+-]?(?:\\d+(?:\\.\\d+)?|\\.\\d+)(?:[eE][+-]?\\d{1,3})?")) {
            throw new IllegalArgumentException("Ingresa un número válido.");
        }
        return new BigDecimal(value).stripTrailingZeros();
    }

    private void addInterval(List<List<BigDecimal>> intervals, List<BigDecimal> bounds, BigDecimal low, BigDecimal high,boolean fixed) {
        if (low.compareTo(high) > 0 || (!fixed && (bounds.isEmpty() || low.compareTo(bounds.getFirst()) < 0 || high.compareTo(bounds.getLast()) > 0))) {
            throw new IllegalArgumentException("Los límites deben estar ordenados y dentro del intervalo observado.");
        }
        for (var interval : intervals) {
            var sharedLow = low.max(interval.getFirst());
            var sharedHigh = high.min(interval.getLast());
            int shared = sharedLow.compareTo(sharedHigh);
            boolean contiguous = low.compareTo(high) < 0 && (low.equals(interval.getLast()) || high.equals(interval.getFirst()));
            if (shared < 0 || shared == 0 && !contiguous) {
                throw new IllegalArgumentException("Los rangos solo pueden coincidir en un límite compartido.");
            }
        }
        intervals.add(List.of(low, high));
    }
}
