package bo.edu.umss.mercado.simulation;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Secuencia de números r en [0, 1) que se consume de a uno. Multiplicativo: Xn+1 = (a·Xn) mod m. Mixto:
 * Xn+1 = (a·Xn + c) mod m. En ambos r = Xn+1 / m. Random: r = {@code new Random(semilla).nextDouble()}.
 * Con los mismos parámetros la secuencia se repite exactamente.
 */
public final class RandomSequence {
    /** Estados recordados para detectar el ciclo; con más números el ciclo deja de buscarse. */
    static final int CYCLE_MEMORY = 200_000;

    private final GeneratorSettings settings;
    private final Random random;
    private final Map<Long, Long> seen;
    private long state;
    private long used;
    private Long period;
    private Long repeatsFrom;

    private RandomSequence(GeneratorSettings settings) {
        this.settings = settings;
        this.random = settings.type() == GeneratorType.RANDOM ? new Random(settings.seed()) : null;
        this.seen = random == null ? new HashMap<>() : null;
        this.state = settings.seed();
        if (seen != null) seen.put(state, 0L);
    }

    public static RandomSequence of(GeneratorSettings settings) {
        return new RandomSequence(settings);
    }

    public double next() {
        used++;
        if (random != null) return random.nextDouble();
        long modulus = settings.modulus();
        long product = state * settings.multiplier();
        state = Math.floorMod(settings.increment() == null ? product : product + settings.increment(), modulus);
        if (period == null && seen.size() < CYCLE_MEMORY) {
            Long first = seen.putIfAbsent(state, used);
            if (first != null) {
                period = used - first;
                repeatsFrom = Math.max(first, 1) + period;
            }
        }
        return (double) state / modulus;
    }

    /** Índice entre 0 y n − 1 con la misma probabilidad para cada uno: ⌊r·n⌋. */
    public int index(int n) {
        if (n <= 0) throw new IllegalArgumentException("Se necesita al menos una opción.");
        return Math.min(n - 1, (int) Math.floor(next() * n));
    }

    /** Cantidad de números consumidos. */
    public long used() {
        return used;
    }

    /** Longitud del ciclo si la secuencia congruencial ya repitió un estado; null si no lo repitió o es Random. */
    public Long period() {
        return period;
    }

    /**
     * Posición (desde 1) del primer número que repite a otro anterior: desde ahí, el número n es igual al n − período.
     * Null mientras no se detecte el ciclo. Puede ser used() + 1, si el ciclo se cerró justo en el último número.
     */
    public Long repeatsFrom() {
        return repeatsFrom;
    }
}
