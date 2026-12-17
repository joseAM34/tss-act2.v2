# Diccionario temático para herramientas demandadas (CP-C3-28 / DEF-I3-14)

Las preguntas `herramientas_tecnologicas` y `areas_emergentes` de la encuesta a empleadores son texto libre. Sin diccionario, Resultados solo muestra la cobertura «Con respuesta / Sin respuesta». La auditoría lo leyó como respuestas de sí o no, que no dicen qué herramientas se demandan.

Para ver las herramientas agrupadas por tema:

1. En Render, abre **Panel de gestión → encuesta de empleadores → Resultados**.
2. Elige la pregunta de herramientas y abre el engranaje de **Coincidencias**.
3. En **Agrupación de términos**, pega las reglas de abajo. Previsualiza, revisa y guarda.
4. Pulsa **Actualizar esta pregunta** y captura la tabla y el gráfico de menciones.

Cada respuesta cuenta una vez por tema, con un denominador explícito: las respuestas con valor. Las respuestas que no mencionan ningún tema aparecen como «sin coincidencia». Ninguna se reclasifica ni se borra. Revisa la vista previa y añade las variantes reales que falten antes de guardar.

```text
Cloud=cloud|nube|aws|amazon web services|azure|google cloud|gcp|computacion en la nube
Contenedores y DevOps=docker|kubernetes|k8s|devops|ci cd|jenkins|gitlab|github actions|terraform
Control de versiones=git|github|bitbucket
Inteligencia artificial=inteligencia artificial|ia|ai|machine learning|aprendizaje automatico|deep learning|chatgpt|llm|ia generativa|copilot
Datos y analítica=big data|power bi|tableau|data science|ciencia de datos|analitica|business intelligence|bi|etl|spark|databricks
Bases de datos=sql|postgresql|postgres|mysql|oracle|sql server|mongodb|nosql|base de datos|bases de datos
Desarrollo web=react|angular|vue|node|nodejs|javascript|typescript|html|css|laravel|django|spring|spring boot
Lenguajes backend=java|python|c#|net|dotnet|php|go|golang|kotlin
Desarrollo móvil=flutter|android|ios|react native|desarrollo movil|aplicaciones moviles|swift
Ciberseguridad=ciberseguridad|seguridad informatica|seguridad de la informacion|ethical hacking|pentesting|iso 27001
Redes e infraestructura=redes|cisco|linux|servidores|virtualizacion|vmware|infraestructura
ERP y sistemas empresariales=erp|sap|odoo|crm|salesforce
Metodologías ágiles=scrum|agile|agil|agiles|kanban|jira
Automatización y RPA=rpa|automatizacion|uipath|power automate|n8n
Blockchain=blockchain|cadena de bloques|smart contracts
IoT=iot|internet de las cosas|arduino|raspberry
```

Para `areas_emergentes` se pueden reutilizar las mismas reglas desde el diccionario global, en el pie de página: **Opciones de encuestas → Alimentar diccionario**.
