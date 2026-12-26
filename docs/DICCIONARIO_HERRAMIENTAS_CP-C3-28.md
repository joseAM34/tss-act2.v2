# Diccionario temático para herramientas demandadas (CP-C3-28 / DEF-I3-14)

Las preguntas `herramientas_tecnologicas` y `areas_emergentes` de la encuesta a empleadores son texto libre. Sin diccionario, Resultados solo muestra la cobertura «Con respuesta / Sin respuesta». La auditoría lo leyó como respuestas de sí o no, que no dicen qué herramientas se demandan.

La agrupación viene con la aplicación, en `src/main/resources/dictionaries/herramientas-tecnologicas.txt`. Para usarla:

1. Abre **Panel de gestión → encuesta de empleadores → Resultados** y elige la pregunta de herramientas.
2. Abre el engranaje de **Coincidencias** y, en **Agrupación de términos**, pulsa **Usar esta agrupación**.
3. Revisa los temas, marca la casilla y guarda. Repite los pasos en `areas_emergentes` si la necesitas.

La agrupación se guarda como diccionario privado: se aplica solo a esa pregunta y no afecta a otros textos. El botón propone; nada cambia hasta guardar. Una vez guardada, Resultados abre esa pregunta con el gráfico y la tabla de temas, de mayor a menor.

Cada respuesta cuenta una vez por tema, con un denominador explícito: las respuestas con valor. Las respuestas que no mencionan ningún tema aparecen como «sin coincidencia». Ninguna se reclasifica ni se borra. La lista incluye variantes y errores de escritura frecuentes («phyton», «maching learning»). Si aparecen variantes nuevas, se añaden antes de guardar.

Las reglas actuales son:

```text
Inteligencia artificial=inteligencia artificial|inteligencia artifical|inteligente artificial|ia|ai|ia generativa|machine learning|maching learning|aprendizaje automatico|deep learning|agentes inteligentes|llm|mcp|prompts|promts
Asistentes de programación con IA=asistentes de programacion|claude|claude code|cursor|copilot|github copilot|codex|antigravity|kiro|opencode|chatgpt
Computación en la nube=computacion en la nube|cloud|cloud computing|nube|aws|amazon web services|azure|google cloud|gcp|vercel|supabase
Contenedores y DevOps=contenedores y devops|contenedores|docker|dockers|kubernetes|k8s|devops|ci cd|jenkins|gitlab|gitlab ci|github actions|terraform
Control de versiones=control de versiones|gestion de versiones|git|git hub|github|bitbucket
Análisis y ciencia de datos=analisis de datos|ciencia de datos|analitica de datos|big data|data science|data warehouse|power bi|tableau|business intelligence|etl|spark|databricks|pandas|excel
Bases de datos=bases de datos|base de datos|bd|db|sql|sql server|postgresql|postgreesql|postgres|mysql|oracle|mongodb|nosql
Lenguajes de programación=lenguajes de programacion|lenguaje de programacion|python|phyton|java|kotlin|c#|c++|net|php|go|golang|rust
Desarrollo de software=desarrollo de software|ingenieria de software|ing de software|arquitectura de software
Desarrollo web=desarrollo web|programacion web|herramientas web|aplicaciones web|frontend|backend|react|angular|vue|next|node|nodejs|javascript|typescript|html|css|tailwind|laravel|django|spring|spring boot
Desarrollo móvil=desarrollo movil|programacion movil|aplicaciones moviles|apps moviles|flutter|react native|android|ios|swift
Entornos de desarrollo=entornos de desarrollo|entorno de desarrollo|visual studio code|visual studio|visual code|vs code|jetbrains|jet brains
Marcos de trabajo=marcos de trabajo|framework|frameworks
APIs e integración=api|apis|microservicios|postman|graphql|grpc|interoperabilidad
Pruebas de software=pruebas de software|playwright|playright|selenium|sonarqube|qa
Ciberseguridad=ciberseguridad|ciber seguridad|seguridad informatica|seguridad de la informacion|seguridad de sistemas|ethical hacking|pentesting|iso 27001
Redes e infraestructura=redes e infraestructura|redes|infraestructura|cisco|linux|servidores|virtualizacion|vmware
Redes sociales=redes sociales
Sistemas empresariales=sistemas empresariales|erp|sap|odoo|crm|salesforce|bpm
Metodologías ágiles=metodologias agiles|scrum|agile|agil|agiles|kanban|jira|trello|product owner
Automatización de procesos=automatizacion de procesos|automatizacion|automatizaciones|rpa|uipath|power automate|n8n
Cadena de bloques=cadena de bloques|blockchain|smart contracts|solidity
Internet de las cosas=internet de las cosas|iot|arduino|raspberry|esp32
```
