# Centralización de negocio y pruebas de aceptación · v1.0.10

## Auditoría de los CSV de la instancia

Se inspeccionaron dos exportaciones del usuario: 34 tablas (24 públicas y 10 de Storage), todas con RLS habilitado, y 57 políticas. `perfiles`, `perfil_oficios`, `oficios`, `distritos`, `publicaciones` y `calificaciones` tenían políticas SELECT para PUBLIC sin filtro. `perfil_oficios`, `mensajes`, `mensajes_directos`, `publicaciones`, `ayudantes`, `ayudante_postulaciones` y `trabajos_externos` incluían permisos de escritura directa. No se recibieron grants efectivos, definiciones de funciones, vistas, buckets, publicación Realtime ni configuraciones de PostgREST. No se puede deducir exposición efectiva solo de RLS. El SQL consolida controles para esta instalación, no reconstruye toda la BD.

## Flujo y límites

| Operación | Vía del navegador | Control |
|---|---|---|
| Perfiles públicos, catálogo y reseñas | Spring Boot | Proyección explícita y solo trabajadores activos que ofrecen servicios |
| Perfil propio y oficios | Spring Boot | Identidad del JWT, oficio y categoría activos, experiencia 0–70 |
| Ofertas, postulaciones y actividad | Spring Boot | Compatibilidad de oficio, fecha, propietario, identidad y permisos |
| Mensajes y contador | Spring Boot | Miembro de la conversación, autor derivado de JWT, texto limitado |
| Agenda, ayudantes y administración | Spring Boot | Roles, pertenencia, validaciones y OTP admin |
| Contratación, reservas y calificación | Spring Boot | Lista cerrada de 11 RPC, parámetros y pertenencia; llamada interna con JWT y clave privada |
| Inicio de sesión y registro | Spring Boot + Auth | Validación de credenciales/registro por los mecanismos existentes |
| Recuperación, OTP y refresh | Supabase Auth | Configuración de Auth y token |
| Imágenes | Supabase Storage | Políticas existentes de propiedad + sesión activa; visibilidad de bucket no modificada |
| Eventos de notificación | Supabase Realtime | Solo notificaciones del usuario y sesión activa; lectura completa por Spring |

La migración configura `pgrst.db_pre_request` con lista cerrada y cabecera interna; bloquea REST/RPC directas, incluidas llamadas con clave publicable. El hook es propio de PostgREST, no de Storage/Realtime; se añaden políticas restrictivas y se retiran las tablas de negocio conocidas de la publicación `supabase_realtime` si estaban publicadas. Se conserva `notificaciones` si ya estaba publicada. Si existe un hook distinto o la publicación incluye todas las tablas, la migración se detiene sin sustituirlos. Ver https://supabase.com/docs/guides/api/securing-your-api y https://docs.postgrest.org/en/v12/references/transactions.html.

**Impacto:** el hook es global para este proyecto y no concede acceso a otras integraciones REST o GraphQL, ni siquiera a solicitudes service_role. No aplicarlo sin revisar consumidores ajenos. No publicar el frontend anterior después de activar la barrera. Las operaciones SQL internas mantienen sus funciones originales; revisar sus definiciones, `SECURITY DEFINER`, permisos, concurrencia y restricciones antes de afirmar seguridad total. En Railway, comprobar que el usuario JDBC tiene acceso al esquema privado sin otorgar acceso a `anon/authenticated`. A mediano plazo, migrar JDBC a un rol de privilegios mínimos en vez del propietario actual. Las imágenes pueden seguir siendo públicas por URL si los buckets están configurados como públicos; esto debe comprobarse y no almacenar contenido sensible. No se añadió una clave secreta de Supabase al navegador.

## Pruebas de aceptación (pendientes en la instancia real)

| Prueba | Esperado |
|---|---|
| Arranque con la migración aplicada y `/actuator/health` | UP |
| `/api/catalogos/oficios` sin token | 200 y catálogo |
| `/api/perfiles/me` sin token | 401 |
| `/api/perfiles/me` token válido | 200 y solo perfil propio |
| Usuario normal solicita `/api/admin/usuarios` | 403 |
| JWT alterado/vencido | 401 |
| Usuario A solicita detalle de publicación de B | 404 |
| Usuario A solicita mensajes de chat ajeno | 404 |
| Agregar 2 oficios, uno de otra categoría; recargar | Ambos permanecen, otro usuario no los modifica |
| Oferta vencida / permiso vencido | No permite postular/publicar según corresponda |
| Publicar, editar, postular (incluye precio), seleccionar, finalizar, calificar | Cambios reales en BD |
| Solicitar ayudante, seleccionar, cancelar | Cambios reales en BD |
| Conversación directa, chat por postulación, marcar leído | Solo miembros; contador correcto |
| Reserva directa, aceptar/rechazar/cancelar, agenda externa | Propiedad y validación de horario |
| Admin OTP 15 min, expiración, reenvío 2 min | Bloqueo real y nueva verificación |
| F5 antes/después de 30 min; salir | Restauración según política |
| PDF y Excel | Descarga solo con rol admin vigente |
| Petición REST directa a `perfiles` o `publicaciones` con publishable key | 403 tras recarga de configuración de PostgREST |
| RPC directa con JWT válido pero sin cabecera interna | 403 |
| GraphQL directo, si está habilitado | Rechazo; comprobar en instancia |
| Storage propio y ajeno | Carga propia válida, ajena rechazada; verificar límites MIME/tamaño |
| Realtime con otra identidad o sesión vencida | Sin notificación de otro usuario; verificar publicaciones |

En CMD, comprueba el primer bloqueo sin token personal con `curl.exe -i "https://TU_PROYECTO.supabase.co/rest/v1/perfiles?select=id&limit=1" -H "apikey: TU_CLAVE_PUBLICABLE"`. Esperado HTTP 403; jamás publiques JWT, credenciales o cabecera interna. En DevTools → Network, después de recargar, las operaciones de negocio deben tener rutas `/api/`; se seguirán viendo Auth, Storage y Realtime de Supabase.

## Verificación realizada en este entorno

- Java principal: compilación `javac --release 21 -parameters` usando dependencias extraídas del JAR original, satisfactoria. No equivale a Maven completo ni ejecución Spring con la BD.
- Maven Wrapper: intento fallido al descargar distribución Maven 3.9.9; pendiente en el equipo del usuario.
- La migración no se ejecutó en Supabase. Las funciones existentes no fueron auditadas en su totalidad: solo se dispone de columnas y políticas, no de sus cuerpos SQL.
- Verificación JavaScript: sintaxis, pruebas estáticas y de lógica; resultados detallados en el README y pruebas incluidas.
- Nueve scripts Node.js pasaron, incluido el inventario de accesos directos y la coincidencia de listas RPC; build Netlify con URL de prueba correcto.
- Cinco pruebas Chromium pasaron con `CHROMIUM_PATH=/usr/bin/chromium` y APIs simuladas: catálogo, modal, navegación, recuperación y temporizadores.
- Ocho rechazos de los controladores Java pasaron con JDBC simulado: chat ajeno (lectura, envío y marcar leído), detalle ajeno, oficio inactivo, RPC no permitida, parámetros extra y propietario ajeno. Pruebas equivalentes en `BusinessAuthorizationTests.java`; ejecución local del cuerpo con Java sin JUnit. `mvnw.cmd -Dtest=BusinessAuthorizationTests test` para repetir con JUnit.
