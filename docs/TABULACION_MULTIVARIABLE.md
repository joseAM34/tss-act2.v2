# Tabulación cruzada de dos a cuatro variables

Autorizada por el usuario el 16 de noviembre de 2026. Se incorpora en **Personalizar reporte → Tabulaciones cruzadas**. El resultado de la tabulación es descriptivo. Las pruebas de relación entre las preguntas están en **Resultados → Relacionamiento** (ver más abajo). Los cruces bivariados y sus diagnósticos existentes se conservan.

## Configuración y límites

- Entre dos y cuatro variables distintas **en total**, contando la magnitud numérica opcional.
- Categorías nominales de selección única o múltiple; hasta una magnitud numérica, colocada al final. También admite una categoría y una magnitud (resumen por grupos).
- La primera categoría define filas, la segunda columnas, y la tercera/cuarta definen capas. El editor conserva el orden en que se marcan las categorías.
- Máximo 2500 combinaciones teóricas, producto de las cantidades de opciones categóricas, incluidas las que tienen cero observaciones. Se muestra el tamaño antes de calcular y se rechaza el exceso tanto en Java como en JavaScript.
- Se admiten magnitudes originales y conversiones numéricas ya revisadas mediante los diccionarios existentes. No se interpretan libremente textos ni se crean equivalencias nuevas desde esta pantalla.

## Unidad, bases y estados

La unidad sigue siendo **un envío**, sin deduplicar personas/empresas ni afirmar independencia. Para un envío con respuestas múltiples se forma el producto de sus selecciones distintas. Cuenta una sola vez en cada combinación, aunque una misma opción aparezca repetida en el valor fuente.

Cada combinación conserva frecuencia de envíos, porcentaje sobre envíos con todas las categorías válidas y porcentaje sobre el total de pertenencias a combinaciones (menciones de combinaciones). La primera base puede producir una suma mayor de 100 % con selección múltiple; la segunda suma 100 % cuando existe base. Un cero observado se conserva; un porcentaje sin base permanece ausente.

Con magnitud numérica se muestran base válida, cantidad sin valor numérico y media por combinación. La media general usa una sola vez cada envío con todas las categorías válidas y una magnitud finita. No promedia medias de grupos ni multiplica observaciones por las selecciones múltiples. Las magnitudes ausentes/pendientes no se sustituyen por cero.

`NO_SABE` conserva su opción nominal. `SIN_RESPUESTA`, `NO_APLICA`, estados no registrados y preguntas no recolectadas en una versión no se inventan como opciones. Se excluyen de la base categórica y se muestran sus conteos por campo. Los conteos de estados pueden coincidir en un mismo envío y no se suman para obtener el número de excluidos. En los conjuntos totales, la ausencia de una pregunta en una versión mantiene `NO_RECOLECTADA_EN_VERSION`; fuera de ellos, un estado ausente se identifica como `ESTADO_NO_REGISTRADO`, sin inferir un estado histórico.

Los cortes totales conservan, además del descriptivo total, tabulaciones y bases separadas por origen observado. No se atribuye comparabilidad institucional, independencia ni representatividad.

## Representaciones, respaldo y registro

La pantalla tiene acceso propio desde Personalizar, controles a la izquierda y vista previa independiente a la derecha, que se actualiza al elegir las variables. La tabla larga conserva todas las combinaciones; las matrices por capas muestran frecuencias observadas. El reporte incluye barras de frecuencias y, si hay magnitud, puntos de medias por categoría y series de color para las demás categorías. La tabla permite verificar las bases de cada punto. No son puntos individuales ni una regresión.

En **Resultados → Tabulaciones** (28 de diciembre de 2026) la vista previa añade dos gráficos:

- **Barras agrupadas o apiladas.** Un botón cambia entre las dos. Las cifras y los colores son los mismos; en las apiladas la cantidad va dentro del tramo si cabe.
- **Puntos: cada punto es un envío.** Aparece con una o dos categorías y una magnitud. La primera categoría va abajo, la segunda da el color y la magnitud es la altura. Los puntos iguales se abren hacia los lados para que se vean todos. La línea y el número debajo de cada categoría son su promedio. Desde el cuarto grupo cambia también la forma del punto.

`POST …/resultados/consulta/preview` devuelve los puntos aparte del resultado (`points`): categoría, color, valor y cantidad, ordenados por categoría y valor, sin identificadores ni orden de recepción. El promedio por categoría lo calcula el servidor. No entran en la huella, no se guardan y no salen en los reportes, en Word ni en Excel; `calculate` y el protocolo no cambian. Con selección múltiple un envío puede aparecer en más de un punto, y la pantalla lo avisa.

Las definiciones se conservan como `Advanced(type="tabulation", questions=[...])`, aprovechando la configuración de reportes y plantillas existente. Se pueden editar, quitar o excluir. El respaldo local contiene únicamente identificadores de preguntas, títulos, comentarios y elecciones, incluidos los del editor de tabulación; no contiene matrices, respuestas ni credenciales. El límite anterior de cien elementos avanzados continúa aplicándose. No hay migración de esquema.

`POST /admin/reportes/personalizar/preparar` añade una fuente `TABULACION_MULTIVARIABLE_V1` con diccionario elegible, celdas codificadas/numéricas, estados, origen y contexto, vinculada al análisis y su huella. Se excluyen contactos, nombres identificativos y textos originales. La huella SHA-256 se comprueba antes de entregar la fuente al Web Worker. La consulta `metadataOnly=true` conserva su respuesta ligera y no descarga esa matriz.

La fuente y los cálculos viven en memoria de la pestaña, sujetos al límite de preparación existente de 24 MB. Tras descargarlos se pueden crear otras combinaciones sin red ni nuevos POST. Cerrar la pestaña conserva la definición respaldada, pero exige preparar nuevamente los datos para reconstruir sus cálculos. No se promete persistencia offline de respuestas cifradas en este incremento.

Generar/registrar requiere servidor y la sesión ADMIN con CSRF. El servidor reconstruye el cálculo desde el conjunto congelado y las revisiones numéricas verificadas; el navegador compara su tabulación con la revisión devuelta. Una diferencia bloquea el envío y conserva el borrador. El registro también verifica la huella esperada. Los reportes guardados se verifican desde sus fuentes/revisiones congeladas y no cambian al recibir nuevas encuestas. CSV/Excel conservan la proyección completa; Word conserva las tablas, bases, estados y medias, con gráficos editables de frecuencias y medias.

## Letras X, Y, Z y W

**Resultados → Tabulaciones** sirve para ver los datos: tablas, promedios y gráficos. X son las filas, Y las columnas, Z las capas y W un cubo por opción. Si hay una magnitud para el promedio, toma la letra que sigue. Las letras se usan **solo en los gráficos** de esta pantalla: las tablas llevan el nombre de cada pregunta. Los reportes todavía no las usan.

**Las tablas salen completas, como en los reportes:** una con todas las combinaciones, con una columna por pregunta y las respuestas repetidas agrupadas, y debajo una de frecuencias por cada valor de la tercera y la cuarta pregunta.

Con tres o cuatro categorías, **los gráficos** muestran un valor de Z a la vez, y uno de W, en 2D. Z se cambia con una barra deslizante o sus flechas, y W con botones. Al cambiar de valor:

- Los gráficos conservan la misma escala, para poder comparar un valor con otro.
- Las tablas no cambian.
- Los valores de Z o de W sin ningún envío no se recorren en los gráficos. La pantalla los nombra, para distinguir un cero de una omisión; en las tablas sí aparecen. Si en Z o en W queda un solo valor, un aviso explica que todos esos envíos respondieron lo mismo.

Es solo la forma de mostrarlo: el cálculo, lo que se guarda y los reportes conservan todas las combinaciones.

Si todos los envíos tienen el mismo origen, la pantalla lo nombra una vez y no repite las tablas «separadas por origen». Con dos o más orígenes sí las separa.

Las pruebas de relación (chi-cuadrado y barajado) están en **Relacionamiento**, también para tres y cuatro preguntas. Ver `CRUCES_GENERALES.md`.

## Verificación reproducible

En Tabulaciones, el selector **Datos cuantificables: originales o extraídos** identifica las magnitudes de texto como **Datos extraídos**. El desplegable para configurar cantidades ofrece las preguntas de texto no sensibles y abre su diccionario en otra pestaña. Al volver se invalida la preparación anterior; también se puede usar **Actualizar datos extraídos** para descargar las equivalencias guardadas. Una cantidad se utiliza para el promedio por combinación, sin convertirla automáticamente en categorías. La prueba `WorkspaceResultsIntegrationTest#extractedProfessionalYearsAreAvailableAfterRefreshingTabulationAndRemainFrozen` comprueba la activación posterior a crear el análisis, actualización de la fuente, promedio de años, pendientes excluidos y conservación del reporte registrado. `node scripts/verify-tabulation-browser.cjs --extracted` verifica su selección y gráficos offline con fixtures sintéticas.

Las magnitudes de la fuente de intercambio usan `numeric_encoding=DECIMAL_STRING_V1`: cadenas decimales explícitas que el motor convierte para calcular. Esto evita diferencias de huella entre `1.0` en Java y `1` al serializar JavaScript, incluidos exponentes y cero con signo. No permite interpretar textos de encuestados: la fuente solo codifica valores que ya eran numéricos y finitos. Los resultados siguen siendo números.

- `mvnw.cmd "-Dtest=MultivariableTabulationTest,WorkspaceResultsIntegrationTest,ReportTemplateManagementIntegrationTest,PhaseFiveVisualizationIntegrationTest" test` verifica conteos, límites, privacidad, estados, medias únicas, estratos, preparación protegida, escape de texto, registro congelado y exportaciones; genera fixtures sintéticas en `.codex-tmp`.
- `node scripts/verify-tabulation.cjs` contrasta el motor JavaScript y el protocolo real del worker con los resultados Java generados por la prueba anterior.
- `node --test --test-isolation=none src/test/js/*.test.js` incluye cuatro categorías, selección múltiple, ceros/ausencias, gráficos y límites.
- `node scripts/verify-tabulation-browser.cjs` usa Chrome local (o `CHROME_PATH`) y las fixtures de MockMvc para comprobar creación offline, orden de ejes, gráficos, textos escapados, respaldo sin respuestas, edición/exclusión/eliminación y verificación antes de registrar. Sus rutas de servidor son simuladas; la autorización y persistencia reales se comprueban con MockMvc/H2.

No se incorporan datos del PDF ni datos de campo a las fixtures. El documento original se conserva.
