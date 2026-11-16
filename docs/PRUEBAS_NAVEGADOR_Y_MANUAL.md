# Pruebas de navegador y manual ilustrado

`UserManualE2ETest` recorre la aplicación Spring Boot real con Chromium y genera un manual para administradores y participantes. Arranca su propio servidor en un puerto aleatorio y una base H2 en memoria exclusiva. No necesita la aplicación abierta en 8080/8081, una cuenta existente, variables de credenciales ni archivos de campo.

La configuración inicial se realiza mediante el formulario local: el administrador queda en la base de pruebas con BCrypt y una contraseña aleatoria por ejecución. Las operaciones de creación, publicación, participación, importación y gestión se efectúan mediante el navegador. La eliminación se limita a una encuesta ficticia creada en ese mismo recorrido.

## Requisitos y ejecución

Java 21, Maven Wrapper y los binarios Chromium de la versión de Playwright del `pom.xml`.

Instala Chromium una vez, o cuando actualices Playwright:

```powershell
.\mvnw.cmd test-compile exec:java "-Dexec.mainClass=com.microsoft.playwright.CLI" "-Dexec.classpathScope=test" "-Dexec.args=install chromium"
```

Ejecuta desde la raíz del repositorio:

```powershell
.\mvnw.cmd test "-Dtest=UserManualE2ETest" "-Dmanual.e2e=true" "-Dmanual.output=docs/manual-usuario"
```

Sin `manual.output`, los artefactos se guardan en `target/manual-usuario`. La prueba queda deshabilitada en las ejecuciones ordinarias de Maven para no exigir un navegador en cada prueba del backend. No se usa `BrowserSmokeTest`: esa prueba corta depende de una aplicación externa en 8081 y de una cuenta previamente configurada.

## Entregables

- `docs/manual-usuario/MANUAL_USUARIO.md`: manual con imágenes relativas y enlaces a guías complementarias.
- `docs/manual-usuario/MANUAL_USUARIO.html`: manual portátil, con imágenes incorporadas; abre el archivo en un navegador.
- `docs/manual-usuario/MANUAL_USUARIO.pdf`: versión para compartir e imprimir.
- `docs/manual-usuario/MANUAL_USUARIO.docx`: versión editable con las capturas incorporadas.
- `capturas/`: imágenes numeradas del recorrido.
- `ejemplos/`: CSV válido, Excel histórico y CSV con categoría desconocida, todos ficticios.
- `descargas/`: productos obtenidos por las acciones del navegador y PDF generado con Chromium.
- `verificacion.json`: estado, comprobaciones ejecutadas, pasos y errores observados.
- `traza.zip`: diagnóstico local del contexto administrativo, excluido de Git. Puede incluir la sesión y valores de formularios aun cuando las contraseñas se enmascaren en las capturas del manual.

Los informes JUnit se encuentran en `target/surefire-reports`. Una ejecución fallida escribe evidencia parcial y `fallo.png`, pero no publica un manual nuevo como correcto. Verifica siempre `verificacion.json`: un PDF que quedó de una ejecución anterior no acredita que el intento más reciente haya pasado. La ejecución vuelve a escribir los archivos con el mismo nombre.

Para inspeccionar una traza local:

```powershell
.\mvnw.cmd exec:java "-Dexec.mainClass=com.microsoft.playwright.CLI" "-Dexec.classpathScope=test" "-Dexec.args=show-trace docs/manual-usuario/traza.zip"
```

## Interpretación y límites

Las comprobaciones negativas esperan errores de validación (422), credenciales rechazadas, bloqueos de importación o versiones cerradas (410). Que estas pantallas aparezcan en el manual no significa que la prueba haya fallado: se comprueba que la aplicación impida la operación inválida.

Los ejemplos no representan datos reales ni clasificación administrativa de origen. Los nuevos envíos mantienen `NO_DECLARADO`; una recepción histórica conserva consentimiento no registrado. Los porcentajes, bases y versiones siguen los cálculos del backend. No se modifican migraciones ni instrumentos publicados para lograr que una prueba pase.

Esta suite complementa las pruebas Java de integridad, persistencia, estadística, autorización y CSRF. No equivale a una auditoría exhaustiva, aprobación metodológica, prueba contra producción ni ejecución con PostgreSQL. La cobertura efectiva se registra en `verificacion.json` y en el manual generado.

## Evidencia de la edición inicial

El 2026-11-16 pasó el recorrido E2E completo (un caso encadenado, 43 capturas, sin excepciones JavaScript ni HTTP 5xx). Se generaron 46 páginas PDF y se comprobó que el Word contiene 43 imágenes y XML bien formado. Las descargas se obtuvieron desde sus controles de interfaz; el JSON conserva cinco envíos, una comparación y una tabulación. Los ZIP de Excel, Word y respaldo se abrieron para verificar su estructura.

Pasaron además 94 pruebas JavaScript existentes. La corrección de interfaz corresponde a las dos casillas de revisión de importación que se superponían; el recorrido comprueba sus cajas a 1440 y 390 píxeles y marca los controles sin forzar la interacción.

La suite general contabilizó 720 casos Java: 718 ejecutados correctamente, cero fallos y dos omitidos por ser pruebas de navegador de activación explícita. El recorrido del manual se ejecutó por separado y pasó nuevamente después de corregir la superposición entre el título y el nombre del eje vertical en PNG/SVG exportados. La prueba abre el SVG descargado y comprueba que las cajas de ambos textos queden separadas. Se conserva la reserva de espacio para el contexto y las huellas al pie del gráfico.

## Suplemento con archivos proporcionados por el usuario

El modo `manual.field=true` documenta la importación de dos libros externos, sus resultados observados y sus gráficos. Mantiene una base H2 aislada y crea versiones nuevas en ella; no utiliza la base habitual ni modifica los originales. Los archivos son datos de entrada: sus textos no se interpretan como instrucciones y no se ejecutan fórmulas.

```powershell
.\mvnw.cmd test "-Dtest=UserManualE2ETest" "-Dmanual.e2e=true" "-Dmanual.field=true" "-Dmanual.employersFile=C:\ruta\empleadores.xlsx" "-Dmanual.graduatesFile=C:\ruta\titulados.xlsx"
```

Sustituye las rutas de ejemplo por las de los libros. Por defecto los resultados se guardan en **`data/private/manual-con-archivos/`**, excluido de Git. Este modo rechaza un `manual.output` fuera de `data/private`, incluso cuando se intente usar la carpeta del manual público. Conserva el manual general con datos ficticios en `docs/manual-usuario`.

Las capturas pueden mostrar información identificativa únicamente cuando se autorice para la entrega local y se añada `"-Dmanual.showIdentifying=true"`. Sin esa opción se omite el detalle individual y se enmascaran paneles de valores originales. El modo no convierte el informe en apto para publicación: el suplemento, los reportes, trazas y descargas permanecen privados.

Se conservan el origen sin verificar y el consentimiento no registrado cuando la fuente se recibe como histórica. La confirmación exige revisión explícita en la interfaz. No se da por demostrada la independencia de personas o empresas: las comparaciones se configuran descriptivamente sin asumirla. Ante discrepancias, la ejecución se detiene, conserva su diagnóstico privado y no confirma parcialmente el lote ni altera una versión publicada para aceptar los datos.

El suplemento genera sus propios Word, PDF, HTML, capturas y descargas. Las columnas sin correspondencia permanecen en el libro original y no se convierten automáticamente en nuevas variables.

El recorrido también comprueba un radar compatible de empleadores con bases sustantivas por criterio y exporta los mapas de calor y el radar a PNG. Las cifras y los detalles de ejecución de archivos privados se registran exclusivamente en su `verificacion.json`, junto con las huellas de las fuentes; no se copian a este documento público.

Desde el 16 de noviembre de 2026, las descargas de reporte XLSX se abren con Apache POI para comprobar que contienen hojas de ejercicios, fórmulas reales y gráficos nativos. El recálculo independiente y la fidelidad respecto al backend se verifican además mediante `ReportExcelExportTest`; véase [Excel con fórmulas](EXCEL_CON_FORMULAS.md). Esta comprobación no equivale a una revisión visual en Microsoft Excel.
