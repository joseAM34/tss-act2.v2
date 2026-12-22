# Simulación de respuestas

La pestaña **Simular** del espacio de una encuesta genera envíos con números pseudoaleatorios. Sirve para probar el cuestionario, los resultados, los cruces y los reportes cuando todavía no hay datos de campo. Los envíos simulados no son datos observados: quedan clasificados como **sintéticos** y se pueden excluir de los resultados.

## Dónde está

`/admin/espacio/{encuesta}/simular?version={código}`. Requiere sesión de administrador. Solo trabaja con encuestas creadas con el editor y sobre una versión **publicada**. Una versión cerrada no admite lotes nuevos, pero sus lotes se pueden revisar y eliminar. El cuestionario original UMSS (catálogo inicial) no se simula; primero hay que crear una variante y publicarla.

## Qué se elige

| Campo | Regla |
|---|---|
| Cantidad de envíos | Entre 1 y 500 por lote. |
| Generador | Mixto, Multiplicativo o Random. |
| Mixto | Xn+1 = (a·Xn + c) mod m, r = Xn+1 / m. Valores de ejemplo: X₀ = 23, a = 21, c = 13, m = 16384. |
| Multiplicativo | Xn+1 = (a·Xn) mod m, r = Xn+1 / m. Valores de ejemplo: X₀ = 1, a = 11, m = 1009. La semilla no puede ser 0 ni múltiplo de m. |
| Random | r = `new Random(semilla).nextDouble()` de Java. Si la semilla queda vacía, el servidor asigna una y la registra. |

Los parámetros congruenciales deben ser enteros: X₀ ≥ 0, a ≥ 1, c ≥ 0 y m ≥ 2, dentro del rango de `int`. El servidor valida todos los campos; el JavaScript de la página solo muestra los parámetros del generador elegido.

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
- **Ciclo:** un generador congruencial repite su secuencia. Si el ciclo se cierra dentro de los números usados, la tabla de lotes lo avisa: los envíos posteriores repiten combinaciones. Con los valores de ejemplo, el multiplicativo repite su ciclo cada 1008 números y el mixto cada 16384 (ciclo completo). Un lote grande con el multiplicativo de ejemplo puede superar los 1008 números.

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

- Es un modelo de probabilidades iguales. No representa la distribución real de la población ni sustituye datos de campo. Sus resultados no se presentan como hallazgos.
- No se simulan textos realistas ni correlaciones entre preguntas, salvo las que imponen los saltos y las reglas de validación.
- Esta herramienta no constituye una aprobación metodológica ni institucional de la simulación ni del instrumento. Falta confirmar con el docente si cubre la «experimentación por simulación con un modelo definido» del alcance.
