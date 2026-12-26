# Simulación de respuestas

La pestaña **Simular** del espacio de una encuesta genera envíos con números pseudoaleatorios. Sirve para probar el cuestionario, los resultados, los cruces y los reportes cuando todavía no hay datos de campo. Los envíos simulados no son datos observados: quedan clasificados como **sintéticos** y se pueden excluir de los resultados.

## Dónde está

`/admin/espacio/{encuesta}/simular?version={código}`. Requiere sesión de administrador. Solo trabaja con encuestas creadas con el editor y sobre una versión **publicada**. Una versión cerrada no admite lotes nuevos, pero sus lotes se pueden revisar y eliminar. El cuestionario original UMSS (catálogo inicial) no se simula; primero hay que crear una variante y publicarla.

## Qué se elige

| Campo | Regla |
|---|---|
| Cantidad de envíos | Entre 1 y 500 por lote. |
| Generador | Mixto, Multiplicativo o Random. |
| Mixto | Xn+1 = (a·Xn + c) mod m, r = Xn+1 / m. Valores por defecto: X₀ = 12345, a = 9301, c = 49297, m = 233280 (ciclo completo de 233280 números). |
| Multiplicativo | Xn+1 = (a·Xn) mod m, r = Xn+1 / m. Valores por defecto: X₀ = 12345, a = 16807, m = 2147483647 (ciclo de 2147483646 números). La semilla no puede ser 0 ni múltiplo de m. |
| Random | r = `new Random(semilla).nextDouble()` de Java. Si la semilla queda vacía, el servidor asigna una y la registra. |

Los parámetros congruenciales deben ser enteros: X₀ ≥ 0, a ≥ 1, c ≥ 0 y m ≥ 2, dentro del rango de `int`. El servidor valida todos los campos; el JavaScript de la página solo muestra los parámetros del generador elegido.

La semilla solo elige en qué punto del ciclo empieza la secuencia; una semilla más grande no lo alarga. El largo del ciclo depende de m, con a y c adecuados. Con los valores por defecto, un lote de 500 envíos y 48 números por envío (24000) no se repite. Los valores usados antes (X₀ = 23, a = 21, c = 13, m = 16384 y X₀ = 1, a = 11, m = 1009) siguen siendo válidos si se escriben en el formulario, y sirven para mostrar cómo se repite una secuencia.

## Visualizar los números antes de generar

**Visualizar números** muestra los números r que usaría el lote con los datos del formulario. No guarda ningún envío y no impide generar, aunque la secuencia se repita.

- **Arriba**, el detalle de un tramo (al abrir, los primeros 100 números). **Abajo**, todos los números del lote, con una ventana que se mueve o se estira para elegir el tramo.
- Si la secuencia se repite dentro del lote, una línea y un fondo distinto marcan cada vuelta del ciclo. **Ver dónde se repite** lleva a ese punto. Con más de 60 vueltas a la vista no se marcan.
- El texto indica cuántos números usa el lote, contando los de las combinaciones rechazadas, y desde qué número y envío se repiten.
- La tabla muestra el tramo elegido (hasta 200 números): posición, envío, r con cuatro decimales y a qué número anterior repite.
- El servidor recorre el cuestionario igual que al generar (`GET …/simular/vista-previa`, solo administrador). Con los mismos datos y la misma versión, el lote usa esos mismos números. Con Random y la semilla vacía, la semilla asignada queda escrita en el formulario; por eso el lote la registra como escrita y no como asignada por el servidor.
- El gráfico dibuja hasta 100000 números. El ciclo se busca en los primeros 200000.

## Bondad de ajuste

La misma vista previa comprueba con chi-cuadrado si las respuestas simuladas salieron repartidas como pide el modelo, es decir, con la misma probabilidad para cada opción.

- Se comprueban los números r en 10 intervalos iguales y cada pregunta de una sola respuesta. No se comprueban las preguntas de selección múltiple, de número ni de texto.
- χ² = Σ (observado − esperado)² / esperado, con esperado = n / k, gl = k − 1 y α = 0,05. La base n de cada pregunta son los envíos en que se respondió.
- **Salió parejo:** el χ² calculado no pasa del crítico. **No salió parejo:** lo pasa. **Pocos datos:** lo esperado en cada opción es menor que 5 y la prueba no se ejecuta.
- Aunque el generador esté bien, cerca de 1 de cada 20 comprobaciones falla solo por azar.
- El gráfico muestra lo que salió en cada opción y una línea con lo esperado. **Ver** cambia de pregunta. La tabla contiene todas las comprobaciones.
- La prueba compara la simulación con su propio modelo. No la compara con las respuestas reales ni demuestra que los números r sean independientes entre sí.

## Cómo se responde cada envío

Cada envío recorre las preguntas en el orden de la versión y toma los números r de la secuencia, uno tras otro:

- **Saltos:** una pregunta que no aplica según las respuestas anteriores queda sin respuesta (`NO_APLICA`).
- **Opción única:** todas las opciones tienen la misma probabilidad. Se elige la opción ⌊r·n⌋ (de 0 a n − 1).
- **Selección múltiple:** primero la cantidad k, con la misma probabilidad entre el mínimo (al menos 1) y el máximo permitidos; luego k opciones distintas, cada una con la misma probabilidad entre las que quedan.
- **Número entero:** uniforme entre el mínimo y el máximo de la pregunta. Sin mínimo se usa 0; sin máximo, mínimo + 100.
- **Texto, correo, teléfono o dirección web:** vacío si la pregunta es opcional. Si es obligatoria recibe un valor fijo: «Respuesta simulada» (ajustado a la longitud mínima y máxima), `simulado@ejemplo.invalid`, `+591 70000000` o `https://ejemplo.invalid`. Estos valores no consumen números r.
- Las preguntas cerradas opcionales se responden siempre.

Después, el envío pasa por el mismo validador del servidor que un envío público, incluidas las reglas entre preguntas. Si la versión rechaza la combinación, se genera otra con los números siguientes y se cuenta como **combinación rechazada**. Tras 200 rechazos seguidos para un mismo envío el lote se cancela y no se guarda ningún envío.

## Qué se guarda

- Cada envío es un envío normal de la versión: respuestas, estados `CON_VALOR`/`SIN_RESPUESTA`/`NO_APLICA`, captura lógica y huellas. La captura lógica exige el consentimiento del formulario, así que el envío lo registra como los demás. Que es simulado lo indican su lote y su clasificación, no el consentimiento.
- Cada envío recibe una clasificación de origen **SINTETICO** en `wrangling_origin_classification`, con el administrador y el motivo «Envío generado por la simulación de respuestas (lote …; generador y parámetros; probabilidades iguales por opción)». Es la revisión administrativa trazable que exige el proyecto; el participante nunca declara el origen.
- El lote (`response_simulation`, V35) guarda generador, semilla, parámetros, si la semilla la asignó el servidor, regla de probabilidad (`IGUALES`), cantidad pedida y creada, combinaciones rechazadas, números r usados, el ciclo detectado, administrador y fecha. `response_simulation_member` relaciona el lote con sus envíos.
- **Reproducible:** con el mismo generador, los mismos parámetros y la misma versión se obtienen los mismos envíos.
- **Ciclo:** un generador congruencial repite su secuencia. Si el ciclo se cierra dentro de los números usados, la tabla de lotes lo avisa: los envíos posteriores repiten combinaciones. Por ejemplo, el multiplicativo con a = 11 y m = 1009 repite su ciclo cada 1008 números y el mixto con a = 21, c = 13 y m = 16384 cada 16384 (ciclo completo).

## Escenarios: ¿qué pasaría si…?

La sección **Escenarios** de la pestaña Simular compara cómo se reparten hoy las respuestas de una pregunta con cómo se repartirían si se cumple un supuesto. Cubre RF13 con este modelo:

- **Entradas:** una pregunta de una sola respuesta, uno o dos escenarios con nombre, supuesto y porcentajes, la cantidad de respuestas por simulación (de 1 a 500) y el generador.
- **Hoy:** porcentajes de las respuestas recibidas a esa pregunta. No cuentan los envíos generados en Simular ni los duplicados confirmados. La base es la cantidad de envíos con respuesta y aparece junto a cada porcentaje.
- **Procedencia de «Hoy»:** se usan las respuestas recibidas. Si no hay, se usan los envíos ficticios importados, es decir, los clasificados `SINTETICO` que no pertenecen a un lote de Simular, con un aviso visible de datos ficticios. Si hay de las dos, aparece un selector y empieza en las recibidas. Nunca se mezclan en el mismo «Hoy».
- **Escenario:** porcentajes que escribe el administrador; deben sumar 100. La herramienta no sabe qué es una «crisis»: el nombre y el supuesto explican por qué cambian. Si un escenario tiene los mismos porcentajes que hoy, la página avisa y no simula.
- **Regla:** transformada inversa. El tramo de cada respuesta en [0, 1) mide lo mismo que su porcentaje, y sale la respuesta en cuyo tramo cae r. Es distinta de la regla de los lotes, que da la misma probabilidad a cada opción.
- **Repeticiones:** 1000. Hoy y los escenarios usan los mismos números r, así la diferencia viene del supuesto y no del sorteo.
- **Salidas:** promedio de respuestas y rango central (se descartan las 25 repeticiones más bajas y las 25 más altas). «Se nota» significa que el rango del escenario no se cruza con el de hoy; si se cruza, «puede ser azar».
- **Trazabilidad en pantalla:** supuesto, generador y parámetros, tramos y los primeros diez números r con la respuesta que produce cada uno. Las cifras recibidas y las simuladas van en columnas separadas.

Rutas, solo ADMIN y sin caché: `GET …/simular/escenarios` devuelve las preguntas y la procedencia (`source`: `RECIBIDAS` o `FICTICIAS`; vacío deja elegir al servidor), y `GET …/simular/escenarios/calcular` el resultado. No guardan envíos ni escenarios: para repetir un resultado se usan los mismos datos, porcentajes, cantidad y generador.

Límites:

- No es una predicción ni calcula cantidades de puestos. El resultado depende del supuesto.
- «Hoy» toma los porcentajes recibidos como si fueran exactos; el rango mide el azar de la simulación, no el error de la muestra. Una respuesta que nadie eligió vale 0 % y no sale nunca en «Hoy».
- Que los rangos no se crucen es un criterio de lectura, no una prueba de hipótesis.
- Cambia una sola pregunta: no traslada el efecto a las demás.
- Si el generador repite su ciclo y quedan menos de 200 repeticiones distintas, se avisa que el rango no es confiable.

## Eliminar un lote

Cada lote tiene **Eliminar lote**, con una casilla de confirmación. Se borran sus envíos (respuestas, estados, captura, clasificación y revisiones de duplicado relacionadas). Los demás envíos no cambian. El registro del lote queda marcado como eliminado, con quién lo eliminó y cuántos envíos borró.

Si un corte guardado incluye envíos del lote, primero hay que eliminar ese corte desde Resultados. Los análisis y reportes ya guardados conservan sus cifras congeladas.

## En Resultados

Resultados tiene el selector **Envíos incluidos según su origen**:

- **Todos** (por defecto): igual que antes; el conjunto lógico conserva `origin: TODOS`.
- **Sin sintéticos (excluye los simulados):** cuenta los envíos reales y los no verificados (`NO_DECLARADO`).
- **Solo sintéticos (simulados).**

El filtro se aplica en el servidor, al preparar el conjunto. Queda en el campo `origin` del conjunto (`TODOS`, `SIN_SINTETICOS` o `SINTETICO`). Un corte guardado lo conserva y lo muestra, y los cruces y reportes generados desde esa carga usan los mismos envíos. Los porcentajes usan como denominador los envíos incluidos. El filtro es por origen: también excluye o selecciona un envío que un administrador haya clasificado como sintético a mano.

## Duplicados

Los envíos simulados no son participaciones: no se comparan con un envío público. Un envío real con las mismas respuestas que uno simulado se guarda normalmente y no genera aviso de posible duplicado.

## Límites

- Los lotes usan un modelo de probabilidades iguales. No representan la distribución real de la población ni sustituyen datos de campo. Sus resultados no se presentan como hallazgos.
- No se simulan textos realistas ni correlaciones entre preguntas, salvo las que imponen los saltos y las reglas de validación.
- Esta herramienta no constituye una aprobación metodológica ni institucional de la simulación ni del instrumento. Falta confirmar con el docente si cubre la «experimentación por simulación con un modelo definido» del alcance.
