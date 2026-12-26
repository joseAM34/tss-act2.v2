package bo.edu.umss.mercado.simulation;

import bo.edu.umss.mercado.statistics.WorkspaceResultsService;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Escenarios «¿qué pasaría si…?» de una pregunta de una sola respuesta. «Hoy» usa los porcentajes de las respuestas
 * recibidas o los de los datos ficticios importados, nunca mezclados y sin los envíos generados en Simular; cada
 * escenario usa los porcentajes que supone el administrador. Cada respuesta se
 * genera por transformada inversa: el tramo de una opción en [0, 1) mide lo mismo que su porcentaje. La simulación se
 * repite {@value #REPETITIONS} veces con los mismos números r para todos, así la diferencia viene del supuesto. Solo
 * lee: no guarda envíos ni resultados.
 */
@Service
public class ScenarioService {
    public static final int REPETITIONS = 1000;
    public static final int MAX_SCENARIOS = 2;
    static final int EXAMPLES = 10;
    /** Repeticiones que se descartan en cada extremo: quedan las 950 del centro. */
    static final int TAIL = REPETITIONS / 40;
    /** Con menos repeticiones distintas, porque el generador repite su ciclo, el rango no es confiable. */
    static final int MIN_DISTINCT = 200;

    /** {@code percentage} está redondeado a centésimas de modo que las opciones sumen exactamente 100. */
    public record Option(String value, String label, long count, double percentage) {}

    public record Question(String id, String label, long n, List<Option> options) {}

    /** De dónde sale «Hoy». FICTICIAS: envíos clasificados SINTETICO que no pertenecen a un lote de Simular. */
    public enum Source { RECIBIDAS, FICTICIAS }

    /** {@code submissions}: envíos de esa procedencia, tengan o no respuesta en cada pregunta. */
    public record Available(Source source, long submissions) {}

    /** {@code source} es la procedencia de las preguntas; null si no hay respuestas de ninguna. */
    public record Today(Source source, List<Available> available, List<Question> questions) {}

    public record Scenario(String name, List<Double> percentages) {}

    /** SUBE o BAJA: su rango no se cruza con el de hoy. AZAR: se cruza. IGUAL: tiene el mismo porcentaje que hoy. */
    public enum Change { SUBE, BAJA, AZAR, IGUAL }

    /** Cantidad de respuestas de una opción: promedio y rango central del 95 % de las repeticiones. */
    public record Outcome(double mean, int low, int high, Change change) {}

    /** {@code limits}: fin del tramo de cada opción; empieza donde termina el anterior. */
    public record Series(String name, List<Double> percentages, List<Double> limits, List<Outcome> outcomes, String conclusion) {}

    /** Uno de los primeros números r y la opción que produce en cada serie. */
    public record Example(double r, List<Integer> options) {}

    public record Result(Question question, int count, int repetitions, long seed, String numbers, List<Series> series,
                         List<Example> examples) {}

    private final WorkspaceResultsService results;
    private final JdbcTemplate jdbc;

    public ScenarioService(WorkspaceResultsService results, JdbcTemplate jdbc) {
        this.results = results;
        this.jdbc = jdbc;
    }

    /**
     * Preguntas de una sola respuesta con al menos una respuesta. Sin {@code requested} se usan las recibidas y, solo si
     * no hay, las ficticias. Los duplicados confirmados no cuentan.
     */
    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Today today(String slug, String versionId, String actor, Source requested) {
        var logical = results.load(slug, List.of(versionId), "", "", actor).logical();
        var simulated = new HashSet<>(jdbc.queryForList("SELECT m.response_id FROM response_simulation_member m"
                + " JOIN response_simulation s ON s.id = m.simulation_id WHERE s.version_id = ?", String.class, versionId));
        var rows = new EnumMap<Source, List<Map<String, Object>>>(Source.class);
        for (var row : (List<Map<String, Object>>) logical.get("matrix")) {
            boolean synthetic = "SINTETICO".equals(row.get("origin"));
            if (synthetic && simulated.contains(row.get("response_id"))) continue;
            rows.computeIfAbsent(synthetic ? Source.FICTICIAS : Source.RECIBIDAS, key -> new ArrayList<>()).add(row);
        }
        var questions = new EnumMap<Source, List<Question>>(Source.class);
        rows.forEach((source, matrix) -> {
            var found = questions(logical, matrix);
            if (!found.isEmpty()) questions.put(source, found);
        });
        var available = questions.keySet().stream().map(source -> new Available(source, rows.get(source).size())).toList();
        if (requested != null && !questions.containsKey(requested)) {
            throw new SimulationInputException("Ya no hay respuestas de esa procedencia. Recarga la página.");
        }
        var source = requested != null || available.isEmpty() ? requested : available.getFirst().source();
        return new Today(source, available, questions.getOrDefault(source, List.of()));
    }

    @SuppressWarnings("unchecked")
    private static List<Question> questions(Map<String, Object> logical, List<Map<String, Object>> matrix) {
        var questions = new ArrayList<Question>();
        for (var question : (List<Map<String, Object>>) logical.get("dictionary")) {
            var options = (List<Map<String, Object>>) question.get("options");
            if (!Set.of("radio", "select").contains(question.get("type")) || options.size() < 2) continue;
            String id = (String) question.get("question_id");
            var counts = options.stream().mapToLong(option -> matrix.stream()
                    .filter(row -> option.get("value").equals(((Map<String, Object>) row.get("values")).get(id))).count()).toArray();
            long n = Arrays.stream(counts).sum();
            if (n == 0) continue;
            var percentages = percentages(counts);
            questions.add(new Question(id, Objects.toString(question.get("label"), "").replaceAll("\\s+", " ").strip(), n,
                    IntStream.range(0, counts.length).mapToObj(i -> new Option((String) options.get(i).get("value"),
                            (String) options.get(i).get("label"), counts[i], percentages[i])).toList()));
        }
        return questions;
    }

    public Result compare(String slug, String versionId, String actor, Source source, String questionId, int count,
                          List<Scenario> scenarios, GeneratorSettings settings) {
        var question = today(slug, versionId, actor, source).questions().stream().filter(q -> q.id().equals(questionId)).findFirst()
                .orElseThrow(() -> new SimulationInputException("Elige una pregunta de la lista."));
        return compare(question, count, scenarios, settings);
    }

    static Result compare(Question question, int count, List<Scenario> scenarios, GeneratorSettings settings) {
        if (count < 1 || count > ResponseSimulationService.MAX_RESPONSES) {
            throw new SimulationInputException("La cantidad de respuestas debe estar entre 1 y " + ResponseSimulationService.MAX_RESPONSES + ".");
        }
        if (scenarios.isEmpty() || scenarios.size() > MAX_SCENARIOS) {
            throw new SimulationInputException("Completa uno o " + MAX_SCENARIOS + " escenarios.");
        }
        int size = question.options().size();
        var all = new ArrayList<Scenario>();
        all.add(new Scenario("Hoy", question.options().stream().map(Option::percentage).toList()));
        all.addAll(scenarios);
        var limits = all.stream().map(scenario -> limits(scenario, size)).toList();
        var totals = new int[all.size()][size][REPETITIONS];
        var examples = new ArrayList<Example>();
        var sequence = RandomSequence.of(settings);
        for (int repetition = 0; repetition < REPETITIONS; repetition++) {
            for (int position = 0; position < count; position++) {
                double r = sequence.next();
                var chosen = new ArrayList<Integer>(all.size());
                for (int s = 0; s < all.size(); s++) {
                    int option = option(r, limits.get(s));
                    totals[s][option][repetition]++;
                    chosen.add(option);
                }
                if (examples.size() < EXAMPLES) examples.add(new Example(r, chosen));
            }
        }
        var series = new ArrayList<Series>();
        List<Outcome> today = null;
        for (int s = 0; s < all.size(); s++) {
            var scenario = all.get(s);
            var outcomes = new ArrayList<Outcome>();
            for (int o = 0; o < size; o++) {
                var sorted = totals[s][o];
                Arrays.sort(sorted);
                int low = sorted[TAIL], high = sorted[REPETITIONS - 1 - TAIL];
                outcomes.add(new Outcome(Arrays.stream(sorted).average().orElseThrow(), low, high,
                        today == null || same(scenario.percentages().get(o), all.getFirst().percentages().get(o)) ? Change.IGUAL
                                : low > today.get(o).high() ? Change.SUBE : high < today.get(o).low() ? Change.BAJA : Change.AZAR));
            }
            if (today == null) today = List.copyOf(outcomes);
            series.add(new Series(scenario.name(), scenario.percentages(), Arrays.stream(limits.get(s)).boxed().toList(),
                    List.copyOf(outcomes), s == 0 ? "" : conclusion(question, count, scenario, outcomes, all.getFirst(), today)));
        }
        return new Result(question, count, REPETITIONS, settings.seed(), numbers(settings, sequence, count), List.copyOf(series), List.copyOf(examples));
    }

    /** Opción cuyo tramo contiene a r. */
    static int option(double r, double[] limits) {
        int option = 0;
        while (r >= limits[option]) option++;
        return option;
    }

    /** Fin acumulado de cada tramo. Desde la última opción con porcentaje vale 1, para que todo r caiga en una opción. */
    static double[] limits(Scenario scenario, int size) {
        var values = scenario.percentages();
        String name = "«" + scenario.name() + "»";
        if (values.size() != size) throw new SimulationInputException("El escenario " + name + " necesita un porcentaje para cada respuesta.");
        double total = 0;
        for (double value : values) {
            if (!(value >= 0 && value <= 100)) throw new SimulationInputException("En el escenario " + name + " cada porcentaje debe estar entre 0 y 100.");
            total += value;
        }
        if (Math.abs(total - 100) > .05) {
            throw new SimulationInputException("Los porcentajes del escenario " + name + " deben sumar 100. Ahora suman " + decimal(total) + ".");
        }
        var limits = new double[size];
        double sum = 0;
        int last = 0;
        for (int i = 0; i < size; i++) {
            sum += values.get(i);
            limits[i] = sum / total;
            if (values.get(i) > 0) last = i;
        }
        Arrays.fill(limits, last, size, 1);
        return limits;
    }

    /** Porcentajes a centésimas que suman 100: las centésimas que sobran van a los restos mayores. */
    static double[] percentages(long[] counts) {
        long n = Arrays.stream(counts).sum();
        var hundredths = Arrays.stream(counts).map(count -> count * 10_000 / n).toArray();
        int missing = (int) (10_000 - Arrays.stream(hundredths).sum());
        IntStream.range(0, counts.length).boxed().sorted(Comparator.comparingLong((Integer i) -> -(counts[i] * 10_000 % n)))
                .limit(missing).forEach(i -> hundredths[i]++);
        return Arrays.stream(hundredths).mapToDouble(value -> value / 100d).toArray();
    }

    private static boolean same(double first, double second) {
        return Math.abs(first - second) < .005;
    }

    private static String conclusion(Question question, int count, Scenario scenario, List<Outcome> outcomes, Scenario base, List<Outcome> today) {
        // Si una respuesta sube lo mismo que otra baja, se menciona la que sube.
        var differences = IntStream.range(0, outcomes.size()).mapToObj(i -> Math.round((scenario.percentages().get(i) - base.percentages().get(i)) * 100)).toList();
        int most = IntStream.range(0, outcomes.size()).boxed()
                .max(Comparator.comparingLong((Integer i) -> Math.abs(differences.get(i))).thenComparing(differences::get)).orElseThrow();
        var after = outcomes.get(most);
        var before = today.get(most);
        if (after.change() == Change.IGUAL) return "Tiene los mismos porcentajes que hoy. Cambia alguno para ver una diferencia.";
        String change = "La respuesta que más cambia es «" + question.options().get(most).label() + "»: pasa de " + Math.round(before.mean())
                + " a " + Math.round(after.mean()) + " de " + count + " en promedio. ";
        String ranges = "su rango (" + after.low() + " a " + after.high() + ")";
        String now = "con el de hoy (" + before.low() + " a " + before.high() + ").";
        return change + (after.change() == Change.AZAR
                ? "Puede confundirse con el azar: " + ranges + " se cruza " + now + " Con más respuestas sería más fácil distinguirlo."
                : "El cambio se nota: " + ranges + " no se cruza " + now);
    }

    private static String numbers(GeneratorSettings settings, RandomSequence sequence, int count) {
        var text = new StringBuilder(settings.description()).append(". Hoy y los escenarios usan los mismos ").append(sequence.used()).append(" números r.");
        // Un congruencial tiene como máximo m estados: si usa más números que m, repite aunque el ciclo no se haya registrado.
        Long period = sequence.period() != null ? sequence.period() : settings.modulus();
        if (period != null && period < sequence.used()) {
            text.append(" La secuencia se repite cada ").append(period).append(" números");
            text.append(period / count < MIN_DISTINCT
                    ? ": muchas repeticiones salen iguales y el rango no es confiable. Usa Random o un módulo m más grande." : ".");
        }
        return text.toString();
    }

    private static String decimal(double value) {
        return new java.math.BigDecimal(value).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('.', ',');
    }
}
