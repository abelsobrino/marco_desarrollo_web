# ChambaCerca v1.0.9 — navegación y sesiones

## Actualización desde v1.0.8

1. Detén el servidor anterior (`Ctrl+C`) y respalda la BD. En Supabase SQL Editor ejecuta completo `sql/2026-11-29-sesion-v109.sql`. Actualiza la función de políticas ADMIN de 10 a 15 min y de inactividad de 20 a 30 min. No elimina datos. Requiere la migración de seguridad temporal v1.0.8.
2. Descomprime el ZIP en otra carpeta. En CMD ejecuta `powershell -ExecutionPolicy Bypass -File guardar-credenciales.ps1` y luego `powershell -ExecutionPolicy Bypass -File iniciar.ps1`.
3. Abre http://localhost:8080 y prueba con cuentas reales. No cambies los ajustes Supabase Auth: JWT 900 s, OTP 300 s, reenvío 120 s.
4. Despliega backend y frontend juntos. Mantén SQL en tu copia privada si no deseas publicarlo; el `.gitignore` lo excluye. Las pruebas que leen SQL necesitan la carpeta local.

## Comportamiento

- Atrás/Adelante del navegador recupera las vistas internas por History API y rutas `#/...`. Detalles de publicación, trabajador y chat guardan el identificador en el estado del historial; pestañas ADMIN también se registran. Volver no recarga el documento. Las rutas no otorgan permisos.
- Usuario normal: F5 conserva la sesión solo si no han transcurrido 30 minutos desde el inicio de sesión y la sesión sigue válida. Al superar esa edad, la siguiente recarga solicita correo y contraseña; se conserva la navegación activa sin recarga si hay actividad. El cierre por inactividad es de 30 minutos. Spring verifica la antigüedad con la fecha de creación de auth.sessions en `/api/sesion/restaurar`; el JWT sigue durando 15 minutos y se renueva independientemente.
- ADMIN: autorización de 15 minutos desde OTP, sin extensión por F5; el servidor y las políticas SQL verifican el plazo. Vencido, solo se habilita la reautenticación OTP; no el panel ni reportes. El OTP dura 5 minutos y se puede reenviar cada 2 minutos. Si la sesión base está vencida por inactividad, se solicita login.
- Tokens en sessionStorage (accesible a JavaScript); no se guardan contraseñas ni tokens en localStorage. Una pestaña nueva normalmente no tiene sesión; restaurar o duplicar una pestaña puede recuperar su sessionStorage según el navegador. Usar Salir para revocar explícitamente. Evitar XSS y usar HTTPS. El límite de restauración no equivale a invalidar todos los JWT emitidos a los 30 minutos. Las políticas RLS y funciones directas de Supabase requieren auditoría independiente.
- Permisos de publicar/ayudante/editar siguen siendo de 5 minutos. Los formularios permanecen al navegar internamente; F5 puede perder borradores no guardados y pedir un nuevo permiso para una nueva edición. El permiso anterior queda invalidado al emitir el nuevo.

## Pruebas en el equipo

1. Usuario: explorar → perfil → actividad; Atrás/Adelante sin perder sesión. Abrir un perfil de trabajador y chat, verificar que se recupera el correcto.
2. F5 antes de 30 min: permanece autenticado y vuelve a la vista. F5 pasados 30 min desde login con actividad: solicita credenciales. No manipular el reloj para probar seguridad del servidor.
3. ADMIN: F5 antes de 15 min: conserva acceso y el tiempo restante. Pasados 15 min: requiere OTP; intentar `/api/admin/usuarios` con ese token debe ser rechazado. Verificar reenvío 120 s y OTP 300 s.
4. Probar logout, nueva pestaña, expiración por inactividad, permisos de publicación y reportes.

Las pruebas automatizadas de este paquete no se conectan a Supabase real. `scripts/test-sesion-v109.mjs` prueba la lógica de restauración y reglas estáticas; `scripts/test-ui-navegacion-v109.py` usa Chromium con datos simulados. No se garantiza la integridad de toda la BD sin ejecutar las pruebas reales.

## Verificación de esta entrega

- PASS: sintaxis JS, lógica de sesión, comprobaciones de integridad, modo dual, solicitudes y categorías, buzón, pruebas de componentes en Chromium (navegación Atrás/Adelante real, arranque simulado para restauración, seguridad temporal, catálogo, recuperación).
- Pendiente: F5 real con Supabase en el navegador del equipo (la navegación HTTP del entorno de prueba fue bloqueada), compilación Maven del backend modificado y ejecución SQL en Supabase. No se ejecutaron contra la base real.
