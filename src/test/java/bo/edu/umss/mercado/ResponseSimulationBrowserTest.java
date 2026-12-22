package bo.edu.umss.mercado;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import bo.edu.umss.mercado.survey.DraftSurveyService;
import bo.edu.umss.mercado.survey.Question;
import bo.edu.umss.mercado.survey.SurveyPublicationService;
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
            page.locator("#simulation-generator").selectOption("MULTIPLICATIVO");
            assertThat(page.locator("#simulation-increment")).isHidden();
            assertThat(page.locator("#simulation-seed")).hasValue("1");
            assertThat(page.locator("#simulation-modulus")).hasValue("1009");
            page.locator("#simulation-generator").selectOption("RANDOM");
            assertThat(page.locator("#simulation-modulus")).isHidden();
            assertThat(page.locator("#simulation-seed")).hasValue("");
            page.locator("#simulation-generator").selectOption("MIXTO");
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

            page.navigate(base + "/admin/espacio/" + slug + "/simular?version=" + code);
            page.locator("table.simulation-batches summary").click();
            page.locator("table.simulation-batches input[name=confirm]").check();
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Eliminar").setExact(true)).click();
            assertThat(page.locator(".alert-success")).hasText("Se eliminaron 30 envíos simulados del lote.");
            assertThat(page.locator("table.simulation-batches")).containsText("Eliminado: 30 envíos");
            page.screenshot(new Page.ScreenshotOptions().setPath(output.resolve("5-eliminado.png")).setFullPage(true));
        }
        assertEquals(List.of(), errors, "Errores de JavaScript o de consola");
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
            new Question("comentario", "Datos", "Comentario", "textarea", false, List.of(), null, null, 0, 1, "", null, null));
        for (int i = 0; i < questions.size(); i++) drafts.question(v, i + 1, section, questions.get(i), true, actor);
        publications.publish(v, questions.size() + 1, actor);
        return v;
    }
}
