package bo.edu.umss.mercado.simulation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import org.junit.jupiter.api.Test;

class GoodnessOfFitTest {
    private static final List<String> THREE = List.of("A", "B", "C");

    @Test void comparesObservedCountsWithEqualProbabilities() {
        // (20−20)²/20 + (25−20)²/20 + (15−20)²/20 = 2,5; χ² crítico con 2 grados de libertad y α = 0,05: 5,9915.
        var even = GoodnessOfFit.uniform("Pregunta", THREE, new long[]{20, 25, 15});
        assertThat(even.n()).isEqualTo(60);
        assertThat(even.expected()).isEqualTo(20);
        assertThat(even.df()).isEqualTo(2);
        assertThat(even.statistic()).isCloseTo(2.5, within(1e-12));
        assertThat(even.critical()).isCloseTo(5.991464547, within(1e-8));
        assertThat(even.p()).isCloseTo(Math.exp(-1.25), within(1e-12));
        assertThat(even.result()).isEqualTo(GoodnessOfFit.Result.CUMPLE);

        var uneven = GoodnessOfFit.uniform("Pregunta", THREE, new long[]{40, 10, 10});
        assertThat(uneven.statistic()).isCloseTo(30, within(1e-12));
        assertThat(uneven.result()).isEqualTo(GoodnessOfFit.Result.NO_CUMPLE);
    }

    @Test void doesNotRunWithFewerThanFiveExpected() {
        var few = GoodnessOfFit.uniform("Pregunta", THREE, new long[]{5, 5, 4});
        assertThat(few.result()).isEqualTo(GoodnessOfFit.Result.POCOS_DATOS);
        assertThat(few.statistic()).isNull();
        assertThat(few.critical()).isNull();
        assertThat(few.p()).isNull();
        assertThat(few.observed()).containsExactly(5L, 5L, 4L);
        assertThat(GoodnessOfFit.uniform("Pregunta", THREE, new long[]{5, 5, 5}).statistic()).isZero();
        assertThat(GoodnessOfFit.uniform("Pregunta", THREE, new long[3]).result()).isEqualTo(GoodnessOfFit.Result.POCOS_DATOS);
    }

    @Test void needsTwoCategoriesWithTheirCounts() {
        assertThatThrownBy(() -> GoodnessOfFit.uniform("Pregunta", List.of("A"), new long[]{9})).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GoodnessOfFit.uniform("Pregunta", THREE, new long[]{9, 9})).isInstanceOf(IllegalArgumentException.class);
    }
}
