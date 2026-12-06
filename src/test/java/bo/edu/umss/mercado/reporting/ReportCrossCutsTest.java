package bo.edu.umss.mercado.reporting;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.data.CaptureStore;
import bo.edu.umss.mercado.statistics.TextDictionaryService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReportCrossCutsTest {
    @Test
    void listsOnlyDistinctExtractedValuesInNumericOrder() {
        var dictionary = mock(TextDictionaryService.class);
        var projection = mock(ReportTextProjection.class);
        var cuts = new ReportCrossCuts(mock(CaptureStore.class), dictionary, projection);
        String id = "T01";
        Map<String, Object> logical = Map.of(
                "dictionary", List.of(Map.of("question_id", id, "type", "text", "label", "Vida profesional")),
                "matrix", List.of(), "members", List.of());
        Map<String, Object> selected = Map.of(
                "rules", "", "hash", CanonicalJson.hash(""),
                "numeric", Map.of("hash", "revision", "definition",
                        Map.of("enabled", true, "unit", "años", "mappings", Map.of("diez años", 10))));
        var selections = Map.of(id, selected);
        when(dictionary.selections(logical)).thenReturn(selections);
        when(projection.numericLogical(logical, selections)).thenReturn(Map.of("matrix", List.of(
                row(id, "10", "CON_VALOR"), row(id, "2.50", "CON_VALOR"), row(id, "0", "CON_VALOR"),
                row(id, "2.5", "CON_VALOR"), row(id, "35", "CON_VALOR"), row(id, "99", "SIN_RESPUESTA"))));

        var sources = cuts.options(logical, id);
        assertThat(sources.getFirst()).doesNotContainKey("observedValues");
        assertThat(sources.getLast())
                .containsEntry("id", "numeric")
                .containsEntry("observedValues", List.of("0", "2.5", "10", "35"))
                .containsEntry("minimum", "0")
                .containsEntry("maximum", "35");
    }

    private static Map<String, Object> row(String id, String value, String state) {
        return Map.of("states", Map.of(id, state), "values", Map.of(id, value));
    }

    @Test
    void uncheckingARangeKeepsItsSharedBoundaryOutOfOtherRanges() {
        var cuts = new ReportCrossCuts(null, null, null);
        String id = "T01";
        Map<String, Object> logical = Map.of(
                "dictionary", List.of(Map.of("question_id", id, "type", "number",
                        "treatment", "MAGNITUD_ENTERA", "label", "Vida profesional")),
                "matrix", List.of(row(id, "0", "CON_VALOR"), row(id, "5", "CON_VALOR"),
                        row(id, "6", "CON_VALOR"), row(id, "10", "CON_VALOR")));
        var ranges = List.of(new ReportCrossCuts.Range("0", "5"), new ReportCrossCuts.Range("5", "10"));
        var filtered = cuts.resolve(logical, id,
                new ReportCrossCuts.Cut("original", List.of(), ranges, null, List.of(1)));
        assertThat(filtered.labels()).containsExactly("> 5 y ≤ 10");
        assertThat(filtered.assignments()).containsExactly(List.of(), List.of(), List.of(0), List.of(0));
        assertThat(filtered.ranges()).containsExactly(List.of("0", "5"), List.of("5", "10"));

        var restored = cuts.resolve(logical, id, new ReportCrossCuts.Cut("original", List.of(), ranges));
        assertThat(restored.assignments()).containsExactly(List.of(0), List.of(0), List.of(1), List.of(1));
    }
}
