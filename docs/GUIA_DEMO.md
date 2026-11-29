# Guía de presentación y demostración

## Antes de exponer

- Haz respaldo, aplica la nueva migración, ejecuta `iniciar.ps1` y abre `/api/health` y `/catalogo`.
- Usa dos cuentas normales distintas (A cliente, B trabajador) y una ADMIN autorizada. No muestres contraseñas, DNI, correos privados, tokens, datos de terceros ni credenciales de Supabase en pantalla.
- Configura el trabajador B con especialidad Electricidad y distrito de cobertura. Utiliza datos ficticios de demostración, un título de cinco o más caracteres, descripción de al menos veinte, fecha futura y monto válido.
- Verifica correo OTP, acceso a almacenamiento, funciones RPC y RLS de la instancia. Si el docente exige MySQL, confirma antes si acepta PostgreSQL.

## Recorrido funcional sugerido (7–9 min, adaptable)

1. **Problema y solución (45 s):** ChambaCerca conecta personas que necesitan un servicio puntual con trabajadores cercanos. Una cuenta permite contratar y trabajar; no procesa pagos.
2. **Catálogo y diseño (1 min):** explora las tarjetas de categorías. Elige Reparaciones y mantenimiento, muestra Electricidad y Gasfitería; cambia a Mascotas. Filtra por categoría sin elegir especialidad, y luego por especialidad. Cambia al ancho móvil con DevTools.
3. **Publicación y postulación (2 min):** con A crea una solicitud de electricidad (Ate, fecha futura y monto de prueba). En B revisa las oportunidades, abre «Ver detalles», cierra con X, envía propuesta y vuelve a A para revisar y seleccionar al trabajador. Crea también una solicitud de categoría general y verifica que B pueda verla y postular. Si una RPC heredada rechaza la general, revisar su regla exacta de `oficio_id` en SQL Editor.
4. **Comunicación y coordinación (1 min):** consulta la propuesta en Mi actividad e inicia un contacto privado desde el ofertante; escribe un mensaje de prueba; muestra agenda, notificaciones y la posibilidad de calificar al finalizar. Prueba búsqueda de ayudante.
5. **Administración y seguridad (1 min):** usa ADMIN con OTP, muestra catálogo y modifica un oficio de prueba, no una opción general. Intenta acceder a una operación de usuario con ADMIN o endpoint admin con cuenta común: debe ser rechazado.
6. **Demostración técnica (2 min):** `/catalogo` genera HTML con Thymeleaf; cambia categoría y muestra query string. Enseña `CatalogoPageController`, `CatalogRules`, `Domain`, `Repositories`, `Requests`, `SecurityConfig` y el registro en Supabase. Explica que PostgreSQL no es MySQL.

## Pruebas de aceptación en entorno real

| Caso | Resultado esperado |
| --- | --- |
| Migración + segunda ejecución | Conserva IDs, categorías y filas históricas; no duplica opciones generales. |
| Catálogo API y vista MVC | Devuelven las categorías de la BD; filtro Thymeleaf cambia los registros. |
| Publicar con especialidad | Persiste el `oficio_id` de la especialidad seleccionada. |
| Publicar con categoría general | Persiste el `oficio_id` general; se muestra a trabajadores compatibles. |
| Editar una publicación | Mantiene el oficio anterior al abrir el formulario y permite elegir otro rubro. |
| Oficio inactivo / ID inexistente | No aparece para alta y backend rechaza solicitudes nuevas con ese ID. |
| Descripción larga / HTML | Solo visible completa en el modal; texto literal, no HTML ejecutable. |
| Modal móvil y teclado | Cierra con X, botón y Escape; mantiene el contenido desplazable. |
| Registrar oficios y experiencia | Se persiste en perfil; cambiar a trabajar actualiza las coincidencias. |
| Propuesta y selección | Dos cuentas distintas, precio persistido, estado asignado; la cuenta no se autopostula. |
| Chat directo y por propuesta | Mensaje accesible solo a participantes; verificar en la instancia. |
| Agenda CRUD | Crear, consultar, editar y eliminar un evento propio; verificar la tabla. |
| Rol y JWT | Sin JWT o token inválido: 401; usuario común frente a `/api/admin/**`: 403; ADMIN no usa rutas de servicio. |
| Propiedad y RLS | A no modifica solicitudes de B ni lee conversaciones ajenas; probar también PostgREST directo con JWT propio. |
| ADMIN OTP y reportes | Acceso solo después de OTP; Excel/PDF reflejan información permitida. |
| Netlify (si aplica) | Proxy `/api` y `/catalogo` conectados al backend real. |

La migración y las pruebas de negocio deben realizarse en copia de la BD o con registros de prueba; evita alterar datos reales durante la exposición.

## Preguntas de sustentación

**¿Qué diferencia existe entre categoría y oficio?** Una categoría agrupa especialidades. La opción general es un oficio persistente que representa la categoría sin exigir una especialidad; así las publicaciones mantienen la FK original `oficio_id`.

**¿Cómo se conecta el frontend?** Las operaciones principales pasan por REST en Spring, con JWT en `Authorization`. Supabase JS gestiona sesión, lecturas y almacenamiento bajo políticas RLS; algunas RPC se reenvían desde Spring con el token del usuario.

**¿Qué hace JPA?** Mapea entidades Java a tablas PostgreSQL y permite guardar/consultar con repositorios; JDBC complementa operaciones SQL específicas.

**¿Dónde se usa Thymeleaf?** `GET /catalogo` crea el modelo desde consultas de la BD; la plantilla genera HTML con `th:each`, `th:text` y un formulario de filtro. La aplicación interactiva se mantiene en JavaScript.

**¿Por qué PostgreSQL?** La arquitectura previa ya usa Supabase Auth, Storage, RPC y RLS sobre PostgreSQL; migrar a MySQL exige rediseñar esos componentes y mover datos. Es una diferencia expresa con el checklist, no una equivalencia.

**¿Cómo se protege el sistema?** Spring Security verifica JWT, rol, estado y OTP del administrador; se comprueban operaciones de propietario y estado. Las llamadas directas a Supabase necesitan políticas RLS verificadas.

### Demostración del nuevo catálogo y Excel
1. Iniciar sesión como ADMIN y completar OTP. Abrir Catálogo, buscar una especialidad, crear una categoría de prueba y comprobar su opción general.
2. Crear dos especialidades, desactivar una, desactivar/reactivar el rubro y comprobar que la especialidad desactivada sigue inactiva. Editar el nombre y mover una especialidad a otro rubro si no tiene referencias de producción.
3. En una cuenta normal recargar la página y comprobar categorías, perfil con múltiples oficios y publicación. No borrar historial.
4. En Reportes seleccionar tablas y filtros, previsualizar y descargar PDF y Excel. Abrir el XLSX, comprobar hojas, tipos numéricos, filtros y que no hay credenciales ni cuentas ADMIN.
