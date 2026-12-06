package bo.edu.umss.mercado.statistics;

import bo.edu.umss.mercado.reporting.MultivariableTabulation;
import bo.edu.umss.mercado.wrangling.GenericPreparationService;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DesktopSurveyCasesTest {
    private static final String AGE = "edad";
    private static final String WORK = "estado_laboral";
    private static final String INTEREST = "interes_posgrado";
    private static final List<String> AGES = List.of("19–22", "23–26", "27–30", "31–34", "35 o más");
    private static final List<Map<String, Object>> FIXTURE = List.of(
            response("Empleado", "Sí", "19–22"), response("Empleado", "Sí", "23–26"),
            response("Empleado", "Sí", "23–26"), response("Empleado", "No", "27–30"),
            response("Desempleado", "Sí", "23–26"), response("Desempleado", "Sí", "23–26"),
            response("Desempleado", "No", "27–30"), response("Desempleado", "No", "27–30"));

    @Test
    void ageBandsKeepEveryCategoryAndMatchDesktopCountsAndPercentages() {
        var age = results(new GenericAnalysisService(null, null).calculate(source(FIXTURE)).get("variables")).getFirst();
        var bands = results(age.get("distribution"));
        assertThat(age).containsEntry("answered", 8);
        assertThat(bands).extracting(band -> band.get("label")).containsExactlyElementsOf(AGES);
        assertThat(bands).extracting(band -> band.get("count")).containsExactly(1, 4, 3, 0, 0);
        assertThat(bands).extracting(band -> band.get("respondent_percent"))
                .containsExactly(12.5, 50d, 37.5, 0d, 0d);

        int total = 0;
        var cumulative = new ArrayList<Integer>();
        var cumulativePercentages = new ArrayList<Double>();
        var proportions = new ArrayList<Double>();
        int valid = (int) age.get("answered");
        for (var band : bands) {
            int count = (int) band.get("count");
            total += count;
            cumulative.add(total);
            proportions.add((double) count / valid);
            cumulativePercentages.add(100d * total / valid);
        }
        assertThat(proportions).containsExactly(.125, .5, .375, 0d, 0d);
        assertThat(cumulative).containsExactly(1, 5, 8, 8, 8);
        assertThat(cumulativePercentages).containsExactly(12.5, 62.5, 100d, 100d, 100d);
    }

    @Test
    void twoQuestionCrossMatchesAllMarginsAndThreePercentageBases() {
        var cross = cross(FIXTURE);
        assertThat(cross).containsEntry("n", 8L)
                .containsEntry("observed", List.of(List.of(3L, 1L), List.of(2L, 2L), List.of(0L, 0L)))
                .containsEntry("row_totals", List.of(4L, 4L, 0L))
                .containsEntry("column_totals", List.of(5L, 3L));
        assertThat(cross.get("row_percentages")).isEqualTo(List.of(
                List.of(75d, 25d), List.of(50d, 50d), Arrays.asList(null, null)));
        assertThat(cross.get("column_percentages")).isEqualTo(List.of(
                List.of(60d, 100d / 3), List.of(40d, 200d / 3), List.of(0d, 0d)));
        assertThat(cross.get("total_percentages")).isEqualTo(List.of(
                List.of(37.5, 12.5), List.of(25d, 25d), List.of(0d, 0d)));
    }

    @Test
    void threeQuestionTabulationMatchesAllThirtyCellsAndReconcilesAgeLayers() {
        var triple = triple(FIXTURE);
        assertThat(triple).containsEntry("eligible_submissions", 8).containsEntry("assignments", 8);
        var cells = results(triple.get("cells"));
        var counts = List.of(1, 2, 0, 0, 0,  0, 0, 1, 0, 0,
                             0, 2, 0, 0, 0,  0, 0, 2, 0, 0,
                             0, 0, 0, 0, 0,  0, 0, 0, 0, 0);
        assertThat(cells).extracting(c -> c.get("frequency")).containsExactlyElementsOf(counts);
        assertThat(cells).extracting(c -> c.get("submission_percentage"))
                .containsExactlyElementsOf(counts.stream().map(n -> 12.5 * n).toList());

        var layers = results(triple.get("layers"));
        assertThat(layers).hasSize(5);
        assertThat(layers.stream().map(layer -> results(layer.get("matrix")).stream()
                .map(row -> row.get("counts")).toList()).toList()).containsExactly(
                List.of(List.of(1, 0), List.of(0, 0), List.of(0, 0)),
                List.of(List.of(2, 0), List.of(2, 0), List.of(0, 0)),
                List.of(List.of(0, 1), List.of(0, 2), List.of(0, 0)),
                List.of(List.of(0, 0), List.of(0, 0), List.of(0, 0)),
                List.of(List.of(0, 0), List.of(0, 0), List.of(0, 0)));
        var pairTotals = new ArrayList<Integer>();
        for (int start = 0; start < cells.size(); start += AGES.size()) {
            pairTotals.add(cells.subList(start, start + AGES.size()).stream()
                    .mapToInt(c -> (int) c.get("frequency")).sum());
        }
        assertThat(pairTotals).containsExactly(3, 1, 2, 2, 0, 0);
    }

    @Test
    void missingAgeChangesTheTripleBaseButPreservesTheValidWorkInterestPair() {
        var records = new ArrayList<>(FIXTURE);
        records.add(response("Empleado", "Sí", null));

        assertThat(cross(records)).containsEntry("n", 9L);
        var triple = triple(records);
        assertThat(triple).containsEntry("eligible_submissions", 8).containsEntry("excluded_submissions", 1);
        assertThat(triple.get("exclusions")).isEqualTo(Map.of("edad:SIN_RESPUESTA", 1));
        assertThat(results(triple.get("cells")).get(1))
                .containsEntry("frequency", 2).containsEntry("submission_percentage", 25d);
    }

    @Test
    void emptyBasesKeepZeroCountsAndUndefinedPercentages() {
        var age = results(new GenericAnalysisService(null, null).calculate(source(List.of())).get("variables")).getFirst();
        assertThat(results(age.get("distribution"))).allSatisfy(band ->
                assertThat(band).containsEntry("count", 0).containsEntry("respondent_percent", null));
        var cross = cross(List.of());
        assertThat(cross).containsEntry("n", 0L).containsEntry("status", "SIN_DATOS");
        var rowPercentages = (List<?>) cross.get("row_percentages");
        assertThat((List<?>) rowPercentages.getFirst()).containsOnlyNulls();
        assertThat(results(triple(List.of()).get("cells"))).hasSize(30).allSatisfy(cell ->
                assertThat(cell).containsEntry("frequency", 0).containsEntry("submission_percentage", null));
    }

    private static Map<String, Object> response(String work, String interest, String age) {
        return Map.of("values", age == null ? Map.of(WORK, work, INTEREST, interest) : Map.of(WORK, work, INTEREST, interest, AGE, age),
                "states", Map.of(WORK, "CON_VALOR", INTEREST, "CON_VALOR", AGE, age == null ? "SIN_RESPUESTA" : "CON_VALOR"));
    }

    private static Map<String, Object> category(String id, List<String> labels) {
        return Map.of("question_id", id, "label", id, "type", "select", "treatment", "NOMINAL",
                "options", labels.stream().map(label -> Map.of("value", label, "label", label)).toList());
    }

    private static Map<String, Object> source(List<Map<String, Object>> records) {
        return Map.of("rules_version", GenericPreparationService.RULES, "definition", Map.of("title", "Pruebas ficticias de titulados"),
                "dictionary", List.of(category(AGE, AGES), category(WORK, List.of("Empleado", "Desempleado", "Emprendimiento")),
                        category(INTEREST, List.of("Sí", "No"))), "matrix", records);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cross(List<Map<String, Object>> records) {
        return (Map<String, Object>) new GenericCrossService(null, null).calculate(source(records),
                new GenericCrossService.Spec(WORK, INTEREST, .05, false, "", "", false)).get("table");
    }

    private static Map<String, Object> triple(List<Map<String, Object>> records) {
        return MultivariableTabulation.calculate(MultivariableTabulation.source(source(records)), List.of(WORK, INTEREST, AGE));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> results(Object value) {
        return (List<Map<String, Object>>) value;
    }
}
