package bo.edu.umss.mercado.statistics;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;
import static bo.edu.umss.mercado.statistics.StatisticalMath.map;

/**
 * Prueba por barajado: mezcla al azar las respuestas ya registradas de cada pregunta entre los mismos envíos y cuenta cuántas
 * mezclas dan una relación igual o mayor que la real. No crea respuestas, no exige esperadas de 5 y admite selección múltiple.
 * Sigue suponiendo que los envíos son independientes. La semilla es fija y los envíos se ordenan por sus respuestas antes de
 * mezclar: los mismos datos dan siempre el mismo resultado, aunque se hayan guardado en otro orden o en otra base.
 */
public final class ShuffleContrast {
    public static final int SHUFFLES = 10_000;
    /** Mezclas por pareja en el mapa de asociaciones, que compara cientos de parejas a la vez. */
    public static final int MAP_SHUFFLES = 2_000;
    public static final double ALPHA = .05;
    static final long SEED = 2026;
    private static final int BINS = 40;

    private ShuffleContrast() {}

    /** Una pregunta: cantidad de opciones y, por envío, las opciones elegidas (varias si es de selección múltiple). */
    public record Dimension(int options, List<List<Integer>> selections) {}

    /** Conteos de cada casilla (la última dimensión varía más rápido), lo esperado si no hubiera relación y su χ². */
    public record Cube(int n, int[] sizes, long[] observed, double[] expected, double statistic) {}

    public static Cube cube(List<Dimension> dimensions) {
        var data = new Data(dimensions);
        var counts = data.counts(data.order());
        return new Cube(data.n, data.sizes, counts, data.expected, data.statistic(counts));
    }

    /** ¿Tienen que ver entre sí estas preguntas? Con dos o más dimensiones se mezclan todas menos la primera, por separado. */
    public static Map<String, Object> categories(List<Dimension> dimensions, int shuffles) {
        var data = new Data(sorted(dimensions));
        if (!data.varies()) return unavailable(data.n);
        var order = data.order();
        double real = data.statistic(data.counts(order));
        var random = new Random(SEED);
        var results = new double[shuffles];
        for (int s = 0; s < shuffles; s++) {
            for (int d = 1; d < order.length; d++) shuffle(order[d], random);
            results[s] = data.statistic(data.counts(order));
        }
        return summary(data.n, real, results);
    }

    /** ¿Cambia la cantidad según el grupo? Usa el orden de los valores (H de Kruskal-Wallis), así un valor extremo no decide. */
    public static Map<String, Object> magnitude(Dimension unsortedGroups, List<Double> unsortedValues, int shuffles) {
        int n = unsortedValues.size();
        if (unsortedGroups.selections().size() != n) throw new IllegalArgumentException("Cada envío necesita su grupo y su cantidad.");
        var units = IntStream.range(0, n).boxed().sorted(Comparator.<Integer, int[]>comparing(i -> positions(unsortedGroups.selections().get(i)), Arrays::compare)
                .thenComparing(unsortedValues::get)).toList();
        var groups = reordered(unsortedGroups, units);
        var values = units.stream().map(unsortedValues::get).toList();
        var ranks = ranks(values);
        double mean = (n + 1) / 2d, spread = Arrays.stream(ranks).map(r -> (r - mean) * (r - mean)).sum();
        var selections = groups.selections().stream().map(ShuffleContrast::positions).toArray(int[][]::new);
        var sizes = new int[groups.options()];
        for (var selected : selections) for (int g : selected) sizes[g]++;
        if (spread == 0 || Arrays.stream(sizes).filter(size -> size > 0).count() < 2) return unavailable(n);
        double real = between(selections, sizes, ranks, mean, spread);
        var random = new Random(SEED);
        var order = IntStream.range(0, n).toArray();
        var mixed = new double[n];
        var results = new double[shuffles];
        for (int s = 0; s < shuffles; s++) {
            shuffle(order, random);
            for (int i = 0; i < n; i++) mixed[i] = ranks[order[i]];
            results[s] = between(selections, sizes, mixed, mean, spread);
        }
        return summary(n, real, results);
    }

    private static double between(int[][] selections, int[] sizes, double[] ranks, double mean, double spread) {
        var sums = new double[sizes.length];
        for (int i = 0; i < ranks.length; i++) for (int g : selections[i]) sums[g] += ranks[i] - mean;
        double total = 0;
        for (int g = 0; g < sizes.length; g++) if (sizes[g] > 0) total += sums[g] * sums[g] / sizes[g];
        return (ranks.length - 1) * total / spread;
    }

    /** Puestos de menor a mayor; los valores iguales comparten el promedio de sus puestos. */
    static double[] ranks(List<Double> values) {
        var order = IntStream.range(0, values.size()).boxed().sorted((a, b) -> Double.compare(values.get(a), values.get(b))).toList();
        var ranks = new double[values.size()];
        for (int start = 0; start < order.size(); ) {
            int end = start;
            while (end + 1 < order.size() && values.get(order.get(end + 1)).doubleValue() == values.get(order.get(start))) end++;
            for (int i = start; i <= end; i++) ranks[order.get(i)] = (start + end) / 2d + 1;
            start = end + 1;
        }
        return ranks;
    }

    private static void shuffle(int[] order, Random random) {
        for (int i = order.length - 1; i > 0; i--) {
            int j = random.nextInt(i + 1), held = order[i];
            order[i] = order[j];
            order[j] = held;
        }
    }

    private static int[] positions(List<Integer> selected) {
        return selected.stream().mapToInt(Integer::intValue).sorted().toArray();
    }

    private static Dimension reordered(Dimension dimension, List<Integer> units) {
        return new Dimension(dimension.options(), units.stream().map(dimension.selections()::get).toList());
    }

    private static List<Dimension> sorted(List<Dimension> dimensions) {
        int n = dimensions.getFirst().selections().size();
        if (dimensions.stream().anyMatch(dimension -> dimension.selections().size() != n)) throw new IllegalArgumentException("Las preguntas deben tener los mismos envíos.");
        var keys = dimensions.stream().map(dimension -> dimension.selections().stream().map(ShuffleContrast::positions).toList()).toList();
        var units = IntStream.range(0, n).boxed().sorted((a, b) -> keys.stream().mapToInt(key -> Arrays.compare(key.get(a), key.get(b)))
                .filter(order -> order != 0).findFirst().orElse(0)).toList();
        return dimensions.stream().map(dimension -> reordered(dimension, units)).toList();
    }

    private static Map<String, Object> unavailable(int n) {
        return map("status", n == 0 ? "SIN_DATOS" : "SIN_VARIACION", "n", n, "p", null);
    }

    private static Map<String, Object> summary(int n, double real, double[] results) {
        // Los redondeos no deben separar una mezcla que da exactamente lo mismo que los datos reales.
        double same = real - 1e-9 * (1 + Math.abs(real));
        long reached = Arrays.stream(results).filter(value -> value >= same).count();
        // Los datos reales cuentan como una mezcla más: la probabilidad nunca es cero.
        double p = (reached + 1d) / (results.length + 1d);
        double most = Arrays.stream(results).max().orElse(0);
        boolean beyond = real > 3 * most;
        double limit = beyond ? most * 1.2 : Math.max(real, most) * 1.05;
        var bins = new int[BINS];
        for (double value : results) bins[Math.min(BINS - 1, (int) (value / limit * BINS))]++;
        return map("status", "CALCULADO", "n", n, "statistic", real, "shuffles", results.length, "reached", reached, "p", p,
                "alpha", ALPHA, "related", p < ALPHA, "limit", limit, "beyond", beyond, "bins", Arrays.stream(bins).boxed().toList());
    }

    /** Preguntas en forma de arreglos: cada opción ya multiplicada por su paso dentro del cubo. */
    private static final class Data {
        final int n;
        final int[] sizes;
        final int[][][] steps;
        final double[] expected;
        private final boolean varies;

        Data(List<Dimension> dimensions) {
            if (dimensions.size() < 2) throw new IllegalArgumentException("Se necesitan al menos dos preguntas.");
            n = dimensions.getFirst().selections().size();
            sizes = dimensions.stream().mapToInt(Dimension::options).toArray();
            int cells = Arrays.stream(sizes).reduce(1, Math::multiplyExact);
            steps = new int[sizes.length][][];
            var totals = new long[sizes.length][];
            for (int d = 0, step = cells; d < sizes.length; d++) {
                var selections = dimensions.get(d).selections();
                if (selections.size() != n) throw new IllegalArgumentException("Las preguntas deben tener los mismos envíos.");
                step /= Math.max(1, sizes[d]);
                totals[d] = new long[sizes[d]];
                steps[d] = selections.stream().map(ShuffleContrast::positions).toArray(int[][]::new);
                for (var selected : steps[d]) for (int i = 0; i < selected.length; i++) {
                    totals[d][selected[i]]++;
                    selected[i] *= step;
                }
            }
            varies = Arrays.stream(totals).allMatch(total -> Arrays.stream(total).filter(count -> count > 0).count() > 1);
            expected = new double[cells];
            for (int cell = 0; cell < cells; cell++) {
                double value = n;
                for (int d = sizes.length - 1, rest = cell; d >= 0; rest /= sizes[d--]) value *= n == 0 ? 0 : totals[d][rest % sizes[d]] / (double) n;
                expected[cell] = value;
            }
        }

        /** Con todos marcando lo mismo en una pregunta no hay nada que comparar. */
        boolean varies() { return varies; }

        int[][] order() {
            return IntStream.range(0, sizes.length).mapToObj(d -> IntStream.range(0, n).toArray()).toArray(int[][]::new);
        }

        long[] counts(int[][] order) {
            var counts = new long[expected.length];
            for (int unit = 0; unit < n; unit++) add(counts, order, unit, 0, 0);
            return counts;
        }

        private void add(long[] counts, int[][] order, int unit, int dimension, int cell) {
            if (dimension == steps.length) { counts[cell]++; return; }
            for (int step : steps[dimension][order[dimension][unit]]) add(counts, order, unit, dimension + 1, cell + step);
        }

        double statistic(long[] counts) {
            double total = 0;
            for (int cell = 0; cell < counts.length; cell++) {
                if (expected[cell] == 0) continue;
                double difference = counts[cell] - expected[cell];
                total += difference * difference / expected[cell];
            }
            return total;
        }
    }
}
