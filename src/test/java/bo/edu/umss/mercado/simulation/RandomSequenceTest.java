package bo.edu.umss.mercado.simulation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class RandomSequenceTest {
    @Test
    void mixedFollowsTheCongruentialFormula() {
        var r = RandomSequence.of(GeneratorSettings.mixed(23, 21, 13, 16384));
        assertThat(r.next()).isEqualTo(496 / 16384d);        // (21·23 + 13) mod 16384 = 496
        assertThat(r.next()).isEqualTo(10429 / 16384d);      // (21·496 + 13) mod 16384 = 10429
        assertThat(r.used()).isEqualTo(2);
    }

    @Test
    void multiplicativeFollowsTheCongruentialFormula() {
        var r = RandomSequence.of(GeneratorSettings.multiplicative(1, 11, 1009));
        assertThat(r.next()).isEqualTo(11 / 1009d);
        assertThat(r.next()).isEqualTo(121 / 1009d);
        assertThat(r.next()).isEqualTo(322 / 1009d);         // 1331 mod 1009 = 322
    }

    @Test
    void randomUsesJavaRandomWithTheSeed() {
        var r = RandomSequence.of(GeneratorSettings.random(42, false));
        var expected = new Random(42);
        for (int i = 0; i < 5; i++) assertThat(r.next()).isEqualTo(expected.nextDouble());
        assertThat(r.period()).isNull();
    }

    @Test
    void detectsTheCycleOfACongruentialGenerator() {
        var full = RandomSequence.of(GeneratorSettings.mixed(0, 5, 3, 16));
        for (int i = 0; i < 16; i++) full.next();
        assertThat(full.period()).isEqualTo(16L);
        var shortCycle = RandomSequence.of(GeneratorSettings.multiplicative(1, 2, 7));
        for (int i = 0; i < 3; i++) shortCycle.next();
        assertThat(shortCycle.period()).isEqualTo(3L);          // 2, 4, 1, 2, …
    }

    /** Comprueba con la secuencia misma que el primer número repetido es el informado, también con semilla fuera del ciclo. */
    @Test
    void reportsTheFirstRepeatedNumber() {
        for (var settings : List.of(GeneratorSettings.multiplicative(1, 11, 1009), GeneratorSettings.multiplicative(1_000_000, 11, 1009),
                GeneratorSettings.mixed(23, 21, 13, 16384), GeneratorSettings.mixed(3, 6, 0, 32), GeneratorSettings.mixed(1, 4, 0, 64))) {
            var r = RandomSequence.of(settings);
            var seen = new HashMap<Double, Integer>();
            int n = 0;
            Integer earlier;
            do {
                n++;
                earlier = seen.putIfAbsent(r.next(), n);
            } while (earlier == null);
            assertThat(r.repeatsFrom()).as(settings.description()).isEqualTo((long) n);
            assertThat(r.period()).as(settings.description()).isEqualTo((long) (n - earlier));
        }
        assertThat(RandomSequence.of(GeneratorSettings.random(1, false)).repeatsFrom()).isNull();
    }

    /** Valores por defecto del formulario: no se repiten dentro de 500 envíos de 48 números. */
    @Test
    void defaultParametersCoverTheLargestBatch() {
        var mixed = RandomSequence.of(GeneratorSettings.mixed(12345, 9301, 49297, 233280));
        var multiplicative = RandomSequence.of(GeneratorSettings.multiplicative(12345, 16807, 2147483647));
        for (int i = 0; i < 24_000; i++) {
            assertThat(mixed.next()).isBetween(0d, 1d);
            assertThat(multiplicative.next()).isBetween(0d, 1d);
        }
        assertThat(mixed.period()).isNull();
        assertThat(multiplicative.period()).isNull();
    }

    @Test
    void indexGivesEachOptionTheSameShareOverAFullPeriod() {
        var r = RandomSequence.of(GeneratorSettings.mixed(23, 21, 13, 16384));
        int[] counts = new int[4];
        for (int i = 0; i < 16384; i++) counts[r.index(4)]++;
        assertThat(counts).containsExactly(4096, 4096, 4096, 4096);
        assertThatThrownBy(() -> r.index(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void readsAndValidatesTheFormFields() {
        assertThat(GeneratorSettings.read("MIXTO", "23", "21", "13", "16384", () -> 9).description())
                .isEqualTo("Mixto: X₀ = 23, a = 21, c = 13, m = 16384");
        assertThat(GeneratorSettings.read("Multiplicativo", " 1 ", "11", "", "1009", () -> 9).description())
                .isEqualTo("Multiplicativo: X₀ = 1, a = 11, m = 1009");
        var assigned = GeneratorSettings.read("RANDOM", "", "", "", "", () -> 777);
        assertThat(assigned.seed()).isEqualTo(777);
        assertThat(assigned.seedAssigned()).isTrue();
        assertThat(assigned.description()).isEqualTo("Random: semilla 777 (asignada por el servidor)");
        assertThat(GeneratorSettings.read("RANDOM", "5", "x", "x", "x", () -> 777).seedAssigned()).isFalse();

        assertThatThrownBy(() -> GeneratorSettings.read("OTRO", "1", "1", "1", "16", () -> 9)).hasMessageContaining("generador");
        assertThatThrownBy(() -> GeneratorSettings.read("MIXTO", "", "21", "13", "16384", () -> 9)).hasMessageContaining("semilla");
        assertThatThrownBy(() -> GeneratorSettings.read("MIXTO", "23", "21", "13", "1", () -> 9)).hasMessageContaining("módulo m");
        assertThatThrownBy(() -> GeneratorSettings.read("MIXTO", "23", "0", "13", "16", () -> 9)).hasMessageContaining("multiplicador");
        assertThatThrownBy(() -> GeneratorSettings.read("MIXTO", "23", "21", "-1", "16", () -> 9)).hasMessageContaining("incremento");
        assertThatThrownBy(() -> GeneratorSettings.read("MULTIPLICATIVO", "0", "11", "", "1009", () -> 9)).hasMessageContaining("no puede ser 0");
        assertThatThrownBy(() -> GeneratorSettings.read("MULTIPLICATIVO", "2018", "11", "", "1009", () -> 9)).hasMessageContaining("múltiplo");
        assertThatThrownBy(() -> GeneratorSettings.read("RANDOM", "-4", "", "", "", () -> 9)).hasMessageContaining("semilla");
    }
}
