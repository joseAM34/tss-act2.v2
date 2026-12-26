package bo.edu.umss.mercado.survey;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.util.LinkedMultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;

class SurveyValidatorTest {
    private final SurveyValidator validator = new SurveyValidator();
    private final LinkedMultiValueMap<String, String> fields = new LinkedMultiValueMap<>();

    SurveyValidatorTest() {
        fields.set("consent", "SI");
        fields.set("formToken", "test");
        fields.set("_csrf", "test");
    }

    // CP-C2-12: los campos de control no cuentan como respuestas.
    private SurveyDefinition textSurvey(boolean required) {
        var question = new Question("texto", "Datos", "Comentario", "text", required,
                List.of(), null, null, 0, 1, null, null, null);
        return new SurveyDefinition("prueba", "Prueba", "", "1", List.of(question));
    }

    @Test
    void controlFieldsAloneCannotCompleteAnOptionalSurvey() {
        var result = validator.validatePublic(textSurvey(false), fields);
        assertThat(result.errors()).containsOnlyKeys("_form");
        assertThat(result.answers()).isEmpty();
        assertThat(result.states()).containsEntry("texto", AnswerState.SIN_RESPUESTA);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " \t\n", "\u00a0", "\u200b", "\ufeff", " \u00a0\u200b\ufeff"})
    void blankOrInvisibleTextCannotSatisfyARequiredQuestion(String value) {
        fields.set("texto", value);
        var result = validator.validatePublic(textSurvey(true), fields);
        assertThat(result.errors()).containsOnlyKeys("texto");
        assertThat(result.answers()).isEmpty();
        assertThat(result.states()).containsEntry("texto", AnswerState.SIN_RESPUESTA);
    }

    @Test
    void visibleTextIsPreservedExactly() {
        String value = " Ingeniería\u00a0de Software y C++ ";
        fields.set("texto", value);
        var result = validator.validatePublic(textSurvey(false), fields);
        assertThat(result.valid()).isTrue();
        assertThat(result.answers()).containsEntry("texto", List.of(value));
        assertThat(result.states()).containsEntry("texto", AnswerState.CON_VALOR);
    }

    // CP-C4-37
    @ParameterizedTest
    @ValueSource(strings = {"EMPLEADO", "EMPRENDIMIENTO", "DESEMPLEADO"})
    void graduateCollectionIgnoresValuesFromOtherProfiles(String profile) {
        var source = new OfficialSurveyTemplates().get("titulados-oficial");
        var questions = source.questions().stream()
                .map(q -> OfficialSurveyTemplates.collectionDefault(source.key(), q, source.questions())).toList();
        var survey = new SurveyDefinition("demo", "Demo", "", "1", questions);
        for (var q : questions.subList(0, 2)) fields.set(q.id(), q.options().isEmpty() ? "30" : q.options().getFirst().value());
        fields.set("formacion_complementaria", "NO");
        fields.set("interes_posgrado", "NO");
        fields.set("estado_laboral", profile);
        var examples = java.util.Map.of("EMPLEADO", "nombre_organizacion",
                "EMPRENDIMIENTO", "origen_emprendimiento", "DESEMPLEADO", "motivo_no_trabajar");
        for (var q : questions) {
            if (examples.containsValue(q.id())) fields.set(q.id(), q.options().isEmpty() ? "Ejemplo" : q.options().getFirst().value());
        }
        var result = validator.validatePublic(survey, fields);
        assertThat(result.errors()).isEmpty();
        examples.forEach((kind, id) -> {
            assertThat(result.states().get(id)).isEqualTo(kind.equals(profile) ? AnswerState.CON_VALOR : AnswerState.NO_APLICA);
            assertThat(result.answers().containsKey(id)).isEqualTo(kind.equals(profile));
        });
        assertThat(result.states()).containsEntry("programa_cursado", AnswerState.NO_APLICA)
                .containsEntry("area_interes", AnswerState.NO_APLICA)
                .containsEntry("opinion_posgrado_fcyt", AnswerState.SIN_RESPUESTA);
        fields.set("interes_posgrado", "SI");
        fields.set("formacion_complementaria", "SI");
        var changed = validator.validatePublic(survey, fields);
        assertThat(changed.errors()).containsOnlyKeys("nivel_cursado", "institucion_cursada");
        assertThat(changed.states()).containsEntry("programa_cursado", AnswerState.SIN_RESPUESTA)
                .containsEntry("area_interes", AnswerState.SIN_RESPUESTA);
    }

    @ParameterizedTest
    @ValueSource(strings = {"EMPLEADO", "EMPRENDIMIENTO", "DESEMPLEADO"})
    void firstJobAppliesToEmployeesAndEntrepreneursOnly(String profile) {
        var source = new OfficialSurveyTemplates().get("titulados-oficial");
        var questions = source.questions().stream()
                .map(q -> OfficialSurveyTemplates.collectionDefault(source.key(), q, source.questions())).toList();
        var firstJob = questions.stream().filter(q -> q.id().equals("primer_empleo_actual")).findFirst().orElseThrow();
        assertThat(firstJob.dependsOn()).isEqualTo("estado_laboral");
        assertThat(firstJob.dependsValue()).isEqualTo("EMPLEADO|EMPRENDIMIENTO");
        var survey = new SurveyDefinition("demo", "Demo", "", "1", questions);
        for (var q : questions.subList(0, 2)) fields.set(q.id(), q.options().isEmpty() ? "30" : q.options().getFirst().value());
        fields.set("formacion_complementaria", "NO");
        fields.set("estado_laboral", profile);
        fields.set("primer_empleo_actual", "NO");
        var result = validator.validatePublic(survey, fields);
        assertThat(result.states().get("primer_empleo_actual"))
                .isEqualTo(profile.equals("DESEMPLEADO") ? AnswerState.NO_APLICA : AnswerState.CON_VALOR);
    }

    // CP-C4-36
    @ParameterizedTest
    @ValueSource(strings = {"text", "textarea"})
    void configuredBoundsApplyToPublicAndHistoricalAnswers(String type) {
        var q = new Question("texto", "Datos", "Detalle", type, false,
                List.of(), null, null, 0, 1, null, 3, 5);
        var survey = new SurveyDefinition("demo", "Demo", "", "1", List.of(q));
        for (String input : List.of("ab", "abc", "áñáçé", "abcdef")) {
            fields.set("texto", input);
            var history = new LinkedMultiValueMap<String,String>();
            history.set("texto", input);
            boolean valid = input.length() == 3 || input.length() == 5;
            assertThat(validator.validatePublic(survey, fields).valid()).isEqualTo(valid);
            assertThat(validator.validateHistorical(survey, history).valid()).isEqualTo(valid);
        }
        assertThat(validator.validateHistorical(survey, new LinkedMultiValueMap<>()).valid()).isTrue();
    }

    // CP-C4-36 y CP-C4-40
    @ParameterizedTest
    @ValueSource(strings = {"@#$^^*()&*%$%#$%", "...", "-", "¿?", "😀"})
    void symbolsAloneCannotPassAsText(String value) {
        for (String type : List.of("text", "textarea")) {
            var survey = new SurveyDefinition("demo", "Demo", "", "1", List.of(new Question("texto", "Datos", "Detalle", type, false,
                    List.of(), null, null, 0, 1, null, null, null)));
            fields.set("texto", value);
            var result = validator.validatePublic(survey, fields);
            assertThat(result.errors()).containsOnlyKeys("texto");
            assertThat(result.errors().get("texto")).contains("letra o un número");
            // Lo recibido antes no se rechaza ni se cambia: se revisa a mano.
            var history = new LinkedMultiValueMap<String, String>();
            history.set("texto", value);
            assertThat(validator.validateHistorical(survey, history).valid()).isTrue();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"C++", ".NET", "C#", "5", "¡Sí!", "日本"})
    void symbolsMixedWithLettersOrNumbersAreKept(String value) {
        fields.set("texto", value);
        assertThat(validator.validatePublic(textSurvey(true), fields).answers()).containsEntry("texto", List.of(value));
    }

    // CP-C4-32
    @Test
    void graduateCollectionAcceptsOnlyWholeNumbersAndConsistentUnemployment() {
        var source = new OfficialSurveyTemplates().get("titulados-oficial");
        var survey = new SurveyDefinition("demo", "Demo", "", "1",
                OfficialSurveyTemplates.collectionQuestions(source.key(), source.questions()));
        fields.set("edad", "EDAD_27_30");
        fields.set("genero", "MUJER");
        fields.set("formacion_complementaria", "NO");
        fields.set("interes_posgrado", "SI");
        fields.set("financiamiento_futuro", "BECA_PARCIAL");
        for (String wrong : List.of("5 años", "cinco", "2,5", "-1", "81")) {
            fields.set("anios_vida_profesional", wrong);
            assertThat(validator.validatePublic(survey, fields).errors()).as(wrong).containsOnlyKeys("anios_vida_profesional");
        }
        fields.set("anios_vida_profesional", "2");
        fields.set("meses_desempleado", "35");
        assertThat(validator.validatePublic(survey, fields).errors()).isEmpty();
        fields.set("meses_desempleado", "36");
        assertThat(validator.validatePublic(survey, fields).errors()).containsOnlyKeys("meses_desempleado");
        fields.set("meses_desempleado", "0");
        fields.remove("financiamiento_futuro");
        assertThat(validator.validatePublic(survey, fields).errors()).containsOnlyKeys("financiamiento_futuro");
        fields.set("interes_posgrado", "NO");
        assertThat(validator.validatePublic(survey, fields).errors()).isEmpty();
    }

    @Test
    void embeddedControlsCannotPassAsText() {
        fields.set("texto", "C++\u0007.NET");
        assertThat(validator.validatePublic(textSurvey(true), fields).errors()).containsKey("texto");
    }

    // CP-C4-33: aislar las preferencias del catálogo de titulados.
    private SurveyDefinition preferences() {
        var ids = List.of("interes_posgrado", "area_interes", "institucion_interes", "nivel_interes");
        var questions = new SurveyCatalog().get("titulados").questions().stream()
                .filter(q -> ids.contains(q.id())).toList();
        return new SurveyDefinition("titulados", "Preferencias", "", "1", questions);
    }

    private void selectPreferences() {
        fields.set("interes_posgrado", "SI");
        fields.set("area_interes", "IA");
        fields.set("institucion_interes", "EUPG");
        fields.set("nivel_interes", "MAESTRIA");
    }

    @ParameterizedTest
    @ValueSource(strings = {"area_interes", "institucion_interes", "nivel_interes"})
    void missingApplicablePreferenceRequiresCorrection(String id) {
        selectPreferences();
        var survey = preferences();
        var original = fields.remove(id);
        var result = validator.validatePublic(survey, fields);
        assertThat(result.errors()).containsOnlyKeys(id);
        assertThat(result.states()).containsEntry(id, AnswerState.SIN_RESPUESTA);
        assertThat(result.answers()).hasSize(3).doesNotContainKey(id);

        fields.put(id, original);
        var corrected = validator.validatePublic(survey, fields);
        assertThat(corrected.valid()).isTrue();
        assertThat(corrected.states()).containsEntry(id, AnswerState.CON_VALOR);
    }

    @Test
    void changingInterestToNoExcludesPreviousSelections() {
        selectPreferences();
        fields.set("interes_posgrado", "NO");
        var result = validator.validatePublic(preferences(), fields);
        assertThat(result.valid()).isTrue();
        assertThat(result.answers()).containsOnlyKeys("interes_posgrado");
        assertThat(result.states()).containsEntry("area_interes", AnswerState.NO_APLICA)
                .containsEntry("institucion_interes", AnswerState.NO_APLICA)
                .containsEntry("nivel_interes", AnswerState.NO_APLICA);
    }

    @ParameterizedTest
    @ValueSource(strings = {"MAESTRIA", "DOCTORADO"})
    void aSinglePreferenceCannotBeSubmittedTwice(String secondChoice) {
        selectPreferences();
        fields.add("nivel_interes", secondChoice);
        var result = validator.validatePublic(preferences(), fields);
        assertThat(result.errors()).containsOnlyKeys("nivel_interes");
        assertThat(result.answers()).doesNotContainKey("nivel_interes");
    }
}
