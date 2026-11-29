# Seguridad temporal y preparación de la demo

## Instalación (base existente de ChambaCerca)

Para v1.0.8 ya instalada, ejecutar únicamente la migración `sql/2026-11-29-sesion-v109.sql`.

1. Detener el servidor anterior (`Ctrl+C`). Conservar el proyecto anterior y respaldar Supabase (incluidas políticas y funciones).
2. Descomprimir el nuevo ZIP en una carpeta diferente. No reemplazar ni copiar `.secrets` a Git.
3. En SQL Editor, ejecutar completos y por separado `sql/2026-11-28-horarios.sql` (si ya se ejecutó, es repetible) y `sql/2026-11-28-seguridad-temporal.sql`. No repetir la migración de categorías: ya está aplicada en la base del equipo. El segundo script crea `cc_operation_permits` y `cc_session_activity`, y añade guardas sin borrar datos de negocio. Verificar con `sql/verificar-seguridad-temporal.sql`.
4. En Supabase Authentication, configurar Email OTP expiration=300 s, intervalo mínimo entre correos=120 s, JWT expiry=900 s. Mantener confirmación de correo activa, códigos de seis dígitos y las plantillas existentes. Si no encuentras el ajuste de frecuencia en el Dashboard, `configurar-auth-temporal.ps1` es una alternativa opcional que usa la Management API de Supabase: requiere un token privado autorizado de la cuenta, no una clave de aplicación. No compartirlo. Revisar los límites SMTP; podrían impedir reenvíos aun después de 120 s. Referencias oficiales: https://supabase.com/docs/guides/auth/auth-email-passwordless y https://supabase.com/docs/reference/api/v1-update-auth-service-config .
5. En CMD, dentro de la nueva carpeta: `powershell -ExecutionPolicy Bypass -File guardar-credenciales.ps1` y después `powershell -ExecutionPolicy Bypass -File iniciar.ps1`. Abrir http://localhost:8080 y http://localhost:8080/actuator/health .
6. Realizar las pruebas de abajo antes de actualizar Railway y Netlify. El backend y el frontend deben actualizarse juntos.

## Diseño

| Control | Vigencia | Validación |
|---|---:|---|
| JWT de Supabase | 15 min | Firma, emisor, audiencia, expiración y edad máxima en Spring Security. Renovación de Supabase mientras la sesión permanezca activa. |
| Publicar trabajo / ayudante / editar publicación | 5 min | Permiso opaco de un uso, asociado al sujeto, sesión y acción; consumo atómico con la escritura en PostgreSQL. No sustituye el JWT. |
| Administración | 15 min | Fecha `admin_verified_sessions.verificado_en`, comprobada por Spring en cada petición; rol de reautenticación sin acceso al panel cuando caduca. |
| OTP ADMIN | 5 min | Desafío persistido, 3 intentos, enfriamiento de 120 s y validación real por Supabase. |
| OTP registro y recuperación | 5 min / 2 min reenvío | Contadores en interfaz y política de Supabase Auth que se debe configurar. |
| Inactividad | 30 min | Cierre de interfaz y registro de actividad explícita en Spring/PostgreSQL; las consultas periódicas no renuevan este plazo. |

El frontend guarda tokens en sessionStorage de la pestaña (no localStorage). F5 permite restaurar la sesión normal hasta 30 minutos desde el login, con comprobación de auth.sessions en Spring. Al vencer, F5 pide credenciales; la navegación activa puede continuar hasta cerrar sesión o 30 minutos de inactividad. ADMIN renueva OTP cada 15 minutos. Ver SESION_V109.md. Los datos ingresados en una publicación permanecen al renovar el permiso mientras el formulario esté abierto. No se restauran tras cerrar la pestaña.

Las operaciones de publicación y edición deben pasar por Spring Boot. Triggers impiden la escritura directa de esos campos desde PostgREST, incluso cuando se conserva un JWT general. El SQL añade una política restrictiva a las tablas públicas que ya usan RLS para las sesiones ADMIN. Las funciones SECURITY DEFINER existentes, otras tablas sin RLS, Storage y los accesos directos de usuarios normales requieren auditoría propia; no se afirma que todas las funciones externas de la BD estén protegidas por el plazo de inactividad de Spring. Las operaciones ya iniciadas antes del vencimiento pueden terminar. La BD real y el envío de correo no se han probado en este entorno.

## Evidencias para Semana 15 / TAF

| Prueba | Esperado |
|---|---|
| GET /api/perfiles/me sin JWT | 401 |
| GET /api/cuenta/rol con JWT de usuario normal | 200 |
| GET /api/admin/usuarios con JWT de usuario normal | 403 |
| JWT vencido o alterado | 401 |
| GET /api/admin/usuarios con ADMIN y OTP reciente | 200 |
| Acceso ADMIN después de 15 min | 403; nueva verificación habilitada |
| Solicitar otro OTP ADMIN antes de 120 s | 429 (puede existir además un límite SMTP) |
| Publicar sin X-Operation-Permit o con permiso vencido/ajeno/usado | 403 |
| Publicación con permiso correcto | 201; persistencia; el mismo permiso no se puede reutilizar |
| Reenvío y nuevo código | nuevo desafío; el anterior no debe verificarse |
| Inactividad sin acciones humanas | 30 min; cierre de interfaz y acceso Spring rechazado |

Para probar publicaciones prepara un trabajo de prueba con una fecha futura, abre el formulario, conserva un borrador y deja vencer cinco minutos. Pulsa Renovar y confirma. Repite en modo trabajador para ayudante. Comprueba que la edición también solicita permiso. En admin, espera los diez minutos reales, verifica que ni el catálogo ni las exportaciones responden sin reautenticación y solicita código nuevo. Para demostrar 401/403 usa Insomnia o la pestaña Network; no incluyas Bearer tokens ni códigos en capturas.

## Estado de verificación de esta entrega

- Java: compilación de fuentes con `javac --release 21` y las dependencias disponibles del proyecto original; no se ejecutó Maven completo ni el arranque con Supabase.
- JS: comprobaciones de sintaxis y scripts Node anteriores, incluido orden por distancia/fecha, modo dual, roles, categorías y ausencia de CSV.
- Chromium: pruebas de interfaz con datos simulados, incluyendo temporizadores acelerados (publicación 5 min, OTP 5/2 min y admin 15 min), recuperación compacta, catálogo, modal y diseño móvil.
- Pendientes: aplicar SQL a la base real, verificar compatibilidad de políticas/RPC existentes, configuración real de Auth/SMTP, flujo de recuperación y pruebas integradas de permisos vencidos, roles y exportaciones.
