# Revisión del checklist TAF — ChambaCerca

Fuente: `Checklist_TAF.docx`, páginas 1–3. El documento califica 12 puntos técnico-funcionales y 4 puntos de presentación; los 4 puntos documentales se evalúan por separado. Esta matriz no es una nota asignada: diferencia código disponible de ejecución demostrada.

| N.º | Puntaje | Criterio | Evidencia / estado de la entrega |
|---|---:|---|---|
| 1 | 1.00 | Responsive con Bootstrap, contenedores, filas, columnas | Bootstrap local, grillas adaptables, `.container`, `.row`, `.col-*` en catálogo Thymeleaf y navegación móvil. Prueba aislada de 390 px superada en la versión anterior. Pendiente demostrar la aplicación completa. |
| 2 | 1.00 | Componentes Bootstrap | Modal real de detalles, navbar, botones, formularios, alertas y tablas en el sistema; comprobar modal y formularios. |
| 3 | 1.00 | Spring Boot ejecutándose sin errores críticos | Spring Boot 3.5.7 y código Java compilado con dependencias originales. Falta ejecutar Maven y arranque con la BD real. |
| 4 | 0.50 | Spring Web y controladores | `BusinessController`, `ChambaController`, `ClienteController`, `ReadController`, `AyudanteController`, controladores de autenticación, comunicación y administración. Verificado por código. |
| 5 | 1.00 | Thymeleaf: vistas, datos y formularios | Antes no estaba. Ahora dependencia y `CatalogoPageController` + `templates/catalogo.html` con consulta de categorías, especialidades y formulario GET. Falta ejecutar el motor Thymeleaf. La SPA principal sigue siendo JavaScript. |
| 6 | 0.50 | Conexión con MySQL | **No coincide literalmente:** PostgreSQL en Supabase por decisión de compatibilidad con la arquitectura original. Pendiente aceptación del docente y prueba JDBC. |
| 7 | 1.00 | JPA, Hibernate/Spring Data | `Domain.java`, `Repositories.java`, `ChambaService.java`: entidades, repositorios y persistencia; se utiliza también JDBC para otras operaciones. |
| 8 | 1.00 | CRUD reflejado en MySQL | Registrar/consultar/editar/cancelar publicaciones, CRUD físico de agenda externa, perfil y catálogo. Implementación PostgreSQL, no MySQL; demostrar persistencia y consultar al docente. |
| 9 | 1.00 | Validaciones y restricciones | Bean Validation, DTO, restricciones de precio, fechas, oficio activo, distrito, validaciones de propietario y formularios. La migración consolidada restringe el acceso directo de negocio; las RPC heredadas y la aplicación real de RLS deben verificarse en la BD. |
| 10 | 1.00 | Autenticación Spring Security | Login por Supabase Auth coordinado por backend, JWT validado por Spring Security. Probar contraseña válida e inválida. |
| 11 | 1.00 | Roles y control de acceso | `SecurityConfig` consulta `app_user_roles`; ADMIN exclusivo con OTP; dos capacidades para usuarios normales. Pruebas estáticas de modo dual y buzón superadas. Probar 401/403 y acceso a datos de otro usuario. |
| 12 | 1.00 | JWT y recursos protegidos | Resource Server, `JwtDecoder`, issuer, audiencia, expiración, firma/JWKS o verificación Auth. Probar JWT válido, inexistente e inválido. |
| 13 | 0.50 | Integración frontend, Spring Boot, Thymeleaf y MySQL | SPA + REST + PostgreSQL, catálogo MVC Thymeleaf + PostgreSQL. No se utiliza MySQL; integración viva pendiente de demostración. |
| 14 | 0.50 | Operaciones integradas sin errores críticos | Conserva módulos existentes; pruebas aisladas y estáticas no garantizan integración real. Ejecutar los flujos en `GUIA_DEMO.md`. |
| 15 | 1.00 | Presentación: problema, objetivo, usuarios, solución | README, sección 1–3; guion sugerido en guía. Depende de exposición del equipo. |
| 16 | 1.00 | Demostración funcional | Preparar dos cuentas normales y una ADMIN, solicitudes, propuestas, chat, agenda y catálogo. Pendiente demostración real. |
| 17 | 1.00 | Demostración técnica | Mostrar controlador, DTO, JPA, REST, Thymeleaf, JWT y fila persistida en Supabase. Pendiente ejecución. |
| 18 | 1.00 | Sustentación | Estudiar arquitectura, decisiones sobre roles y PostgreSQL, catálogo y seguridad; preguntas de práctica en guía. |

## Conclusión de revisión

La actualización atiende la carencia de Thymeleaf y mejora el frontend y las validaciones sin sustituir la base de datos del proyecto. No se puede afirmar cumplimiento total de la rúbrica: MySQL es una tecnología explícita de los criterios 6, 8 y 13; si el docente los evalúa literalmente, pueden afectar hasta 2 puntos. Tampoco se ha verificado la ejecución integral con PostgreSQL. El puntaje de exposición y los cuatro puntos documentales adicionales dependen de evidencias y evaluación del docente.
