package bo.edu.umss.mercado;

import bo.edu.umss.mercado.data.CanonicalJson;
import bo.edu.umss.mercado.data.CaptureStore;
import bo.edu.umss.mercado.reporting.ReportExport;
import com.microsoft.playwright.*;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.SelectOption;
import com.microsoft.playwright.options.WaitUntilState;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

/** Recorridos reales HTTP/UI. No usa la instancia abierta ni la base de campo. */
@EnabledIfSystemProperty(named = "manual.e2e", matches = "true")
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:user-manual-e2e;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=", "server.address=127.0.0.1",
    "server.servlet.session.cookie.secure=false", "app.setup.local-enabled=true",
    "debug=false", "logging.level.root=WARN", "logging.level.org.springframework=WARN"
})
@DirtiesContext
class UserManualE2ETest {
    @LocalServerPort int port;
    @org.springframework.beans.factory.annotation.Autowired CaptureStore captureStore;
    @org.springframework.beans.factory.annotation.Autowired jakarta.servlet.ServletContext servletContext;
    private final boolean fieldFiles = Boolean.getBoolean("manual.field");
    private final boolean showIdentifying = Boolean.getBoolean("manual.showIdentifying");
    private final Path output = Path.of(System.getProperty("manual.output", Boolean.getBoolean("manual.field")
        ? "data/private/manual-con-archivos" : "target/manual-usuario"));
    private final List<Map<String, String>> steps = new ArrayList<>();
    private final List<String> javascriptErrors = new ArrayList<>();
    private final List<String> serverErrors = new ArrayList<>();
    private final List<String> checks = new ArrayList<>();
    private final String password = UUID.randomUUID() + "Aa9!";
    private String base, draft, version, publicPath, slug, reportPath;
    private Page page;
    private BrowserContext admin, participant;

    @Test
    void completeJourneysProduceAnIllustratedManual() throws Exception {
        if (fieldFiles) {
            assertTrue(output.toAbsolutePath().normalize().startsWith(Path.of("data/private").toAbsolutePath().normalize()),
                "Las capturas y salidas de archivos privados deben permanecer en data/private.");
            sourceFile("manual.employersFile"); sourceFile("manual.graduatesFile");
        }
        Files.createDirectories(output.resolve("capturas"));
        Files.createDirectories(output.resolve("descargas"));
        Files.createDirectories(output.resolve("ejemplos"));
        base = "http://127.0.0.1:" + port;
        try (Playwright playwright = Playwright.create(new Playwright.CreateOptions()
                 .setEnv(Map.of("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")));
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
                 .setHeadless(!Boolean.getBoolean("manual.headed")))) {
            admin = browser.newContext(new Browser.NewContextOptions().setViewportSize(1440, 1000).setLocale("es-BO"));
            participant = browser.newContext(new Browser.NewContextOptions().setViewportSize(1440, 1000).setLocale("es-BO"));
            admin.tracing().start(new Tracing.StartOptions().setScreenshots(true).setSnapshots(true).setSources(true));
            page = observed(admin.newPage());
            try {
                accessAndSetup();
                if (fieldFiles) {
                    suppliedFileJourneys();
                } else {
                    createAndPublish();
                    if (Boolean.getBoolean("manual.qaBounds")) {
                        numericBoundaries();
                    } else {
                        publicParticipation();
                        imports();
                        resultsAndReports();
                        versionAndManagement();
                        officialQuestionnaires();
                    }
                }
                logout();
                assertTrue(javascriptErrors.isEmpty(), "Errores JavaScript: " + javascriptErrors);
                assertTrue(serverErrors.isEmpty(), "Errores HTTP 5xx: " + serverErrors);
                checks.add("Sin excepciones JavaScript ni respuestas HTTP 5xx en las páginas observadas.");
                writeManual(browser);
                Files.deleteIfExists(output.resolve("fallo.png"));
                writeEvidence("CORRECTO", "");
            } catch (Exception | AssertionError error) {
                try { page.screenshot(new Page.ScreenshotOptions().setPath(output.resolve("fallo.png")).setFullPage(true)); }
                catch (RuntimeException screenshotError) { error.addSuppressed(screenshotError); }
                writeEvidence("FALLO", error.toString());
                throw error;
            } finally {
                admin.tracing().stop(new Tracing.StopOptions().setPath(output.resolve("traza.zip")));
                participant.close();
                admin.close();
            }
        }
    }

    private Page observed(Page current) {
        current.setDefaultTimeout(20_000);
        current.onPageError(javascriptErrors::add);
        current.onResponse(response -> {
            if (response.status() >= 500 && response.url().startsWith(base))
                serverErrors.add(response.status() + " " + response.url().replace(base, ""));
        });
        return current;
    }

    private void accessAndSetup() throws Exception {
        go("/");
        shot("Inicio público", "Abre la página principal. Los participantes acceden a las encuestas sin cuenta administrativa.");
        go("/admin");
        assertThat(page).hasURL(Pattern.compile(".*/configuracion-inicial$"));
        shot("Configuración inicial", "Desde la máquina local, crea la primera cuenta: usuario, contraseña de al menos doce caracteres y confirmación. Esta pantalla solo está habilitada en el arranque local de configuración.");
        page.locator("#username").fill("manual-admin");
        page.locator("#password").fill(password);
        page.locator("#confirmation").fill(password);
        button("Crear cuenta").click();
        assertThat(page.locator("#login-title")).hasText("Iniciar sesión");
        shot("Iniciar sesión", "Introduce las credenciales de la cuenta creada. La cuenta pertenece a la base de datos utilizada al configurarla.");
        page.locator("#username").fill("manual-admin");
        page.locator("#password").fill("clave-incorrecta");
        button("Ingresar al panel").click();
        assertThat(page.locator("[role=alert]")).containsText("no son correctos");
        shot("Credenciales incorrectas", "Si aparece este aviso, revisa usuario y contraseña. El intento fallido no concede acceso al panel.");
        login();
        shot("Mis encuestas", "Desde Mis encuestas abre una encuesta existente o utiliza Crear encuesta. Cada tarjeta muestra versiones y envíos, no personas o empresas únicas.");
        checks.add("Configuración local de administrador, rechazo de clave incorrecta e inicio de sesión real mediante formulario con CSRF.");
    }

    private void login() {
        page.locator("#username").fill("manual-admin");
        page.locator("#password").fill(password);
        button("Ingresar al panel").click();
        assertThat(page.locator("h1")).hasText("Mis encuestas");
    }

    private void createAndPublish() throws Exception {
        page.locator("#title").fill("Encuesta de demostración del manual");
        page.locator("#description").fill("Ejemplo ficticio para practicar. No contiene resultados del estudio UMSS.");
        shot("Crear una encuesta", "En Mis encuestas pulsa Crear encuesta, escribe un nombre y una descripción y elige Crear y abrir borrador. El borrador aún no recibe respuestas.", "#crear-encuesta");
        button("Crear y abrir borrador").click();
        draft = page.url().substring(base.length());
        page.locator("#new-section").fill("Experiencia y formación");
        button("Añadir sección").click();
        addQuestion("¿Trabaja actualmente?", "radio", "SI | Sí\nNO | No", true, false);
        addQuestion("Área de interés", "radio", "DESARROLLO | Desarrollo\nREDES | Redes\nNO_SABE | No sabe", true, false);
        addQuestion("Meses de experiencia", "number", "", false, false);
        addQuestion("Herramientas utilizadas", "checkbox", "JAVA | Java\nSQL | SQL\nPYTHON | Python", false, true);
        addQuestion("Comentario sobre su formación", "textarea", "", false, false);
        addQuestion("Duración de formación", "text", "", false, false);
        shot("Borrador con preguntas", "Añade una sección y luego preguntas. El editor permite configurar tipo, opciones, obligatoriedad, límites y condiciones; guardar el borrador conserva las versiones publicadas.");
        link("Vista previa").first().click();
        assertThat(page.locator("[data-question-id]")).hasCount(6);
        shot("Vista previa del cuestionario", "Revisa enunciados, opciones y saltos antes de publicar. Comprobar prueba valida el formulario sin guardar una participación.");
        go(draft);
        publish();
        shot("Versión publicada", "Publicar crea una estructura fija. Su enlace de versión conserva el instrumento contestado; el enlace principal utiliza la versión que actives.");
        checks.add("Creación UI de encuesta, sección y seis preguntas; condición de selección múltiple; vista previa y publicación.");
    }

    private void addQuestion(String label, String type, String options, boolean required, boolean conditional) throws Exception {
        link("Añadir pregunta").click();
        page.locator("#label").fill(label);
        page.locator("#type").selectOption(type);
        if (required) page.locator("[name=required]").check();
        if (!options.isEmpty()) {
            for (String option : options.split("\\n")) {
                button("+ Añadir respuesta", true).click();
                page.locator(".question-option-row input").last().fill(option.substring(option.indexOf('|') + 1).strip());
            }
        }
        if (type.equals("number")) { page.locator("#min").fill("0"); page.locator("#max").fill("600"); }
        if (type.equals("checkbox")) page.locator("#max-selections").fill("2");
        if (conditional) {
            page.locator("form details summary").filter(new Locator.FilterOptions().setHasText("Condición de aparición")).click();
            String control = page.locator("#depends-on option").nth(1).getAttribute("value");
            page.locator("#depends-on").selectOption(control);
            page.locator("#depends-value").fill("OPCION_1");
        }
        if (label.equals("¿Trabaja actualmente?"))
            shot("Configurar una pregunta", "Escribe el enunciado, selecciona sección y tipo, marca si es obligatoria y añade cada respuesta en su casilla. Guarda la pregunta para incorporarla al borrador. Los códigos internos se conservan para relacionar las respuestas.");
        button("Guardar pregunta").click();
        assertThat(page.locator("h1")).hasText("Encuesta de demostración del manual");
    }

    private void publish() {
        link("Revisar publicación").click();
        button("Publicar esta versión").click();
        version = page.url().substring(page.url().lastIndexOf('/') + 1);
        publicPath = page.locator("a[href^='/encuestas/'][href*='/versiones/']").first().getAttribute("href");
        assertNotNull(publicPath);
        slug = publicPath.split("/")[2];
        Locator activate = button("Usar esta versión en el enlace principal");
        if (activate.count() > 0) activate.click();
    }

    private void publicParticipation() throws Exception {
        Page management = page;
        page = observed(participant.newPage());
        go("/admin");
        assertThat(page.locator("#login-title")).hasText("Iniciar sesión");
        shot("Panel protegido", "Un visitante sin sesión encuentra el inicio de sesión al intentar entrar al panel. Las respuestas y exportaciones requieren autorización.");
        go(publicPath);
        question("¿Trabaja actualmente?").locator("input").nth(1).check();
        assertThat(question("Herramientas utilizadas")).isHidden();
        question("¿Trabaja actualmente?").locator("input").first().check();
        assertThat(question("Herramientas utilizadas")).isVisible();
        question("Área de interés").locator("input").first().check();
        question("Meses de experiencia").locator("input").fill("24");
        question("Herramientas utilizadas").locator("input").nth(0).check();
        question("Herramientas utilizadas").locator("input").nth(1).check();
        question("Comentario sobre su formación").locator("textarea").fill("Más práctica con proyectos");
        question("Duración de formación").locator("input").fill("18 meses");
        page.locator("[name=consent]").check();
        shot("Completar una participación", "Selecciona respuestas, completa los campos que correspondan y revisa la aceptación antes de enviar. Las herramientas solo aparecen cuando se declara trabajo actual; en este ejemplo se admiten hasta dos.");
        // Se desactiva solo validación HTML en este caso negativo para comprobar el servidor.
        question("Área de interés").locator("input:checked").evaluate("el => el.checked = false");
        page.locator("form[data-survey-form]").evaluate("el => el.noValidate = true");
        Response invalid = page.waitForResponse(r -> r.url().equals(base + publicPath) && r.request().method().equals("POST"),
            () -> button("Enviar mis respuestas").click());
        assertEquals(422, invalid.status());
        assertThat(page.locator("[data-error-summary]")).isVisible();
        shot("Corregir una respuesta obligatoria", "El servidor rechaza una respuesta obligatoria ausente, indica los campos a revisar y mantiene el resto de respuestas. Corrige el formulario y vuelve a enviarlo.");
        question("Área de interés").locator("input").first().check();
        button("Enviar mis respuestas").click();
        assertThat(page).hasURL(base + "/gracias");
        assertThat(page.locator(".message-card")).containsText("Referencia de tu envío");
        shot("Comprobante del envío", "La pantalla de agradecimiento confirma el guardado y muestra una referencia. Conserva esa referencia; ver esta pantalla sin comprobante no acredita un nuevo envío.");
        page = management;
        go("/admin/espacio/" + slug + "/respuestas");
        assertThat(page.locator("main")).containsText("Ver envío");
        shot("Consulta administrativa de envíos", "Desde Resultados abre Ver envíos para consultar las participaciones individuales. El acceso a detalles y contactos permanece restringido a administración.");
        checks.add("Participante anónimo, panel restringido, condición NO/SI, validación servidor 422 y comprobante público de guardado.");
    }

    private void numericBoundaries() throws Exception {
        Page management = page;
        try (Page respondent = observed(participant.newPage())) {
            page = respondent;
            long saved = 0;
            for (int value : List.of(-1, 0, 600, 601)) {
                boolean valid = value >= 0 && value <= 600;
                go(publicPath);
                question("¿Trabaja actualmente?").locator("input").first().check();
                question("Área de interés").locator("input").first().check();
                var months = question("Meses de experiencia").locator("input");
                assertThat(months).hasAttribute("min", "0");
                assertThat(months).hasAttribute("max", "600");
                months.fill(Integer.toString(value));
                assertEquals(valid, months.evaluate("el => el.checkValidity()"));
                page.locator("[name=consent]").check();
                if (!valid) page.locator("form[data-survey-form]").evaluate("el => el.noValidate = true");
                var response = page.waitForResponse(r -> r.url().equals(base + publicPath) && r.request().method().equals("POST"),
                    () -> button("Enviar mis respuestas").click());
                if (valid) {
                    assertTrue(response.status() >= 300 && response.status() < 400);
                    assertThat(page).hasURL(base + "/gracias");
                    assertThat(page.locator(".message-card")).containsText("Referencia de tu envío");
                    saved++;
                    shot("QA de límites · Aceptado " + value, "El límite inclusivo produjo un comprobante de envío.");
                } else {
                    assertEquals(422, response.status());
                    assertThat(page.locator("[data-error-summary]")).isVisible();
                    String message = value < 0 ? "Ingrese un número entero sin espacios." : "Ingrese un valor entre 0 y 600.";
                    assertThat(question("Meses de experiencia")).containsText(message);
                    String questionId = question("Meses de experiencia").getAttribute("data-question-id");
                    shot("QA de límites · Rechazado " + value, "El servidor devolvió HTTP 422: " + message,
                        "[data-question-id='" + questionId + "']");
                }
                assertEquals(saved, captureStore.inputs().size());
            }
            var captures = captureStore.inputs();
            var numericQuestion = captures.getFirst().definition().questions().stream()
                .filter(q -> "Meses de experiencia".equals(q.label())).findFirst().orElseThrow();
            assertEquals(Set.of("0", "600"), captures.stream().map(input -> input.answers().get(numericQuestion.id()).getFirst())
                .collect(java.util.stream.Collectors.toSet()));
            checks.add("QA de límites: -1 y 601 rechazados con HTTP 422; 0 y 600 aceptados; únicamente se persistieron los dos límites válidos.");
        } finally {
            page = management;
        }
    }

    private void imports() throws Exception {
        String[][] rows = {
            {"¿Trabaja actualmente?", "Área de interés", "Meses de experiencia", "Herramientas utilizadas", "Comentario sobre su formación", "Duración de formación", "consentimiento"},
            {"Sí", "Redes", "12", "SQL", "Más práctica con redes", "6 meses", "SI"},
            {"No", "No sabe", "0", "", "Más práctica con proyectos", "2 años", "SI"},
            {"Sí", "Desarrollo", "36", "Java|Python", "Más práctica con proyectos", "1 año", "SI"}
        };
        var table = Arrays.stream(rows).map(r -> Arrays.stream(r).map(v -> (Object) v).toList()).toList();
        Path csv = output.resolve("ejemplos/respuestas-demostracion.csv");
        Files.write(csv, ReportExport.csv(table));
        upload(csv);
        shot("Revisar correspondencias CSV", "Carga el archivo en la versión correcta. Revisa las columnas propuestas, la columna y valor de consentimiento, las opciones y la compatibilidad. Cargar todavía no incorpora respuestas.");
        page.setViewportSize(390, 844);
        assertConfirmationLabelsDoNotOverlap();
        shot("Revisión de importación desde un teléfono", "Las casillas de compatibilidad y consentimiento deben poder leerse y marcarse por separado también en una pantalla estrecha.", ".import-form > h2:last-of-type");
        page.setViewportSize(1440, 1000);
        assertConfirmationLabelsDoNotOverlap();
        reviewMapping(false);
        assertThat(page.locator("h1")).hasText("Lista para importar");
        shot("Confirmar el lote completo", "Comprueba el número de filas y los valores antes de pulsar Confirmar importación completa. Si hay errores, el lote queda pendiente y no se incorporan filas parciales.");
        String previewPath = path();
        button("Confirmar importación completa").click();
        assertThat(page.locator("main")).containsText("3 envíos incorporados");
        shot("Importación completada", "El lote confirmado conserva el original y la revisión utilizada. Abre Ver respuestas o Ir a resultados para consultar los envíos incorporados.");
        go(previewPath);
        button("Confirmar importación completa").click();
        assertThat(page.locator("main")).containsText("3 envíos incorporados");
        checks.add("CSV de tres filas: correspondencia por encabezados, revisión explícita, confirmación y reintento del mismo lote.");

        var historical = new ArrayList<List<Object>>();
        historical.add(new ArrayList<>(table.getFirst().subList(0, 6)));
        historical.add(new ArrayList<>(List.of("No", "Redes", "6", "", "Más práctica con redes", "6 meses")));
        Path xlsx = output.resolve("ejemplos/historico-demostracion.xlsx");
        Files.write(xlsx, workbookWithNotes(historical));
        upload(xlsx);
        assertThat(page.locator("h1")).hasText("Elige la hoja con respuestas");
        shot("Elegir hoja de Excel", "Selecciona la hoja que contiene los encabezados y las respuestas. El libro original se conserva; cada hoja se revisa por separado.");
        page.locator("#sheet").selectOption(new SelectOption().setIndex(1));
        button("Abrir columnas de esta hoja").click();
        page.locator("#sourceMode").selectOption("HISTORICA");
        page.locator("[name=historicalReviewed]").check();
        page.locator("#historicalEvidence").fill("Ejemplo ficticio del manual; no es evidencia de trabajo de campo.");
        shot("Recepción histórica", "Para una fuente histórica sin aceptación individual registrada, elige ese modo y registra tu revisión administrativa. Se conserva la ausencia de registro; no se inventa consentimiento ni se clasifica automáticamente el origen.");
        reviewMapping(true);
        assertThat(page.locator("h1")).hasText("Lista para importar");
        button("Confirmar importación completa").click();
        assertThat(page.locator("main")).containsText("1 envíos incorporados");
        checks.add("Excel con selección de hoja y recepción histórica de una fila sin inventar consentimiento.");

        Path invalid = output.resolve("ejemplos/categoria-desconocida.csv");
        var bad = List.of(table.getFirst(), Arrays.<Object>asList("Sí", "Categoría nueva de ejemplo", "8", "Java", "Dato ficticio", "8 meses", "SI"));
        Files.write(invalid, ReportExport.csv(bad));
        upload(invalid);
        reviewMapping(false);
        assertThat(page.locator("h1")).hasText("Hay datos que revisar");
        assertThat(page.locator("main")).containsText("Categoría nueva de ejemplo");
        assertEquals(0, button("Confirmar importación completa").count());
        shot("Resolver discrepancias de importación", "Una categoría desconocida bloquea la confirmación. Revisa columna y lectura. Si es una categoría válida de la fuente, incorpórala en un borrador sucesor, publica y reutiliza el original en esa versión. No cambies una publicación existente ni elimines la fila para ocultar el problema.");
        checks.add("Categoría desconocida: discrepancia visible y confirmación bloqueada sin importación parcial.");
    }

    private void upload(Path file) {
        go("/admin/importaciones?versionId=" + version);
        page.locator("#versionId").selectOption(version);
        page.locator("#file").setInputFiles(file);
        button("Cargar para revisión").click();
    }

    private byte[] workbookWithNotes(List<List<Object>> rows) throws Exception {
        var entries = new LinkedHashMap<String, byte[]>();
        try (var zip = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(ReportExport.xlsx(rows)))) {
            for (java.util.zip.ZipEntry entry; (entry = zip.getNextEntry()) != null;)
                entries.put(entry.getName(), zip.readAllBytes());
        }
        for (String name : List.of("[Content_Types].xml", "xl/workbook.xml", "xl/_rels/workbook.xml.rels")) {
            String xml = new String(entries.get(name), StandardCharsets.UTF_8);
            xml = switch (name) {
                case "[Content_Types].xml" -> xml.replace("</Types>", "<Override PartName=\"/xl/worksheets/sheet2.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/></Types>");
                case "xl/workbook.xml" -> xml.replace("</sheets>", "<sheet name=\"Notas\" sheetId=\"2\" r:id=\"rId3\"/></sheets>");
                default -> xml.replace("</Relationships>", "<Relationship Id=\"rId3\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet2.xml\"/></Relationships>");
            };
            entries.put(name, xml.getBytes(StandardCharsets.UTF_8));
        }
        entries.put("xl/worksheets/sheet2.xml", ("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData><row r=\"1\"><c r=\"A1\" t=\"inlineStr\"><is><t>Ejemplo ficticio. Importar la hoja Resultados.</t></is></c></row></sheetData></worksheet>").getBytes(StandardCharsets.UTF_8));
        var bytes = new java.io.ByteArrayOutputStream();
        try (var zip = new java.util.zip.ZipOutputStream(bytes)) {
            for (var entry : entries.entrySet()) {
                zip.putNextEntry(new java.util.zip.ZipEntry(entry.getKey()));
                zip.write(entry.getValue()); zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private void reviewMapping(boolean historical) {
        page.locator("[name=compatible]").check();
        if (!historical) page.locator("[name=consentReviewed]").check();
        button("Validar y continuar").click();
    }

    private void resultsAndReports() throws Exception {
        go("/admin/espacio/" + slug + "/resultados");
        waitResults();
        assertThat(page.locator("[data-results-content]")).containsText("5 envíos incluidos");
        shot("Resultados del total actual", "Revisa el número de envíos, la versión y las bases de cada pregunta. Sin verificar identifica origen pendiente de revisión. Cambiar un gráfico conserva los datos cargados; Actualizar todos incorpora novedades.");
        button("Actualizar todos").click();
        waitResults();
        assertThat(page.locator("[data-results-content]")).containsText("5 envíos incluidos");
        dictionaries();
        go("/admin/espacio/" + slug + "/resultados");
        waitResults();
        link("Generar corte").click();
        waitResults();
        shot("Configurar un corte", "Elige fechas de recepción inclusivas en hora de Bolivia y las versiones a incluir. Aplica la selección y revisa los resultados antes de guardar. Las versiones incompatibles conservan sus estratos.");
        page.locator("[name=name]").fill("Corte de demostración");
        button("Guardar corte", true).click();
        page.waitForURL(Pattern.compile(".*/resultados/cortes/(?!nuevo$)[^/]+$"),
            new Page.WaitForURLOptions().setWaitUntil(WaitUntilState.LOAD));
        waitResults();
        shot("Corte guardado", "El corte guardado conserva la selección y las fuentes. Guardar como nuevo corte crea otra captura; no modifica el corte histórico ni las respuestas originales.");
        page.locator("[data-results-report] button").click();
        assertThat(page.locator("#custom-generate")).isEnabled();
        if (page.locator("#analysis-assumptions[open]").count() > 0)
            page.locator("#analysis-assumptions-continue").click();
        shot("Personalizar el reporte", "Revisa las fuentes congeladas y el título. Personalizar permite elegir preguntas, tablas, gráficos, comparaciones y comentarios. Los supuestos de independencia son supuestos del ejercicio, no una verificación de campo.");
        page.locator("#reportTitle").fill("Reporte de demostración — datos ficticios");
        page.locator("#save-presentation-template").check();
        page.locator("#presentation-template-name").fill("Plantilla del manual");
        link("Personalizar", true).click();
        link("Preguntas y gráficos").click();
        shot("Preguntas y representaciones del reporte", "Selecciona las preguntas que deseas incluir y abre su nombre para revisar su presentación. Una tabla equivalente permite leer las cifras del gráfico y sus denominadores.");
        var originals = Boolean.getBoolean("manual.qaGrouping") ? captureStore.inputs() : List.of();
        advancedReport();
        page.navigate(page.url().replaceFirst("#.*$", "") + "#reporte");
        assertThat(page.locator("#custom-generate")).isEnabled();
        page.locator("#custom-generate").click();
        assertThat(page.locator("section.report-export-controls")).isVisible();
        reportPath = path();
        assertThat(page.locator("main")).containsText("Reporte de demostración");
        assertThat(page.locator("[data-report-print]")).isEnabled();
        shot("Reporte guardado y exportaciones", "El reporte conserva su corte aunque lleguen nuevos envíos. Exportar este reporte permite Word, Excel, CSV y JSON. Para PDF utiliza Guardar como PDF / imprimir; cada gráfico compatible ofrece PNG y SVG.");
        for (String extension : List.of("csv", "xlsx", "docx", "json")) {
            Locator downloadLink = page.locator(".report-export-controls a[href$='." + extension + "']");
            Download download = page.waitForDownload(downloadLink::click);
            Path destination = output.resolve("descargas/reporte-demostracion." + extension);
            download.saveAs(destination);
            if(extension.equals("xlsx"))assertNativeWorkbook(destination);
            assertTrue(Files.size(destination) > 30);
            if (Set.of("xlsx", "docx").contains(extension)) {
                try (var zip = new java.util.zip.ZipFile(destination.toFile())) { assertTrue(zip.size() > 0); }
            }
        }
        for (String format : List.of("PNG", "SVG")) {
            Locator image = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(Pattern.compile("^Descargar " + format + ":"))).first();
            assertThat(image).isVisible();
            Download download = page.waitForDownload(image::click);
            Path destination = output.resolve("descargas/grafico-demostracion." + format.toLowerCase(Locale.ROOT));
            download.saveAs(destination);
            assertTrue(Files.size(destination) > 100);
        }
        try (Page exportedSvg = admin.newPage()) {
            exportedSvg.setContent(Files.readString(output.resolve("descargas/grafico-demostracion.svg")));
            var heading = exportedSvg.locator("text").filter(new Locator.FilterOptions().setHasText(Pattern.compile("^¿Trabaja actualmente.*Columnas verticales$"))).boundingBox();
            var axis = exportedSvg.locator("text").filter(new Locator.FilterOptions().setHasText(Pattern.compile("^Envíos$"))).boundingBox();
            assertNotNull(heading); assertNotNull(axis);
            assertTrue(heading.y + heading.height < axis.y, "El título exportado no debe superponerse al nombre del eje");
        }
        page.bringToFront();
        var reportData = CanonicalJson.read(Files.readString(output.resolve("descargas/reporte-demostracion.json")), Map.class);
        var content = (Map<?, ?>) reportData.get("content");
        var analysis = (Map<?, ?>) content.get("analysis");
        assertEquals(5, ((Number) ((Map<?, ?>) analysis.get("result")).get("submission_count")).intValue());
        assertFalse(((List<?>) content.get("crosses")).isEmpty());
        if (Boolean.getBoolean("manual.qaGrouping")) {
            assertEquals(5, originals.size());
            assertEquals(originals, captureStore.inputs());
            if (Boolean.getBoolean("manual.qaSession")) {
                var savedCrosses = (List<?>) content.get("crosses");
                assertEquals(2, savedCrosses.size());
                assertEquals(1, savedCrosses.stream().filter(cross ->
                    ((Map<?, ?>) ((Map<?, ?>) cross).get("spec")).containsKey("rowAxis")).count());
                checks.add("QA de sesión: aviso, preguntas y título conservados, recuperación con la misma cuenta y un solo cruce guardado tras el reintento manual.");
            }
            checks.add("CP-F07: cinco respuestas originales intactas tras guardar y exportar el cruce agrupado.");
        }
        assertFalse(((List<?>) content.get("advanced_charts")).isEmpty());
        page.pdf(new Page.PdfOptions().setPath(output.resolve("descargas/reporte-demostracion.pdf")).setFormat("A4").setPrintBackground(true));
        Page visitor = observed(participant.newPage());
        visitor.navigate(base + reportPath);
        assertThat(visitor.locator("#login-title")).hasText("Iniciar sesión");
        visitor.navigate(base + reportPath + "/resultados.xlsx");
        assertThat(visitor.locator("#login-title")).hasText("Iniciar sesión");
        visitor.close();
        go("/admin/reportes");
        assertThat(page.locator("main")).containsText("Plantilla del manual");
        shot("Biblioteca de reportes y plantillas", "Las plantillas reutilizan la presentación; los reportes guardados conservan sus fuentes. Al aplicar una plantilla a otra fuente revisa preguntas, comparaciones y alcance.");
        checks.add("Total exacto de cinco envíos tras reintento CSV y lote inválido; actualización, corte congelado, personalización y plantilla guardada.");
        checks.add("Descargas reales CSV/Excel/Word/JSON/PNG/SVG, contenedores ZIP válidos, JSON con cinco envíos, cruce y tabulación; PDF mediante Chromium y acceso anónimo denegado al reporte y Excel.");
    }

    private void versionAndManagement() throws Exception {
        String originalPublic = publicPath;
        go("/admin/encuestas/versiones/" + version);
        button("Crear o abrir nueva versión en borrador").click();
        shot("Nueva versión sin alterar la anterior", "Para cambiar una encuesta publicada crea una nueva versión en borrador. Revisa los cambios y publica; las respuestas anteriores mantienen su instrumento y versión.");
        publish();
        assertNotEquals(originalPublic, publicPath);
        go("/admin/espacio/" + slug + "/gestion");
        shot("Archivar y respaldar", "Archivar conserva respuestas, importaciones y reportes, y cierra la recepción. Para eliminar una encuesta con datos primero descarga y comprueba el respaldo ZIP; luego confirma la eliminación definitiva.");
        button("Archivar encuesta", true).click();
        go("/admin/espacio/" + slug + "/gestion");
        assertThat(button("Restaurar encuesta", true)).isVisible();
        shot("Restaurar una encuesta archivada", "Restaurar devuelve la encuesta al listado, pero no reabre automáticamente las versiones cerradas. Para recibir nuevas respuestas prepara y publica una nueva versión.");
        button("Restaurar encuesta", true).click();
        Page closed = observed(participant.newPage());
        assertEquals(410, closed.navigate(base + originalPublic).status());
        closed.close();
        checks.add("Nueva publicación y activación; archivado y restauración conservan la versión anterior cerrada (HTTP 410).");
        // Se elimina exclusivamente esta encuesta ficticia después de verificar sus productos.
        go("/admin/espacio/" + slug + "/gestion");
        Download backup = page.waitForDownload(() -> button("1. Descargar respaldo ZIP", true).click());
        Path backupFile = output.resolve("descargas/respaldo-demostracion.zip");
        backup.saveAs(backupFile);
        try (var zip = new java.util.zip.ZipFile(backupFile.toFile())) { assertTrue(zip.size() > 0); }
        assertThat(page.locator("[data-delete-with-backup]")).isVisible();
        page.locator("[data-delete-with-backup] [name=confirm]").check();
        shot("Confirmación de eliminación con respaldo", "Comprueba que el ZIP se guardó completo antes de confirmar. Esta acción elimina definitivamente la encuesta y sus datos indicados. El respaldo permite recuperación técnica, no restauración automática por el importador.");
        button("2. Eliminar definitivamente", true).click();
        go("/admin/espacio");
        assertEquals(0, page.locator(".workspace-card").filter(new Locator.FilterOptions().setHasText("Encuesta de demostración del manual")).count());
        checks.add("Respaldo ZIP descargado y eliminación real mediante confirmación UI únicamente de la encuesta ficticia aislada.");
    }

    private void dictionaries() throws Exception {
        String frame = page.locator("[data-results-report] [name=frameId]").inputValue();
        Locator comments = page.locator("[data-result-question]").filter(new Locator.FilterOptions().setHasText("Comentario sobre su formación"));
        String commentId = comments.getAttribute("data-result-question");
        go("/admin/espacio/" + slug + "/resultados/sugerencias?frameId=" + frame + "&questionId=" + commentId);
        privateDictionary();
        page.locator("[name=incoming]").fill("practica=práctica|proyectos|redes");
        page.locator("[data-import]").click();
        assertThat(page.locator("[data-import-summary]")).containsText("Informe de incorporación");
        page.locator("[data-preview]").click();
        assertThat(page.locator("[data-preview-results]")).containsText("practica");
        page.locator("[data-reviewed]").check();
        page.locator("[data-save-dictionary]").click();
        assertThat(page.locator("[data-manager-status]")).containsText("Diccionario guardado");
        shot("Diccionario de términos por pregunta", "Elige alcance privado o global, escribe o carga equivalencias y previsualiza las menciones sobre las respuestas. Confirma la revisión y guarda. Los originales permanecen intactos; una revisión privada sustituye al global solo en esa pregunta.");
        go("/admin/espacio/" + slug + "/resultados");
        waitResults();
        String numericId = page.locator("[data-result-question]").filter(new Locator.FilterOptions().setHasText("Duración de formación")).getAttribute("data-result-question");
        frame = page.locator("[data-results-report] [name=frameId]").inputValue();
        go("/admin/espacio/" + slug + "/resultados/sugerencias?frameId=" + frame + "&questionId=" + numericId);
        privateDictionary();
        page.locator("#dictionary-tab-numeric").click();
        page.locator("[data-conversion-context]").fill("Mes");
        page.locator("[data-conversion-proportions]").fill("Años");
        page.locator("[data-conversion-proposal]").fill("6=6 meses\n12=1 año\n18=18 meses\n24=2 años");
        page.locator("[data-conversion-import]").click();
        assertThat(page.locator("[data-conversion-preview]")).containsText("18 meses");
        page.locator("[data-conversion-reviewed]").check();
        page.locator("[data-conversion-save]").click();
        assertThat(page.locator("[data-conversion-status]")).containsText(Pattern.compile("[Gg]uardad"));
        shot("Cantidades extraídas de respuestas de texto", "Selecciona Datos cuantificables y una referencia principal. Carga equivalencias completas, revisa cada conversión y guarda. Las cantidades derivadas se expresan en la referencia declarada; los valores ambiguos siguen pendientes. Términos y cantidades son modos excluyentes por pregunta.");
        checks.add("Diccionario privado de términos y equivalencias numéricas: revisión, previsualización y guardado real desde la interfaz.");
    }

    private void advancedReport() throws Exception {
        String editor = page.url().replaceFirst("#.*$", "");
        page.navigate(editor + "#cruce-nuevo");
        Locator candidates = page.locator("#cross-candidates input:not(:disabled)");
        assertThat(candidates.nth(1)).isVisible();
        String first = candidates.nth(0).getAttribute("data-candidate");
        String second = candidates.nth(1).getAttribute("data-candidate");
        page.locator("#cross-candidates [data-candidate='" + first + "']").check();
        page.locator("#cross-candidates [data-candidate='" + second + "']").check();
        assertThat(page.locator("#add-report-cross")).isEnabled();
        shot("Comparación de dos preguntas", "Elige dos preguntas compatibles para filas y columnas. Revisa la tabla, sus bases y el diagnóstico. Si se asume independencia para el ejercicio, el informe lo identifica; frecuencias esperadas pequeñas requieren cautela y no convierten el resultado en confirmatorio.");
        page.locator("#add-report-cross").click();
        assertThat(page.locator("#custom-crosses")).containsText("Trabaja");
        if (Boolean.getBoolean("manual.qaGrouping")) groupedTrainingCross(editor);
        page.navigate(editor + "#tabulaciones");
        page.locator("#tabulation-new").click();
        assertThat(page.locator("#tabulation-options input").nth(1)).isVisible(
            new com.microsoft.playwright.assertions.LocatorAssertions.IsVisibleOptions().setTimeout(20_000));
        page.locator("#tabulation-options input").nth(0).check();
        page.locator("#tabulation-options input").nth(1).check();
        page.locator("#tabulation-title").fill("Trabajo e interés — ejemplo");
        assertThat(page.locator("#tabulation-add")).isEnabled();
        page.locator("#tabulation-add").click();
        assertThat(page.locator("#tabulation-list")).containsText("Trabajo e interés");
        shot("Tabulación cruzada", "Selecciona de dos a cuatro variables en total; se admite como máximo una magnitud numérica. El orden fija ejes y capas. Revisa la vista previa y añade la tabulación al borrador. El servidor vuelve a calcularla al registrar el reporte.");
        checks.add("Comparación bivariada y tabulación cruzada añadidas al borrador y registradas al generar el reporte.");
    }

    private void groupedTrainingCross(String editor) throws Exception {
        page.navigate(editor + "#cruce-nuevo");
        var selected = page.locator("#cross-candidates input:checked").all().stream()
            .map(input -> input.getAttribute("data-candidate")).toList();
        for (String id : selected) {
            page.locator("#cross-candidates [data-candidate='" + id + "']").uncheck();
        }
        var duration = page.locator("#cross-candidates .cross-candidate").filter(
            new Locator.FilterOptions().setHasText("Duración de formación"));
        duration.locator("[data-cut-question-id]").click();
        var dialog = page.locator("#cross-cut-dialog");
        dialog.locator("[data-cut-source]").selectOption("numeric");
        assertThat(dialog.locator("[data-cut-minimum]")).hasValue("6");
        assertThat(dialog.locator("[data-cut-maximum]")).hasValue("24");
        for (var range : List.of(List.of("6", "12"), List.of("13", "24"))) {
            dialog.locator("[data-cut-minimum]").fill(range.getFirst());
            dialog.locator("[data-cut-maximum]").fill(range.getLast());
            dialog.locator("[data-cut-add-range]").click();
        }
        shot("CP-F07 · Configuración de intervalos", "Rangos inclusivos de 6 a 12 y 13 a 24 meses.",
            "#cross-cut-dialog");
        dialog.locator("[data-cut-apply]").click();
        duration.locator("input[data-candidate]").check();
        var employment = page.locator("#cross-candidates .cross-candidate").filter(
            new Locator.FilterOptions().setHasText("¿Trabaja actualmente?"));
        var preview = page.waitForResponse(r -> r.url().endsWith("/cruces/vista-previa"),
            () -> employment.locator("input[data-candidate]").check());
        assertEquals(200, preview.status());
        var payload = CanonicalJson.read(preview.text(), Map.class);
        var result = (Map<?, ?>) ((Map<?, ?>) payload.get("cross")).get("result");
        var table = (Map<?, ?>) result.get("table");
        assertEquals(List.of(List.of(2, 1), List.of(1, 1)), table.get("observed"));
        assertEquals(List.of(3, 2), table.get("row_totals"));
        assertEquals(List.of(3, 2), table.get("column_totals"));
        assertEquals(5, table.get("n"));
        page.locator("#new-cross-title").fill("Duración agrupada × trabajo actual");
        assertThat(page.locator("#add-report-cross")).isEnabled();
        shot("CP-F07 · Cruce agrupado", "Se verificaron las cuatro celdas, los márgenes y los cinco pares.",
            "#new-cross-preview");
        if (Boolean.getBoolean("manual.qaSession")) recoverEditorSession();
        page.locator("#add-report-cross").click();
        assertThat(page).hasURL(Pattern.compile(".*#cruces$"));
        assertThat(page.locator("#custom-crosses")).containsText("Duración agrupada × trabajo actual");
    }

    private void recoverEditorSession() throws Exception {
        var editor = page;
        var title = editor.locator("#new-cross-title").inputValue();
        var checked = editor.locator("#cross-candidates input:checked");
        var questions = checked.all().stream().map(input -> input.getAttribute("data-candidate")).toList();
        boolean idle = Boolean.getBoolean("manual.qaIdle");
        try (Page loginTab = observed(admin.newPage())) {
            if (idle) {
                assertEquals(1, servletContext.getSessionTimeout());
                editor.bringToFront();
                long[] lastRequest = {System.nanoTime()};
                java.util.function.Consumer<Request> track = request -> {
                    if (request.url().startsWith(base + "/")) lastRequest[0] = System.nanoTime();
                };
                editor.onRequest(track);
                try {
                    editor.waitForCondition(() -> System.nanoTime() - lastRequest[0] >= java.time.Duration.ofSeconds(65).toNanos(),
                        new Page.WaitForConditionOptions().setTimeout(100_000));
                } finally {
                    editor.offRequest(track);
                }
            } else {
                loginTab.navigate(base + "/admin");
                loginTab.locator("form[action='/logout'] button").click();
                loginTab.navigate(base + "/admin");
                assertThat(loginTab.locator("#login-title")).hasText("Iniciar sesión");
            }

            editor.bringToFront();
            editor.locator("#add-report-cross").click();
            assertThat(editor.locator("#report-session-message")).containsText("Tu trabajo sigue abierto");
            assertThat(editor.locator("#new-cross-title")).hasValue(title);
            assertEquals(questions, checked.all().stream().map(input -> input.getAttribute("data-candidate")).toList());
            shot("QA de sesión · Aviso y borrador", "El servidor rechazó el guardado tras invalidar la sesión. El título y ambas preguntas siguen en el editor.", "#report-session-notice");

            if (idle) {
                editor.locator("#report-session-notice").screenshot(new Locator.ScreenshotOptions()
                    .setPath(output.resolve("capturas/aviso-inactividad.png")));
                loginTab.navigate(base + "/admin");
                assertThat(loginTab.locator("#login-title")).hasText("Iniciar sesión");
                checks.add("QA por inactividad: temporizador real de 1 minuto, 65 segundos sin solicitudes y redirección al inicio de sesión.");
            }
            loginTab.bringToFront();
            try {
                page = loginTab;
                login();
            } finally {
                page = editor;
            }
            editor.bringToFront();
            editor.locator("#report-session-reconnect").click();
            assertThat(editor.locator("#report-session-message")).containsText("Sesión verificada");
            assertThat(editor.locator("#new-cross-title")).hasValue(title);
            assertEquals(questions, checked.all().stream().map(input -> input.getAttribute("data-candidate")).toList());
            assertThat(editor.locator("#add-report-cross")).isEnabled();
            shot("QA de sesión · Recuperación", "La misma cuenta recuperó la sesión sin recargar el borrador.", "#report-session-notice");
            if (idle) editor.locator("#report-session-notice").screenshot(new Locator.ScreenshotOptions()
                .setPath(output.resolve("capturas/recuperacion-inactividad.png")));
        }
    }

    private void privateDictionary() {
        page.waitForResponse(r -> r.url().endsWith("/sugerencias/scope"),
            () -> page.locator("[data-dictionary-scope]").selectOption("PRIVATE"));
        assertThat(page.locator("[data-dictionary-scope-status]")).containsText("Diccionario privado");
    }

    private void assertConfirmationLabelsDoNotOverlap() {
        var compatibility = page.locator("label").filter(new Locator.FilterOptions().setHas(page.locator("[name=compatible]"))).boundingBox();
        var consent = page.locator("label").filter(new Locator.FilterOptions().setHas(page.locator("[name=consentReviewed]"))).boundingBox();
        assertNotNull(compatibility); assertNotNull(consent);
        assertTrue(compatibility.y + compatibility.height <= consent.y,
            "Las confirmaciones de importación no deben superponerse");
    }

    private void officialQuestionnaires() throws Exception {
        go("/admin/encuestas/predefinidas");
        shot("Establecer las dos plantillas", "Establecer encuestas predefinidas crea borradores editables de titulados y empleadores, sin cargar respuestas. Revisa sus notas de fuente, preguntas y opciones antes de publicar.");
        button("Establecer encuestas seleccionadas", true).click();
        List<String> drafts = page.locator("main section a[href^='/admin/encuestas/']").all().stream()
            .map(a -> a.getAttribute("href")).toList();
        assertEquals(2, drafts.size());
        for (String current : drafts) {
            go(current);
            String title = page.locator("h1").innerText();
            publish();
            Page management = page;
            page = observed(participant.newPage());
            go(publicPath);
            for (Locator field : page.locator("fieldset[data-question-id]").all()) {
                if (!field.isVisible()) continue;
                Locator choices = field.locator("input[type=radio],input[type=checkbox]");
                if (choices.count() > 0) {
                    choices.first().check();
                } else if (field.locator("select").count() > 0) {
                    field.locator("select").selectOption(new SelectOption().setIndex(1));
                } else {
                    Locator input = field.locator("input,textarea");
                    if (input.count() == 0) continue;
                    String type = input.first().getAttribute("type");
                    String value = "email".equals(type) ? "ejemplo@example.test" : "number".equals(type) ? "24" : "Ejemplo ficticio";
                    input.first().fill(value);
                }
            }
            page.locator("[name=consent]").check();
            shot(title, "Ejemplo de llenado con datos ficticios. Revisa todas las secciones, conserva No sabe como categoría y completa únicamente las preguntas aplicables. Las plantillas requieren revisión del instrumento; su publicación no concede aprobación institucional.");
            button("Enviar mis respuestas").click();
            assertThat(page).hasURL(base + "/gracias");
            page = management;
            go("/admin/espacio/" + slug + "/resultados");
            waitResults();
            assertThat(page.locator("[data-results-content]")).containsText("1 envíos incluidos");
            shot("Resultados: " + title, "Consulta las bases por pregunta y los estados de respuesta. Esta ejecución utiliza una participación ficticia y no permite inferencia sobre la población del estudio.");
            checks.add("Plantilla " + title + ": establecimiento, publicación, llenado público y un envío visible en resultados.");
        }
    }

    private void logout() throws Exception {
        page.locator("form[action='/logout'] button").click();
        go("/admin");
        assertThat(page.locator("#login-title")).hasText("Iniciar sesión");
        shot("Cerrar sesión", "Al terminar, cierra la sesión desde la barra administrativa. Volver a una ruta protegida requiere iniciar sesión de nuevo.");
        checks.add("Cierre de sesión por POST con CSRF y acceso protegido posterior.");
    }

    private Path sourceFile(String property) {
        String supplied = System.getProperty(property, "");
        assertFalse(supplied.isBlank(), "Indica la propiedad " + property);
        Path file = Path.of(supplied).toAbsolutePath().normalize();
        assertTrue(Files.isRegularFile(file), "No se encontró el archivo de " + property);
        return file;
    }

    private void suppliedFileJourneys() throws Exception {
        go("/admin/encuestas/predefinidas");
        shot("Preparar los cuestionarios para importar", "Establece las plantillas de titulados y empleadores. En esta instancia aislada no se cargan respuestas hasta revisar y confirmar cada archivo.");
        button("Establecer encuestas seleccionadas", true).click();
        var installed = page.locator("main section a[href^='/admin/encuestas/']").all().stream()
            .map(a -> a.getAttribute("href")).toList();
        assertEquals(2, installed.size());
        for (String destination : installed) {
            go(destination);
            String title = page.locator("h1").innerText();
            boolean employers = title.toLowerCase(Locale.ROOT).contains("empleadores");
            String comparison = Boolean.getBoolean("manual.descriptiveC06") ? "c06"
                : Boolean.getBoolean("manual.descriptiveC05") ? "c05"
                : Boolean.getBoolean("manual.descriptiveC04") ? "c04"
                : Boolean.getBoolean("manual.descriptiveC03") ? "c03"
                : Boolean.getBoolean("manual.descriptiveC02") ? "c02"
                : Boolean.getBoolean("manual.descriptiveC09") ? "c09"
                : Boolean.getBoolean("manual.descriptiveC08") ? "c08"
                : Boolean.getBoolean("manual.descriptiveC07") ? "c07"
                : Boolean.getBoolean("manual.descriptiveC01") ? "c01" : "";
            if (!comparison.isEmpty() && employers != Set.of("c04", "c05", "c06", "c09").contains(comparison)) continue;
            Path file = sourceFile(employers ? "manual.employersFile" : "manual.graduatesFile");
            var workbook = bo.edu.umss.mercado.importing.XlsxFile.open(Files.readAllBytes(file));
            assertEquals(1, workbook.sheets().size(), "Selecciona explícitamente una hoja si la fuente tiene varias.");
            var table = workbook.table(workbook.sheets().getFirst().index());
            int count = table.size() - 1;
            publish();
            shot("Publicar para recibir: " + title, "Revisa la estructura y publica una versión fija. La importación debe corresponder a sus preguntas, opciones y condiciones; publicar no concede aprobación institucional.");
            upload(file);
            if (page.locator("#sheet").count() > 0) {
                page.locator("#sheet").selectOption(new SelectOption().setIndex(1));
                button("Abrir columnas de esta hoja").click();
            }
            shot("Revisar Excel: " + title, "El libro contiene " + count + " filas de datos y " + table.getFirst().size() + " columnas. Revisa las correspondencias; las columnas no asignadas permanecen en el original y no se convierten en preguntas nuevas.");
            page.locator("#sourceMode").selectOption("HISTORICA");
            page.locator("[name=historicalReviewed]").check();
            page.locator("#historicalEvidence").fill("Archivo entregado por el usuario para documentar el recorrido local de importación. Fuente histórica sin registro individual de consentimiento; no constituye aprobación institucional.");
            shot("Recepción histórica: " + title, "La revisión administrativa conserva el consentimiento como no registrado en la fuente. Comprueba las correspondencias antes de validar; no clasifica el origen como real ni sustituye la aceptación del participante.", "#sourceMode");
            reviewMapping(true);
            // Ante una discrepancia se conserva la vista previa privada para revisarla; no se salta la validación.
            if (!"Lista para importar".equals(page.locator("h1").innerText())) {
                Files.writeString(output.resolve((employers ? "empleadores" : "titulados") + "-discrepancias.html"), page.content());
                shot("Discrepancias de la fuente: " + title, "La validación detectó diferencias con la versión. El lote permanece sin confirmar; hay que revisar el instrumento y conservar las observaciones originales.");
            }
            assertThat(page.locator("h1")).hasText("Lista para importar");
            shot("Validación completa: " + title, "La vista previa validó " + count + " filas. Revisa los avisos y confirma el lote completo; una vista previa válida todavía no guarda respuestas.");
            button("Confirmar importación completa").click();
            assertThat(page.locator("main")).containsText(count + " envíos incorporados");
            shot("Lote incorporado: " + title, "Se conservaron el archivo original, la versión y la revisión de importación. Cada fila representa un envío; no demuestra una persona o empresa independiente. Origen: sin verificar.");
            if (showIdentifying) {
                go("/admin/espacio/" + slug + "/respuestas");
                page.locator("main a[href^='/admin/respuestas/']").first().click();
                shot("Consultar un envío importado: " + title, "El detalle administrativo permite revisar valores originales e identificativos. Esta captura se incluye por autorización del usuario y pertenece al manual local privado de su equipo.");
            }
            go("/admin/espacio/" + slug + "/resultados");
            waitResults();
            assertThat(page.locator("[data-results-content]")).containsText(count + " envíos incluidos");
            shot("Resultados importados: " + title, "Los gráficos se calculan desde los " + count + " envíos importados. Revisa las bases por pregunta: sin respuesta, no aplica y No sabe mantienen significados distintos.");
            if (!comparison.isEmpty()) {
                if (Set.of("c02", "c03", "c04", "c05", "c06").contains(comparison)) captureDescriptiveTabulation(comparison);
                else captureDescriptiveComparison(comparison);
                continue;
            }
            if (Boolean.getBoolean("manual.descriptive")) {
                captureDescriptiveTables(employers);
                checks.add(title + ": " + count + " envíos incluidos y tablas descriptivas capturadas.");
                continue;
            }
            var nominalIds = new bo.edu.umss.mercado.survey.OfficialSurveyTemplates()
                .get(employers ? "empleadores-oficial" : "titulados-oficial").questions().stream()
                .filter(q -> Set.of("radio", "select").contains(q.type()))
                .map(bo.edu.umss.mercado.survey.Question::id).toList();
            var eligible = new ArrayList<>(page.locator("[data-result-question]").all().stream().filter(section ->
                nominalIds.contains(section.getAttribute("data-result-question"))
                && section.locator("[data-representation=pie]:not(:disabled)").count() > 0).limit(5).toList());
            if (employers) {
                for (String criterion : List.of("criterio_01", "criterio_02"))
                    eligible.add(page.locator("[data-result-question='" + criterion + "']"));
            }
            assertTrue(eligible.size() >= 3, "Se requieren al menos tres preguntas categóricas para las capturas.");
            for (int i = 0; i < eligible.size(); i++) {
                Locator section = eligible.get(i);
                String questionTitle = section.locator("h3").first().innerText();
                shot((employers ? "Empleadores: " : "Titulados: ") + questionTitle,
                    "Representación de frecuencias observadas. Lee la tabla equivalente y la base aplicable; el total de " + count + " envíos no implica que todas las preguntas tengan ese denominador.",
                    "[data-result-question='" + section.getAttribute("data-result-question") + "']");
                String style = i % 2 == 0 ? "pie" : "donut";
                for (String active : List.of("columns", "table")) {
                    Locator control = section.locator("[data-representation=" + active + "][aria-pressed=true]");
                    if (control.count() > 0) control.click();
                }
                section.locator("[data-representation=" + style + "]").click();
                shot("Otra representación: " + questionTitle, "Cambiar entre columnas, circular y anillo utiliza las mismas cifras del backend. La tabla equivalente puede activarse de nuevo; cambiar el diseño no crea otro conjunto ni nuevas observaciones.",
                    "[data-result-question='" + section.getAttribute("data-result-question") + "']");
            }
            suppliedReport(title, count, employers);
            checks.add(title + ": " + count + " filas importadas íntegramente desde el XLSX proporcionado; resultados y reportes verificados en una base aislada.");
        }
    }

    private void captureDescriptiveTabulation(String code) throws Exception {
        page.locator("[data-results-report] button").click();
        assertThat(page.locator("#custom-generate")).isEnabled();
        if (page.locator("#analysis-assumptions[open]").count() > 0)
            page.locator("#analysis-assumptions-continue").click();
        page.navigate(page.url().replaceFirst("#.*$", "") + "#tabulaciones");
        page.locator("#tabulation-new").click();
        String row = switch (code) {
            case "c03" -> "formacion_complementaria";
            case "c04" -> "tamano_organizacion";
            case "c05" -> "sector";
            case "c06" -> "nivel_formacion_demandado";
            default -> "estado_laboral";
        };
        String column = switch (code) {
            case "c03" -> "remuneracion_mensual";
            case "c04", "c06" -> "probabilidad_contratacion";
            case "c05" -> "cargos_desempenados";
            default -> "tiempo_primer_empleo";
        };
        page.locator("#tabulation-options input[value='" + row + "']").check();
        page.locator("#tabulation-options input[value='" + column + "']").check();
        page.locator("#tabulation-title").fill(switch (code) {
            case "c03" -> "C03 · Formación complementaria y remuneración";
            case "c04" -> "C04 · Tamaño de la organización y posibilidad de contratación";
            case "c05" -> "C05 · Sector empresarial y cargos desempeñados";
            case "c06" -> "C06 · Nivel de formación demandado y posibilidad de contratación";
            default -> "C02 · Situación laboral y tiempo al primer empleo";
        });
        var preview = page.locator("#tabulation-preview");
        var observedCaption = page.locator("caption").filter(
            new Locator.FilterOptions().setHasText(Pattern.compile("^Frecuencia observada$")));
        var matrix = preview.locator("table").filter(new Locator.FilterOptions().setHas(observedCaption));
        assertThat(matrix).isVisible(new com.microsoft.playwright.assertions.LocatorAssertions.IsVisibleOptions().setTimeout(30_000));
        int total = Set.of("c04", "c05", "c06").contains(code) ? 80 : 184;
        int valid = switch (code) {
            case "c03" -> 139;
            case "c04", "c05", "c06" -> 80;
            default -> 134;
        };
        int excluded = total - valid;
        int mentions = code.equals("c05") ? 205 : valid;
        assertThat(preview).containsText("Envíos totales: " + total + " · Con categorías válidas: " + valid
            + " · Excluidos: " + excluded + " · Menciones de combinaciones: " + mentions);
        String[] cells = switch (code) {
            case "c03" -> new String[]{"9", "16", "14", "24", "3", "27", "2", "12", "11", "9", "2", "10"};
            case "c04" -> new String[]{"8", "9", "6", "0", "0", "8", "4", "0", "7", "8", "0", "0", "8", "20", "2", "0"};
            case "c06" -> new String[]{"15", "35", "9", "0", "1", "4", "0", "0", "7", "3", "3", "0",
                "0", "3", "0", "0", "0", "0", "0", "0", "0", "0", "0", "0"};
            case "c05" -> {
                var excel = CanonicalJson.read(Files.readString(output.resolve("c05-cotejo-excel.json")), Map.class);
                yield ((List<?>) excel.get("matriz")).stream().flatMap(values -> ((List<?>) values).stream())
                    .map(Object::toString).toArray(String[]::new);
            }
            default -> new String[]{"52", "10", "14", "10", "13", "6", "8", "1", "4", "1", "2", "1", "9", "1", "0", "1", "1", "0"};
        };
        assertThat(matrix.locator("tbody td:not(:first-child)")).hasText(cells);
        var captured = Map.of("headers", matrix.locator("thead th").allInnerTexts(),
            "rows", matrix.locator("tbody tr").all().stream().map(tr -> tr.locator("td").allInnerTexts()).toList(),
            "total", total, "valid", valid, "excluded", excluded, "mentions", mentions);
        Files.writeString(output.resolve(code + "-tabla.json"), CanonicalJson.json(captured), StandardCharsets.UTF_8);
        String image = switch (code) {
            case "c03" -> "c03-formacion-remuneracion.png";
            case "c04" -> "c04-tamano-contratacion.png";
            case "c05" -> "c05-sector-cargos.png";
            case "c06" -> "c06-formacion-contratacion.png";
            default -> "c02-situacion-tiempo-primer-empleo.png";
        };
        if (code.equals("c05")) {
            page.setViewportSize(2200, 1300);
            matrix.evaluate("table => table.parentElement.style.overflow = 'visible'");
        }
        matrix.screenshot(new Locator.ScreenshotOptions().setPath(output.resolve("capturas/" + image)));
        if (code.equals("c05")) page.setViewportSize(1440, 1000);
        checks.add(code.toUpperCase(Locale.ROOT) + ": " + valid + " pares con valor; " + cells.length
            + " frecuencias cotejadas con el Excel, con " + excluded + " envíos excluidos de la base conjunta.");
    }

    private void captureDescriptiveComparison(String code) throws Exception {
        page.locator("[data-results-report] button").click();
        assertThat(page.locator("#custom-generate")).isEnabled();
        if (page.locator("#analysis-assumptions[open]").count() > 0)
            page.locator("#analysis-assumptions-continue").click();
        page.locator("#analysis-controls > summary").click();
        page.locator("#assume-independent").uncheck();
        page.navigate(page.url().replaceFirst("#.*$", "") + "#cruce-nuevo");
        String row = switch (code) {
            case "c07" -> "formacion_complementaria";
            case "c08" -> "edad";
            case "c09" -> "tamano_organizacion";
            default -> "satisfaccion_formacion";
        };
        String column = switch (code) {
            case "c01" -> "concordancia_formacion";
            case "c09" -> "criterio_03";
            default -> "interes_posgrado";
        };
        page.locator("#cross-candidates [data-candidate='" + row + "']").check();
        page.locator("#cross-candidates [data-candidate='" + column + "']").check();

        var frequency = page.locator("#new-cross-preview [data-cross-frequency-table]");
        assertThat(frequency).isVisible(new com.microsoft.playwright.assertions.LocatorAssertions.IsVisibleOptions().setTimeout(30_000));
        var table = frequency.locator("table");
        String[] cells = switch (code) {
            case "c07" -> new String[]{"105", "14", "50", "15"};
            case "c08" -> new String[]{"4", "2", "34", "4", "27", "8", "22", "1", "68", "14"};
            case "c09" -> new String[]{"2", "12", "2", "7", "0", "4", "6", "2", "3", "5", "5", "2", "3", "9", "12", "6"};
            default -> new String[]{"4", "3", "0", "0", "4", "25", "8", "1", "0", "34", "87", "1", "0", "1", "8", "6"};
        };
        String[] rowTotals = switch (code) {
            case "c07" -> new String[]{"119", "65"};
            case "c08" -> new String[]{"6", "38", "35", "23", "82"};
            case "c09" -> new String[]{"23", "12", "15", "30"};
            default -> new String[]{"7", "38", "122", "15"};
        };
        String[] columnTotals = switch (code) {
            case "c01" -> new String[]{"8", "63", "103", "8", "182"};
            case "c09" -> new String[]{"8", "30", "25", "17", "80"};
            default -> new String[]{"155", "29", "184"};
        };
        assertThat(table.locator("tbody strong")).hasText(cells);
        assertThat(table.locator("tbody tr:not(:last-child) td:last-child")).hasText(rowTotals);
        assertThat(table.locator("tbody tr").last().locator("td")).hasText(columnTotals);
        var captured = new LinkedHashMap<String, Object>();
        captured.put("headers", table.locator("thead th").allInnerTexts());
        captured.put("rows", table.locator("tbody tr").all()
            .stream().map(tr -> tr.locator("th,td").allInnerTexts()).toList());
        String imageName = switch (code) {
            case "c07" -> "formacion-posgrado";
            case "c08" -> "edad-posgrado";
            case "c09" -> "tamano-consulta";
            default -> "satisfaccion-concordancia";
        };
        Files.writeString(output.resolve(code + "-tabla.json"), CanonicalJson.json(captured), StandardCharsets.UTF_8);
        frequency.screenshot(new Locator.ScreenshotOptions()
            .setPath(output.resolve("capturas/" + code + "-" + imageName + ".png")));
        checks.add(code.toUpperCase(Locale.ROOT) + ": " + columnTotals[columnTotals.length - 1]
            + " pares con valor; todas las frecuencias y márgenes cotejados con el Excel.");
    }

    private void captureDescriptiveTables(boolean employers) throws Exception {
        var questions = employers
            ? List.of("tamano_organizacion", "probabilidad_contratacion", "sector", "cargos_desempenados",
                "nivel_formacion_demandado", "criterio_03")
            : List.of("satisfaccion_formacion", "concordancia_formacion", "estado_laboral", "tiempo_primer_empleo",
                "formacion_complementaria", "remuneracion_mensual", "interes_posgrado", "edad");
        var tables = new LinkedHashMap<String, Object>();
        for (String id : questions) {
            var section = page.locator("[data-result-question='" + id + "']");
            var control = section.locator("[data-representation=table]");
            assertThat(control).isEnabled();
            if (!"true".equals(control.getAttribute("aria-pressed"))) control.click();
            var frequencies = section.locator("[data-result-table] .frequency-summary");
            var table = frequencies.locator("table");
            assertThat(table).isVisible();
            var rows = table.locator("tbody tr").all();
            assertFalse(rows.isEmpty(), "Tabla de frecuencias vacía: " + id);
            tables.put(id, Map.of("label", section.locator("h3").innerText(),
                "base", section.locator(".result-base").innerText(),
                "headers", table.locator("thead th").allInnerTexts(),
                "rows", rows.stream().map(row -> row.locator("td").allInnerTexts()).toList()));
            frequencies.screenshot(new Locator.ScreenshotOptions()
                .setPath(output.resolve("capturas/descriptiva-" + id + ".png")));
        }
        String group = employers ? "empleadores" : "titulados";
        Files.writeString(output.resolve("tablas-" + group + ".json"), CanonicalJson.json(tables), StandardCharsets.UTF_8);
    }

    private void suppliedReport(String title, int count, boolean employers) throws Exception {
        page.locator("[data-results-report] button").click();
        assertThat(page.locator("#custom-generate")).isEnabled();
        if (page.locator("#analysis-assumptions[open]").count() > 0)
            page.locator("#analysis-assumptions-continue").click();
        page.locator("#reportTitle").fill("Resultados importados — " + (employers ? "Empleadores" : "Titulados"));
        page.locator("#analysis-controls > summary").click();
        page.locator("#assume-independent").uncheck();
        String editor = page.url().replaceFirst("#.*$", "");
        page.navigate(editor + "#cruce-nuevo");
        Locator candidates = page.locator("#cross-candidates input:not(:disabled)");
        assertThat(candidates.nth(1)).isVisible();
        String first = candidates.nth(0).getAttribute("data-candidate");
        String second = candidates.nth(1).getAttribute("data-candidate");
        page.locator("#cross-candidates [data-candidate='" + first + "']").check();
        page.locator("#cross-candidates [data-candidate='" + second + "']").check();
        assertThat(page.locator("#add-report-cross")).isEnabled();
        shot("Cruce y mapa de calor: " + title, "La comparación conserva frecuencias y porcentajes de sus pares con valor. No se asume independencia de las observaciones: el diagnóstico puede suspender chi-cuadrado mientras el cruce descriptivo y el mapa de calor siguen disponibles.", "#new-cross-preview");
        assertThat(page.locator("#new-cross-preview canvas").first()).isVisible();
        shot("Mapa de calor: " + title, "Cada celda representa la frecuencia observada del cruce. La intensidad del color ayuda a comparar celdas; no demuestra causalidad ni autoriza por sí sola una prueba inferencial.", "#new-cross-preview canvas");
        page.locator("#add-report-cross").click();
        if (employers) {
            page.navigate(editor + "#avanzados");
            page.getByText("Añadir radar de empleadores", new Page.GetByTextOptions().setExact(true)).click();
            Locator radar = page.locator("#radar-options button");
            assertThat(radar.first()).isVisible();
            radar.first().click();
            assertThat(page.locator("#advanced-list-preview canvas")).isVisible(
                new com.microsoft.playwright.assertions.LocatorAssertions.IsVisibleOptions().setTimeout(30_000));
            shot("Radar de criterios de empleadores", "El radar representa acuerdo parcial o total sobre respuestas sustantivas de cinco criterios. Cada criterio conserva su base; No sabe se informa por separado. No es un índice general y los paneles no duplican observaciones.", "#advanced-list-preview canvas");
        }
        page.navigate(editor + "#reporte");
        assertThat(page.locator("#custom-generate")).isEnabled();
        page.locator("#custom-generate").click();
        assertThat(page.locator("[data-report-print]")).isEnabled(
            new com.microsoft.playwright.assertions.LocatorAssertions.IsEnabledOptions().setTimeout(60_000));
        shot("Reporte congelado: " + title, "Este reporte conserva su versión, fuentes y corte aunque se incorporen otros envíos. Descarga sus resultados y gráficos desde los controles de exportación.");
        String prefix = employers ? "empleadores" : "titulados";
        for (String extension : List.of("csv", "xlsx", "docx", "json")) {
            Download download = page.waitForDownload(() -> page.locator("section.report-export-controls a[href$='." + extension + "']").click());
            download.saveAs(output.resolve("descargas/" + prefix + "." + extension));
            if(extension.equals("xlsx"))assertNativeWorkbook(output.resolve("descargas/"+prefix+".xlsx"));
        }
        var saved = CanonicalJson.read(Files.readString(output.resolve("descargas/" + prefix + ".json")), Map.class);
        var result = (Map<?, ?>) ((Map<?, ?>) ((Map<?, ?>) saved.get("content")).get("analysis")).get("result");
        assertEquals(count, ((Number) result.get("submission_count")).intValue());
        var nominal = new bo.edu.umss.mercado.survey.OfficialSurveyTemplates()
            .get(employers ? "empleadores-oficial" : "titulados-oficial").questions().stream()
            .filter(q -> Set.of("radio", "select").contains(q.type())).limit(5).toList();
        var chartButtons = new ArrayList<Locator>();
        var charts = new ArrayList<Locator>();
        for (var question : nominal) {
            Locator section = page.locator("section[data-question-id='" + question.id() + "']");
            chartButtons.addAll(section.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(Pattern.compile("^Descargar PNG:"))).all());
            charts.addAll(section.locator(".report-chart,.general-chart,.result-chart").all());
        }
        for (int i = 0; i < Math.min(5, chartButtons.size()); i++) {
            Locator chart = chartButtons.get(i);
            Download download = page.waitForDownload(chart::click);
            download.saveAs(output.resolve("descargas/" + prefix + "-grafico-" + (i + 1) + ".png"));
        }
        Locator heat = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions()
            .setName(Pattern.compile("^Descargar PNG:.*×", Pattern.DOTALL))).first();
        assertThat(heat).isVisible();
        Download heatImage = page.waitForDownload(heat::click);
        heatImage.saveAs(output.resolve("descargas/" + prefix + "-mapa-calor.png"));
        if (employers) {
            Locator radarImage = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions()
                .setName(Pattern.compile("^Descargar PNG: Acuerdo de empleadores:"))).first();
            Download image = page.waitForDownload(radarImage::click);
            image.saveAs(output.resolve("descargas/empleadores-radar.png"));
        }
        assertTrue(charts.size() >= 3, "El reporte debe contener gráficos de las preguntas categóricas seleccionadas.");
        for (int i = 0; i < Math.min(4, charts.size()); i++) {
            charts.get(i).evaluate("(el,index) => el.dataset.manualChart = String(index)", i);
            shot("Gráfico del reporte " + (i + 1) + ": " + title, "Representación guardada con contexto y bases del corte importado. Las exportaciones PNG conservan también las referencias y huellas del reporte.", "[data-manual-chart='" + i + "']");
        }
        page.pdf(new Page.PdfOptions().setPath(output.resolve("descargas/" + prefix + ".pdf")).setFormat("A4").setPrintBackground(true));
    }

    private void waitResults() {
        assertThat(page.locator("[data-results-content]")).hasAttribute("aria-busy", "false");
        assertThat(page.locator("[data-results-report] button")).isEnabled();
    }
    private Locator question(String label) {
        return page.locator("fieldset[data-question-id]").filter(new Locator.FilterOptions().setHasText(label));
    }
    private Locator button(String name) { return button(name, false); }
    private Locator button(String name, boolean exact) { return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(exact)); }
    private Locator link(String name) { return link(name, false); }
    private Locator link(String name, boolean exact) { return page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(name).setExact(exact)); }
    private void go(String path) {
        page.bringToFront();
        Response response = page.navigate(base + path, new Page.NavigateOptions().setWaitUntil(WaitUntilState.LOAD));
        assertNotNull(response);
        assertTrue(response.status() < 500, "Error de servidor en " + path);
    }
    private String path() { return page.url().substring(base.length()); }

    private void shot(String title, String instructions) throws Exception {
        shot(title, instructions, "");
    }
    private void shot(String title, String instructions, String focus) throws Exception {
        String file = String.format(Locale.ROOT, "%02d", steps.size() + 1) + ".png";
        page.evaluate("() => document.fonts.ready");
        if (focus.isBlank()) page.evaluate("() => window.scrollTo(0, 0)");
        else {
            page.locator(focus).evaluate("el => el.scrollIntoView({block:'start'})");
            page.evaluate("() => window.scrollBy(0, -80)");
        }
        // Se ocultan contraseñas aun cuando sean efímeras y exclusivas de pruebas.
        page.screenshot(new Page.ScreenshotOptions().setPath(output.resolve("capturas/" + file))
            .setFullPage(false).setAnimations(com.microsoft.playwright.options.ScreenshotAnimations.DISABLED)
            .setMask(fieldFiles && !showIdentifying
                ? List.of(page.locator("input[type=password]"), page.locator(".import-value,.individual-answer-scroll,[data-question-answers-panel],.import-form + .table-scroll"))
                : List.of(page.locator("input[type=password]"))));
        steps.add(Map.of("titulo", title, "instrucciones", instructions, "captura", "capturas/" + file,
            "ruta", path().replaceAll("[?].*", "")));
        System.out.println("MANUAL " + file + " " + title);
    }

    private void writeEvidence(String status, String error) throws Exception {
        var evidence = new LinkedHashMap<String, Object>();
        evidence.put("estado", status); evidence.put("fecha_utc", Instant.now().toString());
        evidence.put("entorno", "Spring Boot real, puerto aleatorio, H2 en memoria exclusiva, Chromium; " + (fieldFiles ? "archivos proporcionados por el usuario; salida privada" : "datos ficticios"));
        evidence.put("identificativos_autorizados", fieldFiles && showIdentifying);
        if (fieldFiles) {
            var sources = new ArrayList<Map<String,Object>>();
            for (String property : List.of("manual.graduatesFile", "manual.employersFile")) {
                Path file = sourceFile(property);
                String hash = HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
                sources.add(Map.of("archivo",file.getFileName().toString(),"sha256",hash));
            }
            evidence.put("fuentes_privadas", sources);
        }
        evidence.put("verificaciones", checks); evidence.put("pasos", steps);
        evidence.put("errores_javascript", javascriptErrors); evidence.put("errores_http_5xx", serverErrors);
        evidence.put("error", error);
        Files.writeString(output.resolve("verificacion.json"), CanonicalJson.json(evidence), StandardCharsets.UTF_8);
    }

    private void writeManual(Browser browser) throws Exception {
        String introduction = "Manual de uso — Estudio de mercado UMSS";
        String scope = "Recorridos ejecutados con datos ficticios en una aplicación Spring Boot real y base H2 aislada. Las capturas muestran acciones verificadas; no son resultados de campo ni aprobación institucional. Destinatarios: administradores y participantes.";
        String limits = "Alcance de esta edición: configuración, acceso, editor, publicación, condiciones, envío, CSV, Excel histórico, discrepancias, resultados, diccionarios privados de términos y cantidades, corte, comparaciones, tabulación cruzada, reporte, plantilla, exportaciones, versiones, archivado, restauración, respaldo, eliminación y ambos cuestionarios predefinidos. No se verifican todas las combinaciones de preguntas, todos los navegadores, accesibilidad completa, grandes volúmenes, PostgreSQL ni despliegue remoto en esta ejecución. Radar, dispersión y diccionarios compartidos requieren ampliar los recorridos de navegador. La simulación no se presenta como implementada o verificada por este manual.";
        if (fieldFiles) {
            introduction = "Manual de importación y gráficos — archivos proporcionados";
            scope = "Recorrido local de los archivos de titulados y empleadores proporcionados por el usuario. Se usó una aplicación Spring Boot real y una base H2 aislada. Los resultados corresponden a los envíos de los archivos, con origen sin verificar y consentimiento histórico no registrado; no acreditan independencia ni aprobación institucional. Salida privada para revisión del usuario y su equipo.";
            limits = "Este suplemento documenta acceso, publicación, correspondencias, importación histórica, resultados agregados, representaciones, comparaciones descriptivas, reportes y exportaciones de los archivos proporcionados. No modifica los originales ni la base habitual. Los porcentajes utilizan las bases informadas por el backend. No se comprueba identidad única, independencia, representatividad o aprobación del instrumento. Las columnas no asignadas se conservan en el original; no se inventan preguntas para incorporarlas. El manual general con datos ficticios conserva los demás recorridos de uso.";
        }
        StringBuilder md = new StringBuilder("# " + introduction + "\n\n" + scope + "\n\n");
        StringBuilder html = new StringBuilder("<!doctype html><html lang='es'><meta charset='utf-8'><title>Manual de uso</title><style>body{font:16px Arial,sans-serif;color:#19344a;max-width:1050px;margin:40px auto;line-height:1.6}h1,h2{line-height:1.2}img{max-width:100%;border:1px solid #ddd}section{break-before:page}p{max-width:950px}.note{background:#eef5f3;padding:18px}@media print{body{margin:0;font-size:11pt}img{max-height:215mm;object-fit:contain}a{color:inherit}}</style><h1>" + introduction + "</h1><p>" + scope + "</p><p class='note'>" + (fieldFiles ? "Archivos del usuario; este manual y sus descargas son privados." : "Todos los ejemplos son ficticios.") + " Antes de importar, revisa versión, correspondencias, consentimiento y compatibilidad. Conserva los originales.</p><h2>Contenido</h2><ol>");
        for (int i = 0; i < steps.size(); i++) html.append("<li><a href='#paso-").append(i+1).append("'>").append(escape(steps.get(i).get("titulo"))).append("</a></li>");
        html.append("</ol>");
        for (int i = 0; i < steps.size(); i++) {
            var s = steps.get(i);
            md.append("## ").append(i+1).append(". ").append(s.get("titulo")).append("\n\n").append(s.get("instrucciones")).append("\n\n![").append(s.get("titulo")).append("](").append(s.get("captura")).append(")\n\n");
            String data = Base64.getEncoder().encodeToString(Files.readAllBytes(output.resolve(s.get("captura"))));
            html.append("<section id='paso-").append(i+1).append("'><h2>").append(i+1).append(". ").append(escape(s.get("titulo"))).append("</h2><p>").append(escape(s.get("instrucciones"))).append("</p><img alt='").append(escape(s.get("titulo"))).append("' src='data:image/png;base64,").append(data).append("'></section>");
        }
        md.append("## Alcance y límites\n\n").append(limits).append("\n\nConsulta `verificacion.json` para el registro de ejecución. ")
            .append(fieldFiles ? "Las capturas, descargas y trazas contienen información de los archivos proporcionados y deben conservarse como salida privada. " : "Las descargas de ejemplo y la traza pueden contener datos ficticios de prueba. ")
            .append("El administrador se creó con una contraseña aleatoria efímera, no reutilizable.\n\nGuías complementarias del repositorio: docs/ASISTENTE_IMPORTACION.md, docs/IMPORTACION_HISTORICA.md, docs/DICCIONARIOS_Y_CANTIDADES.md, docs/TABULACION_MULTIVARIABLE.md y docs/EXPORTACIONES_REPORTES.md.\n");
        html.append("<section><h2>Alcance y límites</h2><p>").append(escape(limits)).append("</p><p>Consulta verificacion.json para el registro de ejecución. Los originales y las revisiones se conservan; las categorías No sabe, Sin respuesta y No aplica tienen significados distintos.</p></section></html>");
        Files.writeString(output.resolve("MANUAL_USUARIO.md"), md, StandardCharsets.UTF_8);
        Files.writeString(output.resolve("MANUAL_USUARIO.html"), html, StandardCharsets.UTF_8);
        ManualWordDocument.write(output, introduction, scope, steps, limits);
        try (BrowserContext render = browser.newContext()) {
            Page document = render.newPage();
            document.navigate(output.resolve("MANUAL_USUARIO.html").toAbsolutePath().toUri().toString());
            document.pdf(new Page.PdfOptions().setPath(output.resolve("MANUAL_USUARIO.pdf")).setFormat("A4").setPrintBackground(true)
                .setMargin(new com.microsoft.playwright.options.Margin().setTop("15mm").setBottom("15mm").setLeft("12mm").setRight("12mm")));
        }
    }
    private static void assertNativeWorkbook(Path path)throws java.io.IOException {
        try(var book=new org.apache.poi.xssf.usermodel.XSSFWorkbook(Files.newInputStream(path))){
            assertNotNull(book.getSheet("Comprobacion"));assertNotNull(book.getSheet("Ejercicios"));int formulas=0,charts=0;
            for(var sheet:book){for(var row:sheet)for(var cell:row)if(cell.getCellType()==org.apache.poi.ss.usermodel.CellType.FORMULA)formulas++;var drawing=((org.apache.poi.xssf.usermodel.XSSFSheet)sheet).getDrawingPatriarch();if(drawing!=null)charts+=drawing.getCharts().size();}
            assertTrue(formulas>0,"La descarga debe contener fórmulas reales");assertTrue(charts>0,"La descarga debe contener gráficos nativos");
        }
    }
    private static String escape(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;"); }
}
