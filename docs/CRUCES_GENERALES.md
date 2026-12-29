# Cruces y chi-cuadrado generales: incremento local

**Actualización:** las [plantillas y reportes HTML](REPORTES_HTML.md) ya permiten incorporar cruces guardados del mismo conjunto que el análisis. Los límites sobre reportes en este documento corresponden al incremento anterior.

Fecha: 2026-10-14. Autorizado mediante «ok luz verde» después de explicar el alcance. Continúa los descriptivos generales, sin commit, push ni despliegue.

## Cómo probarlo

Reinicia desde la raíz con `mvn "-Dspring-boot.run.profiles=dev" spring-boot:run`. Este recorrido utiliza H2 local; no combines `local` si conecta a Neon.

1. Panel → **Preparar datos de encuestas nuevas** → abre un conjunto guardado.
2. Pulsa **Configurar cruce de preguntas**.
3. Elige dos preguntas distintas de selección única incluidas como nominales. Si hay menos de dos, prepara otro conjunto con esas variables.
4. Conserva alpha `0.05` o establece el nivel decidido para ese contraste.
5. Para revisar solo el cruce, deja sin marcar independencia: se guardará la tabla y se explicará por qué no se ejecuta inferencia.
6. Solo si tienes documentación metodológica, marca independencia e indica unidad y evidencia, sin contactos ni identificadores. Marca ceros estructurales si existen combinaciones imposibles por diseño.
7. Pulsa **Guardar cruce**. Consulta tabla, mapa de calor, diagnóstico, pares excluidos y resultado JSON. El enlace **Conjunto fuente** identifica los datos exactos usados.

## Contrato estadístico

`CRUCE_GENERAL_V1` utiliza exclusivamente una encuesta/versión y configuración de un conjunto general congelado. Solo admite preguntas nominales de selección única (`radio` o `select`); rechaza números, selecciones múltiples, preguntas excluidas, códigos ajenos, la misma pregunta en ambos ejes y cruces mayores de 2500 celdas.

Cada par entra cuando ambas preguntas registran `CON_VALOR`. Los demás quedan contabilizados por combinación de `CON_VALOR`, `SIN_RESPUESTA` y `NO_APLICA`. `NO_SABE` permanece una categoría propia. No se infieren estados históricos, elegibilidad ni independencia por cantidad de envíos o coincidencias de contactos.

La tabla conserva todas las categorías, incluidos conteos cero. Presenta observadas, totales, porcentajes por fila, columna y total de pares con valor, cada uno con su base; base cero produce `null`, mostrado como «Sin base». Las esperadas se identifican como diagnóstico. El mapa de calor representa conteos observados calculados en Java y mantiene la tabla equivalente.

Chi-cuadrado usa el cálculo existente de Pearson, sin corrección de continuidad, con alpha registrado. Retira filas y columnas sin observaciones únicamente para la prueba, registrando sus índices. Requiere dos categorías activas por eje, documentación de independencia, ausencia de ceros estructurales declarados y todas las frecuencias esperadas activas ≥5.

Si no corresponde ejecutar, se conserva el diagnóstico y p, decisión y V de Cramér permanecen `null`. Esto no es «no rechazar H0» ni evidencia de ausencia de asociación. Si corresponde, conserva chi-cuadrado, grados de libertad, p, decisión `p < alpha` y V de Cramér sin corrección de sesgo. No se transforma la asociación en causalidad ni alcance poblacional.

Cada cruce constituye un contraste individual. No se declara ajuste global de multiplicidad entre cruces exploratorios. Registrar una declaración administrativa de independencia no prueba su validez ni otorga aprobación institucional; la evidencia requiere revisión metodológica.

## Mapa de asociaciones

En **Resultados → Relacionamiento → Mapa de asociaciones** se ven de una vez todos los pares de preguntas de una sola respuesta. Las mismas preguntas van en filas y columnas, y un cuadro más oscuro indica una relación más fuerte, de 0 a 1 (V de Cramér). Un clic abre ese par en «Cruce categórico».

- `GET /admin/espacio/{slug}/resultados/consulta/asociaciones?frameId=…` devuelve las preguntas y los pares sobre los datos ya cargados. Requiere ADMIN, no se guarda en caché y no escribe en la base.
- Cada valor sale de `GenericCrossService.calculate` y `StatisticalMath.contingency`, los mismos del cruce, así que coincide con el que muestra «Cruce categórico». Se usa el supuesto de independencia del ejercicio, no comprobado en campo.
- **✓ no parece casualidad:** la prueba por barajado da p menor que 0,05. Aquí se hacen 2.000 mezclas por par; al abrir el cruce, 10.000, así que el p puede variar un poco.
- La tabla conserva aparte la columna de chi-cuadrado: «Datos suficientes» si todas las frecuencias esperadas son 5 o más, y «Poco fiable: pocos datos» en los demás.
- **Gris:** la misma pregunta, o un par que no se puede calcular porque nadie respondió ambas preguntas, todos eligieron lo mismo en una de ellas o supera 2500 celdas.
- Debajo hay una lista de hasta 15 pares que pasan la prueba y tienen una relación de 0,10 o más, ordenados por p y, si empatan, por la fuerza de la relación. Una tabla aparte muestra todos.
- El Word del reporte conserva su criterio anterior (datos suficientes para chi-cuadrado) y no incluye el barajado.
- No entran textos, números ni selección múltiple. Con versiones u orígenes mezclados pide elegir uno.
- Al comparar cientos de pares, algunos parecen relacionados por casualidad. El mapa dice cuántos cabría esperar (5 de cada 100) y no aplica un ajuste por esa cantidad; la revisión se hace en el cruce.

## Qué muestra Relacionamiento

«Cruce categórico» compara de dos a cuatro preguntas; una de ellas puede ser una cantidad. **Lo que no está marcado no sale:**

| Marcado | Qué aparece |
| --- | --- |
| Tabla | Frecuencias observadas; con una cantidad, envíos y promedio de cada grupo |
| Mapa de calor, barras | Su gráfico; con tres o cuatro preguntas, el del valor de Z y W elegido |
| χ² Independencia | Tabla «Resumen de chi-cuadrado», conclusión, curva y dos tablas: observadas y esperadas. Las hipótesis y el cálculo por celda quedan cerrados en «Ver cómo se calculó» |
| Barajado | Resultado, conclusión y gráfico de las mezclas |

- Cada parte va en su propia tarjeta, en este orden: chi-cuadrado, barajado y, al final, tabla y gráficos. Con dos preguntas, la tabla del final añade los porcentajes de fila, columna y total. Con tres o cuatro no se repite: con χ² marcado, las observadas ya salen en su tarjeta. Los reportes no cambian: allí el detalle de chi-cuadrado sigue completo.
- Si no hay ninguna representación ni prueba marcada, se pide marcar una. Si solo hay pruebas, se ven, pero no se pueden guardar: una configuración guardada necesita al menos una representación.

### Tres o cuatro preguntas, cantidades y selección múltiple

- **Letras.** X filas, Y columnas, Z capas y W un cubo por opción. Una cantidad toma la última letra.
- **Tablas.** Una por cada opción de Z y W, de a una a la vez. Con χ² marcado son dos tablas separadas, igual que con dos preguntas: **Observadas (O)** y **Esperadas (E)**, siempre del mismo valor de Z y W. La esperada es el producto de los totales de cada pregunta dividido entre n (dos preguntas), n² (tres) o n³ (cuatro). Las opciones que no eligió ninguno de los envíos que contestaron todas las preguntas no forman casillas y se nombran al final.
- **Resumen de chi-cuadrado.** La misma tabla que con dos preguntas: χ² calculado y crítico, grados de libertad, α y valor p. La V de Cramér mide la fuerza de la relación entre dos preguntas; con tres o cuatro la fila dice «Solo se calcula con dos preguntas».
- **Chi-cuadrado del cubo.** Contrasta que ninguna de las preguntas tenga que ver con las otras. Los grados de libertad son casillas − 1 − la suma de (opciones − 1). Si alguna casilla espera menos de 5 envíos, se avisa que no es fiable. Con selección múltiple no se calcula.
- **Barajado.** Mezcla cada pregunta por separado. Un p bajo dice que al menos dos están relacionadas, no cuáles. Con muchas selecciones múltiples hace 2.000 mezclas en lugar de 10.000 y la pantalla lo dice.
- **Con una cantidad** solo se prueba si cambia de un grupo a otro, con el orden de los valores (H de Kruskal-Wallis). Chi-cuadrado se desactiva porque compara respuestas que se cuentan.
- **Cuatro preguntas** dejan muchas casillas vacías: la pantalla dice cuántas y pide no sacar conclusiones.
- Con versiones u orígenes mezclados se pide elegir uno solo.
- Esta vista todavía no se guarda ni se añade a un análisis. `POST …/consulta/preview` la devuelve en `relation` cuando se pide con `"relation": true`; la calcula `TabulationRelation` sin cambiar el protocolo de tabulación ni sus huellas.

### Cambiar entre los valores de Z y de W

Con tres o cuatro preguntas se ven las tablas y los gráficos, en 2D, de **un valor de Z y uno de W**.

- **Z** se cambia con una barra deslizante, con las flechas ◀ ▶ o con el teclado. **W** se cambia con botones, uno por cada opción.
- Si todos los envíos que contestaron las preguntas elegidas respondieron lo mismo en Z o en W, no hay otro valor que recorrer: un aviso lo dice y pide poner otra pregunta en esa letra.
- La barra se queda arriba al bajar por la tarjeta. Si hay dos tarjetas (chi-cuadrado y gráficos), cambian juntas. Al mostrar u ocultar una representación se conserva el valor elegido.
- La escala de colores y la altura del eje salen de todos los valores de Z y W, así que se pueden comparar entre sí.
- Chi-cuadrado y barajado usan todos los valores juntos, no solo el que se ve; la pantalla lo dice.
- **Con una cantidad**, los gráficos muestran el promedio. Las barras apiladas se desactivan porque los promedios no se suman, y el mapa de calor necesita otras dos preguntas. Un grupo sin envíos queda vacío, no en cero.
- El navegador solo elige qué parte del cubo mostrar; las cifras son las que calculó el servidor.

## Prueba por barajado

El botón **Barajado**, junto a «χ² Independencia», muestra u oculta la prueba en la vista previa de «Cruce categórico». Responde si la relación observada puede ser casualidad y sirve también cuando hay esperadas menores de 5.

- Mezcla al azar las respuestas de una pregunta entre los mismos envíos 10.000 veces y cuenta en cuántas el χ² es igual o mayor que el real. `p = (mezclas que lo igualan o superan + 1) / (mezclas + 1)`. No crea respuestas ni escribe en la base.
- La semilla es fija y los envíos se ordenan por sus respuestas antes de mezclar: los mismos datos dan siempre el mismo resultado, también en otra computadora.
- Con selección múltiple mueve juntas todas las opciones de cada envío, así que también se puede calcular ahí.
- **Supone lo mismo que chi-cuadrado sobre los envíos:** que son independientes. Los repetidos la afectan igual. No mide la fuerza de la relación ni demuestra causa.
- `POST …/resultados/consulta/preview` la devuelve aparte (`shuffle`). No entra en el resultado, en su huella, en las configuraciones guardadas ni en los reportes.
- El cálculo está en `ShuffleContrast`. Con versiones u orígenes mezclados el botón queda desactivado.

## Curva de chi-cuadrado

Debajo de la conclusión, la vista previa de «Cruce categórico» dibuja la curva de chi-cuadrado con los grados de libertad de la tabla, la zona de rechazo, el valor crítico y el χ² calculado. Si la línea del calculado cae en la zona naranja, hay evidencia de relación; si queda antes, no alcanza para afirmarlo.

- `ChiSquareDetails.curve` calcula los puntos en el servidor. El navegador solo los dibuja y la tabla «Resumen de chi-cuadrado» contiene las mismas cifras.
- Si el χ² calculado es mucho mayor que la escala, su línea se dibuja en el borde derecho y la leyenda dice «queda más a la derecha».
- Sin valor p no hay curva. En una comparación exploratoria se avisa que hay pocos datos.
- La curva aparece en la vista previa del cruce y en el Word. No aparece en la vista web del reporte ni en Excel.

## Tabulaciones con un color por grupo

El gráfico de frecuencias de una tabulación de dos a cuatro preguntas usa barras agrupadas: cada color es una respuesta de una de las preguntas y el título indica cuál. Se toma la segunda pregunta; si tiene más de ocho respuestas, la primera que tenga ocho o menos. Si ninguna cumple, queda una sola serie. Los colores se comprobaron para daltonismo. La tabla no cambia.

## En el Word del reporte

El Word incluye la curva de cada cruce con prueba calculada, las barras por grupo de cada tabulación y la lista «Relaciones más fuertes entre preguntas», con hasta 15 pares y el mismo orden del mapa. Los gráficos son nativos y se pueden editar.

La curva y la lista se calculan al exportar, desde el mismo conjunto congelado del reporte. No cambian el contenido guardado ni su huella, así que también salen en reportes anteriores. La lista no se calcula si el conjunto mezcla versiones u orígenes y se omite si el reporte no incluye tablas.

## Conservación y archivos

V12 añade `survey_general_cross` con conjunto fuente, actor, fecha, especificación y huella, resultado y huella. No modifica V1–V11 ni formatos anteriores. Al abrir se verifica el conjunto congelado, ambas huellas y la correspondencia del cálculo. Cambios posteriores en respuestas, origen o versión activa no alteran cruces guardados.

`GenericCrossService`, `GenericCrossController`, las plantillas `generic-crosses.html`/`generic-cross.html` y `generic-cross.js` implementan el recorrido. Todas las rutas requieren ADMIN; POST conserva CSRF; JSON y pantallas no se almacenan en caché. Etiquetas y evidencia se escapan; ECharts local utiliza tooltips sobre canvas sin interpretar HTML proporcionado. Si el mapa falla, la tabla sigue disponible.

Las plantillas de reportes editables, exportaciones estadísticas CSV/Excel/PDF, filtros adicionales y familias de contrastes configurables continúan pendientes. El protocolo original UMSS y los descriptivos generales se conservan.

## Verificación

La suite completa pasó **424 pruebas Java en H2 y 424 en la ejecución con PostgreSQL 18 local**, sin fallos ni omisiones. Se utilizaron datos ficticios y una base temporal; no se conectó a Neon ni se realizó commit, push o despliegue.

Pruebas con tabla conocida `[[10,20],[20,10]]`: chi-cuadrado ≈6.666667, p≈0.009823 y V≈0.333333. Casos sin datos, sin variación, sin evidencia, esperadas insuficientes, ceros estructurales, categorías cero, pares incompletos y selecciones incompatibles. También se verifican conservación ante cambios posteriores, huellas, ADMIN/CSRF, escapes y acceso a resultados.

Chrome comprobó selector y resultado con HTML real y datos ficticios a 360, 768 y 1280 píxeles, incluyendo el mapa de calor real, sin desbordamiento ni excepciones JavaScript. No constituye una auditoría completa de accesibilidad.
