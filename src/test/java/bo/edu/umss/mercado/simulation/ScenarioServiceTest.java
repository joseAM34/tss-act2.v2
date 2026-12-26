package bo.edu.umss.mercado.simulation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import bo.edu.umss.mercado.simulation.ScenarioService.Change;
import bo.edu.umss.mercado.simulation.ScenarioService.Option;
import bo.edu.umss.mercado.simulation.ScenarioService.Question;
import bo.edu.umss.mercado.simulation.ScenarioService.Scenario;
import java.util.List;
import org.apache.commons.statistics.distribution.BinomialDistribution;
import org.junit.jupiter.api.Test;

class ScenarioServiceTest {
    static final GeneratorSettings MIXED = GeneratorSettings.mixed(12345, 9301, 49297, 233280);
    static final Question HIRING = question(23, 45, 12);

    static Question question(long... counts) {
        var percentages = ScenarioService.percentages(counts);
        return new Question("contratacion", "¿Contratará?", java.util.Arrays.stream(counts).sum(), java.util.stream.IntStream.range(0, counts.length)
                .mapToObj(i -> new Option("O" + i, "Opción " + i, counts[i], percentages[i])).toList());
    }

    @Test
    void percentagesAlwaysAddUpToOneHundred() {
        assertThat(ScenarioService.percentages(new long[]{23, 45, 12})).containsExactly(28.75, 56.25, 15);
        assertThat(ScenarioService.percentages(new long[]{1, 1, 1})).containsExactly(33.34, 33.33, 33.33);
        assertThat(ScenarioService.percentages(new long[]{0, 7, 0})).containsExactly(0, 100, 0);
    }

    /** El mismo número da otra respuesta cuando cambia el tramo: 0,70 es «depende» hoy y «no» en la crisis. */
    @Test
    void eachOptionTakesASliceAsWideAsItsPercentage() {
        double[] today = ScenarioService.limits(new Scenario("Hoy", List.of(28.75, 56.25, 15d)), 3);
        double[] crisis = ScenarioService.limits(new Scenario("Crisis", List.of(28.75, 28.75, 42.5)), 3);
        assertThat(today).containsExactly(.2875, .85, 1);
        assertThat(crisis).containsExactly(new double[]{.2875, .575, 1}, within(1e-12));
        assertThat(ScenarioService.option(.70, today)).isEqualTo(1);
        assertThat(ScenarioService.option(.70, crisis)).isEqualTo(2);
        assertThat(ScenarioService.option(0, today)).isZero();
        assertThat(ScenarioService.option(.2875, today)).isEqualTo(1);
        // Una respuesta con 0 % nunca sale, tampoco si es la última.
        double[] zeros = ScenarioService.limits(new Scenario("Ceros", List.of(0d, 33.33, 66.67, 0d)), 4);
        assertThat(ScenarioService.option(0, zeros)).isEqualTo(1);
        assertThat(ScenarioService.option(Math.nextDown(1d), zeros)).isEqualTo(2);
    }

    /** Los rangos simulados se comparan con la binomial exacta, que es la distribución de cada conteo. */
    @Test
    void rangesMatchTheBinomialDistributionAndSeparateNoticeableChanges() {
        var result = ScenarioService.compare(HIRING, 80, List.of(new Scenario("Crisis", List.of(28.75, 28.75, 42.5)),
                new Scenario("Crecimiento", List.of(38.75, 51.25, 10d))), MIXED);
        assertThat(result.series()).extracting(ScenarioService.Series::name).containsExactly("Hoy", "Crisis", "Crecimiento");
        for (var series : result.series()) {
            for (int option = 0; option < 3; option++) {
                double p = series.percentages().get(option) / 100;
                var exact = BinomialDistribution.of(80, p);
                var outcome = series.outcomes().get(option);
                assertThat(outcome.mean()).isCloseTo(80 * p, within(1d));
                assertThat(outcome.low()).isCloseTo(exact.inverseCumulativeProbability(.025), within(2));
                assertThat(outcome.high()).isCloseTo(exact.inverseCumulativeProbability(.975), within(2));
            }
            assertThat(series.outcomes().stream().mapToDouble(ScenarioService.Outcome::mean).sum()).isCloseTo(80, within(1e-9));
        }
        assertThat(result.series().get(1).outcomes()).extracting(ScenarioService.Outcome::change).containsExactly(Change.IGUAL, Change.BAJA, Change.SUBE);
        assertThat(result.series().get(1).conclusion()).startsWith("La respuesta que más cambia es «Opción 2»: pasa de 12 a 34 de 80 en promedio.")
                .contains("El cambio se nota").contains("no se cruza");
        assertThat(result.series().get(2).outcomes()).extracting(ScenarioService.Outcome::change).containsOnly(Change.AZAR);
        assertThat(result.series().get(2).conclusion()).contains("Puede confundirse con el azar");
        assertThat(result.numbers()).isEqualTo("Mixto: X₀ = 12345, a = 9301, c = 49297, m = 233280. Hoy y los escenarios usan los mismos 80000 números r.");
    }

    @Test
    void examplesAreTheFirstNumbersOfTheGenerator() {
        var result = ScenarioService.compare(HIRING, 3, List.of(new Scenario("Igual", List.of(28.75, 56.25, 15d))), MIXED);
        var sequence = RandomSequence.of(MIXED);
        assertThat(result.examples()).hasSize(ScenarioService.EXAMPLES).allSatisfy(example -> {
            assertThat(example.r()).isEqualTo(sequence.next());
            assertThat(example.options()).hasSize(2);
            assertThat(example.options().getFirst()).isEqualTo(example.options().getLast());
        });
        assertThat(result.series().getLast().outcomes()).isEqualTo(result.series().getFirst().outcomes());
        assertThat(result.series().getLast().conclusion()).startsWith("Tiene los mismos porcentajes que hoy.");
    }

    @Test
    void warnsWhenTheGeneratorRepeatsItself() {
        var scenario = List.of(new Scenario("Crisis", List.of(28.75, 28.75, 42.5)));
        assertThat(ScenarioService.compare(HIRING, 80, scenario, GeneratorSettings.multiplicative(1, 11, 1009)).numbers())
                .contains("se repite cada 1008 números").contains("el rango no es confiable");
        // El mixto por defecto repite su ciclo con 500 respuestas, pero después de 466 simulaciones distintas.
        assertThat(ScenarioService.compare(HIRING, 500, scenario, MIXED).numbers()).endsWith("se repite cada 233280 números.");
        assertThat(ScenarioService.compare(HIRING, 500, scenario, GeneratorSettings.random(1, false)).numbers()).doesNotContain("se repite");
    }

    @Test
    void rejectsIncompleteScenarios() {
        for (var invalid : List.of(List.of(50d, 40d, 0d), List.of(50d, 60d, 0d), List.of(50d, 50d), List.of(-10d, 60d, 50d), List.of(Double.NaN, 50d, 50d))) {
            assertThatThrownBy(() -> ScenarioService.compare(HIRING, 80, List.of(new Scenario("Crisis", invalid)), MIXED))
                    .isInstanceOf(SimulationInputException.class).hasMessageContaining("«Crisis»");
        }
        assertThatThrownBy(() -> ScenarioService.compare(HIRING, 80, List.of(new Scenario("Crisis", List.of(50d, 40.5, 0d))), MIXED))
                .hasMessageContaining("Ahora suman 90,5.");
        var valid = new Scenario("Crisis", List.of(50d, 40d, 10d));
        for (int count : List.of(0, 501)) assertThatThrownBy(() -> ScenarioService.compare(HIRING, count, List.of(valid), MIXED)).hasMessageContaining("entre 1 y 500");
        for (var scenarios : List.of(List.<Scenario>of(), List.of(valid, valid, valid))) {
            assertThatThrownBy(() -> ScenarioService.compare(HIRING, 80, scenarios, MIXED)).isInstanceOf(SimulationInputException.class);
        }
    }
}
