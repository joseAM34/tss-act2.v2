package bo.edu.umss.mercado.simulation;

/** Generadores de números pseudoaleatorios disponibles en los modelos de simulación. */
public enum GeneratorType {
    MIXTO("Mixto"),
    MULTIPLICATIVO("Multiplicativo"),
    RANDOM("Random");

    private final String label;

    GeneratorType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static GeneratorType parse(String value) {
        if (value != null) {
            for (GeneratorType type : values()) {
                if (type.name().equalsIgnoreCase(value.trim()) || type.label.equalsIgnoreCase(value.trim())) return type;
            }
        }
        throw new SimulationInputException("Selecciona un generador del listado.");
    }
}
