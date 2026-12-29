package bo.edu.umss.mercado;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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

/** Prueba por barajado, cubo y letras X, Y, Z, W en pantalla. Opcional: {@code -De2e=true}. Base H2 en memoria y datos ficticios. */
@EnabledIfSystemProperty(named = "e2e", matches = "true")
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:relation-e2e;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=", "server.address=127.0.0.1",
    "server.servlet.session.cookie.secure=false", "app.setup.local-enabled=true",
    "logging.level.root=WARN", "logging.level.org.springframework=WARN"
})
@DirtiesContext
class RelationBrowserTest {
    private static final String[] AREAS = {"DATOS", "SOFTWARE", "REDES"}, PAY = {"BAJO", "MEDIO", "ALTO"};
    private static final String FREQUENCY = "echarts.getInstanceByDom(document.querySelector('#consultation-preview [data-tabulation-metric=frequency]'))";
    private static final String MEAN = "echarts.getInstanceByDom(document.querySelector('#consultation-preview [data-tabulation-metric=mean]'))";
    private static final String HEAT = "echarts.getInstanceByDom(document.querySelector('[data-layer-chart=heat]'))";
    @LocalServerPort int port;
    @Autowired DraftSurveyService drafts;
    @Autowired SurveyPublicationService publications;
    @Autowired SurveyResponseRepository responses;
    @Autowired SurveyValidator validator;
    @Autowired GenericPreparationService preparation;
    private final String password = UUID.randomUUID() + "Aa9!";
    private final List<String> errors = new ArrayList<>();

    @Test
    void onlyMarkedTestsAppearAndTheCubeLivesInRelationships() {
        String version = publish();
        // El sueldo depende del sector; el área y la ciudad se reparten por igual entre todos.
        for (int i = 0; i < 72; i++) {
            boolean state = i % 4 == 0;
            respond(version, AREAS[i % 3], PAY[state ? i / 12 % 2 : 1 + i / 12 % 2], state ? "PUBLICO" : "PRIVADO", i / 36 == 0 ? "CBBA" : "LPZ", (state ? 2 : 6) + i % 5);
        }
        try (Playwright playwright = Playwright.create(new Playwright.CreateOptions().setEnv(Map.of("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")));
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true))) {
            Page page = browser.newContext(new Browser.NewContextOptions().setViewportSize(1400, 900).setLocale("es-BO")).newPage();
            page.setDefaultTimeout(10_000);
            page.onPageError(errors::add);
            page.onConsoleMessage(message -> { if (message.type().equals("error")) errors.add(message.text()); });
            String base = "http://127.0.0.1:" + port;
            page.navigate(base + "/admin");
            page.locator("#username").fill("relacion-admin");
            page.locator("#password").fill(password);
            page.locator("#confirmation").fill(password);
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Crear cuenta")).click();
            page.locator("#username").fill("relacion-admin");
            page.locator("#password").fill(password);
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Ingresar al panel")).click();
            assertThat(page.locator("h1")).hasText("Mis encuestas");
            String results = base + "/admin/espacio/" + publications.get(version).slug() + "/resultados?version=" + publications.get(version).code();

            // Relacionamiento: el botón muestra u oculta la prueba sin cambiar el cruce.
            page.navigate(results);
            page.locator("[data-results-consultation=cross]").click();
            choose(page, "Sector");
            choose(page, "Remuneración");
            Locator tile = page.locator("#consultation-shuffle-tile"), block = page.locator("#consultation-shuffle");
            assertThat(tile).hasAttribute("aria-pressed", "true");
            assertThat(block).isVisible();
            assertThat(block).containsText("La relación no parece casualidad.");
            assertThat(block).containsText("entre los mismos 72 envíos, 10.000 veces");
            assertThat(block.locator("canvas")).isVisible();
            assertThat(page.locator(".axis-letters")).containsText("X = Sector (filas)");
            assertThat(page.locator("#consultation-order")).containsText("Y · Columnas · Remuneración");
            page.locator(".cross-independence-control").screenshot(new Locator.ScreenshotOptions().setPath(image("boton.png")));
            shot(page, "cruce.png");
            tile.click();
            assertThat(tile).hasAttribute("aria-pressed", "false");
            assertThat(block).isHidden();
            tile.click();
            assertThat(block.locator("canvas")).isVisible();

            // Lo que no está marcado no sale, y cada tabla aparece una sola vez.
            Locator preview = page.locator("#consultation-preview"), independence = page.locator("#consultation-independence-tile"), status = page.locator("#consultation-status");
            Locator chi = preview.locator(".relation-block").filter(new Locator.FilterOptions().setHasText("Ver cómo se calculó"));
            assertThat(preview.locator(".relation-block > h3")).hasText(new String[]{"χ²Chi-cuadrado", "⇄Barajado", "▦Tabla y gráficos"});
            assertThat(chi.locator("caption", new Locator.LocatorOptions().setHasText("Observadas (O)"))).isVisible();
            assertThat(chi.locator("caption", new Locator.LocatorOptions().setHasText("Esperadas (E)"))).isVisible();
            assertThat(chi).not().containsText("mezclas");
            Locator how = preview.locator(".chi-comparison > details");
            assertThat(how).not().hasAttribute("open", "");
            how.locator("summary").first().click();
            assertThat(how.locator("caption", new Locator.LocatorOptions().setHasText("aportes y residuos"))).isVisible();
            how.screenshot(new Locator.ScreenshotOptions().setPath(image("como-se-calculo.png")));
            assertThat(preview).not().containsText("Esperada:");
            independence.click();
            assertThat(status).hasText("Vista previa de la consulta.");
            assertThat(block).isVisible();
            assertThat(preview).not().containsText("esperada");
            assertThat(preview).not().containsText("hi-cuadrado");
            assertThat(page.locator("#consultation-independence-help")).isHidden();
            shot(page, "solo-barajado.png");
            tile.click();
            assertThat(block).isHidden();
            shot(page, "sin-pruebas.png");
            page.locator("#consultation-representation-tiles [data-representation=heat]").click();
            page.locator("#consultation-representation-tiles [data-representation=table]").click();
            assertThat(status).containsText("Marca una representación o una prueba");
            tile.click();
            assertThat(status).containsText("marca también Tabla o un gráfico");
            assertThat(block).isVisible();
            assertThat(preview.locator("table")).hasCount(0);
            assertThat(page.locator("#consultation-save")).isDisabled();
            for (String on : List.of("#consultation-representation-tiles [data-representation=table]", "#consultation-representation-tiles [data-representation=heat]", "#consultation-independence-tile")) page.locator(on).click();
            assertThat(status).hasText("Vista previa de la consulta.");
            assertThat(page.locator("#consultation-save")).isEnabled();

            // Tres preguntas: una sola tabla y un solo gráfico, y la barra cambia el valor de Z en todas las tarjetas a la vez.
            choose(page, "Remuneración", false);
            choose(page, "Sector", false);
            choose(page, "Área de interés");
            choose(page, "Remuneración");
            choose(page, "Sector");
            Locator relation = page.locator("#consultation-relation"), tables = relation.locator(".cube-table"), caption = relation.locator(".cube-table caption");
            Locator headings = relation.locator(".relation-block > h3"), bars = relation.locator(".layer-bar input[type=range]"), charts = relation.locator("[data-layer-chart]");
            Locator heat = page.locator("#consultation-representation-tiles [data-representation=heat]"), grouped = page.locator("#consultation-representation-tiles [data-representation=grouped]"),
                stacked = page.locator("#consultation-representation-tiles [data-representation=stacked]"), onlyTable = page.locator("#consultation-representation-tiles [data-representation=table]");
            assertThat(tables).hasCount(1);
            assertThat(headings).hasText(new String[]{"χ²Chi-cuadrado", "⇄Barajado: ¿X, Y y Z tienen relación?", "▦Gráficos"});
            assertThat(relation).containsText("Al menos dos de estas preguntas están relacionadas; no parece casualidad.");
            assertThat(relation).containsText("El resultado de arriba usa todos los valores de Z juntos; la tabla muestra uno a la vez.");
            assertThat(relation.locator(".chi-curve canvas")).hasCount(2);
            assertThat(relation.locator(".relation-block").first().locator(".cube-table")).hasCount(1);
            assertThat(status).containsText("todavía no se guarda");
            assertThat(page.locator("#consultation-save")).isDisabled();
            assertThat(caption).hasText("Z · Sector: Privado");
            assertThat(relation.locator(".layer-single")).hasCount(0);
            assertThat(relation.locator(".layer-nav p").first()).hasText("Z · Sector: Privado (1 de 2)");
            assertThat(charts).hasCount(1);
            assertThat(charts.locator("canvas")).isVisible();
            relation.screenshot(new Locator.ScreenshotOptions().setPath(image("z-privado.png")));
            int[] total = {total(tables, "span"), total(tables, "small")};
            Object scale = page.evaluate(HEAT + ".getOption().visualMap[0].max");
            assertEquals(9, scale);
            assertEquals(List.of(0, 9, 9), page.evaluate(HEAT + ".getOption().series[0].data.filter(d => d[1] === 0).map(d => d[2])"));
            relation.locator(".layer-bar").first().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Valor siguiente")).click();
            assertThat(caption).hasText("Z · Sector: Público");
            assertThat(bars).hasCount(2);
            for (int i = 0; i < 2; i++) assertThat(bars.nth(i)).hasValue("1");
            assertThat(bars.first()).hasAttribute("aria-valuetext", "Público");
            assertEquals(List.of(3, 3, 0), page.evaluate(HEAT + ".getOption().series[0].data.filter(d => d[1] === 0).map(d => d[2])"));
            assertEquals(scale, page.evaluate(HEAT + ".getOption().visualMap[0].max"), "La escala de color no cambia con Z");
            // Las observadas y las esperadas de todos los valores de Z suman los mismos 72 envíos.
            assertEquals(72, total[0] + total(tables, "span"));
            assertEquals(72, total[1] + total(tables, "small"));
            assertThat(relation.locator(".layer-bar").first().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Valor siguiente"))).hasAttribute("aria-disabled", "true");
            relation.locator(".layer-bar").first().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Valor siguiente")).dispatchEvent("click");
            assertThat(caption).hasText("Z · Sector: Público");
            relation.screenshot(new Locator.ScreenshotOptions().setPath(image("z-publico.png")));
            bars.nth(1).focus();
            page.keyboard().press("ArrowLeft");
            assertThat(caption).hasText("Z · Sector: Privado");
            assertThat(bars.first()).hasValue("0");

            // Las barras también funcionan con tres preguntas, y cambiar lo marcado conserva el valor de Z.
            bars.first().fill("1");
            assertThat(caption).hasText("Z · Sector: Público");
            grouped.click();
            stacked.click();
            assertThat(charts).hasCount(3);
            assertThat(caption).hasText("Z · Sector: Público");
            assertEquals(List.of(10, 20), page.evaluate("['grouped', 'stacked'].map(style => echarts.getInstanceByDom(document.querySelector('[data-layer-chart=' + style + ']')).getOption().yAxis[0].max)"));
            page.locator("#consultation-cross-options").screenshot(new Locator.ScreenshotOptions().setPath(image("opciones-cubo.png")));
            independence.click();
            assertThat(headings).hasText(new String[]{"⇄Barajado: ¿X, Y y Z tienen relación?", "▦Tabla y gráficos"});
            assertThat(tables).hasCount(1);
            assertThat(tables.locator("small")).hasCount(0);
            assertThat(relation.locator(".chi-curve canvas")).hasCount(1);
            assertThat(relation).not().containsText("esperadas");
            assertThat(caption).hasText("Z · Sector: Público");
            relation.screenshot(new Locator.ScreenshotOptions().setPath(image("z-sin-chi.png")));
            // La barra acompaña al bajar hasta el último gráfico.
            preview.evaluate("element => { const panel = element.closest('.custom-scroll'); panel.style.maxHeight = ''; panel.parentElement.scrollIntoView({behavior: 'instant'}); panel.scrollTop = panel.scrollHeight; }");
            page.screenshot(new Page.ScreenshotOptions().setPath(image("z-al-bajar.png")));
            assertTrue((boolean) preview.evaluate("element => { const panel = element.closest('.custom-scroll'), top = [...panel.querySelectorAll('.layer-nav')].at(-1).getBoundingClientRect().top - panel.getBoundingClientRect().top; return panel.scrollTop > 900 && top >= 0 && top < 20; }"), "La barra de Z debe seguir a la vista");
            for (Locator on : List.of(heat, grouped, stacked)) on.click();
            assertThat(charts).hasCount(0);
            assertThat(headings).hasText(new String[]{"⇄Barajado: ¿X, Y y Z tienen relación?", "▦Frecuencias observadas"});
            heat.click();
            independence.click();

            // Cuatro preguntas: Z sigue en la barra y W se cambia con botones, uno por cada cubo.
            choose(page, "Ciudad");
            Locator cubes = relation.locator(".layer-cubes").first().locator("button");
            assertThat(cubes).hasText(new String[]{"Cochabamba", "La Paz"});
            assertThat(tables).hasCount(1);
            assertThat(caption).hasText("Z · Sector: Privado · W · Ciudad: Cochabamba");
            assertThat(relation).containsText("sirve para mirar los datos, no para sacar conclusiones");
            int all = 0;
            for (int w = 0; w < 2; w++) for (int z = 0; z < 2; z++) {
                cubes.nth(w).click();
                bars.first().fill(String.valueOf(z));
                assertThat(caption).hasText("Z · Sector: " + List.of("Privado", "Público").get(z) + " · W · Ciudad: " + List.of("Cochabamba", "La Paz").get(w));
                assertThat(relation.locator(".layer-cubes").nth(1).locator("[aria-pressed=true]")).hasText(List.of("Cochabamba", "La Paz").get(w));
                all += total(tables, "span");
            }
            assertEquals(72, all);
            relation.screenshot(new Locator.ScreenshotOptions().setPath(image("w-la-paz.png")));

            // Con una cantidad: si cambia de un grupo a otro, sin chi-cuadrado ni cubo.
            choose(page, "Ciudad", false);
            choose(page, "Sector", false);
            choose(page, "Antigüedad de egreso");
            assertThat(relation).containsText("Barajado: ¿Z cambia según X e Y?");
            assertThat(relation).containsText("Promedio de cada grupo");
            assertThat(independence).isDisabled();
            assertThat(stacked).isDisabled();
            assertThat(relation.locator(".layer-nav")).hasCount(0);
            assertThat(page.locator(".axis-letters")).containsText("Z = Antigüedad de egreso (promedio)");
            grouped.click();
            assertThat(charts).hasCount(2);
            relation.screenshot(new Locator.ScreenshotOptions().setPath(image("cantidad.png")));
            choose(page, "Ciudad");
            assertThat(caption).hasText("Z · Ciudad: Cochabamba · Promedio (años)");
            assertThat(tables.locator("tfoot")).hasCount(0);
            assertThat(tables.locator("tbody td small").first()).hasText("2 envíos");
            bars.first().fill("1");
            assertThat(caption).hasText("Z · Ciudad: La Paz · Promedio (años)");
            relation.screenshot(new Locator.ScreenshotOptions().setPath(image("cantidad-tres.png")));
            choose(page, "Ciudad", false);

            // Una pregunta y una cantidad: el mapa de calor necesita otra pregunta.
            choose(page, "Remuneración", false);
            assertThat(heat).isDisabled();
            assertThat(charts).hasCount(1);
            relation.screenshot(new Locator.ScreenshotOptions().setPath(image("cantidad-una.png")));
            choose(page, "Remuneración");
            grouped.click();

            // Selección múltiple: el barajado sirve y chi-cuadrado explica por qué no se calcula.
            choose(page, "Antigüedad de egreso", false);
            choose(page, "Remuneración", false);
            choose(page, "Beneficios");
            assertThat(relation).containsText("No se calcula: hay selección múltiple");
            assertThat(relation).containsText("Barajado: ¿X e Y tienen relación?");
            assertThat(tables).hasCount(1);
            assertThat(charts).hasCount(1);
            relation.screenshot(new Locator.ScreenshotOptions().setPath(image("multiple.png")));
            choose(page, "Beneficios", false);
            choose(page, "Remuneración");

            // Teléfono.
            page.setViewportSize(390, 844);
            choose(page, "Sector");
            choose(page, "Ciudad");
            assertThat(tables).hasCount(1);
            assertThat(cubes).hasCount(2);
            assertTrue((boolean) page.evaluate("document.documentElement.scrollWidth <= document.documentElement.clientWidth"), "La página no debe desbordarse en un teléfono");
            shot(page, "telefono.png");
            page.setViewportSize(1400, 900);
            choose(page, "Ciudad", false);
            assertThat(cubes).hasCount(0);

            // Mapa: marca lo que no parece casualidad y lo dice también en la tabla.
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Mapa de asociaciones").setExact(true)).click();
            assertThat(page.locator("#consultation-map-status")).containsText("6 pares · 1 no parece casualidad según el barajado");
            assertThat(page.locator("#consultation-map .association-table").first()).containsText("p menor que 0,001 · no parece casualidad");
            page.locator("#consultation-map").screenshot(new Locator.ScreenshotOptions().setPath(image("mapa.png")));

            // Tabulaciones: solo tablas, gráficos y letras.
            page.navigate(results);
            page.locator("[data-results-consultation=tabulation]").click();
            choose(page, "Área de interés");
            choose(page, "Remuneración");
            choose(page, "Sector");
            assertThat(preview.locator("table").first()).containsText("X · Área de interés");
            assertThat(page.locator(".axis-letters")).containsText("Z = Sector (capas)");
            assertEquals("Color: Y · Remuneración", page.evaluate("echarts.getInstanceByDom(document.querySelector('#consultation-preview [data-tabulation-metric]')).getOption().title[0].text"));
            assertThat(relation).hasCount(0);
            assertThat(preview).not().containsText("Barajado");
            assertThat(preview).containsText("Origen de todos los envíos: NO_DECLARADO.");
            assertThat(preview).not().containsText("sperada");
            assertThat(page.locator("#consultation-save")).isEnabled();

            // También aquí se ve un solo valor de Z, y la barra cambia la tabla y los gráficos a la vez.
            Locator step = preview.locator(".layer-bar input[type=range]"), layerTable = preview.locator("caption", new Locator.LocatorOptions().setHasText("Frecuencia observada")),
                combinations = preview.locator("[data-tabulation-combinations] caption");
            assertThat(layerTable).hasText("Frecuencia observada · Z · Sector: Privado");
            assertThat(combinations).hasText("Tabulación cruzada: frecuencias y resumen por combinación · Z · Sector: Privado");
            assertThat(preview).containsText("Los porcentajes son sobre todos los envíos válidos, no solo sobre los que se ven.");
            int sum = frequencies(preview);
            assertEquals(10, page.evaluate(FREQUENCY + ".getOption().yAxis[0].max"));
            assertEquals(List.of("Ciencia de datos", "Ingeniería de software", "Redes"), page.evaluate(FREQUENCY + ".getOption().xAxis[0].data"));
            step.fill("1");
            assertThat(layerTable).hasText("Frecuencia observada · Z · Sector: Público");
            assertThat(combinations).containsText("Z · Sector: Público");
            assertEquals(72, sum + frequencies(preview));
            assertEquals(10, page.evaluate(FREQUENCY + ".getOption().yAxis[0].max"), "La escala no cambia con Z");
            assertEquals(List.of(3, 3, 3), page.evaluate(FREQUENCY + ".getOption().series[0].data"));
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Apiladas")).click();
            assertThat(layerTable).containsText("Público");
            assertEquals(20, page.evaluate("echarts.getInstanceByDom(document.querySelector('#consultation-preview [data-tabulation-metric=stacked]')).getOption().yAxis[0].max"));
            preview.getByLabel("Agrupar celdas repetidas").evaluate("input => { input.closest('details').open = true; input.click(); }");
            step.fill("0");
            assertThat(preview.locator("[data-tabulation-combinations] td[hidden]")).hasCount(0);
            preview.getByLabel("Agrupar celdas repetidas").click();
            assertTrue(preview.locator("[data-tabulation-combinations] td[hidden]").count() > 0, "Las opciones de vista se conservan al mover la barra");
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Agrupadas")).click();
            shot(page, "tabulacion.png");

            // Cuatro preguntas: W con botones; la opción sin envíos no se recorre y se nombra.
            choose(page, "Ciudad");
            Locator choices = preview.locator(".layer-cubes button");
            assertThat(choices).hasText(new String[]{"Cochabamba", "La Paz"});
            assertThat(preview).containsText("Sin mostrar, porque no tienen envíos: W: Santa Cruz.");
            int four = 0;
            for (int w = 0; w < 2; w++) for (int z = 0; z < 2; z++) {
                choices.nth(w).click();
                step.fill(String.valueOf(z));
                assertThat(layerTable).hasText("Frecuencia observada · Z · Sector: " + List.of("Privado", "Público").get(z) + " · W · Ciudad: " + List.of("Cochabamba", "La Paz").get(w));
                four += frequencies(preview);
            }
            assertEquals(72, four);
            shot(page, "tabulacion-w.png");

            // Con una cantidad, los promedios cambian con la barra.
            choose(page, "Ciudad", false);
            choose(page, "Antigüedad de egreso");
            assertThat(layerTable).containsText("Z · Sector: Privado");
            assertThat(preview.locator("[data-tabulation-combinations] th").last()).hasText("Promedio (años)");
            assertThat(preview.locator("[data-tabulation-metric=mean] canvas")).isVisible();
            Object means = page.evaluate(MEAN + ".getOption().series.map(s => s.data.map(d => d[1]))");
            Object axis = page.evaluate(MEAN + ".getOption().yAxis[0].max");
            step.fill("1");
            assertThat(layerTable).containsText("Z · Sector: Público");
            assertNotEquals(means, page.evaluate(MEAN + ".getOption().series.map(s => s.data.map(d => d[1]))"));
            assertEquals(axis, page.evaluate(MEAN + ".getOption().yAxis[0].max"));
            shot(page, "tabulacion-cantidad.png");
            page.setViewportSize(390, 844);
            choose(page, "Antigüedad de egreso", false);
            choose(page, "Ciudad");
            assertThat(choices).hasCount(2);
            assertTrue((boolean) page.evaluate("document.documentElement.scrollWidth <= document.documentElement.clientWidth"), "Tabulaciones no debe desbordarse en un teléfono");
            shot(page, "tabulacion-telefono.png");

            // Todos dieron la misma respuesta en una pregunta: no hay barra que mover y se explica por qué.
            String same = publish();
            for (int i = 0; i < 24; i++) respond(same, AREAS[i % 3], PAY[i / 3 % 3], i < 12 ? "PUBLICO" : "PRIVADO", "CBBA", i % 5);
            String lone = base + "/admin/espacio/" + publications.get(same).slug() + "/resultados?version=" + publications.get(same).code(), advice = " tiene un solo valor: los 24 envíos que contestaron ";
            Locator notes = preview.locator(".layer-single"), bar = preview.locator(".layer-bar"), values = preview.locator(".layer-nav").first().locator(".layer-cubes button");
            page.setViewportSize(1400, 900);
            page.navigate(lone);
            page.locator("[data-results-consultation=cross]").click();
            for (String question : List.of("Área de interés", "Remuneración", "Ciudad", "Sector")) choose(page, question);
            assertThat(notes).hasText(new String[]{"Aquí Z" + advice + "las cuatro preguntas respondieron lo mismo. Pon otra pregunta en Z para recorrerla.",
                "Aquí Z" + advice + "las cuatro preguntas respondieron lo mismo. Pon otra pregunta en Z para recorrerla."});
            assertThat(bar.first()).isHidden();
            assertThat(relation).containsText("Sin mostrar, porque ninguno de los envíos que contestaron las cuatro preguntas las eligió: Z: La Paz, Santa Cruz.");
            assertThat(caption).hasText("Z · Ciudad: Cochabamba · W · Sector: Privado");
            values.nth(1).click();
            assertThat(caption).hasText("Z · Ciudad: Cochabamba · W · Sector: Público");
            shot(page, "z-un-valor.png");
            // Con otra pregunta en Z la barra vuelve, y el aviso pasa a W.
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Bajar Ciudad").setExact(true)).click();
            assertThat(notes.first()).hasText("Aquí W" + advice + "las cuatro preguntas respondieron lo mismo. Pon otra pregunta en W para recorrerla.");
            assertThat(bar.first()).isVisible();
            assertThat(caption).hasText("Z · Sector: Privado · W · Ciudad: Cochabamba");
            bars.first().fill("1");
            assertThat(caption).hasText("Z · Sector: Público · W · Ciudad: Cochabamba");
            choose(page, "Sector", false);
            assertThat(notes.first()).hasText("Aquí Z" + advice + "las tres preguntas respondieron lo mismo. Pon otra pregunta en Z para recorrerla.");
            choose(page, "Antigüedad de egreso");
            assertThat(notes).hasText("Aquí Z" + advice + "las cuatro preguntas respondieron lo mismo. Pon otra pregunta en Z para recorrerla.");
            page.navigate(lone);
            page.locator("[data-results-consultation=tabulation]").click();
            for (String question : List.of("Área de interés", "Remuneración", "Ciudad", "Sector")) choose(page, question);
            assertThat(notes).hasText("Aquí Z" + advice + "las cuatro preguntas respondieron lo mismo. Pon otra pregunta en Z para recorrerla.");
            assertThat(bar).isHidden();
            values.nth(1).click();
            assertThat(layerTable).hasText("Frecuencia observada · Z · Ciudad: Cochabamba · W · Sector: Público");
            assertThat(preview).containsText("Sin mostrar, porque no tienen envíos: Z: La Paz, Santa Cruz.");
            shot(page, "tabulacion-un-valor.png");
            choose(page, "Sector", false);
            choose(page, "Antigüedad de egreso");
            assertThat(notes).hasText("Aquí Z" + advice + "X, Y y Z respondieron lo mismo. Pon otra pregunta en Z para recorrerla.");
        }
        assertEquals(List.of(), errors, "Errores de JavaScript o de consola");
    }

    private static int frequencies(Locator preview) {
        return ((Number) preview.evaluate("element => [...element.querySelectorAll('table')].filter(table => table.caption.textContent.startsWith('Frecuencia observada')).flatMap(table => [...table.querySelectorAll('tbody tr')]).flatMap(row => [...row.cells].slice(1, -1)).reduce((n, cell) => n + Number(cell.textContent), 0)")).intValue();
    }

    private static int total(Locator tables, String part) {
        return Math.round(Float.parseFloat(tables.locator("tfoot td:last-child " + part).textContent().replace(',', '.')));
    }

    private static Path image(String name) { return Path.of("target/relacion-navegador", name); }

    private static void choose(Page page, String label) { choose(page, label, true); }

    private static void choose(Page page, String label, boolean selected) {
        page.locator("#consultation-questions .cross-candidate").filter(new Locator.FilterOptions().setHasText(label)).locator("input[type=checkbox]").first().setChecked(selected);
    }

    private static void shot(Page page, String name) {
        page.locator("#consultation-preview").evaluate("element => element.closest('.custom-scroll').style.maxHeight = 'none'");
        page.locator("#consultation-preview").screenshot(new Locator.ScreenshotOptions().setPath(image(name)));
    }

    private void respond(String version, String area, String pay, String sector, String city, int years) {
        var values = new LinkedMultiValueMap<String, String>();
        values.set("consent", "SI");
        values.set("area", area);
        values.set("sueldo", pay);
        values.set("sector", sector);
        values.set("ciudad", city);
        values.set("antiguedad", String.valueOf(years));
        values.put("beneficios", years % 2 == 0 ? List.of("SEGURO", "BONO") : List.of("SEGURO"));
        responses.savePublished(version, UUID.randomUUID().toString(), validator.validate(publications.get(version).content().definition(), values));
    }

    private String publish() {
        String actor = "relacion-admin";
        String v = drafts.create("Relación en navegador", "Datos ficticios", actor);
        drafts.section(v, 0, null, "Datos", actor);
        String section = drafts.get(v).sections().getFirst().id();
        var questions = List.of(
            category("area", "Área de interés", "DATOS", "Ciencia de datos", "SOFTWARE", "Ingeniería de software", "REDES", "Redes"),
            category("sueldo", "Remuneración", "BAJO", "Hasta Bs. 5.000", "MEDIO", "Bs. 5.001 a 10.000", "ALTO", "Más de Bs. 10.000"),
            category("sector", "Sector", "PRIVADO", "Privado", "PUBLICO", "Público"),
            category("ciudad", "Ciudad", "CBBA", "Cochabamba", "LPZ", "La Paz", "SCZ", "Santa Cruz"),
            new Question("beneficios", "Datos", "Beneficios", "checkbox", true, List.of(new Question.Option("SEGURO", "Seguro"), new Question.Option("BONO", "Bono")), null, null, 1, 2, "", null, null),
            new Question("antiguedad", "Datos", "Antigüedad de egreso", "number", true, List.of(), null, null, 0, 1, "", 0, 60));
        for (int i = 0; i < questions.size(); i++) drafts.question(v, i + 1, section, questions.get(i), true, actor);
        publications.publish(v, questions.size() + 1, actor);
        preparation.configure(v, 0, Stream.concat(Stream.of("area", "sueldo", "sector", "ciudad", "beneficios").map(id -> new GenericPreparationService.Field(id, "NOMINAL", "")),
            Stream.of(new GenericPreparationService.Field("antiguedad", "MAGNITUD_ENTERA", "años"))).toList(), actor);
        return v;
    }

    private static Question category(String id, String label, String... pairs) {
        return new Question(id, "Datos", label, "radio", true, Stream.iterate(0, i -> i < pairs.length, i -> i + 2).map(i -> new Question.Option(pairs[i], pairs[i + 1])).toList(),
            null, null, 0, 1, "", null, null);
    }
}
