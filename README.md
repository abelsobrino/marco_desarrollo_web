# ChambaCerca · v1.0.12

Plataforma web de intermediación laboral local para contratar servicios técnicos y trabajos temporales en Lima. Una cuenta normal permite contratar y trabajar; el acceso administrativo es independiente. No se procesan pagos en la aplicación.

## Funcionalidades

- Registro con validación DNI, correo, inicio y recuperación de sesión mediante Supabase Auth.
- Perfil, varias especialidades por trabajador, categorías y subcategorías, experiencia y reseñas.
- Búsqueda de trabajadores y solicitudes vigentes por oficio, distrito, proximidad y fecha/hora; detalles en modal.
- Publicación, edición, postulaciones y propuestas de precio; selección de trabajadores, solicitud de ayudantes y contratación.
- Propuestas visibles en Mi actividad, con estado individual Postulado; contacto privado iniciado expresamente por el ofertante. Se conservan chats anteriores con mensajes reales. Agenda, trabajos externos, reservas, notificaciones y calificaciones.
- Administración de usuarios (excluye administradores), categorías, moderación, avisos e informes PDF y Excel; no CSV.
- Navegación con historial, caché temporal de lecturas, diseño adaptable y catálogo MVC con Thymeleaf.

## Arquitectura

```text
Navegador (HTML + CSS + JS + Bootstrap)
    |-- HTTPS /api/* --> Spring Boot 3.5.7 / Security / JWT
    |                         |-- JPA + JDBC --> PostgreSQL (Supabase)
    |                         |-- RPC autorizadas --> PostgREST --> PostgreSQL
    |-- Supabase Auth (OTP, recuperación, renovación de JWT)
    |-- Supabase Storage (avatares y referencias)
    `-- Supabase Realtime (notificaciones propias)
```

Spring Boot recibe todas las operaciones de negocio. Se eliminaron las consultas directas del navegador a tablas, las llamadas RPC directas y el fallback a Supabase cuando el servidor no responde. Las nuevas postulaciones se registran con mensaje y precio en una única transacción JDBC de Spring Boot. Las demás funciones SQL transaccionales heredadas permanecen en PostgreSQL: Spring las invoca con JWT del usuario y una clave interna generada por la migración. No se reescriben sin disponer de sus definiciones reales. La API de datos requiere dicha clave y una sesión vigente; RLS permanece activo. No desactives Data API: las RPC internas todavía la utilizan.

## Instalación sobre la base existente (Windows)

**Antes de empezar:** no es un instalador desde cero; requiere la base de ChambaCerca con su catálogo ya migrado. Conserva el ZIP anterior, respalda la base (incluyendo esquema y datos) y prueba en una copia del proyecto de Supabase si es posible. El cambio de Data API afecta todo el proyecto de Supabase; si otras aplicaciones lo comparten, no ejecutar hasta revisar sus dependencias. Para revertir completamente, restaurar el respaldo.

1. Detén Spring Boot anterior (`Ctrl+C`), descomprime en otra carpeta y abre CMD donde está `pom.xml`.
2. Comprueba Java (`java -version`). El código utiliza Java 21, Maven Wrapper y PostgreSQL. Para compilar antes de cambiar la BD: `mvnw.cmd -DskipTests compile`.
3. En Supabase SQL Editor ejecuta completo **`sql/01-centralizacion-v1.0.10.sql`**. Solo para instalaciones que todavía no aplicaron la centralización: incluye horarios, reglas de vencimiento, permisos temporales, sesión de 15/30 minutos y barrera de Data API. No vuelve a crear categorías ni elimina registros de negocio. Comprueba las cuatro columnas booleanas del resultado final, todas `true`. Si aparece error, no ejecutar fragmentos ni publicar: revisar el error. La migración usa transacción y comprueba requisitos, funciones RPC y hooks existentes; una vez aplicada las versiones antiguas que usaban directamente Data API dejarán de funcionar correctamente.
   Si ya instalaste la versión centralizada, **no repitas 01**. Ejecuta `sql/02-ajuste-postulaciones-v1.0.10.sql` si aún no lo aplicaste. Después ejecuta **`sql/03-agenda-15-min-v1.0.10.sql`**, que instala la separación de 15 minutos. El resultado debe ser `triggers_agenda_15 = 2`. No modifica registros existentes.
   Para pasar de Agenda15 a v1.0.11 aplica `sql/04-reputacion-v1.0.11.sql`. Si ya tienes v1.0.11, aplica solamente `sql/05-flujo-v1.0.12.sql`. Haz respaldo antes. Esta migración bloquea las antiguas RPC de calificación y confirmación directa. Coordina el despliegue del nuevo frontend y backend.
4. Mantén Authentication con JWT 900 s, OTP 300 s y 6 dígitos, intervalo de correo 120 s (si SMTP personalizado), contraseña mínima 12 caracteres. En Storage comprueba tamaños y MIME permitidos: avatares 2 MB, referencias 5 MB; JPG/PNG/WebP. No se cambia la visibilidad actual de los buckets porque la interfaz usa enlaces públicos de imágenes. No almacenes documentos privados allí.
5. Ejecuta `powershell -ExecutionPolicy Bypass -File guardar-credenciales.ps1`. Ingresa contraseña PostgreSQL, token DNI y secreto JWT solo si corresponde; se guardan cifrados localmente. Nunca publicar `.secrets/`, `.env`, contraseñas o tokens privados.
6. Ejecuta `powershell -ExecutionPolicy Bypass -File iniciar.ps1` y abre `http://localhost:8080`. Comprueba `/actuator/health`, `/api/health` y `/catalogo`.
7. Verifica todos los casos de `docs/SEGURIDAD_Y_PRUEBAS.md` con dos usuarios normales y un administrador. Solo después publica.

## Tiempos de seguridad

| Regla | Tiempo |
|---|---:|
| JWT | 15 minutos; se renueva mientras corresponda |
| Restauración normal de sesión tras F5 | 30 minutos desde inicio de sesión |
| Inactividad | 30 minutos |
| Acceso administrativo | 15 minutos con OTP |
| Permiso publicar, editar o solicitar ayudante | 5 minutos, un uso |
| OTP | 5 minutos |
| Reenvío OTP | 2 minutos |

Tokens de sesión en `sessionStorage`, no `localStorage`. El navegador puede restaurar pestañas cerradas: usar Salir para invalidar sesión. El servidor valida firma, emisor, audiencia, vigencia, rol, cuenta, sesión y permisos de operación. No almacenar credenciales ni clave interna en el frontend. La caché de lecturas es en memoria, separada por usuario: catálogo 60 s, perfiles 30 s, oportunidades 15 s; no se cachean credenciales, mensajes ni permisos. El servidor vuelve a validar al modificar.

## Estructura

```text
ChambaCerca/
├── src/main/java/pe/edu/utp/chambacerca/
│   ├── BusinessController.java        # lecturas y escrituras específicas
│   ├── SecurityConfig.java            # filtros JWT y roles
│   ├── AuthController.java            # login y cuenta
│   ├── AdminOtpService.java           # segundo factor administrativo
│   ├── OperationPermits.java          # permisos temporales y sesión
│   ├── SupabaseRpcController.java     # RPC internas permitidas
│   ├── ChambaController.java / ChambaService.java
│   ├── CommunicationController.java / AyudanteController.java
│   ├── AdminController.java / AdminReportsController.java
│   ├── Domain.java / Repositories.java / Requests.java
│   └── CatalogoPageController.java    # MVC Thymeleaf
├── src/main/resources/
│   ├── static/                      # vistas, scripts, estilos y recursos
│   ├── templates/                   # catálogo Thymeleaf
│   └── application.yml
├── src/test/                         # pruebas Java
├── sql/                             # privadas: instalación 01, actualización 02 y agenda 03
├── scripts/                         # comprobaciones y build Netlify
├── docs/                            # seguridad, evaluación y demostración
├── Dockerfile / netlify.toml / pom.xml
└── iniciar.ps1 / guardar-credenciales.ps1
```

## Despliegue

Railway: backend Java/Docker, variables `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD`, `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY`, `DNI_PROVIDER_TOKEN`, `SUPABASE_JWT_SECRET` (si corresponde), `ALLOWED_ORIGINS` y `PORT`. La conexión JDBC debe poder leer `cc_private.gateway_secret`; la migración usa el propietario de la base existente, no crea una credencial para copiar manualmente. Mantén HTTPS. No actives logging detallado de cabeceras HTTP ni SQL con parámetros sensibles.

Netlify: `CHAMBACERCA_BACKEND_URL` con URL HTTPS de Railway sin ruta. `node scripts/build-netlify.mjs` genera `netlify-public/` y proxy `/api/*`. `netlify-public/`, `target/`, `sql/` y credenciales están excluidos de Git. Guarda la migración en un respaldo privado. No subir la carpeta SQL no constituye por sí solo una protección de la BD.

## Regla de agenda

Debe existir un intervalo mínimo de 15 minutos entre reservas confirmadas/finalizadas y compromisos externos programados/finalizados, incluso entre días consecutivos. Se verifica para ambos participantes de una reserva y no se bloquea por postulaciones o reservas pendientes/canceladas. Los ayudantes no tienen duración al seleccionarlos: coordina su horario mediante una reserva directa confirmada para aplicar la regla. Véase [agenda de 15 minutos](docs/AGENDA_15_MIN.md).

## Pruebas y documentación

- `node scripts/test-centralizacion.mjs`: inventario de llamadas y rutas.
- `node --test scripts/test-postulaciones-agenda.mjs`: prioridad, flujo de propuesta, chat y cancelación de consultas.
- [Pruebas de postulaciones y agenda](docs/AJUSTES_V1.0.10.md): pasos y diagnóstico de restricciones desconocidas.
- `node scripts/test-cache.mjs`, `node scripts/test-sesion-v109.mjs`, `node scripts/test-categorias.mjs`: lógica de caché, sesión y catálogo.
- `mvnw.cmd test`: requiere las dependencias y, para el test de contexto, el entorno de base de datos correspondiente.
- [Seguridad y pruebas](docs/SEGURIDAD_Y_PRUEBAS.md), [Checklist TAF](docs/EVALUACION_TAF.md), [Guía de demo](docs/GUIA_DEMO.md).

PostgreSQL se conserva por decisión del equipo. La rúbrica original menciona MySQL: justificar la decisión ante el docente. No afirmar cumplimiento o seguridad integral hasta completar las pruebas en la instancia real.


## Seguimiento y reputación (v1.0.11)

- Mi actividad → Seguimiento de contrataciones: negociación, contratado, en curso y finalizado; rechazo individual de propuestas. En chat privado se requiere una reserva aceptada; el chat por sí solo no constituye un servicio.
- El contratante inicia y finaliza desde el seguimiento. Solo a partir de la fecha acordada. Ambos participantes pueden reseñar una vez después de finalizar; no hay calificación libre.
- Fotografías opcionales en la reseña del cliente: hasta cinco JPEG/PNG, 2 MB por archivo y 5 MB en total. Spring Boot valida dimensiones, recodifica a JPEG sin metadatos y guarda en PostgreSQL (esquema privado). Solo las fotografías autorizadas en reseñas del trabajador visible se sirven por API.
- Las reseñas anteriores de publicaciones se contabilizan si coinciden con el cliente y trabajador de una publicación finalizada. Las reseñas directas históricas quedan en sus tablas originales, pero se excluyen del cálculo porque no existe una relación inequívoca con una reserva aceptada. Los externos no dan reputación.
- Cumplimiento = finalizados / (finalizados + cancelados tras asignación). No mide puntualidad ni atribuye responsabilidad por cancelación. Nivel según trabajos finalizados, cantidad de reseñas, promedio y cumplimiento.
- Ver `docs/REPUTACION_V1.0.11.md` para instalación y pruebas.

## v1.0.12 · Flujo de contratación

Si la v1.0.11 ya está instalada, respalda la base de datos y ejecuta únicamente `sql/05-flujo-v1.0.12.sql` antes de desplegar. Consulta `docs/FLUJO_V1.0.12.md` para los pasos, casos de prueba y limitaciones.
