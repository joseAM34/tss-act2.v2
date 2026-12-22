package bo.edu.umss.mercado.simulation;

import java.util.function.LongSupplier;

/**
 * Parámetros congelados del generador de un lote. Los valores que el generador no usa quedan en null.
 * {@code seedAssigned} indica que la semilla de Random la asignó el servidor porque el campo llegó vacío.
 */
public record GeneratorSettings(GeneratorType type, long seed, Long multiplier, Long increment, Long modulus,
                                boolean seedAssigned) {

    public GeneratorSettings {
        if (type == null) throw new SimulationInputException("Selecciona un generador del listado.");
        if (seed < 0) throw new SimulationInputException("La semilla debe ser un número entero mayor o igual a 0.");
    }

    public static GeneratorSettings mixed(long seed, long multiplier, long increment, long modulus) {
        return new GeneratorSettings(GeneratorType.MIXTO, seed, multiplier, increment, modulus, false);
    }

    public static GeneratorSettings multiplicative(long seed, long multiplier, long modulus) {
        return new GeneratorSettings(GeneratorType.MULTIPLICATIVO, seed, multiplier, null, modulus, false);
    }

    /** Random de Java: r = {@code new Random(semilla).nextDouble()}. */
    public static GeneratorSettings random(long seed, boolean seedAssigned) {
        return new GeneratorSettings(GeneratorType.RANDOM, seed, null, null, null, seedAssigned);
    }

    /**
     * Lee y valida en el servidor los campos del formulario. Congruenciales: X₀ ≥ 0, a ≥ 1, c ≥ 0 y m ≥ 2, dentro del
     * rango de int, para que la aritmética en long no se desborde. Random: semilla opcional; vacía, la asigna el servidor.
     */
    public static GeneratorSettings read(String generator, String seed, String multiplier, String increment, String modulus,
                                         LongSupplier assignedSeed) {
        GeneratorType type = GeneratorType.parse(generator);
        if (type == GeneratorType.RANDOM) {
            if (blank(seed)) return random(assignedSeed.getAsLong(), true);
            return random(integer(seed, "semilla", 0, Integer.MAX_VALUE), false);
        }
        long x0 = integer(seed, "semilla X₀", 0, Integer.MAX_VALUE);
        long a = integer(multiplier, "multiplicador a", 1, Integer.MAX_VALUE);
        long m = integer(modulus, "módulo m", 2, Integer.MAX_VALUE);
        if (type == GeneratorType.MIXTO) return mixed(x0, a, integer(increment, "incremento c", 0, Integer.MAX_VALUE), m);
        if (x0 % m == 0) {
            throw new SimulationInputException("Con el generador multiplicativo la semilla X₀ no puede ser 0 ni múltiplo de m: "
                    + "toda la secuencia valdría 0.");
        }
        return multiplicative(x0, a, m);
    }

    public String description() {
        return switch (type) {
            case MIXTO -> "Mixto: X₀ = " + seed + ", a = " + multiplier + ", c = " + increment + ", m = " + modulus;
            case MULTIPLICATIVO -> "Multiplicativo: X₀ = " + seed + ", a = " + multiplier + ", m = " + modulus;
            case RANDOM -> "Random: semilla " + seed + (seedAssigned ? " (asignada por el servidor)" : "");
        };
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static int integer(String value, String name, int min, int max) {
        int number;
        try {
            number = Integer.parseInt(value == null ? "" : value.trim());
        } catch (NumberFormatException error) {
            throw new SimulationInputException("Revise el dato: " + name + ". Debe ser un número entero.");
        }
        if (number < min || number > max) {
            throw new SimulationInputException("Revise el dato: " + name + ". Debe estar entre " + min + " y " + max + ".");
        }
        return number;
    }
}
