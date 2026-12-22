package bo.edu.umss.mercado.simulation;

import static org.assertj.core.api.Assertions.assertThat;

import bo.edu.umss.mercado.survey.Question;
import bo.edu.umss.mercado.survey.SurveyDefinition;
import bo.edu.umss.mercado.survey.SurveyValidator;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;

class ResponseGeneratorTest {
    static final List<Question.Option> YES_NO = List.of(new Question.Option("SI", "Sí"), new Question.Option("NO", "No"));
    static final List<Question.Option> TOOLS = List.of(new Question.Option("A", "A"), new Question.Option("B", "B"),
            new Question.Option("C", "C"), new Question.Option("D", "D"));

    static Question q(String id, String type, boolean required, List<Question.Option> options, String dependsOn, String dependsValue,
                      int minSelections, int maxSelections, Integer min, Integer max) {
        return new Question(id, "Datos", "Pregunta " + id, type, required, options, dependsOn, dependsValue, minSelections, maxSelections, "", min, max);
    }

    static SurveyDefinition survey() {
        return new SurveyDefinition("prueba-simulacion", "Prueba", "", "v1", List.of(
                q("trabaja", "radio", true, YES_NO, null, null, 0, 1, null, null),
                q("sector", "select", true, List.of(new Question.Option("PUB", "Público"), new Question.Option("PRI", "Privado")), "trabaja", "SI", 0, 1, null, null),
                q("motivo", "text", true, List.of(), "trabaja", "NO", 0, 1, null, null),
                q("herramientas", "checkbox", false, TOOLS, null, null, 1, 2, null, null),
                q("edad", "number", true, List.of(), null, null, 0, 1, 18, 60),
                q("hijos", "number", false, List.of(), null, null, 0, 1, null, null),
                q("comentario", "textarea", false, List.of(), null, null, 0, 1, null, null),
                q("correo", "email", true, List.of(), null, null, 0, 1, null, null),
                q("telefono", "tel", true, List.of(), null, null, 0, 1, null, null),
                q("web", "url", true, List.of(), null, null, 0, 1, null, null),
                q("detalle", "textarea", true, List.of(), null, null, 0, 1, 40, 45)));
    }

    @Test
    void respectsSkipsBoundsAndRequiredFieldsAndPassesTheServerValidator() {
        var definition = survey();
        var r = RandomSequence.of(GeneratorSettings.mixed(23, 21, 13, 16384));
        var validator = new SurveyValidator();
        var seenWork = new HashSet<String>();
        var seenAges = new HashSet<Integer>();
        for (int i = 0; i < 300; i++) {
            var answers = ResponseGenerator.answers(definition, r);
            String work = answers.get("trabaja").getFirst();
            seenWork.add(work);
            assertThat(answers.containsKey("sector")).isEqualTo(work.equals("SI"));
            assertThat(answers.containsKey("motivo")).isEqualTo(work.equals("NO"));
            if (work.equals("NO")) assertThat(answers.get("motivo")).containsExactly("Respuesta simulada");
            var tools = answers.get("herramientas");
            assertThat(tools).hasSizeBetween(1, 2).doesNotHaveDuplicates();
            int age = Integer.parseInt(answers.get("edad").getFirst());
            assertThat(age).isBetween(18, 60);
            seenAges.add(age);
            assertThat(Integer.parseInt(answers.get("hijos").getFirst())).isBetween(0, ResponseGenerator.DEFAULT_SPAN);
            assertThat(answers).doesNotContainKey("comentario");
            assertThat(answers.get("detalle").getFirst()).hasSizeBetween(40, 45).doesNotEndWith(" ");
            var submitted = new LinkedMultiValueMap<String, String>();
            answers.forEach(submitted::put);
            submitted.set("consent", "SI");
            var validation = validator.validate(definition, submitted);
            assertThat(validation.errors()).isEmpty();
        }
        assertThat(seenWork).containsExactlyInAnyOrder("SI", "NO");
        assertThat(seenAges).hasSizeGreaterThan(30);
    }

    @Test
    void sameParametersGiveTheSameAnswers() {
        var definition = survey();
        var first = RandomSequence.of(GeneratorSettings.random(99, false));
        var second = RandomSequence.of(GeneratorSettings.random(99, false));
        for (int i = 0; i < 20; i++) {
            assertThat(ResponseGenerator.answers(definition, first)).isEqualTo(ResponseGenerator.answers(definition, second));
        }
        assertThat(first.used()).isEqualTo(second.used());
    }

    @Test
    void optionalTextIsEmptyAndClosedQuestionsUseOneNumberPerChoice() {
        var r = RandomSequence.of(GeneratorSettings.mixed(23, 21, 13, 16384));
        assertThat(ResponseGenerator.values(q("t", "text", false, List.of(), null, null, 0, 1, null, null), r)).isEmpty();
        assertThat(r.used()).isZero();
        assertThat(ResponseGenerator.values(q("r", "radio", false, YES_NO, null, null, 0, 1, null, null), r)).hasSize(1);
        assertThat(r.used()).isEqualTo(1);
        var tools = ResponseGenerator.values(q("c", "checkbox", false, TOOLS, null, null, 0, 4, null, null), r);
        assertThat(r.used()).isEqualTo(2 + tools.size());     // 1 para radio, 1 para k y 1 por opción elegida
    }

    @Test
    void impossibleBoundsLeaveTheQuestionEmptySoTheValidatorRejectsIt() {
        var r = RandomSequence.of(GeneratorSettings.random(1, false));
        assertThat(ResponseGenerator.values(q("n", "number", true, List.of(), null, null, 0, 1, 10, 5), r)).isEmpty();
        assertThat(ResponseGenerator.values(q("c", "checkbox", true, TOOLS, null, null, 3, 2, null, null), r)).isEmpty();
    }
}
