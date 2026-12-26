package bo.edu.umss.mercado.web;

import bo.edu.umss.mercado.simulation.GeneratorSettings;
import bo.edu.umss.mercado.simulation.ResponseSimulationService;
import bo.edu.umss.mercado.simulation.ScenarioService;
import bo.edu.umss.mercado.simulation.SimulationInputException;
import bo.edu.umss.mercado.survey.SurveyWorkspaceService;
import java.security.Principal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Escenarios de la pestaña Simular. Solo lectura: calcula y responde, sin guardar nada. */
@RestController
@RequestMapping("/admin/espacio/{slug}/simular/escenarios")
class SimulationScenarioController {
    private final SurveyWorkspaceService workspaces;
    private final ScenarioService scenarios;
    private final ResponseSimulationService simulations;

    SimulationScenarioController(SurveyWorkspaceService workspaces, ScenarioService scenarios, ResponseSimulationService simulations) {
        this.workspaces = workspaces;
        this.scenarios = scenarios;
        this.simulations = simulations;
    }

    /** Preguntas disponibles con los porcentajes de hoy y la procedencia de esas respuestas. */
    @GetMapping
    ResponseEntity<Object> questions(@PathVariable String slug, @RequestParam String version,
                                     @RequestParam(defaultValue = "") String source, Principal actor) {
        return ok(scenarios.today(slug, versionId(slug, version), actor.getName(), source(source)));
    }

    /**
     * Escenario 1: {@code name1} y un {@code p1} por respuesta, en su orden. Escenario 2: {@code name2} y {@code p2}. Se
     * leen del mapa para que una coma dentro del nombre no se tome como separador.
     */
    @GetMapping("/calcular")
    ResponseEntity<Object> compare(@PathVariable String slug, @RequestParam MultiValueMap<String, String> form, Principal actor) {
        String versionId = versionId(slug, value(form, "version"));
        var requested = new ArrayList<ScenarioService.Scenario>();
        for (int i = 1; i <= ScenarioService.MAX_SCENARIOS; i++) {
            if (form.containsKey("p" + i)) requested.add(scenario(value(form, "name" + i).strip(), i, form.get("p" + i)));
        }
        var settings = GeneratorSettings.read(value(form, "generator"), value(form, "seed"), value(form, "multiplier"),
                value(form, "increment"), value(form, "modulus"), simulations::assignedSeed);
        return ok(scenarios.compare(slug, versionId, actor.getName(), source(value(form, "source")), value(form, "question"),
                count(value(form, "count")), requested, settings));
    }

    @ExceptionHandler(SimulationInputException.class)
    ResponseEntity<Object> invalid(SimulationInputException error) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).header("Cache-Control", "no-store").body(Map.of("error", error.getMessage()));
    }

    /** Vacío: el servicio elige las recibidas o, si no hay, las ficticias. */
    private static ScenarioService.Source source(String text) {
        if (text.isBlank()) return null;
        try {
            return ScenarioService.Source.valueOf(text);
        } catch (IllegalArgumentException error) {
            throw new SimulationInputException("Elige de qué respuestas parte «Hoy».");
        }
    }

    private String versionId(String slug, String version) {
        var workspace = workspaces.open(slug, version);
        if (workspace.legacy() || workspace.selected().draft()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Los escenarios trabajan con versiones publicadas desde el editor.");
        }
        return workspace.selected().id();
    }

    private static ScenarioService.Scenario scenario(String name, int number, List<String> percentages) {
        if (name.isEmpty()) name = "Escenario " + number;
        if (name.length() > 40) throw new SimulationInputException("El nombre del escenario puede tener hasta 40 caracteres.");
        var values = new ArrayList<Double>();
        for (String text : percentages) {
            try {
                values.add(Double.valueOf(text.strip().replace(',', '.')));
            } catch (NumberFormatException error) {
                throw new SimulationInputException("Revisa los porcentajes de «" + name + "»: cada uno debe ser un número entre 0 y 100.");
            }
        }
        return new ScenarioService.Scenario(name, List.copyOf(values));
    }

    private static int count(String text) {
        try {
            return Integer.parseInt(text.strip());
        } catch (NumberFormatException error) {
            throw new SimulationInputException("Revise el dato: respuestas por simulación. Debe ser un número entero.");
        }
    }

    private static String value(MultiValueMap<String, String> form, String name) {
        return Objects.toString(form.getFirst(name), "");
    }

    private static ResponseEntity<Object> ok(Object body) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(body);
    }
}
