package bo.edu.umss.mercado.survey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class OfficialSurveyTemplatesTest {
    private final OfficialSurveyTemplates templates = new OfficialSurveyTemplates();

    @Test
    void sourceStructuresKeepTheirActualFieldsWithoutReconstructingUncollectedQuestions() {
        var graduates = templates.get("titulados-oficial");
        var employers = templates.get("empleadores-oficial");
        assertThat(templates.all()).hasSize(2);
        assertThat(graduates.questions()).hasSize(49);
        assertThat(employers.questions()).hasSize(30);
        assertThat(graduates.questions()).extracting(Question::id)
                .doesNotContain("anio_egreso", "meses_vida_profesional", "meses_desempleado", "competencia_tecnica_01");
        assertThat(employers.questions()).extracting(Question::id)
                .doesNotContain("email_contacto", "otro_cargo");
        assertThat(question(graduates, "edad").type()).isEqualTo("select");
        assertThat(question(graduates, "edad").options()).extracting(Question.Option::label)
                .containsExactly("19 - 22 años", "23 - 26 años", "27 - 30 años", "31 - 34 años", "35 años o más");
        assertThat(question(graduates, "anios_vida_profesional").type()).isEqualTo("text");
        assertThat(question(graduates, "tiempo_desempleado").type()).isEqualTo("text");
        assertThat(question(graduates, "remuneracion_mensual").type()).isEqualTo("select");
        assertThat(question(graduates, "area_organizacion").type()).isEqualTo("checkbox");
        assertThat(question(graduates, "asignaturas_ventaja").maxSelections()).isEqualTo(5);
        assertThat(question(graduates, "asignaturas_poca_utilidad").maxSelections()).isEqualTo(5);
        assertThat(question(graduates, "otra_asignatura_poca_utilidad").type()).isEqualTo("textarea");
        var cargos = question(employers, "cargos_desempenados");
        assertThat(cargos.options()).contains(new Question.Option("DOCENTES", "Docentes"));
        assertThat(cargos.options()).contains(new Question.Option("CALIDAD_SOFTWARE", "Control de calidad se software"));
        assertThat(cargos.maxSelections()).isEqualTo(cargos.options().size());
        assertThat(employers.reviewNotes().get(cargos.id())).contains("categorías observadas", "no acredita");
    }

    @Test
    void allEighteenEmployerCriteriaAreUniqueAndKeepNoSabeWithoutChangingTheFirstTen() {
        var official = templates.get("empleadores-oficial");
        var criteria = official.questions().stream().filter(q -> q.id().startsWith("criterio_")).toList();
        assertThat(criteria).hasSize(18);
        assertThat(criteria).extracting(Question::label).doesNotHaveDuplicates();
        var old = new SurveyCatalog().get("empleadores");
        for (int index = 1; index <= 18; index++) {
            var current = question(official, "criterio_%02d".formatted(index));
            assertThat(current.options()).extracting(Question.Option::value).containsExactly(
                    "TOTALMENTE_ACUERDO", "PARCIALMENTE_ACUERDO", "TOTALMENTE_DESACUERDO", "NO_SABE");
            if (index <= 10) {
                var initial = old.questions().stream().filter(q -> q.id().equals(current.id())).findFirst().orElseThrow();
                assertThat(current.label()).isEqualTo(initial.label());
                assertThat(current.options()).isEqualTo(initial.options());
            }
        }
    }

    @Test
    void reconstructedDefinitionsAreEditableAndDoNotPretendToKnowOriginalRequiredFieldsOrSkips() {
        for (var template : templates.all()) {
            assertThat(template.version()).isEqualTo(template.key().equals("empleadores-oficial")
                    ? "2026-10-fuente-oficial-3" : "2026-10-fuente-oficial-2");
            assertThat(template.reviewNotes()).hasSize(template.questions().size());
            assertThat(template.questions()).extracting(Question::id).doesNotHaveDuplicates();
            for (var question : template.questions()) {
                assertThat(question.required()).isFalse();
                assertThat(question.dependsOn()).isNull();
                assertThat(question.dependsValue()).isNull();
                assertThat(template.reviewNotes().get(question.id())).contains("columna", "Revise obligatoriedad y saltos");
                assertThat(question.min()).isNull();
                assertThat(question.max()).isNull();
                assertThat(question.options()).extracting(Question.Option::value).doesNotHaveDuplicates();
                assertThat(question.options()).allSatisfy(option -> {
                    assertThat(option.value()).matches("[A-Za-z][A-Za-z0-9_]{0,99}");
                    assertThat(option.label()).isNotBlank().hasSizeLessThanOrEqualTo(1000);
                });
                boolean selection = Set.of("select", "radio", "checkbox").contains(question.type());
                assertThat(!question.options().isEmpty()).isEqualTo(selection);
                assertThat(question.minSelections()).isZero();
                if (question.type().equals("checkbox")) {
                    assertThat(question.maxSelections()).isBetween(1, question.options().size());
                } else {
                    assertThat(question.maxSelections()).isEqualTo(1);
                }
            }
        }
        assertThat(templates.get("titulados-oficial").reviewNotes().get("concordancia_formacion"))
                .contains("encabezado exportado está incompleto");
    }

    @Test
    void recipesAreImmutableAndCannotBeConfusedWithAnUnknownSource() {
        assertThatThrownBy(() -> templates.all().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> templates.get("titulados-oficial").questions().clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> templates.get("titulados-oficial").questions().getFirst().options().clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> templates.get("inexistente")).isInstanceOf(ResponseStatusException.class);
        var mutable = new java.util.ArrayList<>(templates.get("titulados-oficial").questions());
        var independent = new OfficialSurveyTemplates.Template("copy", "Copy", "Editable", "1", mutable);
        mutable.clear();
        assertThat(independent.questions()).hasSize(49);
    }

    @Test
    void publicCollectionRequiresAnAnswerEvenWhenTheSourceQuestionsAreOptional(){
        var source=templates.get("empleadores-oficial");
        var survey=new SurveyDefinition(source.key(),source.title(),source.description(),source.version(),source.questions());
        var fields=new org.springframework.util.LinkedMultiValueMap<String,String>();
        fields.set("consent","SI");
        var validator=new SurveyValidator();
        assertThat(validator.validatePublic(survey,fields).errors()).containsKey("_form");
        assertThat(validator.validate(survey,fields).valid()).isTrue();
        fields.set("nombre_organizacion"," \u00a0\u200b\ufeff");
        assertThat(validator.validatePublic(survey,fields).errors()).containsKey("_form");
        fields.set("nombre_organizacion","Organización de prueba");
        assertThat(validator.validatePublic(survey,fields).valid()).isTrue();
    }

    @Test
    void collectionVersionAsksInformantRoleButBaseTemplateKeepsTheExcelColumnsCpC107() {
        var employers = templates.get("empleadores-oficial");
        assertThat(employers.questions()).extracting(Question::id).doesNotContain("cargo_informante", "otro_cargo_informante");
        var collection = OfficialSurveyTemplates.collectionQuestions("empleadores-oficial", employers.questions());
        var ids = collection.stream().map(Question::id).toList();
        assertThat(ids.subList(ids.indexOf("sector") + 1, ids.indexOf("sector") + 3)).containsExactly("cargo_informante", "otro_cargo_informante");
        var role = collection.get(ids.indexOf("cargo_informante"));
        assertThat(role.section()).isEqualTo(question(employers, "sector").section());
        assertThat(role.options()).extracting(Question.Option::value).contains("RECURSOS_HUMANOS", "OTRO");
        assertThat(role.hint()).contains("no escriba su nombre");
        assertThat(role.required()).isTrue();
        // CP-C4-33: el nivel demandado ya no puede quedar sin elegir.
        assertThat(question(employers, "nivel_formacion_demandado").required()).isFalse();
        assertThat(collection.get(ids.indexOf("nivel_formacion_demandado")).required()).isTrue();
        var other = collection.get(ids.indexOf("otro_cargo_informante"));
        assertThat(other.dependsOn()).isEqualTo("cargo_informante");
        assertThat(other.dependsValue()).isEqualTo("OTRO");
        // Idempotente: preparar dos veces no duplica las preguntas.
        assertThat(OfficialSurveyTemplates.collectionQuestions("empleadores-oficial", collection)).extracting(Question::id).doesNotHaveDuplicates();
    }

    @Test
    void graduateCollectionAsksNumbersAndFutureFundingButBaseTemplateKeepsTheExcelColumnsCpC324AndCpC432() {
        var graduates = templates.get("titulados-oficial");
        var collection = OfficialSurveyTemplates.collectionQuestions("titulados-oficial", graduates.questions());
        var ids = collection.stream().map(Question::id).toList();
        assertThat(collection).hasSize(50);
        assertThat(graduates.questions()).extracting(Question::id).doesNotContain("financiamiento_futuro", "meses_desempleado");
        var funding = collection.get(ids.indexOf("institucion_interes") + 1);
        assertThat(funding.id()).isEqualTo("financiamiento_futuro");
        assertThat(funding.dependsOn()).isEqualTo("interes_posgrado");
        assertThat(funding.dependsValue()).isEqualTo("SI");
        assertThat(funding.required()).isTrue();
        assertThat(funding.options()).extracting(Question.Option::value)
                .contains("RECURSOS_PROPIOS", "BECA_TOTAL", "BECA_PARCIAL", "CREDITO_EDUCATIVO", "NO_SABE");
        var years = collection.get(ids.indexOf("anios_vida_profesional"));
        var months = collection.get(ids.indexOf("anios_vida_profesional") + 1);
        assertThat(ids).doesNotContain("tiempo_desempleado");
        assertThat(months.id()).isEqualTo("meses_desempleado");
        assertThat(java.util.List.of(years, months)).allSatisfy(q -> {
            assertThat(q.type()).isEqualTo("number");
            assertThat(q.min()).isZero();
        });
        assertThat(OfficialSurveyTemplates.collectionUnit(years)).isEqualTo("años completos");
        assertThat(OfficialSurveyTemplates.collectionUnit(months)).isEqualTo("meses completos");
        // Si alguien cambia el enunciado, la unidad deja de constar.
        assertThat(OfficialSurveyTemplates.collectionUnit(new Question(years.id(), years.section(), "Otro enunciado", "number", false,
                java.util.List.of(), null, null, 0, 1, years.hint(), years.min(), years.max()))).isEmpty();
        assertThat(OfficialSurveyTemplates.collectionQuestions("titulados-oficial", collection)).isEqualTo(collection);
        // Sin la pregunta de interés no hay de quién depender, así que no se añade.
        var withoutInterest = graduates.questions().stream().filter(q -> !q.id().equals("interes_posgrado")).toList();
        assertThat(OfficialSurveyTemplates.collectionQuestions("titulados-oficial", withoutInterest)).extracting(Question::id)
                .doesNotContain("financiamiento_futuro");
        // Sin la institución, queda justo después del interés y nunca antes.
        var withoutInstitution = graduates.questions().stream().filter(q -> !q.id().equals("institucion_interes")).toList();
        assertThat(OfficialSurveyTemplates.collectionQuestions("titulados-oficial", withoutInstitution)).extracting(Question::id)
                .containsSequence("interes_posgrado", "financiamiento_futuro");
    }

    private static Question question(OfficialSurveyTemplates.Template template, String id) {
        return template.questions().stream().filter(question -> question.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void sourceQuestionsUndoOnlyWhatTheCollectionAdded() {
        for (String key : java.util.List.of("titulados-oficial", "empleadores-oficial")) {
            var base = templates.get(key).questions();
            var collection = OfficialSurveyTemplates.collectionQuestions(key, base);
            assertThat(collection).isNotEqualTo(base);
            assertThat(templates.sourceQuestions(key, collection, false)).isEqualTo(base);
            assertThat(templates.sourceQuestions(key, base, false)).isEqualTo(base);
        }
        String key = "titulados-oficial";
        var collection = OfficialSurveyTemplates.collectionQuestions(key, templates.get(key).questions());
        var edited = collection.stream().map(q -> q.id().equals("anios_vida_profesional") ? new Question(q.id(), q.section(), "Años cumplidos de trabajo", q.type(),
                q.required(), q.options(), q.dependsOn(), q.dependsValue(), q.minSelections(), q.maxSelections(), q.hint(), q.min(), q.max()) : q).toList();
        assertThat(templates.sourceQuestions(key, edited, false)).filteredOn(q -> q.id().equals("anios_vida_profesional"))
                .singleElement().satisfies(q -> { assertThat(q.label()).isEqualTo("Años cumplidos de trabajo"); assertThat(q.type()).isEqualTo("number"); });
        var own = new java.util.ArrayList<>(collection);
        own.add(new Question("propia", "Otra", "¿Por qué esa fuente?", "text", false, java.util.List.of(), "financiamiento_futuro", "NO_SABE", 0, 1, "", null, null));
        assertThat(templates.sourceQuestions(key, own, false)).isEqualTo(own);
        var without = collection.stream().filter(q -> !q.id().equals("meses_desempleado")).toList();
        assertThat(templates.sourceQuestions(key, without, false)).extracting(Question::id).doesNotContain("tiempo_desempleado");
        assertThat(templates.sourceQuestions(key, without, true)).isEqualTo(templates.get(key).questions());
    }
}
