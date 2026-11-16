package bo.edu.umss.mercado;

import com.microsoft.playwright.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "e2e", matches = "true")
class BrowserSmokeTest {

    @Test
    void paginaPublicaYPanelProtegido() throws Exception {
        Path capturas = Path.of("target", "playwright");
        Files.createDirectories(capturas);

        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(
                 new BrowserType.LaunchOptions().setHeadless(false))) {

            BrowserContext context = browser.newContext();
            Page page = context.newPage();

            try {
                // La página pública debe responder correctamente.
                var response = page.navigate("http://127.0.0.1:8081/");
                assertTrue(response != null && response.ok());
                assertThat(page.locator("main")).isVisible();

                page.screenshot(new Page.ScreenshotOptions()
                    .setPath(capturas.resolve("pagina-publica.png"))
                    .setFullPage(true));

                // Un visitante sin sesión debe ir al login.
                page.navigate("http://127.0.0.1:8081/admin");

                assertThat(page).hasURL(
                    Pattern.compile(".*/login(?:\\?.*)?$"));

                assertThat(page.locator("#login-title"))
                    .hasText("Iniciar sesión");

                page.screenshot(new Page.ScreenshotOptions()
                    .setPath(capturas.resolve("acceso-protegido.png"))
                    .setFullPage(true));
            } catch (Exception | AssertionError error) {
                page.screenshot(new Page.ScreenshotOptions()
                    .setPath(capturas.resolve("fallo.png"))
                    .setFullPage(true));
                throw error;
            } finally {
                context.close();
            }
        }
    }
}