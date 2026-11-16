# Manual de uso y ejemplos

Abre el [manual PDF](MANUAL_USUARIO.pdf), el [Word editable](MANUAL_USUARIO.docx) o el [HTML portátil](MANUAL_USUARIO.html). El [Markdown](MANUAL_USUARIO.md) permite revisar instrucciones y capturas desde el repositorio.

La edición verificada el 16 de noviembre de 2026 tiene **43 capturas** y **46 páginas PDF**. Se obtuvo ejecutando acciones reales en Chromium contra Spring Boot y H2 aislado, con archivos y participaciones ficticias. El [registro de ejecución](verificacion.json) indica `CORRECTO`, las comprobaciones realizadas y ausencia de excepciones JavaScript o respuestas HTTP 5xx en los recorridos observados.

## Para practicar

- [CSV válido](ejemplos/respuestas-demostracion.csv): tres participaciones ficticias, con consentimiento registrado en la fuente de ejemplo.
- [Excel histórico](ejemplos/historico-demostracion.xlsx): una participación ficticia en la hoja Resultados y una hoja Notas. Permite practicar selección de hoja y consentimiento no registrado.
- [CSV con discrepancia](ejemplos/categoria-desconocida.csv): una categoría ajena a la versión de demostración, para comprobar el bloqueo sin importación parcial.
- [Descargas obtenidas en el recorrido](descargas/): reporte y gráficos en varios formatos y respaldo de la encuesta ficticia eliminada.

Estos archivos corresponden a la encuesta de seis preguntas construida en el manual, no a los instrumentos de titulados o empleadores. Los encabezados y opciones deben corresponder a la versión de destino. La suite crea esa encuesta automáticamente para su propia ejecución; no carga estos ejemplos en la base habitual del usuario.

## Cobertura y hallazgos

Se corrigió una superposición de las casillas de compatibilidad y consentimiento en la revisión de importaciones. La suite verifica que no se superpongan en escritorio y teléfono, y las marca mediante clics normales. También comprueba credenciales incorrectas, validación servidor 422, categoría desconocida, reintento sin duplicación, versión cerrada 410 y acceso restringido a reportes y exportaciones.

La revisión del PNG exportado detectó además que el título se cruzaba con el nombre del eje vertical. Se reservó más espacio superior en PNG/SVG y se verificó la separación de ambos textos sobre el SVG descargado. Pasaron el recorrido completo regenerado, 718 pruebas Java de la suite general y 94 pruebas JavaScript. Las dos pruebas de navegador se omiten por diseño al ejecutar la suite general; la del manual se activa y verifica por separado.

La ejecución no cubre todas las combinaciones de respuestas, navegadores, PostgreSQL o despliegue remoto. Radar, dispersión y diccionarios compartidos requieren ampliar el recorrido de navegador; las guías específicas y pruebas existentes del repositorio mantienen su alcance separado. La simulación no se presenta como implementada o verificada por este manual.

Consulta la [guía para regenerar el manual](../PRUEBAS_NAVEGADOR_Y_MANUAL.md). No necesitas mantener abierta tu aplicación ni compartir tu contraseña. Una ejecución nueva sobrescribe las capturas y documentos de este directorio; el estado más reciente se consulta en `verificacion.json`.
