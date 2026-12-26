package bo.edu.umss.mercado.survey;

import static org.assertj.core.api.Assertions.assertThat;

import bo.edu.umss.mercado.data.CanonicalJson;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class VariableNamesTest {
    @ParameterizedTest
    @ValueSource(strings = {"titulados-oficial", "empleadores-oficial"})
    void everyOfficialQuestionHasItsOwnShortName(String template) {
        var base = new OfficialSurveyTemplates().get(template).questions();
        for (var questions : List.of(base, OfficialSurveyTemplates.collectionQuestions(template, base))) {
            var used = new HashSet<String>();
            for (var question : questions) {
                String name = VariableNames.of(question.label());
                assertThat(CanonicalJson.read(VariableNames.json(), Map.class)).containsValue(name);
                assertThat(name).as(question.id()).isNotBlank().hasSizeLessThanOrEqualTo(60).doesNotContain("?", "¿", "\n");
                assertThat(used.add(name)).as("nombre repetido: " + name).isTrue();
            }
        }
    }

    @Test
    void anEditedOrForeignQuestionKeepsItsOwnText() {
        String official = "¿Qué antigüedad tiene en su actual trabajo?";
        assertThat(VariableNames.of(official)).isEqualTo("Antigüedad en el trabajo actual");
        assertThat(VariableNames.of("  ¿Qué antigüedad tiene\n en su actual   trabajo? ")).isEqualTo("Antigüedad en el trabajo actual");
        assertThat(VariableNames.of("¿Qué antigüedad tiene en su empresa?")).isEqualTo("¿Qué antigüedad tiene en su empresa?");
        assertThat(VariableNames.of(null)).isEmpty();
        assertThat(VariableNames.differs("Género", "Género:")).isFalse();
        assertThat(VariableNames.lines("Pregunta propia", "Género:", official, official))
                .containsExactly("Antigüedad en el trabajo actual: " + official);
    }

    @Test
    @SuppressWarnings("unchecked")
    void aChartIsNamedOnACopyAndKeepsTheFullQuestions() {
        String size = "Tamaño de la organización", hired = "¿La organización ha contratado Ingenieros de la carrera de Sistemas en los últimos 5 años?";
        String level = "¿Qué nivel de formación académica o actualización profesional, demanda su organización para contratar nuevos profesionales del área?";
        var layer = Map.<String, Object>of("label", level + ": Licenciatura", "matrix", List.of());
        var table = Map.<String, Object>of("type", "tabulation", "dimensions", List.of(Map.of("id", "a", "label", size),
                Map.of("id", "b", "label", hired), Map.of("id", "c", "label", level)), "layers", List.of(layer));
        var chart = new java.util.LinkedHashMap<>(table);
        chart.put("strata", List.of(Map.of("origin", "REAL", "result", table)));
        String before = CanonicalJson.json(chart);

        var named = VariableNames.chart(chart);

        assertThat(CanonicalJson.json(chart)).isEqualTo(before);
        assertThat((List<Map<String, Object>>) named.get("dimensions")).extracting(d -> d.get("label"))
                .containsExactly(size, "Contratación de ingenieros de Sistemas (últimos 5 años)", "Nivel de formación demandado");
        assertThat((List<Map<String, Object>>) named.get("layers")).extracting(l -> l.get("label"))
                .containsExactly("Nivel de formación demandado: Licenciatura");
        assertThat((List<String>) named.get("question_lines")).containsExactly(
                "Contratación de ingenieros de Sistemas (últimos 5 años): " + hired, "Nivel de formación demandado: " + level);
        assertThat(CanonicalJson.json(named.get("strata"))).contains("Nivel de formación demandado: Licenciatura").doesNotContain("¿Qué nivel");
    }
}
