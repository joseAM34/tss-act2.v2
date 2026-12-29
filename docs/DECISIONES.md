# Decisiones del proyecto

## 2026-11-16 — Excel calculable y gráficos nativos

El usuario autorizó ampliar el Excel de reportes para conservar fidelidad a los resultados e incluir fórmulas reales, ejercicios y gráficos nativos. Se genera exclusivamente desde el reporte congelado verificado, con referencias, denominadores y una hoja de comprobaciones; editar entradas es experimentación local. No se reconstruyen microdatos ni se habilita inferencia suspendida. Las medias de tabulaciones que no pueden recuperarse de los agregados quedan como referencia. El importador conserva su rechazo de fórmulas de origen; solo la aplicación escribe las fórmulas de exportación. La verificación independiente utiliza Apache POI y Commons Math exclusivamente en pruebas. Microsoft Excel local no pudo completar la verificación por su asistente de activación; no se modificó la licencia. Véase [alcance y uso](EXCEL_CON_FORMULAS.md).

## 2026-11-16 — Suplemento privado con archivos de importación

El usuario proporcionó dos libros externos para ampliar el manual con importación y gráficos de sus respuestas. Autorizó expresamente mostrar nombres, organizaciones y contactos en el manual local destinado a su ingeniero y compañeros. Las fuentes y las salidas con datos se mantienen fuera del historial, bajo `data/private`; el modo de generación rechaza una salida de archivos privados en el directorio público del manual.

La reproducción usa una base H2 aislada y conserva la aplicación habitual y los archivos originales. No se clasifican automáticamente los envíos como reales ni se inventa consentimiento histórico o independencia. Las columnas de Puntos y Comentarios de la plataforma se conservan en la fuente y no se cuentan como preguntas o envíos nuevos. Se añade generación opcional de capturas de importación, detalle individual autorizado, resultados, representaciones, comparaciones descriptivas, mapas de calor y radar compatible, con reportes y gráficos descargados. Reproducción sin rutas privadas incorporadas al repositorio: [PRUEBAS_NAVEGADOR_Y_MANUAL.md](PRUEBAS_NAVEGADOR_Y_MANUAL.md).

## 2026-11-16 — Manual ilustrado y recorridos completos con Playwright

El usuario autorizó implementar pruebas de navegador de los flujos completos y generar un manual de uso con capturas. Se utiliza una instancia Spring Boot real, puerto aleatorio y H2 en memoria exclusivo. El administrador se crea desde el formulario local con contraseña aleatoria efímera; no se utiliza la sesión ni la base abierta por el usuario. Los datos y archivos de ejemplo son ficticios; los envíos conservan origen no declarado y la recepción histórica no inventa consentimiento.

La ejecución correcta produjo 43 capturas y el manual en Markdown, HTML portátil, PDF y Word. El recorrido cubre configuración, autenticación, editor, publicación, participación pública, CSV, Excel de varias hojas, recepción histórica, discrepancias, diccionarios privados de términos y cantidades, resultados, corte, comparación, tabulación cruzada, plantilla, exportaciones, nuevas versiones, archivado, restauración, respaldo, eliminación de una encuesta ficticia y ambos cuestionarios predefinidos. Las trazas quedan excluidas de Git porque incluyen estado de sesión y formularios de prueba.

Se detectó y corrigió una superposición de las dos confirmaciones de importación: las etiquetas eran elementos inline y una interceptaba el clic de la otra. Se disponen como filas flexibles con casillas que no encogen; el recorrido comprueba separación a 1440 y 390 píxeles y marca ambas sin forzar clics. No se alteran validaciones, consentimiento ni versiones del instrumento.

La revisión visual del PNG exportado detectó una segunda superposición entre título y nombre del eje. Se amplía la reserva superior de las imágenes y se verifica la separación geométrica en el SVG descargado, conservando cifras y contexto. Pasaron el recorrido completo regenerado, 718 pruebas Java de la suite general y 94 JavaScript; los dos casos de navegador son de activación explícita y no se contabilizan como ejecutados por la suite ordinaria.

El manual y su registro distinguen evidencia de navegador, pruebas del backend y límites: no se presenta como auditoría exhaustiva, ejecución PostgreSQL, accesibilidad completa, simulación implementada o aprobación institucional. Ver [PRUEBAS_NAVEGADOR_Y_MANUAL.md](PRUEBAS_NAVEGADOR_Y_MANUAL.md).

## 2026-11-16 — Compatibilidad del catálogo de cargos de empleadores

Por solicitud del usuario se incorpora a la plantilla de empleadores la categoría observada `CALIDAD_SOFTWARE`, con la etiqueta literal «Control de calidad se software». La fuente exportada contiene «se», no «de»; se conserva esa escritura para coincidencia exacta y trazabilidad, sin agruparla con Técnico ni presentarla como opción original acreditada. La plantilla pasa a `2026-10-fuente-oficial-3` y admite diez selecciones. Las publicaciones y respuestas anteriores no se reescriben. Para una encuesta existente se utiliza la adaptación trazable del catálogo en un borrador y se reutiliza el archivo después de publicar la nueva versión. La comparación de la columna de cargos del archivo proporcionado comprueba 80 filas y ninguna etiqueta pendiente frente a esta plantilla; esto no equivale a confirmar la importación del lote.

Por el caso CP-C1-07 (DEF-I1-7) de la auditoría cruzada, la preparación para recolección de la encuesta de empleadores añade `cargo_informante` («Cargo o área de quien responde la encuesta», selección con Otro) después de «Sector», y `otro_cargo_informante` (texto que solo aparece con Otro). No se pide el nombre de la persona. La plantilla base sigue en `2026-10-fuente-oficial-3` e idéntica al Excel oficial, porque el importador exige una columna de origen para cada pregunta y no infiere estados de campos no recolectados: el histórico se importa en una versión base y las preguntas nuevas solo existen en las versiones de recolección. Se añaden al instalar «para recolección», al crear la versión siguiente de una publicación sin obligatorias y con el botón del borrador que aplica la obligatoriedad predefinida. Las respuestas históricas no registran el cargo y no se infiere.

## 2026-11-16 — Tabulación multivariable en personalización

El usuario autorizó tabulaciones descriptivas de dos a cuatro variables en total, incluyendo como máximo una magnitud numérica opcional, categorías simples/múltiples y un límite de 2500 combinaciones teóricas. Tienen acceso propio en Personalizar → Tabulaciones cruzadas, con controles a la izquierda, vista previa a la derecha y cálculo local sobre la captura descargada y recálculo/verificación del servidor al registrar. Se conservan ceros, estados, bases explícitas y estratos por origen; la media general cuenta envíos únicos, sin duplicar selecciones múltiples. La definición se respalda y puede reutilizarse como plantilla. La nueva inferencia chi-cuadrado multivariable queda para un incremento posterior; se conserva la inferencia bivariada existente. Alcance y verificación: [TABULACION_MULTIVARIABLE.md](TABULACION_MULTIVARIABLE.md).

## 2026-11-16 — Trabajo local y comprobación de cambios

El usuario autorizó evolucionar a trabajo offline cifrado, cálculos locales versionados,
capturas inmutables y sincronización de modificaciones pequeñas en segundo plano.
El backend conserva permisos, auditoría, recepción definitiva y verificación por revisión.
La comprobación de novedades se fija en 12 minutos con página visible y conexión, más
el botón «Verificar cambios» en el footer. No confundir guardado local, sincronización
y envío confirmado. El primer incremento implementa detección administrativa global
mediante revisión transaccional y ETag; no implementa todavía el modo offline completo.
Alcance, siguientes etapas y límites en [LOCAL_FIRST.md](LOCAL_FIRST.md).

El usuario autorizó preparación autónoma al entrar a Crear reporte, descargando lo
necesario y pausando al salir. Se incorpora paquete temporal en memoria con representaciones
compatibles, progreso inferior, pausa/reintento y proyección local de las cifras descargadas.
El cierre/recarga todavía requiere servidor; no se presenta como persistencia offline
cifrada terminada. Generar conserva verificación y confirmación en backend.

Se añade, por autorización del usuario, aviso de sesión/conexión dentro del editor,
login en otra pestaña y recuperación explícita del CSRF para la misma cuenta, sin
recargar ni reenviar guardados automáticamente. Esto preserva el trabajo abierto;
no equivale a persistencia offline cifrada tras cerrar el navegador.

El usuario autorizó implementar cálculos offline. Se incorpora motor local versionado
para nuevas comparaciones nominales de selección única sobre la captura descargada,
sin contactos ni identificadores de envíos. Añadir es una operación de borrador local;
al generar, el backend verifica y registra mediante sus cálculos y huellas. Se conserva
la distinción de categorías/faltantes, aplicabilidad, aproximación exploratoria y
ausencia de aprobación institucional automática. Alcance y evidencia en LOCAL_FIRST.md.

## 2026-11-04 — Vocabulario de frecuencias del documento de referencia

El usuario solicita utilizar términos que pueda reconocer en el documento. Se unifican frecuencia absoluta (fi), relativa (hi), acumulada (Fi) y porcentaje, con una explicación breve del denominador. Las columnas sobre selecciones se muestran únicamente en selección múltiple. Se conservan valores congelados, bases, estados y contratos de datos. Alcance y verificación: [TERMINOS_TABLAS.md](TERMINOS_TABLAS.md).

## 2026-11-04 — Prompt específico para duraciones escritas

El usuario solicita un apartado para generar prompts de coincidencias numéricas de respuestas textuales en años. Se incorpora un generador local con unidades de origen/destino, incorporación explícita de respuestas y salida propuesta en JSON, separado del diccionario temático. Este paso prepara la propuesta; todavía no importa conversiones ni modifica matrices, originales o estadísticas. Recorrido, límites y verificación: [PROMPT_NUMERICO.md](PROMPT_NUMERICO.md).

## 2026-11-04 — Análisis univariado ampliado en Resultados e informes

El usuario precisó que desea tablas separadas de tendencia central, dispersión y posición con fórmula y resultado, sin columna de interpretación. Se aplica a las magnitudes compatibles en Resultados y HTML/PDF/Word, usando los valores congelados; no modifica los resultados ni sus huellas.

El usuario autorizó ampliar ambos recorridos a partir de su referencia de presentación. Se incorporan medidas, frecuencias exactas y agrupadas, acumulados, polígono y ojiva para magnitudes enteras con unidad declarada. El backend calcula la proyección desde fuentes congeladas; un marcador explícito conserva la verificación de reportes y cortes anteriores. No se aplica CV a años calendario ni se infiere representatividad o calidad. Alcance y convenciones: [UNIVARIADA_AMPLIADA.md](UNIVARIADA_AMPLIADA.md). Sin migraciones ni despliegue.

## 2026-10-29 — Tablas anchas en páginas horizontales

El usuario solicita orientación horizontal para tablas grandes exclusivamente en Word y PDF. Las tablas de seis o más columnas cambian de orientación en sus propias páginas/secciones; las tablas pequeñas y el contenido posterior conservan vertical. No se rota el texto ni se cambian datos o la pantalla. Implementación y verificación en [Word](EXPORTACION_WORD.md) y [PDF](EXPORTACIONES_REPORTES.md). Sin dependencias ni migraciones nuevas; sin push ni despliegue.

## 2026-10-27 — Recuperación local del personalizador

Ante la pérdida de edición por fallos del servidor, se incorpora [respaldo local de la personalización](RECUPERACION_REPORTES.md), separado por cuenta, análisis congelado y revisión de plantilla. Conserva configuración y textos administrativos, no respuestas ni resultados; el backend vuelve a verificar la vista previa antes de guardar o generar. La dirección de recuperación no depende de la sesión temporal de edición y mantiene ADMIN y comprobación de revisión. La copia caduca a los siete días y se elimina tras guardar correctamente o descartarla explícitamente. Sin cambios de esquema, push ni despliegue.


## 2026-10-29 — Hipótesis y detalle visible de chi-cuadrado

El usuario autorizó mostrar hipótesis, frecuencias esperadas separadas, aportes y residuos de Pearson por celda y fórmulas explicadas. Se presenta el detalle derivado de cruces verificados, sin modificar sus resultados ni huellas históricas. Se distingue suma diagnóstica de prueba ejecutada y no se concluye asociación cuando la prueba está bloqueada. Incluido en pantallas y exportaciones de reportes, con fórmulas, límites y verificación descritos en [CHI_CUADRADO_DETALLE.md](CHI_CUADRADO_DETALLE.md).

## 2026-10-29 — Perfil descriptivo para respuestas compatibles

El usuario autorizó aplicar los descriptivos compatibles del ejemplo de calidad y validación a las respuestas. Se añade `PERFIL_DESCRIPTIVO_V1` como proyección calculada en el backend desde el conjunto verificado, con frecuencias, medidas numéricas, intervalos, P90, posibles atípicos, polígono y ojiva. Las categorías no reciben puntajes y el CV exige condiciones de aplicabilidad. Resultados y los reportes nuevos muestran las medidas y conservan los estratos; los históricos mantienen sus contratos y huellas. No se adopta automáticamente el muestreo, las conclusiones ni los números inconsistentes del ejemplo. Convenciones, exportaciones y verificación: [PERFIL_DESCRIPTIVO.md](PERFIL_DESCRIPTIVO.md).

## 2026-10-29 — Exportar respuestas originales desde Resultados

El usuario solicitó CSV y Excel con la estructura de preguntas por columnas y envíos por filas de su ejemplo de Google Forms. Se incorpora una descarga administrativa explícita, separada de las matrices ordinarias, que conserva todas las preguntas y respuestas originales del total o corte cargado, incluyendo textos y etiquetas de opciones. Mantiene estados en columnas separadas, miembros y huellas, versiones incompatibles sin fusionar, recepción identificada como tal y acceso ADMIN con CSRF y confirmación de contenido personal. No se guarda el Excel privado ni datos de campo en el historial. Alcance y límites de reimportación: [EXPORTACION_RESPUESTAS.md](EXPORTACION_RESPUESTAS.md).

## 2026-10-29 — Eliminar análisis acumulados de reportes

El usuario autorizó quitar las entradas acumuladas de «Crear desde un análisis». Cada entrada ofrece Eliminar y una confirmación que informa cuántos reportes guardados asociados se borrarán definitivamente. La operación exige ADMIN, CSRF, confirmación explícita y pertenencia a la encuesta y versión seleccionadas. Conserva respuestas originales, conjuntos preparados, cortes, cruces y plantillas; registra la eliminación en la auditoría existente. La confirmación incluye una huella del análisis y de sus reportes: si se genera otro reporte antes de confirmar, se exige revisar el estado nuevo. La generación y la eliminación coordinan el bloqueo del análisis. No se elimina ninguna entrada automáticamente ni se modifica el esquema.

Verificación: 18 de 19 pruebas de `SurveyWorkspaceIntegrationTest` y `ReportTemplateManagementIntegrationTest` pasaron, incluidas las nuevas de eliminación, autorización, CSRF, versión, conservación de fuentes y confirmación desactualizada. La prueba `reportTemplateReturnsToSurveyAndSavesRevisionWithoutChangingData` espera el campo anterior `workspaceVersionId`, mientras el selector de fuentes existente usa `versionId`; ese flujo no se modificó en este incremento.

## 2026-10-19 — Lecturas agrupadas para la vista previa de reportes

Ante el aviso de tiempo de espera se agrupan las lecturas de capturas, procedencia y diccionarios, manteniendo miembros y huellas del corte y las verificaciones de integridad. Los ámbitos de lectura no sobreviven a la operación. Se añade reintento explícito sobre la misma configuración. Mediciones locales, pruebas y límites: [RENDIMIENTO_REPORTES.md](RENDIMIENTO_REPORTES.md).

## 2026-10-19 — Word editable para reportes

El usuario autorizó exportar reportes a DOCX con textos y tablas editables y gráficos nativos con datos incorporados. La descarga usa el reporte verificado y congelado, conserva selección de contenido, advertencias sensibles y acceso ADMIN. Los mapas de calor se entregan como tablas coloreadas y las cajas como tablas de cinco valores, con aclaración explícita; no se convierten gráficos en capturas de pantalla. La paginación puede variar respecto al PDF. Véase [EXPORTACION_WORD.md](EXPORTACION_WORD.md).

## Generador visual de reportes: prototipo

Fecha: 2026-10-17. El usuario autorizó el paso 1 del nuevo [generador con personalización y vista previa](GENERADOR_REPORTES_PROPUESTA.md). Tras la corrección del usuario, la maqueta separa inicio, Personalizar, listado/editor de preguntas, listado/editor de comparaciones y presentación. Cada editor previsualiza solo su contenido. Cada pregunta tiene tabla y gráfico predeterminados; conserva preguntas agrupadas con casillas, compatibilidad indicada con texto/color, comparaciones nombradas y plantilla opcional. Usa fixtures identificadas y no modifica la aplicación ni Neon. La compatibilidad técnica no concede independencia o aprobación institucional. Se conservan las guías útiles y los prototipos en el repositorio; exportaciones, secretos y evidencia temporal siguen excluidos.

## Rediseño: verificación del recorrido, paso 7

Fecha: 2026-10-16. Autorizado por el usuario con «luz verde» y «sigue con el paso 7». Se incorpora una prueba HTTP encadenada de creación, edición, publicación, recepción pública, importación revisada, guardado y exportación, con reintentos y conservación de v1 tras activar v2. La [aceptación técnica](ACEPTACION_REDISENO.md) registra 522 pruebas Java en H2 y 522 en la ejecución con PostgreSQL temporal, 11 JavaScript y 51 vistas de Chrome. No se cambia el protocolo ni se otorgan aprobaciones institucionales. La verificación con fixtures no sustituye una prueba con usuarios o un despliegue. Sin cambios de esquema, commit, push o despliegue.

## Rediseño: exportaciones, paso 6

Fecha: 2026-10-15. Autorizado por el usuario con «luz verde». Se implementan [exportaciones del reporte general](EXPORTACIONES_REPORTES.md): PDF mediante el diálogo nativo del navegador, PNG/SVG con contexto del mismo corte y CSV/Excel generados en Java desde el reporte congelado verificado. Se mantienen ADMIN, ausencia de caché, fuentes y huellas; no se recalculan estadísticas en el navegador. Sin dependencias o migraciones nuevas. El paso 7 queda pendiente.

## Rediseño de experiencia: resultados actualizados, paso 4

Fecha: 2026-10-15. El usuario autorizó «luz verde» tras el asistente. Se implementa [RESULTADOS_ACTUALIZADOS.md](RESULTADOS_ACTUALIZADOS.md) para versiones del editor con configuración explícita de variables: lectura consistente y verificada cada 30 segundos, orígenes separados, fechas inclusivas en La Paz, gráficos/tablas del mismo cuadro y cruce descriptivo elegido. No se concede independencia estadística ni aprobación institucional automáticamente.

Los GET no crean conjuntos ni análisis. Guardar este corte conserva la selección y fecha vistas, con revisión de huella y serialización por versión para reutilizar cortes idénticos. Recibir nuevos envíos no modifica reportes guardados ni el corte solicitado. Un cambio de configuración o una fuente no verificable impide sustituir silenciosamente el resultado. Los originales UMSS mantienen el protocolo por conjuntos del estudio y su alcance distinto; no se les atribuye actualización automática no implementada. Sin migraciones, commit, push o despliegue.

## Rediseño de experiencia: asistente de importación, paso 3

Fecha: 2026-10-15. El usuario autorizó «luz verde» después del paso 2. Se implementa [ASISTENTE_IMPORTACION.md](ASISTENTE_IMPORTACION.md): propuestas automáticas revisables, lectura inequívoca y discrepancias por fila/pregunta/valor. La instrucción del usuario sustituye la exigencia rutinaria del importador de redactar dos justificaciones por lote: el formulario nuevo registra dos casillas con declaraciones versionadas, actor, fecha, huella y referencia documental opcional.

No se inventa consentimiento de participantes ni aprobación institucional. La aceptación se comprueba en la columna de la fuente, y una revisión sin marcar queda pendiente. Los formatos, metadatos y opciones ambiguos se informan sin atribuirles equivalencia automáticamente. Las lecturas exactas anteriores y sus revisiones/huellas se conservan; no hay cambios de esquema. Los siguientes pasos mantienen resultados actualizados y nuevas exportaciones. Se conserva el trabajo local sin commit, push o despliegue.

## Rediseño de experiencia: espacio por encuesta, paso 2

Fecha: 2026-10-15. Tras la maqueta del paso 1, el usuario autorizó «paso 2 luz verde». Se implementa el espacio real por encuesta y versión, documentado en [ESPACIO_ENCUESTAS.md](ESPACIO_ENCUESTAS.md). El inicio administrativo pasa a Mis encuestas; el panel anterior conserva acceso como herramienta general del estudio.

El contexto se transporta en enlaces y se obtiene de referencias persistidas al abrir herramientas, sin selección global en sesión. Versiones y orígenes se mantienen separados; borradores y publicaciones cerradas muestran las acciones que corresponden a su estado. Crear una variante copia estructura y referencia de origen a otra encuesta sin copiar respuestas ni conceder aprobaciones. Los originales y los conjuntos del protocolo UMSS no se convierten ni se presentan como resultados exclusivos de una versión nueva.

Este paso no elimina evidencia exigida en importaciones ni implementa actualización automática o nuevas exportaciones. Se reutilizan las operaciones existentes con ADMIN, CSRF, escapes, conservación de capturas y salidas sin caché. No hay migraciones ni cambios de datos por visitar las pantallas. Se mantiene el trabajo local sin commit, push ni despliegue.

## Segundo incremento local: vista previa y publicación

Fecha: 2026-10-14. El usuario autorizó «al paso 2 pasemos» después de probar el editor. Se implementan preview administrativa sin capturas, publicación fija, sucesora de la misma encuesta y cierre, conservando la instrucción de trabajar localmente sin push. La [guía](PUBLICACION_ENCUESTAS.md) registra migración V8, separación de aprobación institucional, enlaces informativos sin recepción todavía y verificación. La recepción dinámica, análisis configurables e informes mantienen su alcance posterior; no se modifican respuestas/capturas/huellas históricas ni la configuración privada.

## Incremento local de encuestas dinámicas

Fecha: 2026-10-14. Después de revisar el diagnóstico, el usuario autorizó cambios **primero en local, con push posterior y por pasos**. El alcance inicial es el editor de borradores: crear, copiar, editar y ordenar secciones/preguntas con los tipos existentes; no incluye publicación, nuevas respuestas, análisis genérico, importación o reportes. El [plan](ENCUESTAS_DINAMICAS_PLAN.md) y la [guía del incremento](EDITOR_BORRADORES.md) registran arquitectura, archivos, migración V7, validación y siguientes etapas. No se modifican definiciones, respuestas ni huellas históricas. Las comprobaciones usan H2 y PostgreSQL temporales, sin conectar a Neon ni hacer push/despliegue.

Estado: cuestionarios, preparación de datos, motor estadístico y visualización de fase 5 implementados y verificados técnicamente. El instrumento institucional definitivo, reportes y simulación siguen pendientes. La evidencia y los límites se registran en `docs/ACEPTACION_DATOS.md`, `docs/ACEPTACION_ESTADISTICA.md` y `docs/ACEPTACION_VISUALIZACION.md`.

## Encuesta de empleadores: criterios únicos

Fecha: 2026-10-13.

El usuario indicó: «si no las repitas».

En la sección «Formación y perfil profesional» del PDF, los diez criterios aparecen dos veces entre las páginas 18 y 20. La aplicación mostrará cada criterio una sola vez y almacenará una respuesta por criterio en cada encuesta. Los análisis contarán cada criterio una sola vez.

La siguiente tabla resume los criterios para identificarlos y documentar sus ubicaciones. Al implementar la encuesta se utilizará el texto de su primera aparición en el PDF.

| Criterio resumido | Primera aparición | Repetición que se omitirá |
| --- | --- | --- |
| Confianza en la UMSS como formadora de profesionales | 18 | 19 |
| Correspondencia del título con la formación y competencias | 18 | 19 |
| Consulta regular a empleadores sobre el perfil y competencias | 18 | 19 |
| Conocimiento del perfil profesional y las competencias de egreso | 18 | 19 |
| Coherencia del perfil declarado con el desempeño laboral | 18 | 20 |
| Formación para un desempeño profesional destacado e integral | 18 | 20 |
| Incorporación de la opinión de empleadores en prácticas, pasantías y titulación | 19 | 20 |
| Competencias laborales demostradas por los titulados | 19 | 20 |
| Valores y actitudes profesionales demostrados por los titulados | 19 | 20 |
| Participación del empleador en evaluación o retroalimentación | 19 | 20 |

El PDF original se conserva como fuente documental.

## Acceso a las encuestas y al panel

El usuario indicó que cualquiera puede acceder a las encuestas, y que las respuestas y las demás funciones deben requerir contraseña.

- Las encuestas a titulados y empleadores serán públicas y podrán responderse sin iniciar sesión.
- La consulta de respuestas, estadísticas, reportes, exportaciones y administración requerirá autenticación.
- El backend verificará la autorización de acceso a los datos y operaciones del panel.

## Arquitectura

La aplicación es monolítica con backend, conforme a la solicitud del usuario. Al autorizar el comienzo del desarrollo se adoptó la base técnica recomendada: Java 21, Spring Boot, Thymeleaf, Maven y PostgreSQL. H2 se utiliza para pruebas y desarrollo local.

El primer incremento comprende cuestionarios de borrador, persistencia, autenticación administrativa, consulta de respuestas y exportación CSV. Las propuestas del instrumento se documentan en `docs/INSTRUMENTO.md`.

## Repositorio

El usuario proporcionó `https://github.com/joseAM34/tss-act2.v2.git` como destino remoto. Se utiliza un único repositorio para backend, interfaz y documentación, con `main` como rama principal y `origin` como remoto.

## Inicio de la aplicación

El usuario prefiere configurar e iniciar la aplicación mediante comandos explícitos. El procedimiento principal ejecuta `.\mvnw.cmd "-Dspring-boot.run.profiles=dev" spring-boot:run` tanto en CMD como en PowerShell. `scripts/iniciar.ps1` queda como atajo opcional que solo invoca Maven; no solicita credenciales ni modifica variables de entorno. La configuración de certificados se establece manualmente si resulta necesaria.

## Persistencia del administrador

Fecha: 2026-10-13.

El usuario señaló que el inicio resultaba extraño porque los datos del administrador no se guardaban en la base de datos. La cuenta administrativa pasa a guardarse en la tabla `administrator`, con usuario y hash BCrypt irreversible de la contraseña. Esta cuenta utiliza el rol `ADMIN`. No se guarda la contraseña original ni se proporciona una contraseña predeterminada.

- En desarrollo local, cuando no hay administrador, el login dirige a `/configuracion-inicial`. El formulario permite elegir usuario y confirmar la contraseña, de al menos 12 caracteres y hasta 72 bytes UTF-8. `admin` es una sugerencia editable.
- La creación inicial admite una sola cuenta. Cuando ya existe, se inicia sesión con las credenciales almacenadas y no se permite otra creación inicial.
- La cuenta persiste entre reinicios con la misma base de datos. Las variables anteriores `ADMIN_USERNAME` y `ADMIN_PASSWORD` ya no se utilizan ni se importan: la cuenta anterior estaba en memoria y debe crearse desde el formulario al actualizar.
- H2 se limita a desarrollo local y pruebas. La base de desarrollo y PostgreSQL mantienen cuentas y respuestas independientes.
- El inicio normal con PostgreSQL mantiene públicas las encuestas y deshabilita la configuración inicial web. Para crear la primera cuenta se utiliza explícitamente el perfil `setup`, que conecta a PostgreSQL, escucha en `127.0.0.1` y habilita la configuración únicamente desde la máquina local. Tras crearla se detiene la aplicación y se reinicia sin ese perfil.
- La configuración de la conexión a PostgreSQL continúa mediante variables de entorno. La contraseña de la conexión y la del administrador del panel tienen funciones distintas.

La administración de varias cuentas y la recuperación de contraseñas quedan pendientes de un incremento posterior.

## Fase 2: cuestionarios y criterios de aceptación

Fecha: 2026-10-13.

El usuario autorizó completar la fase 2 («entonces hazlo»). Las instrucciones documentales del archivo de requisitos se incorporan como referencia; la autorización previa para desarrollar sigue vigente. La correspondencia de preguntas, reglas y criterios se registra en `docs/ACEPTACION_CUESTIONARIOS.md`.

El usuario eligió expresamente las siguientes reglas para el nuevo borrador:

- **Materias de poca utilidad:** hasta dos selecciones. La pregunta es opcional. El campo complementario «otra asignatura» no suma al conteo, igual que el complemento de materias útiles; esta última sigue admitiendo exactamente cinco selecciones cuando se responde.
- **Vida profesional y tiempo desempleado:** meses completos para ambos campos. El tiempo desempleado no puede superar la vida profesional; si se informa desempleo debe informarse también vida profesional. Se conservan los ceros como valores válidos y las preguntas siguen siendo opcionales.
- **Datos generales:** edad en años completos; género con Hombre, Mujer, Otro y Prefiero no responder. Ambos son opcionales en este borrador. Los topes de edad 0–120 y tiempo 0–960 meses son límites técnicos provisionales documentados, no catálogos ni límites de elegibilidad tomados del PDF.
- **Competencias:** incorporar el borrador propuesto con seis técnicas (desarrollo de software, bases de datos, redes, seguridad, análisis de datos y gestión de proyectos) y seis transversales (comunicación, resolución de problemas, pensamiento crítico, aprendizaje, trabajo en equipo y ética). Se mide la adecuación percibida de la formación a las demandas del trabajo actual o anterior relacionado con Sistemas, con cinco categorías de Nada adecuada a Muy adecuada y una categoría independiente «No puedo valorar». No se calcula automáticamente una brecha ni una puntuación.
- **Filtro de experiencia:** experiencia relacionada con Sistemas, experiencia solo en otras áreas o ninguna experiencia. Permite responder la trayectoria de quienes hoy están desempleados y excluye preguntas que requieren una experiencia inexistente.

La versión `2026-10-borrador-2` utiliza `meses_vida_profesional`, sin reutilizar el código anterior `anios_vida_profesional` con una unidad diferente. Las respuestas ya guardadas mantienen sus códigos, enunciados y unidades originales. Una eventual conversión analítica deberá ser explícita y trazable.

Los ajustes de obligatoriedad, de los campos condicionales y del enunciado incompleto de concordancia se documentan en la matriz como adaptaciones del borrador. Las competencias y la concordancia utilizan el mismo referente laboral. El acceso público a los formularios y la lista de diez criterios únicos de empleadores conservan las decisiones anteriores.

Los nuevos envíos registran por separado `CON_VALOR`, `SIN_RESPUESTA` y `NO_APLICA` para cada pregunta de su versión. «No sabe» y «No puedo valorar» son respuestas con valor nominal, independientes de una falta de respuesta. La migración no inventa estados de las respuestas históricas.

Tras guardar completamente un envío se muestra su referencia en la sesión del participante. Un reintento del mismo formulario conserva esa referencia. La referencia no permite consultar públicamente las respuestas ni los contactos.

Estas elecciones autorizan el borrador de la aplicación. La aprobación institucional del instrumento, la elegibilidad UMSS, el tratamiento de contactos y las reglas analíticas definitivas siguen registrados para la revisión metodológica.

## Fase 3: modelo de datos y Data Wrangling

Fecha: 2026-10-13.

El usuario autorizó implementar la fase 3. El documento `03_DATOS_Y_DATA_WRANGLING.md` se conserva como fuente de diseño; su instrucción de limitarse a documentación no reemplaza la autorización actual. Las decisiones técnicas y su correspondencia con el código se mantienen en `docs/DATOS_Y_WRANGLING.md`; la cobertura y las pruebas se registran en `docs/ACEPTACION_DATOS.md`.

El usuario aceptó que los envíos se reciban con origen `NO_DECLARADO` y que el administrador los clasifique después como `REAL` o `SINTETICO`. La clasificación registra quién revisó, cuándo y por qué; el servidor no toma como cierta una declaración de origen enviada por un participante público. No se atribuye retrospectivamente origen real o sintético a los históricos sin revisión.

El estudio y las versiones del cuestionario tienen un estado separado de esa clasificación. El instrumento actual continúa en `BORRADOR`; el modo `OFICIAL` exige estudio y versión `APROBADA`, y la aplicación no declara esa aprobación institucional por arrancar o ejecutar el pipeline. Una clasificación `REAL` no demuestra por sí sola elegibilidad UMSS ni independencia de observaciones.

Las entradas nuevas conservan metadata de estudio e instrumento, definición congelada, huella canónica y captura aceptada. Las anteriores conservan sus valores y unidades originales; cuando falta información para reconstruir la definición, los estados o la captura íntegra, el procesamiento registra esa limitación. No se rellena esa falta usando el catálogo actual.

Una operación de reintento con el mismo contenido aceptado devuelve el mismo envío. Si utiliza la misma clave con contenido diferente, devuelve conflicto HTTP 409 y conserva la respuesta previa, sin sobrescribirla. Las respuestas distintas con correo o nombre coincidente no se eliminan automáticamente; la política de varias participaciones y la unidad de análisis de empleadores siguen pendientes.

Las correcciones y las revisiones de origen conservan un historial. La codificación manual de textos se asocia a un libro de códigos y a una revisión; no convierte automáticamente un texto en puntaje ni reescribe el original. Cada ejecución identifica las revisiones, reglas, versiones y capturas que utilizó.

Los conjuntos de preparación mantienen separado el origen real, sintético y no declarado; las matrices ordinarias omiten contactos, nombre organizacional y texto abierto original. Los IDs de envío mantienen trazabilidad bajo permisos: excluir identificadores directos no garantiza anonimato. El CSV original protegido conserva su alcance de captura y no se confunde con las matrices preparadas.

Las ejecuciones congelan sus entradas y publican sus salidas con manifiesto y huellas. Repetir entradas, reglas y revisiones produce el mismo contenido lógico aunque cambien el ID o el instante técnico de ejecución. Las salidas preparadas son insumos para las etapas siguientes; no equivalen a estadística, reportes automatizados ni resultados de simulación.

## Fase 4: estadística univariada, bivariada y chi-cuadrado

Fecha: 2026-10-13.

El usuario autorizó continuar («ok continuemos») después de la revisión de fase 4. La referencia `04_ESTADISTICA_UNIVARIADA_BIVARIADA_CHI_CUADRADO.md` conserva su contenido; la autorización actual supera su alcance inicial limitado a documentación. El contrato y la cobertura se mantienen en `docs/ESTADISTICA.md` y `docs/ACEPTACION_ESTADISTICA.md`.

Se implementa `PROTOCOLO_ESTADISTICO_V1` como borrador: resultados descriptivos y cruces exploratorios sobre un conjunto preparado verificado. Cada análisis congela plan, fuente, huellas, resultados y protocolo; no consulta las respuestas actuales para completar o cambiar una ejecución anterior. Se separan siempre tipo de encuesta, versión y estudio, sin homologación silenciosa ni extrapolación poblacional.

Las convenciones técnicas iniciales son alpha 0,05, dispersión muestral con divisor n−1, cuantiles tipo 7, Pearson de independencia sin corrección de continuidad, política conservadora de todas las esperadas activas ≥5 y V de Cramér sin corrección de sesgo. Las distribuciones ordinales permanecen principales; los mapas de puntajes específicos se declaran como suplementos de borrador, sin inferir intervalos iguales o una brecha de competencias.

La unidad de una matriz sigue siendo un envío. El plan registra unidad y evidencia de independencia desde una operación protegida administrativa; el valor por defecto carece de esa documentación y no ejecuta inferencia. Registrar esa evidencia no representa aprobación institucional ni demuestra automáticamente elegibilidad. Un contraste no aplicable conserva tablas/diagnósticos, pero p y decisión son `null`, sin confundirse con no rechazar H0.

B01–B05 tienen familias individuales por cruce/estrato; B06 registra los diez criterios completos como familia M=10 por estrato y aplica Holm, conservando en M los no ejecutables. Esto no declara control global de multiplicidad entre todas las pruebas de la aplicación. B01 usa financiamiento/nivel futuros y B02 los cursados. B07 conserva `PENDIENTE_DEFINICION` porque no existe referencia/metodología aprobada para antigüedad; B08 describe pares de tiempos en meses y cada duración por estado laboral/sector con sus bases propias, sin añadir una correlación o prueba de asociación no definida.

Los conjuntos nuevos agregan cobertura previa a exclusiones por calidad y el inventario de revisiones temáticas, incluidas las de cero temas. Los anteriores mantienen sus huellas y limitaciones: no se reconstruye un denominador que no registraron. Los números y decisiones analíticos conservan precisión completa; el formato de la página o CSV no cambia las bases ni la decisión de significación.

D21 (diseño muestral y alcance poblacional), D22 (cohortes/segmentación) y D23 (plan institucional de contrastes) se añaden a las decisiones metodológicas pendientes. Se mantienen D13, D16, D18 y D19. La implementación visual se registra en la fase 5 siguiente; reportes automáticos, Excel y simulación continúan pendientes.

## Fase 5: visualización computacional

Autorización: 2026-10-13. Verificación técnica: 2026-10-14.

El usuario pidió primero revisar y explicar `05_VISUALIZACION_COMPUTACIONAL.md` y después autorizó desarrollar («vamos»). Esa autorización supera la instrucción documental de posponer la interfaz. La referencia se conserva; el contrato efectivo y la evidencia se registran en [VISUALIZACION.md](VISUALIZACION.md) y [ACEPTACION_VISUALIZACION.md](ACEPTACION_VISUALIZACION.md). Las propuestas visuales no otorgan aprobación institucional ni resuelven decisiones metodológicas pendientes.

El dashboard se incorpora al monolito Thymeleaf/HTML/CSS/JavaScript, con Apache ECharts 6.0.0 servido localmente y sus avisos/licencia de dependencia. No se añade un segundo backend, inicio mediante npm ni licencia al proyecto. El inicio principal continúa manualmente con Maven. Desde un análisis guardado, **Ver gráficos** abre `/admin/estadisticas/{id}/visualizacion`; sus resultados `/admin/estadisticas/{id}/visualizacion.json` requieren ADMIN y no se almacenan en caché.

Las siete vistas presentan resumen, perfil/ trayectoria de titulados, formación continua, empleadores/demanda, valoraciones, cruces y calidad/cobertura. Los gráficos conservan tablas equivalentes, estados, unidades y bases. El navegador organiza dibujo y filtros; cifras y decisiones llegan de Java. La matriz muestra observadas, porcentajes por fila/columna/total y esperadas identificadas como diagnóstico, sin interpretar una prueba suspendida como ausencia de asociación.

El backend verifica el análisis y el bundle preparado frente a las huellas de origen. Sin selección utiliza el resultado guardado; al aplicar filtros recorta miembros y productos congelados y calcula con el plan registrado, sin consultar respuestas actuales. Conserva huellas de selección/resultado, carácter `BORRADOR`, familias y estratos separados. La comparación de hasta dos grupos usa categorías congeladas y bases propias; no concede homologación entre estudios/versiones ni control global de multiplicidad.

Los nuevos conjuntos con reglas `2026-10-wrangling-3` incorporan `submitted_at` al inventario de miembros. El período de recepción usa fechas inclusivas en `America/La_Paz`, separado del año de egreso y del corte del conjunto. Los bundles anteriores mantienen contenido y huellas; si no registraron fechas por envío, ese filtro pide preparar un conjunto nuevo. `NO_DECLARADO` permanece «Origen sin verificar»; no se transforma en dato real o demostración. El origen sintético se identifica de forma persistente.

El radar de empleadores usa porcentaje de acuerdo parcial/total sobre `N_sustantivos`, con mínimo 0 y máximo 100. R01 representa criterios 1–5 y R02 criterios 6–10, cada uno una sola vez por panel; la división facilita lectura y no define índices. Cada eje conserva numerador, denominador y `NO_SABE`. Un eje sin base impide dibujar la serie completa; acuerdo cero con base positiva es válido. Las competencias T39/T40 ya tienen ítems, referente y escala aprobados por el usuario para el borrador; se mantienen sus distribuciones de adecuación y `NO_PUEDE_VALORAR`, sin inventar radar propio, brecha o índice.

Antigüedad, cohortes, comparabilidad institucional, unidad de análisis, elegibilidad y alcance inferencial conservan sus pendientes. La suite ampliada pasó 288 pruebas en H2 y 288 en la ejecución con PostgreSQL, además de nueve pruebas JavaScript. Chrome verificó las siete vistas en tres anchos y sus controles sobre fixtures sintéticas. El registro de aceptación mantiene pendientes la revisión con lector de pantalla, zoom y la auditoría WCAG completa. Reportes automáticos/Excel y simulación corresponden a las etapas siguientes.

## Despliegue provisional antes de la fase 6

Fecha: 2026-10-14. El usuario pidió desplegar lo desarrollado y eligió Render Free para el monolito y Neon Free para PostgreSQL. Indicó que todavía no tiene cuentas y solicitó una guía para crearlas. La preparación del despliegue y el estado de publicación se documentan en [DESPLIEGUE.md](DESPLIEGUE.md); no se declara una URL pública ni conexión a cuentas externas por crear archivos locales.

El contenedor conserva Java 21, la aplicación monolítica y el inicio local manual con Maven. `prod` exige PostgreSQL y credenciales de conexión, cookies seguras y configuración inicial deshabilitada; impide combinar perfiles de desarrollo o setup antes de crear la conexión. Los perfiles locales ignoran cabeceras de proxy para la configuración inicial. El administrador se crea una vez desde el equipo del usuario contra la base remota, usando el formulario existente; su contraseña no se configura mediante variables de entorno.

Las actualizaciones conservan la misma base y las migraciones Flyway nuevas. El despliegue no importa H2, modifica históricos, clasifica orígenes ni aprueba instrumento o protocolo. No se contratan recursos de pago ni se activan despliegues automáticos. La preparación técnica pasó 316 pruebas en H2 y la imagen Docker se construyó; publicar requiere que el usuario cree y conecte las cuentas elegidas.

## Encuestas dinámicas: recepción por versión, paso 3 local

Fecha: 2026-10-14. El usuario autorizó continuar con «luz verde», manteniendo el trabajo local antes de hacer push. La guía vigente es [RECEPCION_ENCUESTAS.md](RECEPCION_ENCUESTAS.md).

Publicar permite responder el enlace específico de versión. La selección administrativa de versión activa controla el enlace principal y la tarjeta del inicio; publicar una sucesora no la activa automáticamente. Los formularios abiertos envían a su versión fija. Cerrar impide nuevos envíos y retira esa versión del enlace principal si estaba activa; los reintentos idénticos de envíos ya aceptados conservan su referencia.

V9 añade referencias verificadas por claves foráneas de encuesta, versión y huella a los nuevos envíos dinámicos. No modifica las migraciones aplicadas V7/V8 ni rellena referencias históricas. Se conservan estados por pregunta, captura original y origen inicial NO_DECLARADO. La revisión administrativa de origen mantiene motivo y trazabilidad. Activar/cerrar no cambia la definición congelada ni representa aprobación institucional.

La consulta protegida permite seleccionar encuesta y versión. Los análisis/reportes configurables de instrumentos nuevos siguen pendientes. Las reglas 2026-10-wrangling-4 registran su exclusión explícita ANALISIS_DINAMICO_PENDIENTE en el inventario, evitando atribuirles el protocolo de empleadores. Los bundles históricos conservan contenido y huellas; las fechas registradas desde wrangling-3 también se conservan en la nueva regla.

Verificación: 387 pruebas Java pasaron en H2 y 387 en la ejecución con PostgreSQL 18 local, incluidos 24 casos nuevos de recepción dinámica. Chrome comprobó cinco pantallas en tres anchos, condiciones y envío público, sin desbordamientos ni excepciones JavaScript. Las verificaciones usaron datos ficticios y una base temporal; no se conectó a Neon ni se realizó commit, push o despliegue.
## Encuestas dinámicas: preparación general, paso 4 local

Fecha: 2026-10-14. El usuario autorizó «paso 4». El alcance implementado corresponde a selección y preparación por encuesta/versión, después del circuito de editor, publicación y recepción. Se conserva la instrucción de trabajar en local antes de commit/push. La guía vigente es [PREPARACION_GENERAL.md](PREPARACION_GENERAL.md).

Cada versión publicada o cerrada tiene revisiones inmutables de configuración de preparación. Todas las preguntas comienzan excluidas; incluir opciones controladas como categorías nominales o enteros como magnitudes requiere revisión administrativa de ausencia de identificadores y unidad explícita para números. Contactos y texto libre permanecen excluidos. No se asigna puntaje a NO_SABE ni se infiere ordinalidad, índice o escala por presentación.

PREPARACION_GENERAL_V1 conserva una versión exacta, estudio/estado de aprobación observado, definición, configuración, origen revisado, período inclusivo en America/La_Paz, corte, miembros y revisiones exactas de origen. Conserva CON_VALOR/SIN_RESPUESTA/NO_APLICA, cero como valor y null con estado para ausencias. La fila principal sigue siendo un envío; selecciones múltiples mantienen una tabla de menciones separada. La cobertura registra total, con valor, sin respuesta, no aplica y base aplicable. No se deduplica por datos coincidentes.

V10 añade survey_preparation_config y survey_preparation_run. No modifica migraciones aplicadas ni respuestas, snapshots o bundles anteriores. Las descargas verifican huellas y utilizan el contenido congelado; requieren ADMIN y no se almacenan en caché. Guardar una nueva revisión, cambiar origen, activar otra versión o recibir otros envíos no cambia un conjunto guardado. Oficial exige datos reales, estudio/instrumento aprobados y al menos un envío incluido; no se aprueba desde esta pantalla.

El adaptador UMSS original permanece separado y excluye encuestas dinámicas; el servicio general prepara estas mediante su propio contrato. Correcciones/codificación temática generales y descriptivos, cruces, gráficos, reportes, importación y Excel continúan pendientes; la preparación no los declara implementados.
## Encuestas dinámicas: descriptivos y gráficos generales, paso 5 local

Fecha: 2026-10-14. El usuario autorizó «luz verde» después de explicar el siguiente paso. Se implementa el primer incremento del análisis general: descriptivos y gráficos desde conjuntos congelados, sin commit, push ni despliegue. La guía es [ANALISIS_GENERAL.md](ANALISIS_GENERAL.md).

DESCRIPTIVOS_GENERALES_V1 conserva frecuencias nominales, bases por pregunta y bases distintas de participantes/menciones en selección múltiple. No asigna puntajes a NO_SABE ni ordinalidad a las opciones. Las magnitudes declaradas usan las funciones existentes: media, mediana, cuartiles tipo 7 y dispersión muestral n−1. Sin base se conserva null; cero observado es valor. Una sola observación no tiene dispersión muestral.

V11 añade survey_general_analysis con referencia al conjunto exacto, actor, fecha y huellas de fuente/resultado. Se verifica el bundle congelado y la correspondencia de cálculo al abrir el análisis. Cambios posteriores en origen, recepción o versión activa no cambian resultados anteriores. ADMIN, CSRF, escapes y respuestas sin caché permanecen obligatorios. ECharts local dibuja conteos y medidas calculados por Java con tablas/resúmenes equivalentes; no recalcula el protocolo ni representa tres medidas numéricas como observaciones.

Cruces y chi-cuadrado general con supuestos, filtros/comparaciones adicionales y reportes/Excel/PDF continúan pendientes. El protocolo original UMSS y su dashboard se conservan.
## Encuestas dinámicas: cruces y chi-cuadrado generales

Fecha: 2026-10-14. El usuario autorizó «ok luz verde» después de explicar el incremento. La guía vigente es [CRUCES_GENERALES.md](CRUCES_GENERALES.md). Trabajo local, sin commit/push ni conexión a Neon.

CRUCE_GENERAL_V1 usa dos preguntas nominales distintas de selección única incluidas en un mismo conjunto congelado. Conserva todas las categorías, observadas, porcentajes con bases explícitas, esperadas como diagnóstico y pares excluidos por combinación de estados. NO_SABE es categoría, no faltante. Selección múltiple, números, preguntas ajenas/excluidas y cruces de más de 2500 celdas se rechazan.

La independencia no se asume por cantidad de envíos. Su declaración exige unidad y evidencia registradas, sin conceder aprobación o demostrar elegibilidad. La prueba existente de Pearson exige variación activa, ausencia de ceros estructurales declarados y todas las esperadas activas >=5. Retira categorías cero solamente para la prueba y conserva sus índices. Sin aplicabilidad, p, decisión y V de Cramér permanecen null; no se interpreta como ausencia de asociación. Alpha y declaraciones quedan congelados; no se afirma ajuste global de multiplicidad entre cruces exploratorios.

V12 añade survey_general_cross. Fuente, especificación, resultado, actor y huellas quedan persistidos y verificados al abrir. Tablas y mapa de calor usan resultados calculados en Java; ECharts local no recalcula. ADMIN/CSRF, escapes y ausencia de caché se conservan. Las versiones y protocolos anteriores no se reescriben. Reportes editables y salidas estadísticas adicionales continúan pendientes.
## Reportes: plantillas con revisiones y HTML protegido, paso 6 local

Fecha: 2026-10-14. El usuario autorizó «luz verde» después de revisar el alcance. La guía vigente es [REPORTES_HTML.md](REPORTES_HTML.md). Se conserva el trabajo local antes de commit/push y no se conecta a Neon.

Las plantillas generales configuran título, introducción, secciones/orden y representación gráfica mediante una lista cerrada; no admiten código ejecutable. Cada edición agrega una revisión inmutable con actor y huella, y el control de revisión/bloqueo rechaza ediciones simultáneas u obsoletas. Los comentarios se guardan por reporte, separados de cifras calculadas.

El reporte exige un análisis general guardado. Puede incluir hasta diez cruces distintos del mismo conjunto exacto; no mezcla encuestas/versiones o conjuntos aunque tengan huellas lógicas equivalentes. Las incompatibilidades entre secciones y contenido seleccionado producen diagnóstico antes de guardar. Las cifras, bases, pruebas y decisiones no se editan manualmente.

REPORTE_HTML_V1 congela revisión/definición/huella de plantilla, análisis, cruces y especificaciones, comentarios, conjunto, filtros/corte, configuración, estudio/estado observado y huellas de origen/resultados. V13 añade report_template, report_template_revision, generated_report y generated_report_cross sin modificar migraciones aplicadas. Generar otro documento produce otra instancia y conserva el anterior; no se afirma jerarquía de revisiones de reportes.

Al abrir se verifica el contenido y las fuentes congeladas. El navegador representa la copia registrada sin recalcular estadísticas. Tablas y resúmenes permanecen disponibles si falla la carga gráfica. ADMIN, CSRF, escapes y salidas sin caché se conservan. El HTML se consulta dentro de la aplicación autenticada; hay JSON de contenido/referencias, pero todavía no exportación HTML autónoma, PDF o Excel. El protocolo legado UMSS y el documento final institucional no se declaran incorporados a esta primera entrega de reportes generales.
## Importación CSV: paso 7 local

Fecha: 2026-10-14. El usuario autorizó desarrollar después de explicar el paso 7. La guía vigente es [IMPORTACION_CSV.md](IMPORTACION_CSV.md). Se conserva el trabajo local antes de commit/push y no se conecta a Neon.

El recorrido administrativo carga un original UTF-8, declara separador/plataforma y versión publicada, conserva columnas por posición, guarda correspondencias con revisiones, presenta validación y confirma el lote completo. El original se conserva como bytes base64 en la base con SHA-256; no depende del disco efímero de Render. V14 añade csv_import_batch, csv_import_mapping, csv_import_confirmation y csv_import_row sin modificar migraciones aplicadas.

La importación no inventa consentimiento académico ni equivalencia institucional. Confirmar requiere columna/aceptación y evidencia del consentimiento de fuente, y revisión documentada de preguntas, opciones, unidades, obligatoriedad y condiciones. Todas las preguntas requieren columna para incorporar; campos no recolectados no reciben estados históricos inferidos. Valores en campos no aplicables, opciones/etiquetas ambiguas, identificadores externos repetidos en el lote y fechas asignadas inválidas exigen resolución; no se descartan silenciosamente.

Repetir los mismos bytes y versión reutiliza lote; reconfirmar la revisión devuelve referencias existentes. Confirmaciones concurrentes se serializan y una escritura fallida revierte todo el intento. Nuevas correspondencias de lotes confirmados se conservan para revisión, pero otra incorporación requiere reconciliación pendiente. No se deduplica por correo/nombre. Candidatos por archivo/fila exactos se presentan con lote y motivo; la revisión explícita y los candidatos se conservan en evidencia. Cambiar candidatos invalida la vista previa de una importación nueva.

Las respuestas incorporadas mantienen origen NO_DECLARADO. La captura lógica anterior conserva su formato, y la procedencia verificada se identifica como IMPORTACION_CSV mediante referencias al original, correspondencias, fila y hashes. Fecha externa/precisión e identificador proporcionado se distinguen de recepción y de campos sin columna declarada; no se inventan IDs externos. Conjuntos nuevos conservan referencia y procedencia sin exponer contactos o identificador externo; bundles anteriores mantienen sus huellas y metadata limitada.

Se mantienen ADMIN, CSRF, escapes y ausencia de caché. El original se descarga como texto conservando bytes; no se evalúan fórmulas o HTML del CSV. Máximos: 1 MiB, 500 registros de datos, 200 columnas y 8000 caracteres por celda, sujetos también al instrumento. XLSX, reconciliación, fechas adicionales y mapeos específicos por proveedor continúan pendientes.

## Paso 8: Excel con selecci?n de hoja

Fecha: 2026-10-15. El usuario autoriz? implementar el siguiente incremento local. La gu?a es [IMPORTACION_EXCEL.md](IMPORTACION_EXCEL.md). V15 conserva originales XLSX en la base y separa lotes por versi?n, huella del libro e ?ndice de hoja. CSV conserva su lectura y usa hoja 0. Seleccionar una hoja permite reutilizar correspondencias, vista previa, confirmaci?n, preparaci?n, an?lisis y reportes existentes. No se inventan consentimiento, origen real, equivalencia institucional o fecha/zona a partir de un n?mero Excel. F?rmulas, macros, celdas combinadas y archivos fuera de l?mites se rechazan. Los nuevos conjuntos conservan procedencia IMPORTACION_XLSX y referencia verificable al libro/hoja; los anteriores no se completan retrospectivamente.

Verificaci?n: 466 pruebas completas en H2 y 466 en ejecuci?n con PostgreSQL 18 temporal, sin fallos u omisiones; navegador en cuatro pantallas y tres anchos. Se conserva el alcance local: sin Neon, commit, push ni despliegue. Exportaciones PDF/Excel y reconciliaci?n de lotes confirmados permanecen pendientes.

Ajuste del prototipo (2026-10-17): selección de vista previa independiente de las casillas de inclusión en preguntas y cruces; comentarios opcionales por elemento; columnas verticales iniciales y alternativas circular/anillo para categorías exclusivas. Las opciones avanzadas informan la condición necesaria. Verificación en Chrome: 27 vistas a tres anchos, sin excepciones ni desbordamientos. Continúa siendo una maqueta sin persistencia ni integración con datos reales.

Ajuste de representaciones (2026-10-17): el usuario pidió botones agrupados con selección múltiple para preguntas y cruces. La maqueta permite combinar las representaciones compatibles; indica selección con color y marca, disponibilidad sin resaltar e incompatibilidad en gris con explicación. La generación exige una representación activa por elemento incluido. No cambia el backend ni las opciones de exportación actuales.

## Generador directo de reportes: paso 2

Fecha: 2026-10-17. Autorizado con «luz verde paso 2». Generación sin plantilla previa desde análisis guardado y acceso desde Resultados mediante guardado del corte mostrado. El cruce actual se transfiere como selección al formulario. Presentación directa congelada y verificada como REPORTE_HTML_V2, sin crear plantillas; los reportes previos mantienen REPORTE_HTML_V1 y sus revisiones. V16 permite referencia nula conservando claves foráneas. Se mantienen autenticación ADMIN, CSRF, huellas, fuentes exactas y exportaciones. Verificado con 526 pruebas H2 y 79 focalizadas en PostgreSQL local; revisión de Chrome del formulario/reporte y Resultados. La personalización visual real continúa en el paso 3. Sin cambios en Neon, commit, push o despliegue. Detalles en REPORTES_HTML.md.

## Personalización real del reporte: paso 3

Fecha: 2026-10-17. Autorizado con «paso 3 luz verde». La generación directa abre pantallas separadas con vista previa en servidor, selección de preguntas, títulos/comentarios por pregunta y presentación general. La vista previa no persiste; generar exige que su huella coincida con contenido reconstruido desde fuentes congeladas. REPORTE_HTML_V3 conserva y verifica configuración y resultado de presentación sin alterar las cifras originales. Reapertura conserva opciones; V1/V2 siguen verificándose. Cruces nuevos/nombres y representaciones múltiples continúan en pasos 4/5. Verificado con 530 pruebas H2, 83 focalizadas en PostgreSQL y 24 vistas Chrome. Sin migración adicional a V16, conexión a Neon, commit, push o despliegue. Guía: REPORTES_HTML.md.

## Comparaciones integradas al reporte: paso 4

Fecha: 2026-10-17. Autorizado con «luz verde» tras la entrega del paso 3. Se integran creación y vista previa de cruces del conjunto congelado, preguntas agrupadas por sección con compatibilidad explícita, nombres y comentarios propios del reporte. La vista previa no escribe; añadir exige su huella y reutiliza cruces idénticos mediante bloqueo del conjunto, probado con solicitudes simultáneas. No se concede independencia ni se exige justificación para la descripción. REPORTE_HTML_V4 congela presentación de cruces y preserva originales; V1–V3 siguen verificándose. Se mantiene ADMIN/CSRF, escapes y no-store. Verificado con 534 pruebas H2, 87 focalizadas PostgreSQL y 21 vistas Chrome. Gráficos múltiples siguen en el paso 5. Sin nueva migración, conexión a Neon, commit, push o despliegue. Detalles en REPORTES_HTML.md.

## Representaciones múltiples en reportes: paso 5

Fecha: 2026-10-17. Autorizado con «luz verde» tras entregar el paso 4. Se conectan botones compactos por categoría para seleccionar varias representaciones en preguntas y cruces. La compatibilidad se valida en backend; selección única permite circular/anillo, selección múltiple los excluye, magnitudes conservan resumen con unidades y los cruces usan observadas con calor/agrupadas/apiladas. Se conservan tablas equivalentes y no se fabrican frecuencias/porcentajes ni pruebas. REPORTE_HTML_V5 conserva listas y verifica presentación; V1–V4 siguen disponibles. Exportación visual adaptada a gráficos sin ejes/horizontales y series. Verificado con 538 pruebas H2, 91 focalizadas PostgreSQL, cuatro pruebas JS nuevas, 24 vistas Chrome con doce gráficos y seis vistas de exportación con 24 descargas más PDF de impresión. Sin nueva migración ni dependencia, Neon, commit, push o despliegue. Avanzados continúan en el paso 6. Detalles en REPORTES_HTML.md.

## Gráficos avanzados del generador: paso 6

Fecha: 2026-10-17. Autorizado con «luz verde» después de entregar el paso 5. Histogramas Sturges, cajas tipo 7 con bigotes min/max, recepción mensual en La Paz, dispersión de pares numéricos y radar de los paneles originales de cinco criterios con escala exacta. Los cálculos usan la fuente congelada en backend; no se presentan pronósticos, índices globales ni correlaciones automáticas. Se mantienen tablas, unidades, bases, No sabe y estados por separado; no se rellenan series incompletas ni metadata histórica ausente. REPORTE_HTML_V6 conserva configuración y proyecciones verificadas sin modificar fuentes ni V1–V5. Añadir pares/paneles no duplica entradas; vista previa sin persistencia y generación con huella revisada. Verificado con 545 pruebas H2, 98 focalizadas en la ejecución con PostgreSQL, siete pruebas JS de gráficos y 27 vistas Chrome; además 14 descargas y PDF de impresión. Sin nueva dependencia/migración, Neon, commit, push o despliegue. El paso 7 continúa con plantilla opcional y recorrido de exportación. Detalles en REPORTES_HTML.md.


### 2026-10-17 — Plantillas opcionales del generador (paso 7)

Autorizado con «luz verde». Guardar plantilla es opcional al generar; el nombre vacío usa el título del reporte. Plantilla y reporte se guardan atómicamente. La configuración reutilizable excluye datos, cifras, referencias a cortes y comentarios particulares, y requiere la misma definición del instrumento. Aplicar es una acción administrativa explícita que reemplaza la configuración y reconstruye cruces exploratorios en el conjunto destino sin trasladar aprobación de independencia. V17 incorpora almacenamiento separado, con huella verificable, y conserva las plantillas históricas y los reportes V1–V6. Las exportaciones siguen el reporte congelado; PDF continúa mediante impresión del navegador. No implica aprobación institucional ni despliegue remoto.


### 2026-10-17 — Cierre técnico del generador (paso 8)

Autorizado con «luz verde». Verificado el recorrido HTTP desde Resultados hasta reportes personalizados, plantilla opcional, descargas y reutilización en otro corte; se conserva idéntico el reporte anterior tras respuestas nuevas. Se corrigió el aviso de error de aplicación de plantilla para que la actualización de la vista previa no lo oculte. Estado y alcance en [ACEPTACION_GENERADOR_REPORTES.md](ACEPTACION_GENERADOR_REPORTES.md). El cierre no implica despliegue remoto, aceptación con usuarios finales, aprobación institucional ni finalización de otros entregables del proyecto.


## 2026-10-18 — Encuestas predefinidas opcionales a partir de fuentes oficiales

El usuario pidió que una instalación nueva empiece sin encuestas obligatorias y que una opción discreta en el pie de administración cree las oficiales como cualquier otra encuesta. Se conservan estructuras reutilizables de titulados (49 preguntas) y empleadores (30 preguntas, incluidos 18 criterios distintos), sin respuestas de campo. La denominación de fuente oficial no concede aprobación del estudio/instrumento. Los criterios 01–10 coinciden con el catálogo previo; los ocho adicionales no son las repeticiones eliminadas del PDF original.

Las recetas se materializan mediante el editor ordinario. No se ejecutan al arrancar. Repetir una instalación conserva una copia original sin duplicarla; recuperar tras una edición crea otra encuesta y no sobrescribe la edición ni sus respuestas. Los borradores o encuestas sin datos se eliminan con confirmación concreta; aquellas con respuestas, importaciones o preparación se pueden archivar y restaurar, preservando sus originales. Archivar cierra recepción y no altera definiciones ni hashes.

Las exportaciones no documentan toda la obligatoriedad, saltos ni opciones nunca seleccionadas: las plantillas parten como borradores opcionales, con revisión administrativa separada de las ayudas a participantes. Se preservan rangos, cuatro categorías de escala y selecciones múltiples; los contactos históricos se reciben como texto sin fabricar formatos válidos. La creación automática de encuestas arbitrarias desde archivos queda fuera de este incremento: el botón es un armador de estas dos estructuras conocidas.

Se añade recepción histórica documentada para archivos sin columna de consentimiento, con revisión explícita, evidencia y ausencia de registro conservada (NULL en respuesta, recibo congelado verificable), independiente de la aceptación del participante. Los formularios públicos siguen exigiendo aceptación. El origen continúa NO_DECLARADO hasta revisión trazable. No se cargaron respuestas reales ni se migró Neon para esta entrega.

Guía: [ENCUESTAS_PREDEFINIDAS.md](ENCUESTAS_PREDEFINIDAS.md); reglas de recepción: [IMPORTACION_HISTORICA.md](IMPORTACION_HISTORICA.md).

## 2026-10-18 — Cargo observado incluido al crear empleadores

El usuario prefirió que la encuesta predefinida admita desde su creación el cargo «Docentes» presente en la exportación, evitando una adaptación posterior de esa opción en cada importación. La receta de empleadores avanza a `2026-10-fuente-oficial-2` y añade `DOCENTES`, conservando los ocho cargos anteriores y su selección múltiple. Las notas administrativas distinguen esta categoría observada de una opción predefinida confirmada del formulario original; no se atribuye aprobación institucional. Establecer la receta actual crea una encuesta ordinaria nueva cuando solo existe la receta anterior, sin alterar sus publicaciones, respuestas ni originales.

## 2026-10-19 — Eliminar encuestas con descarga previa de respaldo

El usuario autorizó agilizar la eliminación incluso cuando hay datos, mediante un respaldo descargable. La gestión ofrece descarga ZIP y confirmación explícita de que se guardó antes del borrado definitivo. La descarga por sí sola conserva la encuesta. Se exige la misma cuenta administrativa, una constancia de respaldo reciente y una huella completa idéntica; las modificaciones posteriores obligan a descargar otro respaldo. El borrado y su auditoría son una sola transacción.

El ZIP conserva filas originales, versiones, capturas, estados, revisiones, importaciones y archivos originales, preparación y productos propios. El estudio, las plantillas reutilizables y los conjuntos históricos compartidos se conservan para no alterar otras encuestas ni sus huellas. El respaldo enumera sus referencias. La constancia V20 guarda únicamente identificadores, fechas y huellas, sin respuestas ni copias de archivos. El ZIP permite recuperación técnica, no restauración automática desde el importador. Ver [ELIMINACION_CON_RESPALDO.md](ELIMINACION_CON_RESPALDO.md).

## 2026-10-19 — Resultados unificados y cortes por tiempo y versiones

El usuario autorizó reunir Respuestas y Resultados bajo Resultados, mantener Ver envíos para la consulta individual y renombrar Reportes y plantillas como Reportes. El total comprende todos los envíos de la versión seleccionada; se carga por sesión y se actualiza únicamente con el botón explícito. Cambiar representaciones conserva las cifras cargadas y permite varias simultáneas.

Los cortes se delimitan por recepción inclusiva en hora de Bolivia y por una, varias o todas las versiones de la misma encuesta. Las definiciones incompatibles permanecen separadas. Un corte guardado es inmutable; actualizar su vista permite crear otro. La generación directa del reporte congela internamente la vista mostrada sin exigir guardar un corte previamente. Los totales conservan estratos por origen y alcance descriptivo. La eliminación confirmada de un corte conserva los envíos originales. Especificación y límites: [RESULTADOS_Y_CORTES.md](RESULTADOS_Y_CORTES.md).

- 2026-10-19: el usuario autorizó diccionario global y diccionario privado por pregunta, comunes a Resultados y Reportes. El privado reemplaza al global en esa pregunta y conserva trazabilidad por encuesta/definición; no mezcla sus equivalencias con otras preguntas. Los alias solo numéricos se aplican únicamente en contexto privado. La elección se confirma al guardar y se congela en cada reporte. Se corrige el falso bloqueo de nombre del programa como campo identificativo.

- 2026-10-19: el usuario autorizó unificar creación y uso de plantillas con el personalizador actual de reportes. Al usarlas se elige total de una versión o corte guardado. Se implementan edición, duplicación editable y eliminación de plantillas, conservando reportes ya generados. Las plantillas no trasladan datos ni autorizaciones sensibles. Las anteriores se adaptan al editor actual sin alterar sus revisiones históricas. Véase docs/PLANTILLAS_REPORTES.md.


## 2026-11-04 — Eliminación de equivalencias y duraciones cuantificables

El usuario autorizó botones para eliminar variantes/grupos o vaciar el diccionario privado desde su pregunta y el global desde el footer. Autorizó cantidades decimales, equivalencias completas revisadas con unidad y casilla de pregunta cuantificable, así como actualización individual de representaciones. La normalización numérica se mantiene separada de la temática; originales y reportes históricos se conservan. Los informes nuevos congelan las revisiones numéricas. Véase [DICCIONARIOS_Y_CANTIDADES.md](DICCIONARIOS_Y_CANTIDADES.md).


## 2026-11-04 — Dos modos excluyentes de coincidencias por pregunta

El usuario autorizó separar la herramienta en pestañas de agrupación de términos y datos cuantificables, cada una con prompt, registro y edición inferior. Registrar agrupaciones bloquea cantidades y viceversa. Cambiar exige desactivar o vaciar y guardar el modo actual; no se borran originales ni informes históricos. El servidor impide registros incompatibles y ambos gestores de pregunta, Resultados y Reportes, admiten cantidades. El global por defecto sin elección explícita para la pregunta no bloquea el primer registro numérico. Ver DICCIONARIOS_Y_CANTIDADES.md. Verificación final: 686 pruebas Java, 52 JavaScript y Chrome para pestañas, conservación de campos, registro, bloqueo mutuo, desactivación y refresco.


## 2026-11-09 — Diccionarios cuantificables compartidos por contexto temporal

El usuario autorizó crear varios diccionarios compartidos sin grupos predefinidos, con nombre y unidad principal explícita. El alcance se elige sobre ambas pestañas. Términos conserva su global único y privados; cantidades permite privados o grupos compartidos creados desde el gestor. El prompt incluye pregunta, nombre del diccionario, unidad principal y muestras. Las cantidades sin unidad se interpretan en la principal; años↔meses y días↔horas↔minutos↔segundos admiten conversión, mientras días↔meses/años y rangos/imprecisiones quedan pendientes. Se mantienen revisiones, bloqueos entre modos e informes históricos congelados. Ver [DICCIONARIOS_CUANTIFICABLES_COMPARTIDOS.md](DICCIONARIOS_CUANTIFICABLES_COMPARTIDOS.md).


## 2026-11-09 — Cuantificables con contexto y proporciones libres

El usuario autorizó quitar las listas de unidades de tiempo y su repetición. El nombre/contexto y las proporciones escritas por el administrador guían el prompt junto con la pregunta y las muestras, para peso, longitud, dinero, recuentos u otras magnitudes. Las propuestas siguen requiriendo revisión; no se ejecuta el texto de proporciones ni se infiere automáticamente toda restricción. Las definiciones nuevas v3 congelan contexto/proporciones, admiten cantidades con signo y no declaran CV sin una escala de razón establecida. Los informes y definiciones anteriores se conservan. V29 amplía la etiqueta técnica de referencia. Ver DICCIONARIOS_CUANTIFICABLES_COMPARTIDOS.md. Verificado: 690 pruebas Java, 53 JavaScript y Chrome.


## 2026-11-09 — Referencias por renglón y prompt de carga directa

El usuario confirmó una referencia principal arriba (Año/Kilogramo) y, debajo, solo nombres de referencias a convertir, uno por renglón (Meses/Días/Décadas; Gramos/Toneladas). El prompt calcula equivalencias habituales exactas, no exige fórmulas del usuario, conserva pendientes cuando falta una convención e incluye un ejemplo JSON válido separado de los datos. Se eliminan los checks de inclusión de respuestas y activación cuantificable: generar incluye las respuestas y guardar activa; la desactivación tiene botón propio. Cargar la respuesta abre revisión automáticamente. El importador rechaza el ejemplo y estados desconocidos. Verificado con 691 pruebas Java, 53 JavaScript y Chrome.


### Equivalencias cuantificables en texto

El prompt ahora solicita una línea por valor: `1.5=1,5 años|18 meses`, igual que el formato de términos. La referencia principal y las referencias a convertir siguen contextualizando el prompt. La carga combina las equivalencias con las del editor, rechaza valores contradictorios para una misma respuesta y abre la previsualización antes del guardado explícito. Las respuestas omitidas quedan pendientes; una propuesta vacía no borra el diccionario. Se conserva la importación JSON anterior por compatibilidad. Este flujo se aplica a Resultados y Reportes.

### Supuesto de independencia para el ejercicio en Reportes

Por instrucción del usuario, Personalizar reporte incluye una casilla marcada por defecto para asumir independencia de las observaciones en el ejercicio. Es un supuesto explícito, no una verificación de campo ni una aprobación institucional. Se conserva en la configuración y respaldo local; puede desmarcarse. Solo recalcula una proyección de los cruces del reporte con sus conteos congelados: los cruces originales, su evidencia y sus huellas no cambian. El informe identifica el supuesto y mantiene independencia_documentada=false. Las restricciones de esperadas, variación y ceros estructurales continúan aplicándose. Las configuraciones históricas sin este campo mantienen su comportamiento y serialización anterior.

### Comparación exploratoria con esperadas menores de cinco

El usuario autorizó permitir en Reportes la aproximación de chi-cuadrado aun con frecuencias esperadas menores de cinco. Se incorpora como opción de configuración versionada por presencia (`exploratorySmallCounts`), activada por defecto al abrir el editor; los reportes históricos sin esa opción mantienen el criterio estricto. El cálculo conserva los valores completos y registra estado EXPLORATORIO y advertencia expresa de aproximación potencialmente poco fiable, incluidos falsos positivos. No se presenta como prueba confirmatoria. La conclusión, el encabezado y los indicadores de compatibilidad usan naranja; Word conserva el aviso y encabezado naranja. No se omiten restricciones de ausencia de datos, falta de variación, independencia no asumida/documentada o ceros estructurales. Los cruces y datos fuente no se alteran.

Por el caso CP-C4-38 (DEF-I4-8) de la auditoría cruzada se incorpora la revisión de posibles envíos duplicados, sin eliminar respuestas. En la importación, el modal de coincidencias reconoce también «Email de contacto», teléfono/WhatsApp y LinkedIn; ignora las columnas auxiliares `Puntos:` y `Comentarios:` de Forms y los valores `anonymous`/`anónimo`. En la encuesta pública, cada envío nuevo se compara con los anteriores de la misma encuesta por dato de contacto o por igualdad de todas sus respuestas (al menos tres preguntas). Las coincidencias se registran en `response_duplicate_review` y el panel muestra «Envíos duplicados (N)». El administrador registra «Es duplicado» o «Son envíos distintos» con autor y fecha. La decisión no borra ni excluye envíos del análisis; la exclusión de duplicados confirmados de los conjuntos queda pendiente de decisión metodológica. Actualizado el 2026-12-20: ver «Envíos idénticos rechazados y duplicados confirmados fuera de los resultados».

Por los casos CP-C3-24 (DEF-I3-10) y CP-C3-27 (DEF-I3-13), Resultados muestra la sección de cada pregunta sobre su enunciado, por ejemplo «Emprendimiento propio». Así se distingue que el financiamiento y la satisfacción «de su negocio» se refieren al emprendimiento del titulado y no a una empresa empleadora. No se cambian las etiquetas de la plantilla, para conservar la asociación automática con los encabezados del Excel histórico. Los cortes ya congelados sin sección se muestran como antes. Por CP-C4-41, el botón «Generar reporte HTML» pasa a «Generar reporte» y la pantalla anuncia las descargas PDF, Word, Excel y CSV, que ya existían en el reporte generado.

Por el caso CP-C3-21 (DEF-I3-7), el protocolo estadístico incorpora B09, `nivel_cursado` × `institucion_cursada`, como familia individual exploratoria en el estrato de titulados. Usa solo envíos con ambos valores y no infiere institución donde no se registró. Los análisis ya congelados conservan su plan; B09 aparece en análisis nuevos que lo seleccionen. El nombre `PROTOCOLO_ESTADISTICO_V1` se mantiene porque los planes anteriores siguen siendo válidos; esta ampliación no constituye aprobación metodológica institucional.

Por el caso CP-C4-40 (DEF-I4-10), la corrupción observada provenía de aceptar caracteres no válidos en la captura. Desde CP-C4-36 el servidor rechaza los caracteres de control y aplica límites de longitud antes de persistir. Las exportaciones CSV y Excel conservan UTF-8, comillas, saltos de línea y emojis, y neutralizan el texto con forma de fórmula (`ReportExportTest`). No se modifican respuestas ya almacenadas. Falta repetir el caso en el entorno desplegado y guardar la evidencia.

## 2026-12-18 — Adaptar la encuesta a un archivo que no recoge preguntas

El usuario autorizó separar las incompatibilidades de importación en tres casos: preguntas que el archivo no recoge, columnas que la encuesta no tiene y formatos incompatibles. Este incremento implementa el primero. Cuando una pregunta queda sin columna, la revisión del lote ofrece «Adaptar la encuesta al archivo»: crea una versión sucesora sin las preguntas marcadas, sin las que dependen de ellas y sin las secciones que quedan vacías. La publica sin activarla, anota en su descripción el archivo y la versión de origen, y registra el mismo original como nuevo lote de esa versión. La versión anterior, su enlace público y sus respuestas no cambian. No se asignan respuestas a las preguntas quitadas y las versiones distintas no se fusionan. La adaptación se rechaza si la encuesta ya tiene un borrador en edición. El evento `ADAPTAR_IMPORTACION` conserva cuenta y definición. Crear preguntas desde columnas sobrantes, convertir tipos y crear encuestas desde un `.xlsx` quedan para incrementos posteriores.

Caso 3, primer incremento: la ampliación de categorías observadas, que solo cubría selección múltiple, se extiende a preguntas de selección única (radio/select). Si la vista previa muestra valores fuera del catálogo, se proponen como categorías observadas con código `OBS_`. Si muestra celdas con varias opciones reconocidas, se propone convertir la pregunta a selección múltiple; la conversión se rechaza si la vista previa no lo evidencia. Ambos cambios se hacen en un borrador sucesor que el administrador revisa y publica antes de reutilizar el archivo. La versión anterior y sus respuestas no cambian. También se puede convertir a texto una pregunta de número, correo, teléfono o URL cuando la vista previa muestra valores con otro formato; los valores se conservan tal como están escritos y no se calculan números a partir de ellos.

Caso 1: cuando el archivo trae columnas sin pregunta (excluidas las usadas como consentimiento, fecha o identificador externo), la revisión del lote las lista con valores de ejemplo y un tipo propuesto a partir de los valores: número entero, correo, selección única (pocos valores repetidos) o texto corto/largo. El administrador marca las columnas, ajusta el tipo y confirma; ninguna se marca automáticamente. Se crea y publica, sin activar, una versión sucesora con esas preguntas en la sección «Columnas adicionales del archivo». El enunciado es el encabezado y, en selección única, las opciones son los valores observados con código `OBS_`. El mismo original se registra como nuevo lote. La descripción y el evento `AMPLIAR_IMPORTACION` conservan el origen. Las preguntas nuevas son opcionales, sin condiciones ni aprobación metodológica.

## 2026-12-19 — Correo automático y marca temporal de Forms al importar

Por indicación del usuario, el correo que Google Forms recopila automáticamente («Dirección de correo electrónico», columna B del Excel de empleadores) se conserva, pero no es un campo de nuestras encuestas. No se agrega a las plantillas, que siguen en `2026-10-fuente-oficial-3` (la definición `-5` probada antes no se mantiene). Al importar, la fila original completa ya queda guardada y verificada por huella. El detalle de cada respuesta importada muestra ese correo en «Registrado por la plataforma de origen», solo a administradores, cuando ninguna pregunta usa esa columna. No es respuesta ni pregunta, no entra en la procedencia de los conjuntos de análisis ni en estadística o reportes, y no se ofrece en «Crear preguntas a partir de columnas». Es un dato de contacto sensible, como nombres y teléfonos. Las respuestas recogidas por la herramienta no tienen ese dato porque las encuestas son públicas y sin cuenta; el correo solo se obtiene si el instrumento lo pregunta.

La «Marca temporal» no se convierte en pregunta, porque no se le pregunta al participante y en los envíos nuevos la recepción se registra automáticamente. En la importación se propone como fecha externa. En hojas de Excel, el número de serie de fecha se interpreta como hora local de `America/La_Paz` (supuesto documentado: zona de la hoja de Forms) y se guarda en ISO 8601. Las fechas ISO conservan su texto original y en CSV no se interpretan números de serie. La fecha externa es evidencia de la importación protegida por ADMIN y no sustituye la fecha de recepción del conjunto. Con el archivo de empleadores recibido, la versión base relaciona 30 de 30 preguntas y la fecha, y la vista previa no muestra errores en sus 80 filas; esto no confirma la importación.

## 2026-12-19 — Panel único para adaptar la encuesta al archivo

Por diseño acordado con el usuario, la revisión del lote muestra arriba, antes de las correspondencias, un panel con chips para los casos encontrados: «Faltan columnas» (caso 2), «Sobran columnas» (caso 1) y «Formato distinto» (caso 3). Los casos no son excluyentes y pueden aparecer a la vez. El panel derecho muestra los elementos afectados de cada chip para elegirlos uno por uno: preguntas que se quitarán, columnas con su tipo, y ajustes de opciones observadas, selección múltiple o texto. El caso 3 se detecta con una revisión previa que lee el archivo con las correspondencias mostradas, sin guardar una revisión. Un solo botón aplica lo marcado de los chips marcados en una única versión sucesora, publicada sin activar, y registra el mismo original como nuevo lote. Los elementos de un chip sin marcar no se aplican. El servidor vuelve a comprobar cada selección contra el archivo. Un resumen en pantalla indica cuántas preguntas se quitarán, crearán o ajustarán, y se exige la casilla de revisión. La nota informa lo que se registra sin crear preguntas: correo de la plataforma y fecha externa. Las acciones anteriores por caso siguen disponibles para enlaces y vistas previas existentes.

Ajuste del panel, según el boceto del usuario: la columna izquierda muestra siempre los tres casos. Cada uno tiene una zona para cambiar la vista del panel derecho y una casilla separada para marcarlo y aplicarlo. Un caso que no se presenta aparece en gris, como «No se presenta», sin casilla. El resumen, la casilla de revisión y el botón «Aplicar cambios seleccionados» quedan debajo de los casos, en la misma columna. Si el archivo no presenta ningún caso, la sección no aparece y solo queda el flujo habitual «Validar y continuar».

## 2026-12-19 — Columnas automáticas y columnas vacías de Google/Microsoft Forms al importar

Por indicación del usuario (sin aprobación institucional):

- Las columnas que la plataforma agrega sola (Id, Hora de inicio, Hora de finalización, Marca temporal, Correo, Nombre) se guardan y nunca se proponen como preguntas. «Id» se propone como identificador externo, y «Hora de finalización» o «Marca temporal» como fecha externa. El resto se muestra en el detalle de la respuesta como dato de la plataforma. El correo y el nombre son datos sensibles, visibles solo para ADMIN.
- Las columnas sin uso que están vacías, y las de puntaje del modo cuestionario de Microsoft Forms («Puntos: …», «Total de puntos») que solo contienen 0, se ignoran con un aviso que las lista. Quedan en el archivo original. Si una contiene otro valor, vuelve a ofrecerse como columna sobrante (caso 1). Un 0 en una columna que no es de puntaje no se ignora.
- Cuando aparece la errata «trabajando un una organización», la propuesta selecciona la lectura histórica de titulados (HIST_AX_V1), que exige recepción histórica.

## 2026-12-19 — «Primer empleo» también aplica a emprendimiento en la recolección de titulados

Por indicación del usuario (sin aprobación institucional): en la plantilla oficial de titulados preparada para recolección, `primer_empleo_actual` («¿El trabajo que ejerce actualmente es su primer empleo?») aplica cuando `estado_laboral` es `EMPLEADO` o `EMPRENDIMIENTO`. Sigue sin aplicar a `DESEMPLEADO`.

- Motivo: quien dedica su tiempo completo a un emprendimiento propio también tiene un trabajo actual. En el Excel histórico de titulados, todas las filas que respondieron esta pregunta fuera de la condición anterior eran de emprendimiento; el conteo se hizo sin datos personales.
- Las versiones ya publicadas no cambian. Para usar la condición corregida se crea una versión nueva y se edita su condición, o se establece la plantilla de nuevo.
- La plantilla histórica (sin preparación para recolección) sigue sin condiciones.
- D09 sigue pendiente para el catálogo de fase 2 (autoempleo y emprendimiento paralelo).

## 2026-12-20 — La pestaña Cruces usa los mismos supuestos por defecto que el reporte

Por indicación del usuario: en Resultados → Cruces, el supuesto de independencia y el modo exploratorio (esperadas menores de 5) empiezan activados, igual que en el editor de reportes. El resultado sigue indicando «Independencia asumida para el ejercicio; no comprobada en campo», y el exploratorio sigue marcado en naranja. Si el corte combina versiones u orígenes, ambos quedan desactivados y bloqueados. Una consulta guardada conserva los supuestos con que se guardó. No es una aprobación metodológica ni institucional.

## 2026-12-20 — Envíos idénticos rechazados y duplicados confirmados fuera de los resultados (CP-C4-38)

Por decisión del equipo (sin aprobación institucional), para que la herramienta evite duplicados y no solo los marque:

- **Envío idéntico:** un envío público con exactamente las mismas respuestas que otro de la misma encuesta se rechaza antes de guardarse, con el aviso «Ya existe un envío con exactamente las mismas respuestas…». No se guarda nada y no se borra el envío anterior. Para ser idéntico deben coincidir todas las preguntas respondidas (al menos tres); las mayúsculas, los espacios repetidos y el orden de una selección múltiple no distinguen un envío de otro. Las encuestas administrables se comparan entre todas sus versiones; el catálogo inicial, por su slug. Motivo: un envío idéntico no aporta información nueva, así que no es otra participación. La política de varias participaciones distintas (D13) sigue pendiente.
- **Reintento técnico:** recargar o pulsar dos veces el mismo formulario sigue devolviendo el envío ya guardado, como antes.
- **Mismo contacto con respuestas distintas, o casi todas las respuestas iguales:** no se rechazan. Se guardan y quedan para revisión en `/admin/duplicados`. «Casi todas» significa al menos 10 preguntas respondidas por alguno de los dos envíos y el 90 % o más con el mismo valor; una pregunta respondida solo por uno cuenta como diferencia. Puede tratarse de una corrección o de otra persona de la misma organización, así que no se decide de forma automática.
- **Importaciones:** no pasan por el rechazo automático. Los originales se conservan y el aviso de coincidencias al importar sigue igual. Actualizado el 2026-12-27: ver «Repetidos a la vista antes de importar».
- **Duplicado confirmado:** el administrador elige qué envío del par deja de contar (el nuevo o el anterior) o registra que son distintos. Cada decisión se guarda como revisión ordenada en `response_duplicate_decision` (V34), con autor y hora, y cambiar de opinión añade otra fila. Los conjuntos que se preparen después de la decisión (Resultados, cortes, cruces y reportes) excluyen ese envío. En `members` queda con `included: false`, `exclusion_reason: DUPLICADO_CONFIRMADO` y la referencia y huella de la decisión; en los resultados totales se lista en `excluded_duplicates`. Un corte pasado se reproduce con la decisión vigente en ese momento. Los conjuntos, consultas y reportes ya guardados no cambian, y el envío nunca se borra.
- Las decisiones tomadas antes de V34 se registran desde la migración, no de forma retroactiva. Si eran «duplicado», excluyen el envío más reciente del par.
- El espacio de la encuesta (Resumen, Resultados, Reportes y Análisis automático) avisa cuántos envíos de la versión no cuentan por un duplicado confirmado, con un enlace a la revisión.
- No implica aprobación del docente ni de la institución: es una decisión del equipo para el caso CP-C4-38.

## 2026-12-21 — Simulación de respuestas en el espacio de cada encuesta

Por indicación del usuario, la simulación genera respuestas de las encuestas, no un apartado separado. La sección de inventario y transformada inversa que se había preparado se retiró antes de incorporarse al historial; solo se reutilizaron los generadores. Detalle en `docs/SIMULACION.md`.

- **Ubicación:** pestaña **Simular** en el espacio de cada encuesta creada con el editor, sobre una versión publicada. Se eligen la cantidad (1 a 500) y el generador: Mixto, Multiplicativo o Random de Java, con sus parámetros.
- **Modelo:** las opciones de cada pregunta tienen la misma probabilidad. Se respetan los saltos y el validador del servidor; las combinaciones rechazadas se reemplazan con los números siguientes. Los textos opcionales quedan vacíos y los obligatorios reciben un valor fijo marcado como simulado.
- **Origen:** cada envío se clasifica **SINTETICO** mediante una revisión administrativa trazable, con el lote, el generador y su semilla en el motivo. El lote (V35) conserva los parámetros y es reproducible.
- **Eliminación:** cada lote se puede eliminar con confirmación. Solo se borran sus envíos; el registro del lote queda marcado como eliminado. Si un corte guardado incluye esos envíos, primero hay que eliminar el corte.
- **Resultados:** selector de origen en Resultados (todos, sin sintéticos, solo sintéticos). Se aplica en el servidor y queda en el campo `origin` del conjunto; «Todos» deja el conjunto igual que antes.
- **Duplicados (ajuste a CP-C4-38):** los envíos simulados no participan en el rechazo de envíos idénticos ni en el aviso de posibles duplicados. Así un envío real nunca se rechaza por coincidir con uno simulado.
- No implica aprobación metodológica ni institucional. Falta confirmar con el docente si esta simulación cubre la experimentación por simulación del alcance.

## 2026-12-25 — Visualizar los números r y valores por defecto con ciclo largo

Por indicación del usuario, la pestaña **Simular** muestra los números r antes de generar, para ver si la secuencia se repite. Detalle en `docs/SIMULACION.md`.

- **Visualizar números** es informativo: no guarda envíos ni impide generar un lote cuya secuencia se repite.
- El servidor calcula los números, el envío que usa cada uno y desde dónde se repiten; el navegador solo los dibuja (detalle arriba, todo el lote abajo) y ofrece una tabla del tramo elegido.
- **Valores por defecto:** mixto X₀ = 12345, a = 9301, c = 49297, m = 233280; multiplicativo X₀ = 12345, a = 16807, m = 2147483647. Reemplazan a 23/21/13/16384 y 1/11/1009, cuyo ciclo era más corto que un lote grande. Los lotes ya generados conservan sus parámetros.
- No cambia el modelo de probabilidades iguales ni la clasificación SINTETICO, y no implica aprobación metodológica ni institucional.

## 2026-12-26 — «Relacionamiento» y mapa de asociaciones

Por indicación del usuario, la pestaña **Cruces** de Resultados pasa a llamarse **Relacionamiento** y suma un tercer botón, **Mapa de asociaciones**, junto a «Cruce categórico» y «Dispersión». Detalle en `docs/CRUCES_GENERALES.md`.

- Solo cambia el nombre de la pestaña. En los reportes la sección sigue siendo «Cruces seleccionados» y los datos guardados no cambian.
- El servidor calcula la V de Cramér de cada par con el mismo cálculo del cruce, bajo el supuesto de independencia del ejercicio; el navegador solo la dibuja. No guarda nada.
- Solo entran preguntas de una sola respuesta. Con versiones u orígenes mezclados no se calcula, igual que chi-cuadrado en el cruce.
- La lista pone primero los pares con datos suficientes y una relación de 0,10 o más. Con pocos envíos la V de Cramér sale alta por casualidad: en una prueba con los datos de titulados, los valores más altos correspondían a pares de 11 a 16 envíos.
- El mapa sirve para elegir qué cruce revisar. No declara asociaciones significativas ni ajusta por la cantidad de pares, y no implica aprobación metodológica ni institucional.

## 2026-12-26 — Gráficos de chi-cuadrado, tabulación y bondad de ajuste

Por indicación del usuario se agregan gráficos a las pantallas que ya existían, sin apartados nuevos. Detalle en `docs/CRUCES_GENERALES.md` y `docs/SIMULACION.md`.

- **Cruce categórico:** curva de chi-cuadrado con el valor crítico, el calculado y la zona de rechazo.
- **Tabulaciones:** barras con un color por grupo, también en los reportes. Como máximo ocho colores, comprobados para daltonismo.
- **Simular:** bondad de ajuste de los números r y de cada pregunta de una sola respuesta contra el reparto parejo del modelo.
- **Word del reporte:** curva, barras por grupo y las relaciones más fuertes, calculadas al exportar desde el conjunto congelado. El contenido guardado y su huella no cambian.
- El servidor calcula todas las cifras y las tablas equivalentes se conservan. No hay migraciones nuevas ni aprobación metodológica o institucional.

## 2026-12-26 — Escenarios de simulación (RF13)

Por indicación del usuario, la pestaña **Simular** suma la sección **Escenarios: ¿qué pasaría si…?**. Detalle, regla y límites en `docs/SIMULACION.md`.

- Parte de los porcentajes recibidos de una pregunta y los compara con los que supone el administrador, con 1000 repeticiones y los mismos números r.
- Los porcentajes del escenario son un supuesto escrito por el administrador, no un dato observado ni una predicción. No se obtienen cantidades de puestos (D15).
- «Hoy» parte de las respuestas recibidas. Si no hay, usa los envíos ficticios importados (`SINTETICO` que no salieron de Simular) y lo avisa; con las dos procedencias se elige cuál y no se mezclan. Así funciona también en la copia de entrega, que solo trae datos ficticios.
- Solo lee: no guarda envíos ni escenarios, no cambia la regla de probabilidades iguales de los lotes y no agrega migraciones.
- No implica aprobación metodológica ni institucional. Falta confirmar con el docente si este modelo cubre la experimentación por simulación del alcance.

## 2026-12-26 — Observaciones del Grupo 12 que estaban resueltas en parte

El docente pidió mejorar el trabajo final en concordancia con los planes de mejora. El usuario autorizó cerrar en la herramienta siete de los nueve casos que el informe daba por resueltos en parte. Las preguntas cambian solo en las versiones para recolección; la plantilla base sigue igual al Excel oficial y las respuestas recibidas no se modifican ni se completan.

- **CP-C1-07:** `cargo_informante` pasa a ser obligatorio. Sigue sin pedirse el nombre.
- **CP-C4-33:** `nivel_formacion_demandado` pasa a ser obligatorio.
- **CP-C3-24:** titulados suma `financiamiento_futuro`, después de la institución de interés. Aparece, obligatoria, solo si la persona declara interés en un posgrado. «Todavía no lo sabe» es una categoría propia.
- **CP-C4-32:** `anios_vida_profesional` se pide como número entero de años completos (0 a 80). `tiempo_desempleado`, que era un texto con unidad libre, se reemplaza por `meses_desempleado`, un número entero de meses. El servidor rechaza un desempleo mayor que la vida profesional; como los años son completos, admite hasta once meses más. Resultados muestra las medidas numéricas sin preparar un diccionario de cantidades. Si se edita el enunciado, la unidad deja de constar y hay que declararla.
- **CP-C4-36 y CP-C4-40:** el formulario y el servidor rechazan los textos formados solo por símbolos. «C++», «.NET» y las tildes se aceptan. Un texto con letras pero sin sentido no se detecta: se revisa a mano. La importación histórica no aplica esta regla.
- **CP-C3-28:** la agrupación de herramientas viene con la aplicación (`dictionaries/herramientas-tecnologicas.txt`) y se ofrece con un botón en las dos preguntas abiertas de tecnología. No se aplica sola: el administrador la revisa y la guarda. Si una pregunta de texto tiene un diccionario privado guardado con coincidencias, Resultados abre con sus temas, de mayor a menor, y deja la cobertura («Con respuesta / Sin respuesta») debajo. Detalle en `DICCIONARIO_HERRAMIENTAS_CP-C3-28.md`.

Los archivos históricos no tienen las preguntas nuevas: se importan en una versión sin «Preparar para recibir respuestas nuevas» (desde el 2026-12-28 la aplicación la elige sola). Quedan fuera de este cambio CP-C3-30 (relación con ARCU-SUR, que va en el informe) y CP-C5-49 (respaldos de campo). No hay migraciones nuevas ni aprobación metodológica o institucional, y el Grupo 12 no volvió a auditar.

## 2026-12-26 — Nombres cortos de las preguntas en resultados y reportes

Por indicación del usuario, las preguntas de las encuestas de titulados y de empleadores muestran un nombre corto y descriptivo en lugar del enunciado completo.

- Los nombres están en `surveys/variable-names.json`. Se asignan por el texto exacto de la pregunta: si alguien edita el enunciado, o la pregunta es de otra encuesta, se muestra su propio texto.
- En Resultados, el campo «Título para el reporte» viene lleno con ese nombre y se puede cambiar. Un título borrado a propósito vuelve a la pregunta completa. Relacionamiento, los reportes, Word, Excel y CSV usan los mismos nombres.
- La pregunta completa queda siempre a la vista, debajo o junto al nombre, cuando es distinta.
- Son solo de presentación. No cambian el formulario público, la importación, las respuestas, los cálculos, los datos congelados ni las huellas de los reportes ya guardados. No hay migraciones nuevas.

## 2026-12-27 — Repetidos a la vista antes de importar

Por indicación del usuario: los envíos repetidos se muestran con todos sus datos antes de quitarlos, se pueden decidir desde antes de importar y la herramienta avisa de ellos. Amplía el caso CP-C4-38. El motivo es que las coincidencias de un archivo importado se avisaban al confirmar, pero no quedaban en «Envíos duplicados», así que no se podían revisar después.

- **Antes de importar:** las filas relacionadas se muestran por grupo, con todas sus preguntas y las demás columnas con datos lado a lado. En cada grupo se elige contar solo el más reciente, contar todos, decidir envío por envío o decidir después. Detalle en `IMPORTACION_CSV.md`.
- **Después de importar:** toda coincidencia queda registrada en `/admin/duplicados`, decidida o pendiente. La revisión pasa a ser por grupo, con la misma comparación, y se puede cambiar. Cada cambio añade una revisión con autor y hora.
- **Archivos importados antes de este control:** al iniciar la aplicación se buscan sus repetidos y quedan como pendientes. «Buscar repetidos en los envíos guardados» repite la búsqueda en todas las encuestas. Buscar no cambia qué envíos cuentan.
- **Avisos:** la barra de administración cuenta grupos pendientes, no pares. También avisan la página del archivo importado y el espacio de la encuesta.
- **Qué relaciona a dos envíos importados:** el mismo correo, teléfono, LinkedIn, usuario o nombre; o al menos 10 preguntas con el 90 % o más igual. Con menos preguntas no se avisa por respuestas iguales, porque coincidir es normal. El nombre de la organización no relaciona envíos: varias personas pueden trabajar en la misma empresa.
- **Límites:** coincidir no demuestra que sea la misma persona. Nada se marca solo, nada se borra y siempre cuenta al menos un envío de cada grupo. «El más reciente» usa la fecha de respuesta de la fuente y no se ofrece si falta alguna o hay empate.
- No hay migraciones nuevas: se usan las tablas de V33 y V34. No implica aprobación metodológica ni institucional; las varias participaciones distintas (D13) siguen pendientes.

## 2026-12-28 — El archivo oficial se importa sin adaptar años ni desempleo

Por indicación del usuario. Las versiones para recibir respuestas nuevas piden los años de vida profesional como número y el desempleo en meses (CP-C4-32), y añaden preguntas que el Excel oficial no tiene. Al importar ese Excel en una de ellas, el panel pedía adaptar esas preguntas a mano.

- **Al subir el archivo:** si trae las preguntas de una de las dos encuestas oficiales y la versión elegida las pide de otra forma, el lote se registra en la versión publicada de la misma encuesta que tiene las preguntas como vienen en el archivo. Si no existe, se publica una sin activarla. Un aviso nombra la versión elegida, la usada y cada campo que cambia. En titulados: los años y el desempleo, que se guardan como vienen, y el financiamiento del posgrado futuro, que no se incluye. En empleadores: el cargo de quien responde y el otro cargo, que no se incluyen.
- **La versión elegida no cambia:** conserva sus preguntas, su enlace y sus respuestas. Los años y el desempleo se guardan con el texto del archivo; no se convierten a números, porque la unidad no siempre consta.
- **Solo se deshace lo que añadió la recolección:** una pregunta editada por el administrador se conserva. No se cambia de versión si el archivo trae alguna de las preguntas nuevas, si no coincide al menos la mitad de las preguntas o si no quedan menos diferencias.
- **Lotes que ya estaban a medio adaptar:** en lugar del panel aparece «Usar las preguntas del archivo», con la lista de lo que cambia.
- **Con un borrador en edición** no se publica nada: el lote queda en la versión elegida y se pide publicar o descartar el borrador.
- **Panel de diferencias:** sigue para las diferencias reales. Cada caso muestra un icono y su efecto: «Faltan columnas · Se eliminarán campos», «Sobran columnas · Se añadirán campos» y «Formato incorrecto · Se ajustarán campos». La casilla dice «Aplicar».
- No hay migraciones nuevas. No implica aprobación metodológica ni institucional, y las versiones siguen sin fusionarse en un mismo conjunto.

## 2026-12-28 — Puntos por envío y barras apiladas en Tabulaciones

Por indicación del usuario, la vista previa de **Resultados → Tabulaciones** muestra los dos gráficos recomendados para el análisis exploratorio de tres variables: un punto por envío con color por grupo, y barras apiladas. Las barras agrupadas siguen siendo la vista inicial.

- El servidor calcula los puntos y los promedios desde el mismo conjunto de la consulta; el navegador solo los dibuja. No llevan identificadores.
- No cambian la tabla, los cálculos, las huellas ni los reportes guardados. Los reportes conservan sus gráficos de siempre.
- Es descriptivo: no prueba causa ni relación. No hay migraciones nuevas. Detalle en `TABULACION_MULTIVARIABLE.md`.

## 2026-12-29 — Prueba por barajado, cubo de observadas y esperadas y letras X, Y, Z, W

Por indicación del usuario, que pidió una forma de revisar la relación entre preguntas que no tuviera el límite de chi-cuadrado (todas las esperadas de 5 o más) y que sirviera para tres preguntas.

- **Barajado:** botón junto a «χ² Independencia». Mezcla las respuestas ya registradas entre los mismos envíos y cuenta cuántas mezclas igualan o superan la relación real. No genera respuestas. Pearson se conserva y sigue visible.
- **Mapa de asociaciones:** la marca ✓ pasa a significar «no parece casualidad según el barajado». Los datos suficientes para chi-cuadrado quedan en su propia columna.
- **Cubo:** letras X, Y, Z y W, tablas de observadas y esperadas por capa, chi-cuadrado del cubo y barajado; con una magnitud, si cambia entre las combinaciones.
- **Cada cosa en su lugar**, después de que el usuario viera pruebas repetidas en dos pantallas: Tabulaciones muestra los datos (tablas, promedios, gráficos y letras) y Relacionamiento prueba la relación, ahora con dos, tres o cuatro preguntas. Lo que no está marcado no sale. Chi-cuadrado (con sus observadas y esperadas), barajado y tabla con gráficos van en tarjetas separadas. Los reportes conservan el detalle completo.
- **Un valor de Z a la vez.** El usuario pidió tablas y gráficos en 2D bien visibles, sin mostrar juntas todas las tablas de Z: Z se cambia con una barra deslizante y W con botones. El mapa de calor y las barras sirven ahora también con tres y cuatro preguntas. Un primer dibujo en 3D se descartó. Se aplica en Relacionamiento y, con otra autorización del mismo día, en los gráficos de Tabulaciones. Los reportes no cambian y conservan todas las combinaciones. Cuando en Z o en W queda un solo valor, la pantalla lo explica en lugar de quitar la barra sin aviso, como observó el usuario.
- **Tablas de Tabulaciones completas.** El usuario probó la barra también en las tablas y pidió volver a las de antes, porque se perdía la tabulación agrupada con todas las combinaciones. La barra de Z, los botones de W y las letras quedan solo en los gráficos.
- **Relacionamiento igual con dos, tres o cuatro preguntas:** observadas y esperadas en tablas separadas y la tabla «Resumen de chi-cuadrado». La V de Cramér no se da con tres o cuatro, porque solo está definida para dos.
- **Nivel 0,05**, el mismo del cruce. Es exploratorio: no hay ajuste por la cantidad de pares, y la pantalla dice cuántos podrían pasar por azar.
- **Límites:** supone que los envíos son independientes, lo que no está comprobado en campo. No mide fuerza ni demuestra causa. Con cuatro preguntas no se recomiendan conclusiones.
- Solo en pantalla: no cambia resultados, huellas, configuraciones guardadas ni reportes. No hay migraciones nuevas ni implica aprobación metodológica o institucional.
