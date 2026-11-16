# Auditoría de Resultados y Reportes — 2026-11-16

Revisión de pantallas, renderizadores y criterios documentados tras la incorporación
del trabajo local. Se corrigieron pérdidas de presentación y problemas de flujo;
las fuentes congeladas, migraciones históricas y decisiones metodológicas se conservan.

## Reportes: omisiones corregidas

| Hallazgo | Corrección |
|---|---|
| Documento local reducido | Se conserva la estructura HTML del backend, con contexto, fechas de recepción, modo, secciones, advertencias y fuentes. |
| Encabezados y orden diferentes | Descriptivos y avanzados preceden a cruces; se respeta el orden seleccionado de comparaciones. |
| Opciones de tablas ignoradas | Preguntas y avanzados conservan tablas equivalentes desplegables; ocultar tablas no elimina el diagnóstico de chi-cuadrado. |
| Tablas de representaciones desmarcadas | Se retiran los bloques auxiliares de histograma, caja y tiempo cuando no corresponden. |
| Textos descargados que no se podían desmarcar offline | Se admite reducir la selección local y se retiran sus bloques y datos de la proyección. Las nuevas solicitudes sensibles siguen requiriendo confirmación. |
| Títulos antiguos en captions | Se actualizan encabezados y títulos de tablas junto con el título de presentación. |
| Comentarios sin saltos de línea | Se conservan los párrafos y clases de presentación originales. |
| Cruces locales desmarcados bloqueaban generar | El payload del servidor excluye referencias locales no incluidas; el borrador conserva sus definiciones para recuperarlas. |
| Recuperación incompleta de locales quitados | Se respaldan definiciones sin datos de respuestas y se reconstruye el catálogo local al preparar. |
| Plantilla con control de independencia desfasado | Se conservan/sincronizan los supuestos y botones con la configuración efectiva. |
| Opciones antiguas tras editar diccionarios | Se actualizan metadata numérica/derivada y selectores conservando elecciones; al volver del gestor hay lectura explícita de metadata sin originales. |
| Botón de cambios inerte en pantallas con head propio | Se carga el comprobador en reporte generado y análisis/cruces avanzados. |

Las matrices observada y esperada, marginales, porcentajes, contribuciones/residuos,
crítico, conclusión, guías, exclusiones y trazas restaurados se mantienen y se verifican
también al agregar el cruce al reporte local.

## Resultados y dashboard: correcciones

- Recuperación de sesión sin abandonar la página ni borrar tablas o preferencias.
  Si el frame ya no existe en la nueva sesión, se exige actualización explícita;
  no se reemplaza silenciosamente el conjunto de datos.
- Generación de reporte y exportaciones controladas, evitando navegación a un 403.
- Nombre y revisión correctos de diccionarios cuantificables compartidos.
- Tabla mensual equivalente para líneas y áreas, con método y conteos.
- Carga del comprobador de cambios del footer en dashboard.

No se encontraron eliminaciones de frecuencias, resúmenes univariados, perfiles o
estratos en los fragments actuales de Resultados. Se verificaron sus rutas y las
pruebas existentes; esto no afirma ausencia absoluta de otros defectos.

## Evidencia

- 89 pruebas JavaScript aprobadas.
- 34 pruebas de resultados, cuatro de plantillas y una de recuperación de sesión
  aprobadas; además 37 de visualización aprobadas en la ejecución ampliada.
- Chrome: matrices O/E, contexto, secciones, tablas, selección de textos, captions,
  comentarios, orden y estratos; flujo offline/reconexión de Reportes y conservación
  de Resultados ante 403 con actualización explícita posterior.
- `scripts/verify-cross-presentation.cjs` conserva regresiones visuales reproducibles
  con datos sintéticos. Se revisaron diferencias y sintaxis.

## Límites que siguen pendientes

El paquete permanece en RAM y no implementa IndexedDB cifrado ni reapertura autónoma
offline. El registro y las exportaciones definitivas siguen requiriendo backend.
Aplicar plantillas o incorporar datos/gráficos no descargados requiere conexión.
No se desplegó en producción ni se utilizaron fuentes privadas para estas pruebas.
