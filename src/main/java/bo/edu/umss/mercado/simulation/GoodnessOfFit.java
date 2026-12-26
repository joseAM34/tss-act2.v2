package bo.edu.umss.mercado.simulation;

import java.util.Arrays;
import java.util.List;
import org.apache.commons.statistics.distribution.ChiSquaredDistribution;
import org.apache.commons.statistics.inference.ChiSquareTest;

/**
 * Prueba de bondad de ajuste χ² de lo simulado contra lo que se pidió: la misma probabilidad para cada categoría.
 * χ² = Σ (salió − esperado)² / esperado, con esperado = n / categorías y gl = categorías − 1. No se ejecuta si el
 * esperado es menor de {@value #MIN_EXPECTED}: la aproximación no sería fiable.
 */
public record GoodnessOfFit(String label, List<String> categories, List<Long> observed, long n, double expected, int df,
                            Double statistic, Double critical, Double p, Result result) {
    public enum Result { CUMPLE, NO_CUMPLE, POCOS_DATOS }

    static final double ALPHA = .05;
    static final double MIN_EXPECTED = 5;

    static GoodnessOfFit uniform(String label, List<String> categories, long[] observed) {
        if (categories.size() != observed.length || observed.length < 2) {
            throw new IllegalArgumentException("Se necesitan al menos dos categorías y un conteo para cada una.");
        }
        long n = Arrays.stream(observed).sum();
        double expected = (double) n / observed.length;
        int df = observed.length - 1;
        var counts = Arrays.stream(observed).boxed().toList();
        if (expected < MIN_EXPECTED) {
            return new GoodnessOfFit(label, categories, counts, n, expected, df, null, null, null, Result.POCOS_DATOS);
        }
        var test = ChiSquareTest.withDefaults().test(observed);
        return new GoodnessOfFit(label, categories, counts, n, expected, df, test.getStatistic(),
                ChiSquaredDistribution.of(df).inverseSurvivalProbability(ALPHA), test.getPValue(),
                test.getPValue() < ALPHA ? Result.NO_CUMPLE : Result.CUMPLE);
    }
}
