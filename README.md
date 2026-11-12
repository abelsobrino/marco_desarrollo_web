# ChambaCerca

**Plataforma web para conectar personas que necesitan servicios con profesionales y trabajadores independientes.**

## 1. Qué es ChambaCerca

ChambaCerca es una aplicación web de servicios locales orientada inicialmente a distritos de Lima. Facilita encontrar profesionales por oficio y ubicación, publicar solicitudes con presupuesto y fecha, enviar propuestas, coordinar servicios y llevar un registro de actividades. Su objetivo es reducir la dificultad de encontrar oportunidades y contratar ayuda confiable desde una plataforma sencilla, responsive y centralizada.

**Principio del producto:** una misma cuenta de usuario normal sirve tanto para **contratar** como para **trabajar**. La persona elige el modo según su necesidad del momento. El panel de administración es exclusivo y está aislado de ambos modos.

## 2. Objetivos

- Conectar demanda de servicios y oferta de trabajo independiente.
- Facilitar publicaciones, búsquedas, propuestas, selección y comunicación.
- Ofrecer gestión de agenda y seguimiento de servicios.
- Proteger cuentas mediante autenticación, verificación de correo, bloqueo por intentos y acceso administrativo reforzado.
- Permitir a un administrador gestionar el catálogo, moderar contenido y analizar datos sin realizar contratos desde su cuenta ADMIN.

## 3. Modos de uso y funciones principales

| Perfil / modo | Funciones |
| --- | --- |
| **Contratar** | Buscar trabajadores por oficio y distrito; publicar solicitudes con detalle, fecha, presupuesto, negociación e imágenes de referencia; revisar propuestas y seleccionar personas; gestionar actividades y mensajes. |
| **Trabajar** | Editar perfil y oficios, indicar experiencia y visibilidad profesional; buscar trabajos; enviar propuestas con precio y mensaje; consultar su estado; solicitar ayudantes y revisar interesados; registrar trabajos externos en agenda. |
| **ADMIN** | Administrar cuentas de usuarios; desbloquear o suspender; catálogo de oficios; moderar solicitudes; crear y enviar notificaciones; consultar estadísticas y generar reportes PDF/CSV. No puede contratar ni postular como ADMIN. |

El cambio de modo está disponible en **Cambiar de modo** (escritorio) y **Modo** (móvil). La preferencia se guarda localmente por usuario. No duplica la cuenta ni borra sus registros; cambiar de modo solo cambia la actividad visible, no sustituye la autenticación. El usuario que contrata un trabajo no puede postularse a ese mismo trabajo.

## 4. Funciones adicionales

- Alta de cuenta con DNI consultado mediante un proveedor externo (verificar DNI **no equivale a certificación de identidad por RENIEC**).
- Verificación de correo con seis dígitos y recuperación de contraseña mediante Supabase Auth.
- Inicio de sesión ADMIN con contraseña y código OTP adicional por correo.
- Protección de intentos fallidos, permisos verificados en servidor y restricciones de acceso a la información.
- Filtros por oficio, distrito, fecha, presupuesto y distancia aproximada.
- Chat, notificaciones y agenda semanal de trabajos y citas.
- Calificaciones y estadísticas de trabajo; solicitud de ayudantes entre trabajadores.
- Reportes administrativos personalizables, filtros, tablas multipágina, análisis de estados, descarga PDF/CSV e impresión. Los datos de las cuentas ADMIN no se incluyen en exportaciones de usuarios y correos.

Las capacidades concretas dependen también de la configuración y las políticas de la base de datos Supabase.

## 5. Arquitectura

```text
Navegador (HTML + CSS + JavaScript)
   |    \
   |     \-- Supabase JS: sesión/OTP, lecturas y almacenamiento autorizado
   |
   +--> Spring Boot 3.5.x (Java 21+)
   |       +-- Spring Security y autenticación JWT
   |       +-- Controladores REST de usuarios, solicitudes y propuestas
   |       +-- Servicios JPA/JDBC y controles de propiedad
   |       +-- Motor de reportes PDF/CSV, validaciones y administración
   |
   +--> Supabase (PostgreSQL, Auth, RLS, Storage)
              +-- SMTP externo para entregar códigos por correo
```

**Frontend:** archivos en `src/main/resources/static/`, vistas en `static/vistas/`, estilos en `static/css/`, controladores de interfaz en `static/js/`. Interfaz adaptable a escritorio, tablet y móvil. El backend sirve la web desde `http://localhost:8080` en desarrollo.

**Backend:** `src/main/java/pe/edu/utp/chambacerca/`; aplicaciones Spring Boot, Spring Security, validación, JPA y JDBC. No confía en el rol seleccionado en el navegador: consulta el estado real de la cuenta en `public.app_user_roles`.

**Persistencia y autenticación:** PostgreSQL de Supabase y Supabase Auth. Los permisos de las llamadas directas desde navegador se apoyan en políticas RLS. Los roles normales reciben permisos de contratación y trabajo; ADMIN solo tiene privilegios administrativos verificados con un segundo factor. Los datos comerciales mantienen sus claves de propietario (`cliente_id`, `trabajador_id`).

**Despliegue:** Netlify para el frontend y un servicio Java (por ejemplo Railway) para Spring Boot. `netlify.toml` y `scripts/build-netlify.mjs` preparan el proxy `/api` a una URL de backend configurable.

## 6. Modelo lógico de datos (principales entidades)

- `auth.users`: cuentas y sesiones gestionadas por Supabase.
- `app_user_roles`: preferencia inicial `CLIENTE`/`TRABAJADOR` o rol reservado `ADMIN`, estado de cuenta, bloqueo e intentos.
- `perfiles`, `perfil_oficios`, `oficios`, `distritos`: información del perfil, especialidades y ubicación.
- `publicaciones` y `postulaciones`: solicitudes de clientes y propuestas de trabajadores.
- `ayudantes` y `ayudante_postulaciones`: búsqueda de apoyo y solicitudes de los interesados.
- `trabajos_externos`, reservas y servicios directos: agenda e historial.
- `notificaciones`, `admin_plantillas_notificacion`: comunicación y avisos de la plataforma.
- `admin_verified_sessions`: sesiones administrativas que completaron la verificación adicional.

Los esquemas exactos y las políticas deben consultarse en tu instancia Supabase, que contiene tablas y funciones históricas del proyecto.

## 7. Requisitos

- Java JDK 21 o superior, Maven Wrapper incluido y Windows PowerShell o una terminal compatible.
- Proyecto Supabase existente con la base de datos y migraciones anteriores ya aplicadas.
- Conexión PostgreSQL válida (se recomienda Session Pooler), clave publicable de Supabase.
- Servicio SMTP configurado en Supabase para registro, recuperación y OTP.
- Token del proveedor de DNI para el registro con consulta.

### Variables de entorno principales

`DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD`, `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY`, `DNI_PROVIDER_TOKEN`, `ALLOWED_ORIGINS`. Configura `SUPABASE_SERVICE_ROLE_KEY` **solo en backend** cuando necesites operaciones administrativas que la requieran; nunca la coloques en `js/config.js` o repositorios públicos. `SUPABASE_JWT_SECRET` es opcional según tu configuración de tokens. Lee también `application.yml`.

## 8. Puesta en marcha (versión modo dual)

1. Haz respaldo de tu Supabase y ejecuta `sql/2026-11-12-modo-dual-sin-cuentas-duplicadas.sql` en SQL Editor. **Esta migración nueva es necesaria.** No repitas las migraciones anteriores ya ejecutadas.
2. En VS Code abre la carpeta donde está `pom.xml`.
3. En PowerShell (solo sesión actual):

```powershell
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass
Remove-Item Env:DATABASE_URL,Env:DATABASE_USER,Env:DATABASE_PASSWORD -ErrorAction SilentlyContinue
.\guardar-credenciales.ps1  # Omitir si .secrets sigue siendo válida
.\mvnw.cmd clean package -DskipTests
.\iniciar.ps1
```

4. Entra a `http://localhost:8080`. Comprueba que carga la web y `http://localhost:8080/api/health`.
5. Accede con una cuenta normal y alterna Contratar y Trabajar. Comprueba ambas operaciones. Para ADMIN, inicia sesión con su cuenta exclusiva y verifica el segundo factor de seis dígitos.
6. En el navegador usa `Ctrl + Shift + R` si hay scripts almacenados en caché.

**Nunca publiques** `.secrets`, claves SMTP, contraseña PostgreSQL ni la service role key. No se necesita instalar PostgreSQL en la computadora: se utiliza la instancia en Supabase.

## 9. Seguridad y permisos

- Spring Security valida el JWT y comprueba la cuenta activa/no bloqueada en la base de datos.
- Las cuentas normales pueden usar las capacidades `ROLE_CLIENTE` y `ROLE_TRABAJADOR`; ninguna obtiene `ROLE_ADMIN`.
- ADMIN conserva autoridad exclusiva, requiere OTP y no puede usar endpoints de cliente/trabajador.
- La función SQL `public.app_tiene_rol` refleja las capacidades duales en políticas RLS que la utilicen.
- La migración impide postulaciones a un trabajo propio incluso si se envían directamente a Supabase.
- Las operaciones sobre publicaciones, propuestas y ayudantes tienen verificaciones de propietario y estado según su flujo.

**Atención:** la migración no audita ni cambia automáticamente las políticas RLS y funciones heredadas que no llaman a `app_tiene_rol`. Antes de producción, revisa la seguridad y haz pruebas integrales sobre los datos reales. Los tests estáticos y la compilación no sustituyen una auditoría de seguridad ni un test de extremo a extremo.

## 10. Comprobaciones disponibles

```powershell
node scripts/check-integridad.mjs
node scripts/check-modo-dual.mjs
node scripts/test-interfaz-modo.mjs
.\mvnw.cmd clean package -DskipTests
```

La generación de Netlify exige definir `CHAMBACERCA_BACKEND_URL` con el backend HTTPS real al desplegar; no utilices dominios de ejemplo en producción.

## 11. Estado del desarrollo

La base del sistema incluye funciones operativas de autenticación, solicitudes, propuestas, ayudantes, agenda y administración. En cada implementación deben verificarse contra el entorno real los correos OTP, RLS, los permisos, exportaciones y los flujos de ambas modalidades. Revisa `GUIA_MODO_DUAL.md` para el cambio de roles y las pruebas manuales que deben realizarse.
