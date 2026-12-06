package bo.edu.umss.mercado.reporting;

import bo.edu.umss.mercado.reporting.ReportCrossCuts.ResolvedCut;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class ReportUnivariateCuts {
    static final Set<String> NUMERIC_GRAPHS = Set.of("histogram", "polygon", "ogive", "box");
    private record Projection(ResolvedCut cut, boolean numericSummary) {}

    private ReportUnivariateCuts() {}

    @SuppressWarnings("unchecked")
    static Map<String, Object> apply(ReportCustomization.Configuration config, Map<String, Object> analysis,
                                     Map<String, Object> logical, Map<String, Map<String, Object>> dictionaries,
                                     ReportCrossCuts resolver) {
        var axes = new LinkedHashMap<String, Projection>();
        for (var question : config.questions()) {
            if (!question.included() || question.cut() == null) continue;
            var cut = resolver.resolveWithValues(logical, question.id(), question.cut(), dictionaries);
            boolean numericSummary = question.representations() != null
                    && question.representations().stream().anyMatch(NUMERIC_GRAPHS::contains);
            if (numericSummary && cut.numericValues() == null)
                throw new IllegalArgumentException("Los gráficos de distribución requieren un corte de fuente numérica.");
            axes.put(question.id(), new Projection(cut, numericSummary));
        }
        if (axes.isEmpty()) return analysis;
        var matrix = (List<Map<String, Object>>) logical.get("matrix");
        var result = new LinkedHashMap<>(analysis);
        result.put("result", project((Map<String, Object>) analysis.get("result"), axes, matrix, null));
        return result;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> project(Map<String, Object> original, Map<String, Projection> axes,
                                                List<Map<String, Object>> matrix, String origin) {
        var result = new LinkedHashMap<>(original);
        var variables = (List<Map<String, Object>>) original.get("variables");
        result.put("variables", variables.stream().map(variable -> {
            String id = (String) variable.get("question_id");
            var projection = axes.get(id);
            return projection == null ? variable : frequencies(variable, id, projection, matrix, origin);
        }).toList());
        if (original.get("strata") instanceof List<?> strata) {
            result.put("strata", strata.stream().map(item -> {
                var stratum = (Map<String, Object>) item;
                return project(stratum, axes, matrix, (String) stratum.get("origin"));
            }).toList());
        }
        return result;
    }

    private static Map<String, Object> frequencies(Map<String, Object> original, String id, Projection projection,
                                                    List<Map<String, Object>> matrix, String origin) {
        var cut = projection.cut();
        var axis = cut.axis();
        var numbers = new ArrayList<Double>();
        int[] counts = new int[axis.labels().size()];
        int included = 0, outside = 0, unavailable = 0, missing = 0, notApplicable = 0, mentions = 0;
        for (int i = 0; i < matrix.size(); i++) {
            var row = matrix.get(i);
            if (origin != null && !origin.equals(row.get("origin"))) continue;
            Object state = ((Map<?, ?>) row.get("states")).get(id);
            if ("SIN_RESPUESTA".equals(state)) missing++;
            if ("NO_APLICA".equals(state)) notApplicable++;
            if (!"CON_VALOR".equals(state)) continue;
            var positions = axis.assignments().get(i);
            if (positions == null) unavailable++;
            else if (positions.isEmpty()) outside++;
            else {
                included++;
                mentions += positions.size();
                for (int position : positions) counts[position]++;
                if (projection.numericSummary()) numbers.add(Double.parseDouble(cut.numericValues().get(i).toString()));
            }
        }
        var distribution = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < counts.length; i++) {
            var option = new LinkedHashMap<String, Object>();
            option.put("code", Integer.toString(i));
            option.put("label", axis.labels().get(i));
            option.put("count", counts[i]);
            option.put("respondent_base", included);
            option.put("respondent_percent", percent(counts[i], included));
            option.put("mention_base", mentions);
            option.put("mention_percent", percent(counts[i], mentions));
            distribution.add(option);
        }
        var result = new LinkedHashMap<String, Object>();
        result.put("question_id", id);
        result.put("label", original.get("label"));
        if (original.containsKey("source_versions")) result.put("source_versions", original.get("source_versions"));
        result.put("type", axis.multiple() ? "checkbox" : "radio");
        result.put("total", included);
        result.put("answered", included);
        result.put("applicable_base", included);
        result.put("response_percent", percent(included, included));
        result.put("missing", 0);
        result.put("not_applicable", 0);
        result.put("mentions", mentions);
        result.put("distribution", distribution);
        result.put("numeric", null);
        result.put("advanced", Map.of());
        result.put("cut_source", axis.source());
        result.put("cut_source_hash", axis.sourceHash());
        result.put("method", "Corte aplicado · Base: " + included + " envíos incluidos · Fuera del corte: " + outside
                + " · Sin valor en la fuente: " + unavailable + " · Sin respuesta: " + missing + " · No aplica: " + notApplicable + ".");
        if (!numbers.isEmpty()) {
            result.put("unit", cut.unit());
            result.put("univariate", UnivariateSummary.calculate(numbers, cut.unit()));
            result.put("advanced", ReportAdvancedProjection.numericCharts(numbers));
        }
        return result;
    }

    private static Double percent(int count, int base) {
        return base == 0 ? null : 100.0 * count / base;
    }
}
