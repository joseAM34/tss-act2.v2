package bo.edu.umss.mercado;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import bo.edu.umss.mercado.response.SurveyResponseRepository;
import bo.edu.umss.mercado.survey.DraftSurveyService;
import bo.edu.umss.mercado.survey.Question;
import bo.edu.umss.mercado.survey.SurveyPublicationService;
import bo.edu.umss.mercado.survey.SurveyValidator;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.AriaRole;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.util.LinkedMultiValueMap;

/** Recorrido real de la pestaña Simular y del filtro de origen. Opcional: {@code -De2e=true}. Base H2 en memoria. */
@EnabledIfSystemProperty(named = "e2e", matches = "true")
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:simulation-e2e;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=", "server.address=127.0.0.1",
    "server.servlet.session.cookie.secure=false", "app.setup.local-enabled=true",
    "logging.level.root=WARN", "logging.level.org.springframework=WARN"
})
@DirtiesContext
class ResponseSimulationBrowserTest {
    @LocalServerPort int port;
    @Autowired DraftSurveyService drafts;
    @Autowired SurveyPublicationService publications;
    @Autowired SurveyResponseRepository responses;
    @Autowired bo.edu.umss.mercado.wrangling.WranglingService wrangling;
    private final String password = UUID.randomUUID() + "Aa9!";
    private final List<String> errors = new ArrayList<>();

    @Test
    void simulateFilterAndDeleteFromTheWorkspace() {
        String version = publish();
        String slug = publications.get(version).slug(), code = publications.get(version).code(), base = "http://127.0.0.1:" + port;
        Path output = Path.of("target/simulacion-navegador");
        try (Playwright playwright = Playwright.create(new Playwright.CreateOptions().setEnv(Map.of("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")));
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true))) {
            Page page = browser.newContext(new Browser.NewContextOptions().setViewportSize(1280, 900).setLocale("es-BO")).newPage();
            page.setDefaultTimeout(20_000);
            page.onPageError(errors::add);
            page.onConsoleMessage(message -> { if (message.type().equals("error")) errors.add(message.text()); });
            page.navigate(base + "/admin");
            assertThat(page).hasURL(Pattern.compile(".*/configuracion-inicial$"));
            page.locator("#username").fill("simulacion-admin");
            page.locator("#password").fill(password);
            page.locator("#confirmation").fill(password);
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Crear cuenta")).click();
            page.locator("#username").fill("simulacion-admin");
            page.locator("#password").fill(password);
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Ingresar al panel")).click();
            assertThat(page.locator("h1")).hasText("Mis encuestas");

            page.navigate(base + "/admin/espacio/" + slug + "/resumen?version=" + code);
            page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Simular").setExact(true)).click();
            assertThat(page.locator("h1")).hasText("Simular respuestas");
            assertThat(page.locator("#simulation-increment")).isVisible();
            assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Visualizar números"))).isVisible();
            page.locator("#simulation-generator").selectOption("MULTIPLICATIVO");
            assertThat(page.locator("#simulation-increment")).isHidden();
            assertThat(page.locator("#simulation-seed")).hasValue("12345");
            assertThat(page.locator("#simulation-modulus")).hasValue("2147483647");
            page.locator("#simulation-generator").selectOption("RANDOM");
            assertThat(page.locator("#simulation-modulus")).isHidden();
            assertThat(page.locator("#simulation-seed")).hasValue("");
            // Visualizar con un ciclo corto: se marca la repetición y no se guarda ningún envío.
            page.locator("#simulation-generator").selectOption("MULTIPLICATIVO");
            page.locator("#simulation-seed").fill("1");
            page.locator("#simulation-multiplier").fill("11");
            page.locator("#simulation-modulus").fill("1009");
            page.locator("#simulation-count").fill("500");
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Visualizar números")).click();
            assertThat(page.locator("[data-preview-status]")).containsText("desde el número 1009");
            assertThat(page.locator("[data-preview-chart] canvas")).isVisible();
            // Bondad de ajuste: los números r primero y después cada pregunta de una sola respuesta.
            assertThat(page.locator("[data-preview-fit-summary]")).containsText("comprobaciones");
            assertThat(page.locator("[data-preview-fit-name]")).hasText("Números r, en 10 intervalos");
            assertThat(page.locator("[data-preview-fit-chart] canvas")).isVisible();
            var question = page.locator("[data-preview-fit-rows] tr").nth(1);
            question.getByRole(AriaRole.BUTTON).click();
            assertThat(page.locator("[data-preview-fit-name]")).hasText(question.locator("td").first().textContent());
            assertThat(page.locator("[data-preview-fit-chart] canvas")).isVisible();
            page.locator("[data-simulation-preview]").screenshot(new com.microsoft.playwright.Locator.ScreenshotOptions().setPath(output.resolve("0-visualizar-inicio.png")));
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Ver dónde se repite")).click();
            page.locator("[data-simulation-preview] summary").click();
            assertThat(page.locator("[data-preview-caption]")).containsText("Números 959 a 1058");
            assertThat(page.locator("[data-preview-rows] tr").nth(50)).containsText("1009");
            assertThat(page.locator("[data-preview-rows] tr").nth(50).locator("td").nth(3)).hasText("1");
            page.locator("[data-simulation-preview]").screenshot(new com.microsoft.playwright.Locator.ScreenshotOptions().setPath(output.resolve("0-visualizar-repeticion.png")));
            assertThat(page.locator("table.simulation-batches")).hasCount(0);
            page.locator("#simulation-generator").selectOption("MIXTO");
            assertThat(page.locator("[data-preview-status]")).containsText("Cambiaste el formulario");
            assertThat(page.locator("[data-preview-chart]")).isHidden();
            page.locator("#simulation-count").fill("30");
            page.screenshot(new Page.ScreenshotOptions().setPath(output.resolve("1-formulario.png")).setFullPage(true));
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Generar envíos simulados")).click();
            assertThat(page.locator(".alert-success")).containsText("Se generaron 30 envíos simulados con Mixto");
            assertThat(page.locator("table.simulation-batches tbody tr")).hasCount(1);
            page.screenshot(new Page.ScreenshotOptions().setPath(output.resolve("2-lote.png")).setFullPage(true));

            page.navigate(base + "/admin/espacio/" + slug + "/resultados?version=" + code);
            page.locator("select[name=origen]").selectOption("SIN_SINTETICOS");
            page.locator("form.result-origin button").click();
            assertThat(page.locator("[data-results-root]")).hasAttribute("data-results-origin", "SIN_SINTETICOS");
            assertThat(page.locator("[data-results-status]")).not().containsText("Cargando");
            page.screenshot(new Page.ScreenshotOptions().setPath(output.resolve("3-resultados-sin-sinteticos.png")).setFullPage(false));
            page.locator("select[name=origen]").selectOption("SINTETICO");
            page.locator("form.result-origin button").click();
            assertThat(page.locator("[data-results-status]")).not().containsText("Cargando");
            assertThat(page.locator("[data-results-content]")).containsText("30");
            page.screenshot(new Page.ScreenshotOptions().setPath(output.resolve("4-resultados-solo-sinteticos.png")).setFullPage(false));

            // Mapa de asociaciones: dentro de Relacionamiento, y cada cuadro abre su cruce.
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Relacionamiento").setExact(true)).click();
            var mapButton = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Mapa de asociaciones").setExact(true));
            mapButton.click();
            assertThat(page.locator("#consultation-heading")).hasText("Mapa de asociaciones");
            assertThat(page.locator("#consultation-map-status")).containsText("3 preguntas · 3 pares");
            assertThat(page.locator("#consultation-columns")).isHidden();
            assertThat(page.locator(".association-chart canvas")).isVisible();
            // La primera lista solo trae los pares que pasan el barajado; la tabla completa, los tres.
            assertThat(page.locator("#consultation-map-status")).containsText("1 no parece casualidad según el barajado");
            assertThat(page.locator(".association-table").first().locator("tbody tr")).hasCount(1);
            assertThat(page.locator(".association-table").last().locator("tbody tr")).hasCount(3);
            page.screenshot(new Page.ScreenshotOptions().setPath(output.resolve("6-mapa.png")).setFullPage(true));
            page.locator(".association-chart").click();
            assertThat(mapButton).hasAttribute("aria-pressed", "true");
            page.locator(".association-table").first().getByRole(AriaRole.BUTTON).first().click();
            assertThat(page.locator("#consultation-heading")).hasText("Realizar comparación");
            assertThat(page.locator("#consultation-map")).isHidden();
            assertThat(page.locator("#consultation-order li")).hasCount(2);
            assertThat(page.locator("#consultation-status")).hasText("Vista previa de la consulta.");
            assertThat(page.locator("#consultation-preview")).containsText("V de Cramér");
            assertThat(page.locator(".chi-curve canvas").first()).isVisible();
            assertThat(page.locator("#consultation-shuffle canvas")).isVisible();
            page.screenshot(new Page.ScreenshotOptions().setPath(output.resolve("7-cruce-desde-mapa.png")).setFullPage(true));
            mapButton.click();
            assertThat(page.locator(".association-chart canvas")).isVisible();
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Cruce categórico")).click();
            assertThat(page.locator("#consultation-order li")).hasCount(2);
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Dispersión")).click();
            assertThat(page.locator("#consultation-order li")).hasCount(0);

            page.navigate(base + "/admin/espacio/" + slug + "/simular?version=" + code);
            assertThat(page.locator("[data-scenario-status]")).containsText("Todavía no hay respuestas recibidas");
            assertThat(page.locator("[data-scenario-form]")).isHidden();
            page.locator("table.simulation-batches summary").click();
            page.locator("table.simulation-batches input[name=confirm]").check();
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Eliminar").setExact(true)).click();
            assertThat(page.locator(".alert-success")).hasText("Se eliminaron 30 envíos simulados del lote.");
            assertThat(page.locator("table.simulation-batches")).containsText("Eliminado: 30 envíos");
            page.screenshot(new Page.ScreenshotOptions().setPath(output.resolve("5-eliminado.png")).setFullPage(true));

            // Escenarios con datos ficticios importados: funcionan y lo avisan.
            for (int i = 0; i < 5; i++) wrangling.classify(receive(version, i < 2 ? "SI" : "NO", 18 + i, "PUB"), "SINTETICO", "Datos de prueba", "simulacion-admin");
            page.reload();
            assertThat(page.locator("[data-scenario-form]")).isVisible();
            assertThat(page.locator("[data-scenario-fictitious]")).isVisible();
            assertThat(page.locator("#scenario-source")).isHidden();
            assertThat(page.locator("[data-scenario-options] tr").first()).containsText("40 % (2 de 5)");

            // Escenarios: parten de las respuestas recibidas (60 trabajan y 20 no) y no guardan envíos.
            for (int i = 0; i < 80; i++) receive(version, i < 60 ? "SI" : "NO", 18 + i % 40, i < 40 ? "PUB" : "PRI");
            page.reload();
            assertThat(page.locator("[data-scenario-form]")).isVisible();
            assertThat(page.locator("#scenario-question option")).hasCount(3);
            assertThat(page.locator("#scenario-source")).hasValue("RECIBIDAS");
            assertThat(page.locator("[data-scenario-fictitious]")).isHidden();
            assertThat(page.locator("#scenario-count")).hasValue("80");
            assertThat(page.locator("[data-scenario-options] tr").first()).containsText("75 % (60 de 80)");
            var shares = page.locator("input[name=p1]");
            assertThat(shares.first()).hasValue("75");
            page.locator("#scenario-name-1").fill("Crisis");
            page.locator("#scenario-reason-1").fill("Se pierden empleos");
            var calculate = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Simular escenarios"));
            // Cambiar solo el nombre no cambia el resultado: se avisa y no se simula.
            calculate.click();
            assertThat(page.locator("[data-scenario-status]")).containsText("«Crisis» tiene los mismos porcentajes que hoy");
            assertThat(page.locator("[data-scenario-result]")).isHidden();
            assertThat(shares.first()).isFocused();
            page.locator("[data-scenarios]").screenshot(new com.microsoft.playwright.Locator.ScreenshotOptions().setPath(output.resolve("7-escenario-sin-cambios.png")));
            shares.first().fill("40");
            assertThat(page.locator("[data-scenario-total='1']")).hasText("65 % · faltan 35");
            calculate.click();
            assertThat(page.locator("[data-scenario-status]")).containsText("deben sumar 100");
            assertThat(page.locator("[data-scenario-result]")).isHidden();
            shares.nth(1).fill("60");
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Agregar otro escenario")).click();
            assertThat(shares.first()).hasValue("40");
            page.locator("#scenario-name-2").fill("Mejora leve");
            calculate.click();
            assertThat(page.locator("[data-scenario-status]")).containsText("«Mejora leve» tiene los mismos porcentajes que hoy");
            page.locator("input[name=p2]").first().fill("78");
            page.locator("input[name=p2]").nth(1).fill("22");
            calculate.click();
            assertThat(page.locator("[data-scenario-chart] canvas")).isVisible();
            assertThat(page.locator("[data-scenario-conclusions]")).containsText("«No»: pasa de 20 a 48 de 80 en promedio. El cambio se nota");
            assertThat(page.locator("[data-scenario-conclusions]")).containsText("Supuesto: Se pierden empleos");
            assertThat(page.locator("[data-scenario-conclusions]")).containsText("Mejora leve. La respuesta que más cambia es «Sí»");
            assertThat(page.locator("[data-scenario-conclusions]")).containsText("Puede confundirse con el azar");
            assertThat(page.locator("[data-scenario-result-rows] tr").first()).containsText("60 · 75 %");
            page.locator("[data-scenario-result] summary").click();
            assertThat(page.locator("[data-scenario-limits] tr").first()).containsText("0,0000 a 0,7500");
            assertThat(page.locator("[data-scenario-examples] tr")).hasCount(10);
            page.locator("[data-scenarios]").screenshot(new com.microsoft.playwright.Locator.ScreenshotOptions().setPath(output.resolve("8-escenarios.png")));
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Quitar este escenario")).click();
            assertThat(page.locator("[data-scenario-result]")).isHidden();
            assertThat(page.locator("input[name=p2]")).hasCount(0);
            page.locator("#scenario-question").selectOption("sector");
            assertThat(page.locator("#scenario-count")).hasValue("60");
            // Al elegir los ficticios cambia todo «Hoy», se conserva la pregunta y el resultado lo dice.
            page.locator("#scenario-source").selectOption("FICTICIAS");
            assertThat(page.locator("[data-scenario-fictitious]")).isVisible();
            assertThat(page.locator("#scenario-question")).hasValue("sector");
            assertThat(page.locator("#scenario-count")).hasValue("2");
            page.locator("input[name=p1]").first().fill("50");
            page.locator("input[name=p1]").nth(1).fill("50");
            calculate.click();
            assertThat(page.locator("[data-scenario-conclusions]")).containsText("Resultado con datos ficticios.");
            assertThat(page.locator("[data-scenario-result-head]")).containsText("Ficticias (2)");
            page.locator("[data-scenarios]").screenshot(new com.microsoft.playwright.Locator.ScreenshotOptions().setPath(output.resolve("9-escenarios-ficticios.png")));
            page.locator("#scenario-source").selectOption("RECIBIDAS");
            assertThat(page.locator("#scenario-count")).hasValue("60");
            assertThat(page.locator("[data-scenario-result]")).isHidden();
            assertThat(page.locator("table.simulation-batches tbody tr")).hasCount(1);
        }
        assertEquals(List.of(), errors, "Errores de JavaScript o de consola");
    }

    private String receive(String version, String work, int age, String sector) {
        var submitted = new LinkedMultiValueMap<String, String>();
        submitted.add("trabaja", work);
        if (work.equals("SI")) submitted.add("sector", sector);
        submitted.add("edad", String.valueOf(age));
        submitted.add("comentario", "Respuesta " + UUID.randomUUID());
        submitted.add("modalidad", "PRE");
        submitted.add("consent", "SI");
        return responses.savePublic(version, UUID.randomUUID().toString(), new SurveyValidator().validate(publications.get(version).content().definition(), submitted));
    }

    private String publish() {
        String actor = "simulacion-admin";
        String v = drafts.create("Simulación en navegador", "Datos ficticios", actor);
        drafts.section(v, 0, null, "Datos", actor);
        String section = drafts.get(v).sections().getFirst().id();
        var yesNo = List.of(new Question.Option("SI", "Sí"), new Question.Option("NO", "No"));
        var questions = List.of(
            new Question("trabaja", "Datos", "¿Trabaja?", "radio", true, yesNo, null, null, 0, 1, "", null, null),
            new Question("sector", "Datos", "Sector", "radio", true, List.of(new Question.Option("PUB", "Público"), new Question.Option("PRI", "Privado")), "trabaja", "SI", 0, 1, "", null, null),
            new Question("edad", "Datos", "Edad", "number", true, List.of(), null, null, 0, 1, "", 18, 60),
            new Question("comentario", "Datos", "Comentario", "textarea", false, List.of(), null, null, 0, 1, "", null, null),
            new Question("modalidad", "Datos", "Modalidad", "radio", true, List.of(new Question.Option("PRE", "Presencial"), new Question.Option("VIR", "Virtual"), new Question.Option("MIX", "Mixta")), null, null, 0, 1, "", null, null));
        for (int i = 0; i < questions.size(); i++) drafts.question(v, i + 1, section, questions.get(i), true, actor);
        publications.publish(v, questions.size() + 1, actor);
        return v;
    }
}
