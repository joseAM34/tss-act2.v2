# Excel con fórmulas y gráficos nativos

Implementación del 16 de noviembre de 2026. En un reporte guardado, **Exportar este reporte → Excel con fórmulas y gráficos** descarga un libro calculable desde el contenido congelado verificado. La ruta conserva autorización ADMIN, ausencia de caché y comprobación de integridad. No consulta respuestas actuales para completar el corte.

## Uso

1. Genera o abre el reporte que contiene las preguntas y comparaciones deseadas.
2. Descarga el Excel y abre **Guia**, luego **Indice**. Los enlaces internos llevan a cada pregunta o comparación.
3. En **Ejercicios**, revisa el desarrollo, la fórmula como texto, el resultado calculado y la referencia del backend. Al seleccionar una celda verde, la barra de fórmulas muestra su cálculo real.
4. En **Comprobacion**, revisa que los estados sean `COINCIDE` o `SIN_BASE`. La tolerancia numérica es `max(1, |referencia|) × 10⁻⁹`; no se redondea el dato original para forzar coincidencias.
5. Los gráficos son objetos editables de Excel enlazados a rangos del mismo libro. Puedes cambiar su aspecto o modificar entradas azules en una copia para experimentar. Los cambios locales no actualizan el reporte guardado; una diferencia con su referencia aparece como `REVISAR`.

Las fórmulas se almacenan con nombres internos OOXML, por ejemplo `SUM`; Excel en español las presenta como `SUMA`. El libro solicita recálculo automático al abrir y conserva valores calculados en caché para lectores sin motor. No contiene macros ni enlaces a otros archivos.

## Contenido y fidelidad

| Hoja / resultado | Cálculo y representación |
| --- | --- |
| `Q…`: pregunta | Frecuencias, bases explícitas, proporciones y porcentajes de 0 a 100. Barras, columnas, circular y anillo según la selección del reporte. |
| Pregunta múltiple | Se conservan los envíos únicos como base propia; sumar selecciones calcula menciones. Los circulares distribuyen menciones. Los porcentajes por envío pueden superar 100 al sumarse. |
| Resumen numérico | Frecuencias ponderadas, media, varianza y desviación muestrales, cuantiles tipo 7, rango y CV únicamente cuando el protocolo lo permite. La moda identifica todos los empates con repetición. |
| Distribución numérica | Histograma con intervalos congelados, polígono y ojiva. La caja se construye con series XY nativas para conservar Q1, mediana, Q3 y bigotes mínimo/máximo, sin sustituirlos por otro algoritmo de valores atípicos. |
| `C…`: comparación | Totales, esperadas, porcentajes por fila/columna/total, aportes y residuos. Mapa de calor mediante formato condicional nativo y gráficos agrupados/apilados. |
| Inferencia | p mediante `CHIDIST` y crítico mediante `CHIINV`, grados de libertad, V y decisión solamente si el reporte congelado ejecutó la prueba. Se preservan las restricciones y advertencias exploratorias. El Excel no habilita una prueba suspendida. |
| `A…`: gráficos avanzados | Radar con base sustantiva por criterio y `NO_SABE` separado; dispersión, series y tabulación cuando la captura dispone de esos resultados. Las series incompletas no se rellenan. |
| Tabulación múltiple | Frecuencias de combinaciones y porcentajes con bases distintas. Las medias y bases únicas que no pueden reconstruirse desde los agregados permanecen como referencias: no se promedian medias ni se inventan sumas. |
| `T…` / `TXT…` | Textos o codificaciones temáticas únicamente cuando están seleccionados en el reporte. |
| `Referencias` / `Datos_congelados` | Corte, origen, protocolo y huellas, además de la tabla técnica equivalente al CSV. La protección sin contraseña evita cambios accidentales; no cifra el libro. |

Los estratos se mantienen separados. Cero, ausencia, `NO_APLICA` y `NO_SABE` conservan su significado. Los insumos son agregados congelados, no microdatos reconstruidos ni una afirmación de independencia de personas o empresas. El archivo reproduce resultados del corte; no constituye aprobación institucional.

Las fórmulas generadas son de confianza de la aplicación. Los textos de participantes, incluso los que empiezan por `=`, se escriben como texto literal. El importador de respuestas mantiene sus restricciones sobre fórmulas: este libro analítico no es una plantilla para reimportar respuestas. Las otras exportaciones tabulares y los libros embebidos en Word conservan su contrato propio.

## Verificación reproducible

```powershell
.\mvnw.cmd test "-Dtest=ReportExcelExportTest,ReportExportTest,ReportWordExportTest,LiveResultsIntegrationTest,WorkspaceResultsIntegrationTest"
```

Las pruebas recalculan las fórmulas con Apache POI 5.5.1, validan los gráficos contra sus esquemas OOXML y contrastan la hoja de comprobaciones con el backend. Como POI no implementa las funciones antiguas `CHIDIST` y `CHIINV`, el evaluador de pruebas las incorpora mediante Apache Commons Math 3; el backend utiliza Apache Commons Statistics. Estas dependencias son exclusivamente de pruebas: el servidor genera OOXML sin incorporarlas al runtime.

Se cubren categorías múltiples, selección de textos, ceros, ausencia de datos, un solo valor, valores repetidos y negativos, cuantiles ponderados, varianza, inferencia habilitada/exploratoria/suspendida y gráficos vinculados a rangos. Las pruebas de integración comprueban descargas protegidas y estabilidad después de nuevos envíos.

La generación adicional desde los JSON privados del manual es optativa mediante `-Dexcel.privateExamples=true`. Verifica sus huellas antes de generar los dos archivos `*-formulas.xlsx` y sus comprobantes `*-verificacion-formulas.json` en `data/private/manual-con-archivos/descargas/`. No incorpora datos de campo al historial.

Límite de esta ejecución: el recálculo y la estructura se comprobaron con el motor independiente; la revisión visual y el recálculo en Microsoft Excel quedan pendientes porque la instalación local abre un asistente de activación. No se modificó su licencia. Otros lectores pueden representar los gráficos con diferencias visuales.

Referencias de formato: [fórmulas OOXML de Microsoft](https://learn.microsoft.com/en-us/office/open-xml/spreadsheet/working-with-formulas) y [evaluación de fórmulas de Apache POI](https://poi.apache.org/components/spreadsheet/eval.html).
