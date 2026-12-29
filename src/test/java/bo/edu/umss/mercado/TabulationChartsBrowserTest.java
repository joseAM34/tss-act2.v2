package bo.edu.umss.mercado;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bo.edu.umss.mercado.response.SurveyResponseRepository;
import bo.edu.umss.mercado.survey.DraftSurveyService;
import bo.edu.umss.mercado.survey.Question;
import bo.edu.umss.mercado.survey.SurveyPublicationService;
import bo.edu.umss.mercado.survey.SurveyValidator;
import bo.edu.umss.mercado.wrangling.GenericPreparationService;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.AriaRole;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.util.LinkedMultiValueMap;

/** Puntos por envío y barras apiladas de Tabulaciones. Opcional: {@code -De2e=true}. Base H2 en memoria y datos ficticios. */
@EnabledIfSystemProperty(named = "e2e", matches = "true")
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:tabulation-charts-e2e;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=", "server.address=127.0.0.1",
    "server.servlet.session.cookie.secure=false", "app.setup.local-enabled=true",
    "logging.level.root=WARN", "logging.level.org.springframework=WARN"
})
@DirtiesContext
class TabulationChartsBrowserTest {
    /** Los diez titulados de ejemplo de la guía de análisis exploratorio multivariable. */
    private static final String[][] SAMPLE = {{"DATOS", "BECA", "3"}, {"CIBER", "PROPIOS", "5"}, {"SOFTWARE", "EMPRESA", "1"},
        {"DATOS", "BECA", "7"}, {"REDES", "CREDITO", "2"}, {"CIBER", "PROPIOS", "4"}, {"SOFTWARE", "EMPRESA", "6"},
        {"DATOS", "BECA", "3"}, {"SOFTWARE", "CREDITO", "5"}, {"REDES", "PROPIOS", "2"}};
    private static final String POINTS = "#consultation-preview [data-tabulation-metric=points]";
    private static final String BARS = "#consultation-preview .general-chart:is([data-tabulation-metric=frequency],[data-tabulation-metric=stacked])";
    @LocalServerPort int port;
    @Autowired DraftSurveyService drafts;
    @Autowired SurveyPublicationService publications;
    @Autowired SurveyResponseRepository responses;
    @Autowired SurveyValidator validator;
    @Autowired GenericPreparationService preparation;
    private final String password = UUID.randomUUID() + "Aa9!";
    private final List<String> errors = new ArrayList<>();

    @Test
    void tabulationDrawsOnePointPerSubmissionAndTogglesStackedBars() {
        String version = publish();
        for (String[] row : SAMPLE) respond(version, row);
        String base = "http://127.0.0.1:" + port;
        try (Playwright playwright = Playwright.create(new Playwright.CreateOptions().setEnv(Map.of("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")));
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true))) {
            Page page = browser.newContext(new Browser.NewContextOptions().setViewportSize(1400, 900).setLocale("es-BO")).newPage();
            page.setDefaultTimeout(10_000);
            page.onPageError(errors::add);
            page.onConsoleMessage(message -> { if (message.type().equals("error")) errors.add(message.text()); });
            page.navigate(base + "/admin");
            page.locator("#username").fill("tabla-admin");
            page.locator("#password").fill(password);
            page.locator("#confirmation").fill(password);
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Crear cuenta")).click();
            page.locator("#username").fill("tabla-admin");
            page.locator("#password").fill(password);
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Ingresar al panel")).click();
            assertThat(page.locator("h1")).hasText("Mis encuestas");

            page.navigate(base + "/admin/espacio/" + publications.get(version).slug() + "/resultados?version=" + publications.get(version).code());
            page.locator("[data-results-consultation=tabulation]").click();
            choose(page, "Área de interés");
            choose(page, "Fuente de financiamiento");
            assertThat(page.locator(BARS)).hasCount(1);
            assertThat(page.locator(POINTS)).hasCount(0);
            choose(page, "Antigüedad de egreso");
            assertThat(page.locator(POINTS)).isVisible();
            assertThat(page.locator("#consultation-preview")).containsText("Base: 10 envíos con todos los datos.");
            assertThat(page.locator("#consultation-preview")).containsText("3.8000 años");
            assertEquals(10, ((Number) page.evaluate("s => echarts.getInstanceByDom(document.querySelector(s)).getOption().series.slice(0, -1).reduce((n, serie) => n + serie.data.length, 0)", POINTS)).intValue());
            assertEquals("DATOS 4.33 · CIBER 4.50 · SOFTWARE 4.00 · REDES 2.00", page.evaluate("s => echarts.getInstanceByDom(document.querySelector(s)).getOption().series.at(-1).data.map(p => ['DATOS','CIBER','SOFTWARE','REDES'][p.category] + ' ' + p.value[1].toFixed(2)).join(' · ')", POINTS));

            Locator grouped = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Agrupadas")), stacked = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Apiladas"));
            assertThat(grouped).hasAttribute("aria-pressed", "true");
            assertEquals(false, stackedBars(page));
            stacked.click();
            assertThat(stacked).hasAttribute("aria-pressed", "true");
            assertThat(grouped).hasAttribute("aria-pressed", "false");
            assertEquals(true, stackedBars(page));
            shot(page, "completa.png");
            page.locator("#consultation-preview-button").click();
            assertThat(page.locator("#consultation-status")).hasText("Vista previa de la consulta.");
            assertThat(stacked).hasAttribute("aria-pressed", "true");
            assertEquals(true, stackedBars(page));
            page.setViewportSize(390, 844);
            assertTrue((boolean) page.evaluate("document.documentElement.scrollWidth <= document.documentElement.clientWidth"), "La página no debe desbordarse en un teléfono");
            page.locator("#consultation-preview-button").click();
            assertThat(page.locator("#consultation-status")).hasText("Vista previa de la consulta.");
            shot(page, "telefono.png");
        }
        assertEquals(List.of(), errors, "Errores de JavaScript o de consola");
    }

    private static Object stackedBars(Page page) {
        return page.evaluate("s => echarts.getInstanceByDom(document.querySelector(s)).getOption().series.every(serie => serie.stack === 'envios')", BARS);
    }

    private static void choose(Page page, String label) {
        page.locator("#consultation-questions .cross-candidate").filter(new Locator.FilterOptions().setHasText(label)).locator("input[type=checkbox]").first().check();
    }

    private static void shot(Page page, String name) {
        page.locator("#consultation-preview").evaluate("element => element.closest('.custom-scroll').style.maxHeight = 'none'");
        page.locator("#consultation-preview").screenshot(new Locator.ScreenshotOptions().setPath(Path.of("target/tabulacion-navegador", name)));
    }

    private void respond(String version, String[] row) {
        var values = new LinkedMultiValueMap<String, String>();
        values.set("consent", "SI");
        values.set("area", row[0]);
        values.set("financiamiento", row[1]);
        values.set("antiguedad", row[2]);
        responses.savePublished(version, UUID.randomUUID().toString(), validator.validate(publications.get(version).content().definition(), values));
    }

    private String publish() {
        String actor = "tabla-admin";
        String v = drafts.create("Tres variables en navegador", "Datos ficticios", actor);
        drafts.section(v, 0, null, "Datos", actor);
        String section = drafts.get(v).sections().getFirst().id();
        var questions = List.of(
            new Question("area", "Datos", "Área de interés", "radio", true, options("DATOS", "Ciencia de datos", "CIBER", "Ciberseguridad", "SOFTWARE", "Ingeniería de software", "REDES", "Redes"), null, null, 0, 1, "", null, null),
            new Question("financiamiento", "Datos", "Fuente de financiamiento", "radio", true, options("BECA", "Becas estatales", "PROPIOS", "Recursos propios", "EMPRESA", "Financiamiento de la empresa", "CREDITO", "Crédito educativo"), null, null, 0, 1, "", null, null),
            new Question("antiguedad", "Datos", "Antigüedad de egreso", "number", true, List.of(), null, null, 0, 1, "", 0, 60));
        for (int i = 0; i < questions.size(); i++) drafts.question(v, i + 1, section, questions.get(i), true, actor);
        publications.publish(v, questions.size() + 1, actor);
        preparation.configure(v, 0, List.of(new GenericPreparationService.Field("area", "NOMINAL", ""),
            new GenericPreparationService.Field("financiamiento", "NOMINAL", ""),
            new GenericPreparationService.Field("antiguedad", "MAGNITUD_ENTERA", "años")), actor);
        return v;
    }

    private static List<Question.Option> options(String... pairs) {
        return Stream.iterate(0, i -> i < pairs.length, i -> i + 2).map(i -> new Question.Option(pairs[i], pairs[i + 1])).toList();
    }
}
