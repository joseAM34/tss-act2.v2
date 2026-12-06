package bo.edu.umss.mercado.reporting;

import java.util.*;

/** Amplía representaciones, nunca solicita originales de texto por iniciativa propia. */
public final class ReportLocalPreparation {
    private ReportLocalPreparation() {}

    @SuppressWarnings("unchecked")
    public static ReportCustomization.Configuration expand(ReportCustomization.Configuration c, Map<String,Object> result) {
        var variables = (List<Map<String,Object>>) result.get("variables");
        if (c.questions() == null || c.crossIds() == null || c.crossIds().size() > 10 || c.questions().size() != variables.size())
            throw new IllegalArgumentException("Las preguntas no corresponden al análisis.");
        var questions = new ArrayList<ReportCustomization.Question>();
        for (int i = 0; i < variables.size(); i++) {
            var v = variables.get(i); var q = c.questions().get(i);
            if (!q.id().equals(v.get("question_id"))) throw new IllegalArgumentException("Orden de preguntas no válido.");
            var reps = new LinkedHashSet<>(List.of("table", "columns", "bars"));
            if (Set.of("radio", "select", "coverage").contains(v.get("type")) && v.get("numeric") == null)
                reps.addAll(List.of("pie", "donut"));
            if (v.get("advanced") instanceof Map<?,?> a) {
                if (a.containsKey("histogram")) reps.add("histogram");
                if (a.containsKey("box")) reps.add("box");
                if (a.containsKey("time")) reps.addAll(List.of("line", "area"));
            }
            if (v.get("univariate") instanceof Map<?,?> u && u.get("n") instanceof Number n && n.intValue() > 0
                    || v.get("quality") instanceof Map<?,?> p && "NUMERIC".equals(p.get("kind"))
                    && p.get("n") instanceof Number n2 && n2.intValue() > 0)
                reps.addAll(List.of("polygon", "ogive"));
            // Solo textos solicitados; nunca ampliar confirmaciones sensibles.
            if (q.representations() != null) reps.addAll(q.representations());
            questions.add(new ReportCustomization.Question(q.id(), true, q.title(), q.comment(), List.copyOf(reps), q.sensitiveAcknowledged()));
        }
        var settings = c.crossSettings() == null ? List.<ReportCustomization.Cross>of() : c.crossSettings();
        var crosses = c.crossIds().stream().map(id -> {
            var old = settings.stream().filter(s -> s.id().equals(id)).findFirst();
            return new ReportCustomization.Cross(id, old.map(ReportCustomization.Cross::title).orElse("Comparación"),
                    old.map(ReportCustomization.Cross::comment).orElse(""), List.of("table", "heat", "grouped", "stacked"),
                    old.map(ReportCustomization.Cross::assumeIndependent).orElse(null),
                    old.map(ReportCustomization.Cross::exploratorySmallCounts).orElse(null));
        }).toList();
        return new ReportCustomization.Configuration(c.analysisId(), c.title(), c.introduction(), true, true, true,
                c.comment(), questions, c.crossIds(), crosses, c.advanced(), c.assumeIndependent(), c.exploratorySmallCounts());
    }
}
