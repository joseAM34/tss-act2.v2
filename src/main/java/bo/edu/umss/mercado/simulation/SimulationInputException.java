package bo.edu.umss.mercado.simulation;

/** Dato de entrada inválido para una corrida de simulación; el mensaje se muestra al administrador. */
public final class SimulationInputException extends IllegalArgumentException {
    public SimulationInputException(String message) {
        super(message);
    }
}
