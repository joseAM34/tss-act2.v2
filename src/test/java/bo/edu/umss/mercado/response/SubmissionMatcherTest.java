package bo.edu.umss.mercado.response;

import java.time.OffsetDateTime;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

/** CP-C4-38: qué envíos se relacionan, cómo se reúnen y cuándo se sabe cuál es el más reciente. */
class SubmissionMatcherTest {
    /** Envío con {@code count} respuestas, las primeras {@code changed} propias, y un correo opcional en el archivo. */
    private static SubmissionMatcher.Submission submission(String key, int count, int changed, String email) {
        var answers = new ArrayList<String[]>();
        for (int i = 0; i < count; i++) answers.add(new String[]{"p" + i, "Pregunta " + i, i < changed ? key + i : "igual" + i});
        return new SubmissionMatcher.Submission(key, answers, email == null ? List.of() : List.<String[]>of(new String[]{"Dirección de correo electrónico", email}));
    }
    private static List<Set<String>> groups(List<SubmissionMatcher.Submission> all, String... fresh) {
        return SubmissionMatcher.groups(SubmissionMatcher.links(all, Set.of(fresh)).stream().map(l -> List.of(l.first(), l.second())).toList()).stream().map(Set::copyOf).toList();
    }

    @Test void sameContactGathersEverySubmissionOnceWithoutRegisteringAllCombinations() {
        var all = List.of(submission("a", 20, 20, "ana@example.test"), submission("b", 20, 20, " ANA@example.test"), submission("c", 20, 20, "ana@example.test"),
                submission("d", 20, 20, "otra@example.test"), submission("e", 20, 20, "anonymous"), submission("f", 20, 20, "anonymous"));
        var links = SubmissionMatcher.links(all, Set.of("a", "b", "c", "d", "e", "f"));
        assertThat(links).extracting(l -> l.first() + l.second()).containsExactly("ab", "ac");
        assertThat(links).allSatisfy(l -> assertThat(l.signals()).extracting(DuplicateReviewService.Signal::field).containsExactly("Correo electrónico"));
        assertThat(groups(all, "a", "b", "c", "d", "e", "f")).containsExactly(Set.of("a", "b", "c"));
    }
    @Test void almostIdenticalAnswersAreRelatedOnlyWithTenQuestionsAndNinetyPercent() {
        assertThat(groups(List.of(submission("a", 20, 0, null), submission("b", 20, 2, null)), "b")).containsExactly(Set.of("a", "b"));
        assertThat(groups(List.of(submission("a", 20, 0, null), submission("b", 20, 3, null)), "b")).isEmpty();
        assertThat(groups(List.of(submission("a", 10, 0, null), submission("b", 10, 0, null)), "b")).containsExactly(Set.of("a", "b"));
        // En una encuesta corta coincidir en todo es normal: una importación no se llena de avisos.
        assertThat(groups(List.of(submission("a", 9, 0, null), submission("b", 9, 0, null)), "b")).isEmpty();
    }
    @Test void onlyRelationsWithNewSubmissionsAreReturned() {
        var all = List.of(submission("a", 20, 20, "ana@example.test"), submission("b", 20, 20, "ana@example.test"), submission("c", 20, 20, "luz@example.test"), submission("d", 20, 20, "luz@example.test"));
        assertThat(groups(all, "d")).containsExactly(Set.of("c", "d"));
        assertThat(groups(all)).isEmpty();
    }
    @Test void aFullImportIsComparedQuickly() {
        var all = new ArrayList<SubmissionMatcher.Submission>(); var fresh = new HashSet<String>();
        var random = new Random(7);
        for (int i = 0; i < 3000; i++) {
            var answers = new ArrayList<String[]>();
            for (int q = 0; q < 40; q++) answers.add(new String[]{"p" + q, "Pregunta", String.valueOf(random.nextInt(5))});
            all.add(new SubmissionMatcher.Submission("e" + i, answers, List.of())); if (i >= 2500) fresh.add("e" + i);
        }
        assertTimeout(java.time.Duration.ofSeconds(10), () -> assertThat(SubmissionMatcher.links(all, fresh)).isEmpty());
    }
    private static void assertTimeout(java.time.Duration limit, org.junit.jupiter.api.function.Executable action) { org.junit.jupiter.api.Assertions.assertTimeout(limit, action); }

    private static SubmissionComparison.Member member(String key, String date, Map<String, SubmissionComparison.Cell> cells) {
        return new SubmissionComparison.Member(key, null, Integer.valueOf(key), "archivo.xlsx", date == null ? null : OffsetDateTime.parse(date), true, cells);
    }
    @Test void comparisonShowsEveryFieldInDateOrderAndMarksWhatChanges() {
        var second = member("2", "2026-10-05T10:00:00-04:00", Map.of("q", new SubmissionComparison.Cell("¿Trabaja?", "Sí", true), "c", new SubmissionComparison.Cell("ID", "2", false)));
        var third = member("3", "2026-07-09T10:00:00-04:00", Map.of("q", new SubmissionComparison.Cell("¿Trabaja?", " sí ", true)));
        var comparison = SubmissionComparison.of(List.of(second, third));
        assertThat(comparison.members()).extracting(SubmissionComparison.Member::title).containsExactly("Fila 3", "Fila 2");
        assertThat(comparison.lines()).extracting(SubmissionComparison.Line::label).containsExactly("¿Trabaja?", "ID");
        assertThat(comparison.lines()).extracting(SubmissionComparison.Line::different).containsExactly(false, true);
        assertThat(comparison.lines().getLast().values()).containsExactly("—", "2");
        assertThat(comparison.questions()).isEqualTo(1); assertThat(comparison.differentQuestions()).isZero();
        assertThat(comparison.mostRecent().title()).isEqualTo("Fila 2");
    }
    @Test void mostRecentIsNotGuessedWhenADateIsMissingOrTied() {
        assertThat(SubmissionComparison.of(List.of(member("2", "2026-10-05T10:00:00-04:00", Map.of()), member("3", null, Map.of()))).mostRecent()).isNull();
        assertThat(SubmissionComparison.of(List.of(member("2", "2026-10-05T10:00:00-04:00", Map.of()), member("3", "2026-10-05T14:00:00Z", Map.of()))).mostRecent()).isNull();
    }
}
