package bo.edu.umss.mercado.response;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

/** CP-C4-38: qué se considera idéntico (se rechaza) y qué casi idéntico (solo se marca). */
class DuplicateReviewServiceTest {
    private static List<String[]> answers(int count, int changed) {
        var result = new ArrayList<String[]>();
        for (int i = 0; i < count; i++) result.add(new String[]{"p" + i, "Pregunta " + i, i < changed ? "otro" + i : "valor" + i});
        return result;
    }

    @Test void identityIgnoresCaseSpacingAndChoiceOrderButNeedsThreeAnswers() {
        var original = List.of(new String[]{"a", "A", "Trabajo en redes"}, new String[]{"b", "B", "X"}, new String[]{"b", "B", "Y"}, new String[]{"c", "C", "30"});
        var same = List.of(new String[]{"a", "A", "  trabajo   EN redes "}, new String[]{"b", "B", "Y"}, new String[]{"b", "B", "X"}, new String[]{"c", "C", "30"});
        var other = List.of(new String[]{"a", "A", "Trabajo en redes"}, new String[]{"b", "B", "X"}, new String[]{"c", "C", "31"});
        assertThat(DuplicateReviewService.identity(same)).isEqualTo(DuplicateReviewService.identity(original));
        assertThat(DuplicateReviewService.identity(other)).isNotEqualTo(DuplicateReviewService.identity(original));
        assertThat(DuplicateReviewService.identity(answers(2, 0))).isNull();
        assertThat(DuplicateReviewService.identity(answers(3, 0))).isNotNull();
    }

    @Test void similarSignalNeedsTenAnswersAndNinetyPercentWithoutBeingIdentical() {
        assertThat(DuplicateReviewService.similarity(answers(10, 0), answers(10, 1)))
                .isEqualTo(new DuplicateReviewService.Signal(DuplicateReviewService.SIMILAR, "9 de 10 preguntas con el mismo valor"));
        assertThat(DuplicateReviewService.similarity(answers(10, 0), answers(10, 2))).isNull();
        assertThat(DuplicateReviewService.similarity(answers(10, 0), answers(10, 0))).isNull(); // idéntico: se rechaza, no se marca
        assertThat(DuplicateReviewService.similarity(answers(9, 0), answers(9, 0).subList(0, 8))).isNull(); // menos de 10 preguntas
        // Una pregunta respondida solo por uno cuenta como diferencia.
        assertThat(DuplicateReviewService.similarity(answers(20, 0), answers(19, 0))).extracting(DuplicateReviewService.Signal::value)
                .isEqualTo("19 de 20 preguntas con el mismo valor");
    }
}
