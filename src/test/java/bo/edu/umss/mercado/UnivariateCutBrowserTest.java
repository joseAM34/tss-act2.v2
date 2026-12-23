package bo.edu.umss.mercado;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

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
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.util.LinkedMultiValueMap;

/** Cortes de una sola pregunta tal como los envía la página. Opcional: {@code -De2e=true}. Base H2 en memoria. */
@EnabledIfSystemProperty(named = "e2e", matches = "true")
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:univariate-cut-e2e;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=", "server.address=127.0.0.1",
    "server.servlet.session.cookie.secure=false", "app.setup.local-enabled=true",
    "logging.level.root=WARN", "logging.level.org.springframework=WARN"
})
@DirtiesContext
class UnivariateCutBrowserTest {
    @LocalServerPort int port;
    @Autowired DraftSurveyService drafts;
    @Autowired SurveyPublicationService publications;
    @Autowired SurveyResponseRepository responses;
    @Autowired SurveyValidator validator;
    @Autowired GenericPreparationService preparation;
    private final String password = UUID.randomUUID() + "Aa9!";
    private final List<String> errors = new ArrayList<>();

    @Test
    void cutFiltersTheAnswersAndSurvivesTheReturnToResults() {
        String version = publish();
        respond(version, "SI", 20, "Primera opinión");
        respond(version, "SI", 30, "Segunda opinión");
        respond(version, "NO", 40, "Tercera opinión");
        String base = "http://127.0.0.1:" + port;
        String results = "/admin/espacio/" + publications.get(version).slug() + "/resultados?version=" + publications.get(version).code() + "&origen=SIN_SINTETICOS";
        try (Playwright playwright = Playwright.create(new Playwright.CreateOptions().setEnv(Map.of("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")));
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true))) {
            Page page = browser.newContext(new Browser.NewContextOptions().setViewportSize(1280, 900).setLocale("es-BO")).newPage();
            page.setDefaultTimeout(20_000);
            page.onPageError(errors::add);
            page.onConsoleMessage(message -> { if (message.type().equals("error")) errors.add(message.text()); });
            page.navigate(base + "/admin");
            page.locator("#username").fill("cortes-admin");
            page.locator("#password").fill(password);
            page.locator("#confirmation").fill(password);
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Crear cuenta")).click();
            page.locator("#username").fill("cortes-admin");
            page.locator("#password").fill(password);
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Ingresar al panel")).click();
            assertThat(page.locator("h1")).hasText("Mis encuestas");

            page.navigate(base + results);
            Locator works = question(page, "¿Trabaja?"), comment = question(page, "Comentario"), age = question(page, "Edad");
            quickCut(works, "No");
            assertThat(works).containsText("Corte aplicado a esta pregunta.");
            assertThat(works).containsText("Fuera del corte: 1");
            quickCut(comment, "Segunda opinión");
            assertThat(comment).containsText("Corte aplicado a esta pregunta.");
            age.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Realizar cortes")).click();
            Locator dialog = page.locator("#univariate-cut-dialog");
            dialog.locator("[data-cut-mode]").selectOption("ranges");
            dialog.locator("[data-cut-minimum]").fill("30");
            dialog.locator("[data-cut-maximum]").fill("40");
            dialog.locator("[data-cut-add-range]").click();
            dialog.locator("[data-cut-apply]").click();
            assertThat(age).containsText("Corte aplicado a esta pregunta.");

            answers(works);
            assertThat(page.locator("main")).containsText("Corte aplicado: Sí. Se muestran 2 de 3 envíos");
            assertThat(page.locator("tbody tr")).hasCount(2);
            page.screenshot(new Page.ScreenshotOptions().setPath(Path.of("target/cortes-navegador/respuestas.png")).setFullPage(true));
            page.locator(".back-link").click();
            assertThat(page).hasURL(base + results + "#question=trabaja");
            for (Locator section : List.of(works, comment, age)) assertThat(section).containsText("Corte aplicado a esta pregunta.");

            answers(age);
            assertThat(page.locator("tbody tr")).hasCount(2);
            page.locator(".back-link").click();
            answers(comment);
            assertThat(page.locator("tbody tr")).hasCount(1);
            page.locator(".back-link").click();
            assertThat(works).containsText("Corte aplicado a esta pregunta.");

            respond(version, "SI", 50, "Cuarta opinión");
            page.locator("[data-results-refresh]").click();
            assertThat(page.locator("[data-results-status]")).containsText("Se quitaron los cortes por respuestas originales");
            assertThat(works).containsText("Corte aplicado a esta pregunta.");
            assertThat(comment).not().containsText("Corte aplicado a esta pregunta.");
            answers(works);
            assertThat(page.locator("tbody tr")).hasCount(3);
        }
        assertEquals(List.of(), errors, "Errores de JavaScript o de consola");
    }

    private static Locator question(Page page, String label) {
        return page.locator("[data-result-question]").filter(new Locator.FilterOptions().setHas(page.locator("h3", new Page.LocatorOptions().setHasText(label))));
    }

    private static void quickCut(Locator question, String option) {
        question.locator("details.report-quick-cut > summary").click();
        question.locator(".quick-cut-choices button", new Locator.LocatorOptions().setHasText(Pattern.compile("^" + option + "$"))).click();
    }

    private static void answers(Locator question) {
        question.locator("[data-question-answers]").click();
    }

    private void respond(String version, String works, int age, String comment) {
        var values = new LinkedMultiValueMap<String, String>();
        values.set("consent", "SI");
        values.set("trabaja", works);
        values.set("edad", Integer.toString(age));
        values.set("comentario", comment);
        responses.savePublished(version, UUID.randomUUID().toString(), validator.validate(publications.get(version).content().definition(), values));
    }

    private String publish() {
        String actor = "cortes-admin";
        String v = drafts.create("Cortes en navegador", "Datos ficticios", actor);
        drafts.section(v, 0, null, "Datos", actor);
        String section = drafts.get(v).sections().getFirst().id();
        var yesNo = List.of(new Question.Option("SI", "Sí"), new Question.Option("NO", "No"));
        var questions = List.of(
            new Question("trabaja", "Datos", "¿Trabaja?", "radio", true, yesNo, null, null, 0, 1, "", null, null),
            new Question("edad", "Datos", "Edad", "number", true, List.of(), null, null, 0, 1, "", 18, 60),
            new Question("comentario", "Datos", "Comentario", "textarea", false, List.of(), null, null, 0, 1, "", null, null));
        for (int i = 0; i < questions.size(); i++) drafts.question(v, i + 1, section, questions.get(i), true, actor);
        publications.publish(v, questions.size() + 1, actor);
        preparation.configure(v, 0, List.of(new GenericPreparationService.Field("trabaja", "NOMINAL", ""),
            new GenericPreparationService.Field("edad", "MAGNITUD_ENTERA", "años"),
            new GenericPreparationService.Field("comentario", "EXCLUIR", "")), actor);
        return v;
    }
}
