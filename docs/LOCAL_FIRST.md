# Trabajo local y sincronización

La tabulación descriptiva de hasta cuatro variables en Personalizar reporte se detalla en [TABULACION_MULTIVARIABLE.md](TABULACION_MULTIVARIABLE.md): fuente protegida y verificada, cálculo en worker sin nuevas consultas, bases por combinación y verificación al registrar. La definición se respalda; los datos de cálculo continúan en memoria de la pestaña.

## Acuerdo del usuario — 2026-11-16

Se autoriza evolucionar la aplicación hacia trabajo offline con datos descargados,
almacenamiento IndexedDB cifrado y cálculos locales versionados. Spring Boot mantiene
autenticación, permisos, recepción definitiva, auditoría y verificación de resultados.
Esta autorización cambia el reparto anterior de cálculos entre navegador y backend;
no concede aprobación metodológica o institucional a instrumentos ni resultados.

Los cambios de preguntas se guardarán localmente y sincronizarán como modificaciones
pequeñas, agrupando escritura rápida. Borrador, recepción y envío definitivo son estados
distintos. Cada operación necesitará identidad estable, revisión y confirmación para
evitar duplicaciones y sobrescrituras. La finalización requiere validación integral.

Las capturas conservan encuesta, definiciones y respuestas seleccionadas en un momento
determinado; nunca se actualizan en sitio. Un nuevo estado produce otra captura.
Los análisis identifican captura, configuración y versión del motor. Una verificación
en segundo plano corresponde solo a la revisión enviada, aunque continúe la edición.

La búsqueda de novedades es cada **12 minutos**, con página visible y conexión, y
mediante **Verificar cambios** en el footer. No se mantiene una conexión permanente.
Guardar/enviar explícitamente no espera ese intervalo. Se informa del progreso abajo.
Los errores no equivalen a guardado ni a sincronización confirmada.

## Incremento implementado

- Footer administrativo con comprobación manual y fecha de última comprobación exitosa.
- GET `/admin/sincronizacion/revision`, exclusivo ADMIN, sin datos de participantes.
- ETag de una revisión persistida; 304 sin cuerpo cuando coincide. Una lectura por clave
  primaria, sin recorrer respuestas ni recalcular estadísticas o hashes de paquetes.
- V30 registra cambios transaccionales mediante triggers en las tablas existentes.
  Un rollback revierte también la revisión. Nuevas tablas necesitan su trigger en la
  migración que las cree. PostgreSQL usa triggers por sentencia y H2 por fila.
- Revisión global conservadora: puede avisar por cambios ajenos a la pantalla, no
  identifica todavía cuál encuesta cambió. No es una huella criptográfica del contenido.
- Sin consultas iniciales adicionales desde JavaScript: la página entrega su revisión.
  No se consulta oculta/offline; reintentos automáticos espaciados hasta 96 minutos
  tras fallos; botón manual disponible. Timeout de 45 segundos, sin solicitudes solapadas.
- El aviso no reemplaza formularios, capturas ni reportes. Un 304 posterior no borra
  el aviso de cambios aún no incorporados a la página.

Cada pestaña tiene su comprobador; aún no se coordina entre pestañas. La fila global
serializa escrituras concurrentes: es una base inicial de bajo costo de lectura,
pendiente de particionar por encuesta si el volumen lo requiere. Comprobar puede
despertar el backend; no se promete eliminar ese costo.

## Trabajo todavía pendiente

No están implementados aún Service Worker, interfaz estática independiente, IndexedDB,
cifrado/desbloqueo offline, cola por pregunta, sincronización diferencial, resolución
de conflictos ni actualización de paquetes de la herramienta. El motor local de cruces
nominales se incorpora en la etapa descrita al final; no es aún un motor local completo
para todas las operaciones del sistema.
La preparación temporal de reportes que se describe abajo sí permite reutilizar cifras
y representaciones descargadas en la pestaña abierta, sin persistir respuestas en disco.
No cachear páginas administrativas actuales: contienen datos protegidos y CSRF.

El siguiente incremento debe definir el paquete de captura sin contactos, su esquema,
huella y autorización de descarga; almacenamiento cifrado con Web Crypto y desbloqueo
local preparado online, clave solo en memoria y bloqueo al cerrar. Las encuestas públicas
no tienen contraseña de participante: su borrador necesita un mecanismo propio, no
una contraseña administrativa embebida ni una clave guardada junto al ciphertext.
Se debe comprobar disponibilidad/cuota y éxito de la transacción IndexedDB antes de
anunciar guardado local. Posteriormente implementar cola idempotente y motor local con
casos de equivalencia contra el backend. Las transferencias grandes requerirán límites,
verificación de integridad y reanudación, sin bloquear confirmaciones pequeñas.

## Verificación del incremento

`ChangeRevisionIntegrationTest`: autenticación, rol, 200/304 y rollback de revisión.
`src/test/js/change-check.test.js`: intervalo, manual, visibilidad/conexión, ETag y errores.
Las pruebas H2 no equivalen a una ejecución de la migración contra PostgreSQL real.

Ejecutado en este incremento: 34 pruebas Java (3 de revisión y 31 de resultados),
62 pruebas JavaScript y `git diff --check`, sin fallos finales. No se realizó prueba
visual en navegador ni despliegue. No se conectó a bases remotas ni se cargaron datos reales.

## Incremento: preparación autónoma al abrir Crear reporte

Al entrar al personalizador, después de la vista previa inicial, se prepara un paquete
de representaciones compatibles con las preguntas de esa captura. Incluye comparaciones
existentes hasta el límite de diez del motor, priorizando las seleccionadas, y los
gráficos avanzados ya configurados. No calcula todas las combinaciones posibles entre
preguntas ni descarga encuestas ajenas. Los textos originales solo se preparan si se
seleccionaron explícitamente; las confirmaciones sensibles no se amplían automáticamente.

El endpoint POST `/admin/reportes/personalizar/preparar` exige ADMIN y CSRF, conserva
`no-store` y no crea ni modifica reportes, capturas o respuestas. Devuelve configuración,
cifras preparadas, HTML escapado y huella de la fuente. El navegador conserva ese paquete
únicamente en RAM. Los recursos JS/CSS y ECharts se cargan con la página.

Una barra inferior muestra descarga, bytes recibidos, pausa, disponibilidad o error.
La descarga empieza tras 1,5 segundos de reposo; tiene límite de 24 MB recibidos y timeout
de 90 segundos. Se cancela al ocultar o abandonar la página y al priorizar una consulta
interactiva. Al volver se reintenta la preparación pendiente. Una transferencia incompleta
se reinicia: no hay aún reanudación por rangos ni progreso persistente entre recargas.
Abortar el navegador no garantiza cancelar un cálculo ya iniciado dentro del servidor.
Ante error no hay un bucle de reintentos; se ofrece un botón para preparar de nuevo.

Con el paquete disponible se pueden cambiar títulos/comentarios, inclusión de preguntas,
representaciones y comparaciones descargadas sin pedir otra vista previa por cada edición.
Se preservan cifras, denominadores y estratos; se identifica como vista local pendiente
de verificación. No se recalcula chi-cuadrado en JavaScript en este incremento. Cambiar
supuestos, agregar una comparación o gráfico avanzado ausente, aplicar plantillas del
servidor o solicitar textos que no se descargaron requiere conexión y se informa.

Generar o guardar plantilla exige conexión, verifica la configuración exacta si proviene
de una proyección local y el servidor vuelve a validar su huella antes de registrarla.
Durante ese registro se bloquea el formulario para no descartar ediciones posteriores.
No se anuncia un registro confirmado si la petición falla.

Cerrar o recargar pierde el paquete de datos: esta etapa no sustituye al IndexedDB
cifrado acordado. El respaldo anterior de elecciones de presentación sigue separado;
no recibe contenido del paquete ni respuestas de participantes. No se cachea HTML
administrativo con Service Worker ni se guardan tokens en el nuevo módulo.

Verificación de esta etapa: 36 pruebas Java de resultados/plantillas, 66 pruebas
JavaScript y Chrome con fixtures sintéticas generadas por MockMvc. Se comprobó
lectura sin escritura, ADMIN/CSRF, exclusión de contactos originales, pausa y reintento
simulando visibilidad, edición y gráfico circular con red deshabilitada, ausencia de
POST al editar offline, títulos escapados y generación bloqueada offline. Se usaron
recursos reales y CSP del backend; esto no equivale a un despliegue ni a una prueba de
cifrado o persistencia offline. `git diff --check` no reportó errores.

## Aviso y recuperación de sesión en el personalizador

El editor muestra un aviso al recibir 401/403 o una redirección de login, sin navegar
fuera ni borrar las elecciones. Un 403 puede indicar sesión, CSRF o permisos: el aviso
pide verificarlos y no afirma que volver a iniciar sesión conceda un permiso ausente.
Un fallo de red/servidor tiene un mensaje distinto y no exige autenticarse por defecto.

El enlace de login abre otra pestaña. «Verificar sesión y continuar» consulta
`GET /admin/sesion-editor`, protegido por ADMIN y `no-store`, y renueva el CSRF en
memoria. El editor compara la huella de la cuenta actual con la que abrió la página:
otra cuenta no desbloquea el envío ni reemplaza el token del editor. Volver a enfocar
la página tras un rechazo permite verificar la sesión, sin sondeo periódico.
El login y la comprobación requieren servidor. No se reintenta automáticamente un
guardado que podría haber llegado: el usuario vuelve a pulsar Guardar/Generar.

Este aviso conserva el trabajo abierto, pero no cambia el límite de RAM de los datos
preparados ni promete recuperación de esos datos tras cerrar/recargar la pestaña.
Las credenciales y el nuevo token no se guardan en localStorage ni IndexedDB.

Verificación: cinco pruebas Java seleccionadas (incluido uso real del token CSRF
devuelto), ocho pruebas JavaScript de sesión/preparación y Chrome con 403 simulado,
conservación del título editado y renovación CSRF sin recarga.

### Rechazo 400 al preparar

Se corrigió un caso reproducido: al precargar una comparación, concatenar las dos
preguntas podía crear un título de más de 200 caracteres. La generación automática
ahora limita únicamente ese título de presentación, conservando las preguntas y las
elecciones explícitas. Una prueba del endpoint reproduce el 400 con título largo y
comprueba 200 con el título acotado. El registro de consola aportado por el usuario no
incluía el `message`, por lo que no identifica por sí solo cuál validación falló allí.

La barra inferior ahora muestra el motivo del backend. Un rechazo 4xx conserva el
paquete anterior y no se reintenta al volver a la pestaña sin una nueva solicitud.
Verificado con una prueba Java y siete pruebas JavaScript de preparación.

### Servidor detenido durante una comparación nueva

`ERR_CONNECTION_REFUSED` no significa falta de internet ni una sesión vencida: no hay
servidor aceptando la conexión. El navegador puede seguir marcando `navigator.onLine=true`.
Después de un fallo de transporte o respuesta 5xx, el editor pausa las nuevas operaciones
de servidor, mantiene las elecciones y explica la dependencia de los cruces nuevos.
Una comprobación explícita exitosa de conexión/sesión permite reanudarlas y descarta
los diagnósticos de compatibilidad fallidos. No se muestran mensajes crudos «Failed to fetch».
Esta era una limitación del incremento anterior, resuelta para cruces nominales por
la etapa siguiente. No se descargan todas las tablas de combinaciones posibles.
Verificado con doce pruebas JavaScript de sesión/preparación y revisión de sintaxis.

## Motor local de comparaciones nominales — 2026-11-16

El usuario autorizó implementar los cálculos sin conexión. La preparación incorpora
`CRUCES_LOCALES_V1`: diccionario de preguntas NOMINAL de selección única no identificativas,
opciones y filas de códigos/estados de la captura. Omite contactos, texto original,
identificadores de envíos y actores. Se conserva la unidad de un envío por fila; no se
deduplican participantes. El paquete identifica análisis, conjunto y huella lógica,
incluye una huella SHA-256 propia y se verifica en el navegador antes de utilizarlo.
La entrega mantiene ADMIN, CSRF, `no-store` y el límite existente de 24 MB.

El worker se carga antes de anunciar disponibilidad. Con la fuente descargada, la
compatibilidad y los nuevos cruces se calculan localmente en Web Worker, sin peticiones
ni generación masiva de todas las combinaciones. Se conserva el límite de 2500 celdas.
Los gráficos usan ECharts local y tienen tabla equivalente, denominadores y procedencia.

El motor calcula observadas, esperadas, porcentajes de fila/columna/total, marginales,
Pearson sin corrección de continuidad, grados de libertad, p por gamma regularizada
superior y V de Cramér. Suspende la inferencia sin datos, variación o independencia
asumida/documentada, con ceros estructurales o esperadas insuficientes en modo estricto.
El modo exploratorio conserva la advertencia de aproximación poco fiable. Las categorías
sin marginal permanecen en tablas y solo se retiran del contraste. `NO_SABE` es una
categoría; `NO_APLICA`, `SIN_RESPUESTA` y pregunta no recolectada quedan separados.
Los resultados locales no conceden aprobación metodológica ni institucional.

«Añadir al reporte» agrega un cruce `local-…` al borrador sin escribir en el servidor.
La copia de presentación respalda solo sus preguntas/selecciones, no datos ni conteos;
puede reconstruirse al descargar de nuevo la captura. El paquete y los resultados
locales permanecen en RAM: cerrar o recargar sigue necesitando servidor para recuperar
los datos. No se implementa todavía IndexedDB cifrado ni registro definitivo offline.

Al generar, con formulario bloqueado, cada cruce pendiente se recalcula y compara con
el backend: misma fuente, observadas, base, estado, grados de libertad y decisión;
χ²/p/V con tolerancia `1e-10 + 1e-8*abs(referencia)`. Una discrepancia detiene el registro
y conserva el borrador. El backend sigue calculando su resultado y verificando su propia
huella; no almacena cifras suministradas por el navegador. El registro de cruces reutiliza
el mecanismo idempotente existente y reemplaza IDs locales por persistidos antes de
verificar y generar el reporte. Un fallo posterior puede dejar cruces ya registrados,
sin anunciar que el reporte esté guardado; repetir no duplica esos cruces.

Verificación: 80 pruebas JavaScript; suites Java de resultados, plantillas y contrato
(39 pruebas); comparación de 144 casos sintéticos contra Commons Statistics del backend
con diferencia máxima observada de p `2.78e-17`. Referencias reproducibles con
`OfflineStatisticsContractTest` y `node scripts/verify-offline-statistics.cjs`.
Chrome comprobó crear/añadir un cruce, tabla y mapa de calor sin red y sin POST,
conservar elecciones ante 403, renovar CSRF, bloquear una discrepancia sin guardar
y reemplazar el ID local al registrar tras reconexión, usando fixtures MockMvc y CSP real.
No se probó contra producción ni se descargaron datos reales para estas comprobaciones.

El diagnóstico local de chi-cuadrado usa `chi-comparison`, siempre visible, en lugar
de la clase de guías ocultas. Explica en lenguaje claro cuándo no se ejecuta y muestra
«No calculado» para parámetros ausentes. Chrome verificó su visibilidad sin activar
guías y el motivo de menos de dos categorías activas en filas o columnas.

### Presentación completa del contraste y guías

Se reemplaza el resumen local reducido por una presentación completa. «Resultado de
la comparación» aparece antes de la matriz observada y los gráficos: χ² calculado,
χ² crítico, gl, alpha, p, V de Cramér, comparación calculado/crítico, conclusión y
advertencia exploratoria cuando corresponda. No depende del botón de guías.

El detalle conserva H₀/H₁, esperadas separadas, diferencias, aportes y residuos de
Pearson por celda y su suma diagnóstica, sin convertir una prueba suspendida en
inferencia. El valor crítico se obtiene invirtiendo la supervivencia de chi-cuadrado
con el alpha registrado; los cálculos y decisiones originales no cambian.

El renderer ahora incluye ayudas opcionales reales para reglas de decisión, esperadas,
aportes, grados de libertad, residuos, redondeo e interpretación. «Mostrar guías de
lectura» las revela; «Ocultar guías» las retira, manteniendo tablas y conclusión.

Verificado con 82 pruebas JavaScript, cinco pruebas Java de detalle/contrato y 148
casos sintéticos comparados con el backend (incluidos crítico y residuos). Chrome
comprobó resumen visible arriba, guías activas/inactivas, una prueba exploratoria,
otra sin variación y ausencia de desbordamiento de página a 390 píxeles. La tabla
aportada por el usuario se utilizó únicamente en una comprobación local no versionada;
los casos de prueba incorporados al código son sintéticos.

### Conservación de las tablas del backend en los cruces locales

Se completa la correspondencia visual para evitar pérdidas al pasar al renderer local:
«Frecuencias observadas» conserva su matriz O separada, encabezados, totales por fila,
columna y general; «Frecuencias esperadas bajo H₀» conserva su matriz E y márgenes.
Ambas permanecen visibles con guías activadas o desactivadas. La tabla mixta de
frecuencias y porcentajes se mantiene adicionalmente, con bases explícitas y cero
distinto de «Sin base» (sin añadir un símbolo % a una ausencia).

También se conservan el desarrollo de cada esperada mediante sus marginales, los
aportes/residuos, el resumen inferencial, las advertencias, los títulos de gráficos,
la explicación de lectura, los estados de pares y la política de comparaciones
múltiples. Para cruces persistidos se muestran su enlace y huella fuente; para
borradores locales no se inventan ID persistido, evidencia ni huella de resultado.
La tabla mixta se ofrece en un desplegable cuando no se selecciona «Tabla», sin
ocultar matrices O/E o conclusiones; los gráficos requieren pares con valor.

Chrome comprobó presencia y contenido de O/E con sus márgenes, conservación al
alternar guías, fórmulas, diagnóstico técnico, cero/ausencia, vista móvil y permanencia
de ambas matrices al añadir una comparación al reporte offline. Las 82 pruebas
JavaScript pasaron. Se actualizaron los recursos de Maven con `process-resources`.

La regresión visual queda reproducible con
`node scripts/verify-cross-presentation.cjs [ruta-a-chrome]`: usa únicamente casos
sintéticos, no requiere base de datos ni credenciales, y comprueba matrices O/E visibles
con guías ocultas, márgenes, fórmulas, porcentajes, ceros/ausencia y vista móvil.
El verificador se ejecutó correctamente con Chrome local.
