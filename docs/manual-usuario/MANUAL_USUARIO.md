# Manual de uso — Estudio de mercado UMSS

Recorridos ejecutados con datos ficticios en una aplicación Spring Boot real y base H2 aislada. Las capturas muestran acciones verificadas; no son resultados de campo ni aprobación institucional. Destinatarios: administradores y participantes.

## 1. Inicio público

Abre la página principal. Los participantes acceden a las encuestas sin cuenta administrativa.

![Inicio público](capturas/01.png)

## 2. Configuración inicial

Desde la máquina local, crea la primera cuenta: usuario, contraseña de al menos doce caracteres y confirmación. Esta pantalla solo está habilitada en el arranque local de configuración.

![Configuración inicial](capturas/02.png)

## 3. Iniciar sesión

Introduce las credenciales de la cuenta creada. La cuenta pertenece a la base de datos utilizada al configurarla.

![Iniciar sesión](capturas/03.png)

## 4. Credenciales incorrectas

Si aparece este aviso, revisa usuario y contraseña. El intento fallido no concede acceso al panel.

![Credenciales incorrectas](capturas/04.png)

## 5. Mis encuestas

Desde Mis encuestas abre una encuesta existente o utiliza Crear encuesta. Cada tarjeta muestra versiones y envíos, no personas o empresas únicas.

![Mis encuestas](capturas/05.png)

## 6. Crear una encuesta

En Mis encuestas pulsa Crear encuesta, escribe un nombre y una descripción y elige Crear y abrir borrador. El borrador aún no recibe respuestas.

![Crear una encuesta](capturas/06.png)

## 7. Configurar una pregunta

Escribe el enunciado, selecciona sección y tipo, marca si es obligatoria y añade cada respuesta en su casilla. Guarda la pregunta para incorporarla al borrador. Los códigos internos se conservan para relacionar las respuestas.

![Configurar una pregunta](capturas/07.png)

## 8. Borrador con preguntas

Añade una sección y luego preguntas. El editor permite configurar tipo, opciones, obligatoriedad, límites y condiciones; guardar el borrador conserva las versiones publicadas.

![Borrador con preguntas](capturas/08.png)

## 9. Vista previa del cuestionario

Revisa enunciados, opciones y saltos antes de publicar. Comprobar prueba valida el formulario sin guardar una participación.

![Vista previa del cuestionario](capturas/09.png)

## 10. Versión publicada

Publicar crea una estructura fija. Su enlace de versión conserva el instrumento contestado; el enlace principal utiliza la versión que actives.

![Versión publicada](capturas/10.png)

## 11. Panel protegido

Un visitante sin sesión encuentra el inicio de sesión al intentar entrar al panel. Las respuestas y exportaciones requieren autorización.

![Panel protegido](capturas/11.png)

## 12. Completar una participación

Selecciona respuestas, completa los campos que correspondan y revisa la aceptación antes de enviar. Las herramientas solo aparecen cuando se declara trabajo actual; en este ejemplo se admiten hasta dos.

![Completar una participación](capturas/12.png)

## 13. Corregir una respuesta obligatoria

El servidor rechaza una respuesta obligatoria ausente, indica los campos a revisar y mantiene el resto de respuestas. Corrige el formulario y vuelve a enviarlo.

![Corregir una respuesta obligatoria](capturas/13.png)

## 14. Comprobante del envío

La pantalla de agradecimiento confirma el guardado y muestra una referencia. Conserva esa referencia; ver esta pantalla sin comprobante no acredita un nuevo envío.

![Comprobante del envío](capturas/14.png)

## 15. Consulta administrativa de envíos

Desde Resultados abre Ver envíos para consultar las participaciones individuales. El acceso a detalles y contactos permanece restringido a administración.

![Consulta administrativa de envíos](capturas/15.png)

## 16. Revisar correspondencias CSV

Carga el archivo en la versión correcta. Revisa las columnas propuestas, la columna y valor de consentimiento, las opciones y la compatibilidad. Cargar todavía no incorpora respuestas.

![Revisar correspondencias CSV](capturas/16.png)

## 17. Revisión de importación desde un teléfono

Las casillas de compatibilidad y consentimiento deben poder leerse y marcarse por separado también en una pantalla estrecha.

![Revisión de importación desde un teléfono](capturas/17.png)

## 18. Confirmar el lote completo

Comprueba el número de filas y los valores antes de pulsar Confirmar importación completa. Si hay errores, el lote queda pendiente y no se incorporan filas parciales.

![Confirmar el lote completo](capturas/18.png)

## 19. Importación completada

El lote confirmado conserva el original y la revisión utilizada. Abre Ver respuestas o Ir a resultados para consultar los envíos incorporados.

![Importación completada](capturas/19.png)

## 20. Elegir hoja de Excel

Selecciona la hoja que contiene los encabezados y las respuestas. El libro original se conserva; cada hoja se revisa por separado.

![Elegir hoja de Excel](capturas/20.png)

## 21. Recepción histórica

Para una fuente histórica sin aceptación individual registrada, elige ese modo y registra tu revisión administrativa. Se conserva la ausencia de registro; no se inventa consentimiento ni se clasifica automáticamente el origen.

![Recepción histórica](capturas/21.png)

## 22. Resolver discrepancias de importación

Una categoría desconocida bloquea la confirmación. Revisa columna y lectura. Si es una categoría válida de la fuente, incorpórala en un borrador sucesor, publica y reutiliza el original en esa versión. No cambies una publicación existente ni elimines la fila para ocultar el problema.

![Resolver discrepancias de importación](capturas/22.png)

## 23. Resultados del total actual

Revisa el número de envíos, la versión y las bases de cada pregunta. Sin verificar identifica origen pendiente de revisión. Cambiar un gráfico conserva los datos cargados; Actualizar todos incorpora novedades.

![Resultados del total actual](capturas/23.png)

## 24. Diccionario de términos por pregunta

Elige alcance privado o global, escribe o carga equivalencias y previsualiza las menciones sobre las respuestas. Confirma la revisión y guarda. Los originales permanecen intactos; una revisión privada sustituye al global solo en esa pregunta.

![Diccionario de términos por pregunta](capturas/24.png)

## 25. Cantidades extraídas de respuestas de texto

Selecciona Datos cuantificables y una referencia principal. Carga equivalencias completas, revisa cada conversión y guarda. Las cantidades derivadas se expresan en la referencia declarada; los valores ambiguos siguen pendientes. Términos y cantidades son modos excluyentes por pregunta.

![Cantidades extraídas de respuestas de texto](capturas/25.png)

## 26. Configurar un corte

Elige fechas de recepción inclusivas en hora de Bolivia y las versiones a incluir. Aplica la selección y revisa los resultados antes de guardar. Las versiones incompatibles conservan sus estratos.

![Configurar un corte](capturas/26.png)

## 27. Corte guardado

El corte guardado conserva la selección y las fuentes. Guardar como nuevo corte crea otra captura; no modifica el corte histórico ni las respuestas originales.

![Corte guardado](capturas/27.png)

## 28. Personalizar el reporte

Revisa las fuentes congeladas y el título. Personalizar permite elegir preguntas, tablas, gráficos, comparaciones y comentarios. Los supuestos de independencia son supuestos del ejercicio, no una verificación de campo.

![Personalizar el reporte](capturas/28.png)

## 29. Preguntas y representaciones del reporte

Selecciona las preguntas que deseas incluir y abre su nombre para revisar su presentación. Una tabla equivalente permite leer las cifras del gráfico y sus denominadores.

![Preguntas y representaciones del reporte](capturas/29.png)

## 30. Comparación de dos preguntas

Elige dos preguntas compatibles para filas y columnas. Revisa la tabla, sus bases y el diagnóstico. Si se asume independencia para el ejercicio, el informe lo identifica; frecuencias esperadas pequeñas requieren cautela y no convierten el resultado en confirmatorio.

![Comparación de dos preguntas](capturas/30.png)

## 31. Tabulación cruzada

Selecciona de dos a cuatro variables en total; se admite como máximo una magnitud numérica. El orden fija ejes y capas. Revisa la vista previa y añade la tabulación al borrador. El servidor vuelve a calcularla al registrar el reporte.

![Tabulación cruzada](capturas/31.png)

## 32. Reporte guardado y exportaciones

El reporte conserva su corte aunque lleguen nuevos envíos. Exportar este reporte permite Word, Excel, CSV y JSON. Para PDF utiliza Guardar como PDF / imprimir; cada gráfico compatible ofrece PNG y SVG.

![Reporte guardado y exportaciones](capturas/32.png)

## 33. Biblioteca de reportes y plantillas

Las plantillas reutilizan la presentación; los reportes guardados conservan sus fuentes. Al aplicar una plantilla a otra fuente revisa preguntas, comparaciones y alcance.

![Biblioteca de reportes y plantillas](capturas/33.png)

## 34. Nueva versión sin alterar la anterior

Para cambiar una encuesta publicada crea una nueva versión en borrador. Revisa los cambios y publica; las respuestas anteriores mantienen su instrumento y versión.

![Nueva versión sin alterar la anterior](capturas/34.png)

## 35. Archivar y respaldar

Archivar conserva respuestas, importaciones y reportes, y cierra la recepción. Para eliminar una encuesta con datos primero descarga y comprueba el respaldo ZIP; luego confirma la eliminación definitiva.

![Archivar y respaldar](capturas/35.png)

## 36. Restaurar una encuesta archivada

Restaurar devuelve la encuesta al listado, pero no reabre automáticamente las versiones cerradas. Para recibir nuevas respuestas prepara y publica una nueva versión.

![Restaurar una encuesta archivada](capturas/36.png)

## 37. Confirmación de eliminación con respaldo

Comprueba que el ZIP se guardó completo antes de confirmar. Esta acción elimina definitivamente la encuesta y sus datos indicados. El respaldo permite recuperación técnica, no restauración automática por el importador.

![Confirmación de eliminación con respaldo](capturas/37.png)

## 38. Establecer las dos plantillas

Establecer encuestas predefinidas crea borradores editables de titulados y empleadores, sin cargar respuestas. Revisa sus notas de fuente, preguntas y opciones antes de publicar.

![Establecer las dos plantillas](capturas/38.png)

## 39. Encuesta oficial a titulados de Ingeniería en Sistemas

Ejemplo de llenado con datos ficticios. Revisa todas las secciones, conserva No sabe como categoría y completa únicamente las preguntas aplicables. Las plantillas requieren revisión del instrumento; su publicación no concede aprobación institucional.

![Encuesta oficial a titulados de Ingeniería en Sistemas](capturas/39.png)

## 40. Resultados: Encuesta oficial a titulados de Ingeniería en Sistemas

Consulta las bases por pregunta y los estados de respuesta. Esta ejecución utiliza una participación ficticia y no permite inferencia sobre la población del estudio.

![Resultados: Encuesta oficial a titulados de Ingeniería en Sistemas](capturas/40.png)

## 41. Encuesta oficial a empleadores de Ingeniería en Sistemas

Ejemplo de llenado con datos ficticios. Revisa todas las secciones, conserva No sabe como categoría y completa únicamente las preguntas aplicables. Las plantillas requieren revisión del instrumento; su publicación no concede aprobación institucional.

![Encuesta oficial a empleadores de Ingeniería en Sistemas](capturas/41.png)

## 42. Resultados: Encuesta oficial a empleadores de Ingeniería en Sistemas

Consulta las bases por pregunta y los estados de respuesta. Esta ejecución utiliza una participación ficticia y no permite inferencia sobre la población del estudio.

![Resultados: Encuesta oficial a empleadores de Ingeniería en Sistemas](capturas/42.png)

## 43. Cerrar sesión

Al terminar, cierra la sesión desde la barra administrativa. Volver a una ruta protegida requiere iniciar sesión de nuevo.

![Cerrar sesión](capturas/43.png)

## Alcance y límites

Alcance de esta edición: configuración, acceso, editor, publicación, condiciones, envío, CSV, Excel histórico, discrepancias, resultados, diccionarios privados de términos y cantidades, corte, comparaciones, tabulación cruzada, reporte, plantilla, exportaciones, versiones, archivado, restauración, respaldo, eliminación y ambos cuestionarios predefinidos. No se verifican todas las combinaciones de preguntas, todos los navegadores, accesibilidad completa, grandes volúmenes, PostgreSQL ni despliegue remoto en esta ejecución. Radar, dispersión y diccionarios compartidos requieren ampliar los recorridos de navegador. La simulación no se presenta como implementada o verificada por este manual.

Consulta `verificacion.json` para el registro de ejecución. Las descargas de ejemplo y la traza pueden contener datos ficticios de prueba. El administrador se creó con una contraseña aleatoria efímera, no reutilizable.

Guías complementarias del repositorio: [Importación](../ASISTENTE_IMPORTACION.md), [Recepción histórica](../IMPORTACION_HISTORICA.md), [Diccionarios](../DICCIONARIOS_Y_CANTIDADES.md), [Tabulación multivariable](../TABULACION_MULTIVARIABLE.md), [Exportaciones](../EXPORTACIONES_REPORTES.md).
