# ChambaCerca

## v1.0.10 — versión final optimizada

Esta versión mantiene las reglas de v1.0.9. No requiere una nueva migración SQL si v1.0.9 ya está instalada. Las vistas HTML se cargan una sola vez por documento; los scripts se descargan en paralelo y se ejecutan en orden. Los recursos estáticos versionados se pueden almacenar en la caché HTTP durante una hora. El navegador vuelve a consultar el documento principal para detectar nuevas versiones.

| Lecturas reutilizadas en memoria | Vigencia máxima |
|---|---:|
| Catálogo de oficios | 60 segundos |
| Trabajadores, perfiles públicos y reseñas | 30 segundos |
| Ofertas y solicitudes de ayudantes | 15 segundos |

La caché se limita a 60 entradas por documento, separadas por cuenta. Las escrituras de negocio exitosas mediante Spring y las modificaciones directas del perfil invalidan las lecturas. La búsqueda manual vuelve a consultar los datos. Las solicitudes vencidas se filtran al renderizar y en el servidor. Los mensajes, agenda, notificaciones, informes, permisos temporales y administración se consultan en vivo; no se guardan en esta caché. No se añade almacenamiento persistente de datos de negocio ni tokens en localStorage. La autenticación conserva sessionStorage y las validaciones de tiempo de la versión anterior. La caché de datos se vacía al recargar la página y cambiar de cuenta.

Se eliminó la copia generada `netlify-public/` del ZIP, así como comentarios de código propio y directorios vacíos. Se conserva el código fuente, las migraciones privadas, las pruebas, la documentación, los wrappers de Maven y las licencias de terceros. Netlify regenera su directorio durante el build.

### Seguridad y sesiones (JWT y OTP)

Esta entrega integra el flujo de la Semana 15: JWT Bearer de Supabase validado por Spring Security; permisos de 5 minutos de un solo uso para publicar trabajos, solicitar ayudantes y editar publicaciones; acceso ADMIN de 15 minutos con nueva verificación OTP; OTP de 5 minutos con reenvío cada 2 minutos; inactividad de 30 minutos y tokens en sessionStorage de la pestaña. Los permisos de operación son credenciales opacas adicionales, no JWT. Se conservan PostgreSQL, categorías, perfiles multiespecialidad, solicitudes, chat, horarios, catálogo administrativo y reportes PDF/XLSX.

**Si aún estás en v1.0.8:** ejecutar solo `sql/2026-11-29-sesion-v109.sql` tras respaldo; no repetir categorías ni cambiar Auth. Ver [guía v1.0.9](docs/SESION_V109.md).

**Instalación desde una versión anterior sin seguridad temporal:** respaldar Supabase, ejecutar `sql/2026-11-28-horarios.sql` y `sql/2026-11-28-seguridad-temporal.sql` por separado y configurar Auth (JWT 900 s, OTP 300 s, reenvío 120 s). No repetir las categorías ya migradas. Luego ejecutar `guardar-credenciales.ps1` e `iniciar.ps1`. Consulta [la guía completa y pruebas](docs/SEGURIDAD_TEMPORAL.md).

La integración real con Supabase y la compilación Maven de v1.0.10 deben comprobarse antes de desplegar. Las pruebas Node y las cinco pruebas aisladas de Chromium se ejecutaron correctamente en esta entrega.

**Encuentra trabajo cerca de ti. Contrata a quien sabe hacerlo.**

Proyecto final — Marcos de Desarrollo Web | Universidad Tecnológica del Perú (UTP)

ChambaCerca es una plataforma de servicios locales que conecta a personas que requieren ayuda puntual con trabajadores independientes. La misma cuenta permite buscar oportunidades o contratar servicios; el usuario puede cambiar de modo sin crear otra cuenta. El administrador dispone de un panel independiente para gestionar la plataforma.

## 1. Problema, propuesta y objetivos

Encontrar un trabajador para una necesidad puntual suele requerir contactos personales, búsquedas dispersas y acuerdos informales. Por su parte, muchos trabajadores independientes tienen dificultades para encontrar oportunidades en su zona. ChambaCerca centraliza la publicación de solicitudes, la búsqueda por rubro y distrito, el envío de propuestas, el contacto directo y la coordinación de actividades.

**Objetivo general:** facilitar la conexión entre clientes y trabajadores mediante una aplicación web responsive, con autenticación, gestión de solicitudes, búsqueda por categorías y comunicación.

**Objetivos específicos:**

- Clasificar servicios y oportunidades por categoría y especialidad opcional.
- Permitir que una persona contrate y trabaje desde una única cuenta.
- Gestionar publicaciones, postulaciones, acuerdos y seguimiento de actividades.
- Proteger el acceso mediante JWT, Spring Security y permisos de propietario.
- Facilitar la gestión administrativa y la consulta de estadísticas.

## 2. Funcionalidades

| Modo / usuario | Funciones |
| --- | --- |
| Visitante | Explorar trabajadores, filtrar por categoría y distrito, consultar catálogo público. Iniciar sesión o registrarse. |
| Contratar | Buscar trabajadores, consultar sus perfiles y reseñas, conversar directamente, publicar una solicitud, añadir imágenes, revisar propuestas, seleccionar trabajador, programar y finalizar el servicio, calificar. |
| Trabajar | Configurar perfil profesional, registrar especialidades y experiencia, explorar oportunidades relevantes, proponer precio, conversar, solicitar ayudantes, gestionar postulaciones y agenda de trabajos externos. |
| Administrador | Gestionar cuentas, suspender/desbloquear usuarios, crear, editar, activar y desactivar categorías y especialidades, moderar solicitudes, enviar notificaciones y generar reportes PDF/Excel (.xlsx). El ADMIN no contrata ni postula. |

El flujo original de registro utiliza consulta de DNI mediante proveedor externo, verificación de correo y recuperación de contraseña con Supabase Auth. El acceso administrativo incluye verificación OTP adicional. La consulta de DNI no certifica identidad ni edad con RENIEC; la edad es declarada por el usuario. La plataforma no procesa pagos.

## 3. Novedades de esta entrega

- Ocho categorías principales y cuarenta especialidades propuestas a partir de las capturas (más `Otros oficios` para conservar oficios históricos no reconocidos). Se preserva la desactivación administrativa existente.
- Selección dependiente categoría → especialidad en búsqueda, publicación, edición, perfil y búsqueda de ayudantes. La opción **Solo categoría general** es un oficio real de la base de datos; no se envía un ID vacío ni se requieren nuevas columnas en las tablas de publicaciones.
- Búsqueda por categoría completa, equivalencias de oficios históricos conocidos y oportunidades generales relacionadas con las especialidades registradas.
- Tarjetas de solicitud compactas con título, distrito, estado, fecha y presupuesto. El botón **Ver detalles** abre un modal Bootstrap desplazable que muestra descripción completa e imágenes; se cierra con X, botón Cerrar o Escape. Las acciones de postulación/gestión se mantienen en la tarjeta.
- Tarjetas de rubros, contador de resultados, estilos adaptables y Bootstrap 5.3.6 incluido localmente (licencia MIT). Font Awesome y Supabase JS siguen siendo dependencias externas.
- Administración de la categoría de cada oficio; las opciones generales se protegen de edición/desactivación para garantizar una selección válida.
- Vista de catálogo generada con **Thymeleaf** en `/catalogo`, consultada desde un controlador MVC y con un formulario GET que filtra registros reales de PostgreSQL.
- Validación adicional de oficio activo, distrito válido, fechas en horario de Lima y límite de presupuesto en publicación, edición y ayudantes.
- Documentación de arquitectura, migración, revisión de los 18 criterios y plan de demostración.

### Catálogo inicial

| Categoría | Especialidades |
| --- | --- |
| Reparaciones y mantenimiento | Gasfitería, electricidad, carpintería, cerrajería, pintura, instalación de muebles. |
| Limpieza y hogar | Limpieza de casas, limpieza de oficinas, lavandería y planchado, jardinería, cuidado de jardines. |
| Belleza y cuidado personal | Peluquería, barbería, maquillaje, manicure y pedicure, peinados para eventos. |
| Eventos y gastronomía | Cocineros particulares, catering, mozos, decoración, fotografía, animación de eventos. |
| Educación y clases particulares | Tutorías escolares, matemática, inglés, música, computación. |
| Mascotas | Paseo de perros, cuidado de mascotas, baño y peluquería canina, cuidado a domicilio. |
| Transporte y mudanzas | Mudanzas, transporte de muebles, repartos locales, carga y descarga. |
| Tecnología y soporte | Reparación de computadoras, mantenimiento de laptops, instalación de cámaras, soporte informático, configuración de redes. |

## 4. Tecnologías y arquitectura

| Capa | Tecnología / responsabilidad |
| --- | --- |
| Presentación | HTML, CSS, JavaScript modular, Bootstrap 5.3.6, Font Awesome; Thymeleaf para el catálogo MVC. |
| Backend | Java 21, Spring Boot 3.5.7, Spring Web, Bean Validation, Spring Security, OAuth2 Resource Server (JWT). |
| Persistencia | Spring Data JPA/Hibernate, JdbcTemplate y PostgreSQL de Supabase. |
| Identidad y servicios | Supabase Auth, Storage, PostgREST/RPC; proveedor DNI; SMTP para correo. |
| Despliegue | Spring Boot local, Docker/Railway para backend y Netlify opcional para frontend. |

```text
Navegador (SPA HTML/CSS/JS + Bootstrap)
    |-- REST /api + Authorization: Bearer JWT --> Spring Boot
    |       |-- Spring Security: valida JWT, rol, estado y OTP ADMIN
    |       |-- Controladores / servicios --> JPA / JDBC --> PostgreSQL
    |       `-- RPC autorizadas --> Supabase PostgREST (JWT del usuario)
    |-- /catalogo --> Spring MVC --> Thymeleaf --> HTML generado
    `-- Supabase JS --> Auth, Storage y lecturas/escrituras heredadas bajo RLS
```

Spring no es el único punto de acceso a datos en la arquitectura original. El navegador también utiliza Supabase directamente para autenticación, consultas de perfiles/publicaciones, almacenamiento y otras operaciones heredadas. Los permisos de esas operaciones dependen de las políticas RLS y las funciones realmente desplegadas. La clave publicable de Supabase no sustituye la autenticación; las credenciales privadas son exclusivas del backend.

### Estructura

```text
ChambaCerca/
├── pom.xml                     Dependencias y compilación Maven
├── mvnw / mvnw.cmd              Maven Wrapper (3.9.9)
├── iniciar.ps1                  Carga credenciales y ejecuta Spring
├── guardar-credenciales.ps1      Credenciales locales protegidas por Windows
├── Dockerfile / netlify.toml     Despliegue opcional
├── src/main/java/pe/edu/utp/chambacerca/
│   ├── Domain.java              Entidades JPA
│   ├── Repositories.java        Repositorios Spring Data
│   ├── Requests.java            DTO y validaciones
│   ├── ChambaService.java        Reglas de publicaciones/perfil/agenda
│   ├── CatalogRules.java         Catálogo y validaciones comunes
│   ├── CatalogoPageController.java  Spring MVC + Thymeleaf
│   ├── StaticCacheConfig.java    Caché HTTP solo para recursos estáticos
│   ├── ChambaController.java / ReadController.java
│   ├── AuthController.java / SecurityConfig.java / Identity.java
│   ├── ClienteController.java / AyudanteController.java / PropuestasController.java
│   ├── CommunicationController.java / SupabaseRpcController.java
│   └── Admin*.java               Administración, OTP e informes
├── src/main/resources/
│   ├── application.yml          Configuración mediante variables de entorno
│   ├── templates/catalogo.html   Vista Thymeleaf
│   └── static/                  index, vistas, css, js, vendor, img
├── src/test/                    Pruebas Java originales
├── sql/                         Migración incremental y consultas de diagnóstico
├── scripts/                     Comprobaciones y generación de Netlify
├── netlify-public/               Generado por el build; no incluido en el ZIP
└── docs/                        Revisión TAF, pruebas y guía de exposición
```

### Modelo de datos

| Tablas | Uso |
| --- | --- |
| `auth.users`, `app_user_roles`, `perfiles` | Identidad, roles, estado de acceso y perfil. |
| `categorias_oficio` (nueva), `oficios`, `perfil_oficios`, `distritos` | Catálogo, categoría, especialidades y ubicación. `oficios.categoria_id` referencia `categorias_oficio.id`; `es_general` distingue el rubro completo y `especialidad` agrupa equivalencias históricas conocidas. |
| `publicaciones`, `postulaciones` | Solicitudes de cliente y propuestas de trabajador. |
| `ayudantes`, `ayudante_postulaciones` | Solicitudes de apoyo entre trabajadores. |
| `mensajes`, `conversaciones_directas`, `mensajes_directos` | Comunicación por propuesta o contacto directo. |
| `servicios_directos`, `calificaciones`, `calificaciones_directas` | Historial y valoración. |
| `reservas_agenda`, `trabajos_externos` | Agenda y compromisos. |
| `notificaciones`, `admin_plantillas_notificacion`, `admin_login_challenges`, `admin_verified_sessions` | Avisos y verificación administrativa. |

`publicaciones.oficio_id`, `ayudantes.oficio_id` y `perfil_oficios.oficio_id` conservan su significado e IDs. Se relacionan indirectamente con la nueva categoría. No se borran ni se recrean las tablas del proyecto. El CSV recibido describe columnas, tipos y nulabilidad; no es un respaldo restaurable y no contiene los registros ni definiciones completas de restricciones, triggers o RPC.

### Rutas destacadas

| Método y ruta | Uso |
| --- | --- |
| GET `/api/health` | Estado básico del backend. |
| GET `/api/catalogos/oficios` | Catálogo jerárquico (incluye activos/inactivos para mostrar historial; la UI solo ofrece activos). |
| GET `/api/catalogos/distritos` | Distritos. |
| GET `/catalogo?categoria=1` | Vista MVC Thymeleaf con filtro. |
| POST `/api/auth/login` | Inicio de sesión mediante Supabase Auth y control de estado. |
| PUT `/api/perfiles/me` | Actualizar perfil propio. |
| POST `/api/publicaciones` | Registrar solicitud de cliente. |
| PUT `/api/cliente/publicaciones/{id}` | Editar solicitud propia abierta. |
| POST `/api/trabajador/ayudantes` | Registrar búsqueda de ayudante. |
| POST `/api/rpc/{function}` | Funciones de negocio permitidas; JWT reenviado a Supabase. |
| GET/POST `/api/admin/categorias`, PATCH `/api/admin/categorias/{id}` | Crear, consultar, editar y desactivar rubros (ADMIN). |
| GET/POST `/api/admin/oficios`, PATCH `/api/admin/oficios/{id}` | Administrar especialidades (ADMIN). |
| GET `/api/admin/informes/pdf`, `/api/admin/informes/xlsx` | Exportar informes filtrados (ADMIN). |

## 5. Instalación y configuración en Windows

**Si ya ejecutaste la migración corregida y agregaste las especialidades de Otros oficios, no ejecutes SQL adicional.** Se requiere el mismo proyecto Supabase que ya utilizabas, con sus funciones, usuarios, roles, almacenamiento y políticas anteriores. No uses la migración como instalación desde cero.

1. Solo si todavía no migraste el catálogo: respalda Supabase y ejecuta completo `sql/2026-11-28-categorias.sql` (versión corregida). Para la instancia ya migrada, omite este paso. No vuelvas a ejecutar el script sobre un catálogo personalizado: podría restaurar los nombres iniciales.
2. Abre el directorio que contiene `pom.xml` en Visual Studio Code. Instala Java 21, si aún no lo tienes. El wrapper descarga Maven y dependencias al primer uso, incluida Thymeleaf; requiere Internet.
3. Conserva tu configuración pública original de Supabase en `src/main/resources/static/js/config.js`. Si utilizas otro proyecto, cambia la URL y clave publicable en ese archivo y los valores de backend. Los scripts `.ps1` mantienen los valores públicos de la instancia original, pero no contienen contraseñas.
4. Ejecuta en PowerShell:

```powershell
java -version
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass
.\guardar-credenciales.ps1  # Solo si no guardaste previamente las credenciales
.\iniciar.ps1
```

Si prefieres establecer las variables de entorno manualmente, configura `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD`, `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY` y, según la configuración, `DNI_PROVIDER_TOKEN`, `SUPABASE_JWT_SECRET`, `SUPABASE_SERVICE_ROLE_KEY` y `ALLOWED_ORIGINS`. Ejecuta:

```powershell
.\mvnw.cmd spring-boot:run
```

5. Abre http://localhost:8080/ y http://localhost:8080/api/health. Prueba también http://localhost:8080/catalogo. Si el servidor no inicia, revisa el mensaje de conexión JDBC y si la migración se aplicó. Usa Ctrl+Shift+R para recargar recursos.
6. Ejecuta la lista de pruebas reales en [docs/GUIA_DEMO.md](docs/GUIA_DEMO.md).

**Seguridad:** nunca subas `.secrets`, contraseñas, claves service role, JWT secret, token DNI privado ni credenciales SMTP. La configuración de ejemplo pública no es una contraseña. El ZIP no incluye `target/` ni credenciales locales. El archivo de configuración usa `ddl-auto: validate`, no recrea tablas.

### Despliegue con Netlify y Railway (opcional)

Despliega Spring Boot con el Dockerfile y las variables de entorno reales. Después genera la copia estática desde la raíz:

```powershell
$env:CHAMBACERCA_BACKEND_URL = 'https://TU-BACKEND-REAL.up.railway.app'
node scripts/build-netlify.mjs
```

Sustituye el valor por tu dominio real, no por el texto de ejemplo. Netlify publica `netlify-public/` y utiliza `_redirects` para `/api/*` y `/catalogo`. No basta subir únicamente el HTML para que funcionen la sesión, la vista Thymeleaf y las operaciones de Spring. En local no se necesita Netlify.

## 6. Verificación y evaluación

Ejecuta con Node 20.11+ (recomendado Node 22):

```powershell
node scripts/check-integridad.mjs
node scripts/check-modo-dual.mjs
node scripts/test-interfaz-modo.mjs
node scripts/test-buzon-roles.mjs
node scripts/test-categorias.mjs
node scripts/test-cache.mjs
node scripts/test-sesion-v109.mjs
node scripts/test-solicitudes-sesion.mjs
.\mvnw.cmd clean test
```

La prueba Java `contextLoads` necesita una conexión real configurada. Las pruebas de código Java se comprobaron mediante `javac` con Java 21 y las dependencias de la compilación original incluida en el ZIP de entrada. Las comprobaciones Node y las pruebas aisladas del modal y categorías en Chromium pasaron; no se ejecutó Maven completo ni se conectó a Supabase, por falta de red y credenciales. Los SQL históricos de OTP y modo dual no estaban incluidos en el ZIP original, por lo que sus comprobaciones se marcan como omitidas explícitamente, no como aprobadas.

**Diferencia con la rúbrica:** pide MySQL expresamente; este proyecto conserva Supabase PostgreSQL. No son el mismo motor. La vista Thymeleaf fue añadida, pero debe ejecutarse y demostrarse. Confirma con el docente si permite PostgreSQL como alternativa antes de asumir los puntos de MySQL.

- [Matriz de los 18 criterios](docs/EVALUACION_TAF.md)
- [Guía de demostración y pruebas reales](docs/GUIA_DEMO.md)
- [Resultados técnicos y límites](docs/VERIFICACION.md)

## 7. Alcance y límites

Se trata de una actualización incremental de ChambaCerca, no de un sistema nuevo ni una migración a MySQL. Se conservan los módulos existentes, las rutas y el modelo de cuenta dual. La base de datos real, las políticas RLS, los procedimientos RPC, el proveedor de DNI, el correo y las operaciones de almacenamiento requieren una prueba final en tu entorno antes de presentar o publicar. No se han enviado datos a Supabase ni alterado el proyecto en línea.

## Actualización: catálogo administrativo y exportación Excel

- Catálogo agrupado en categorías desplegables, búsqueda, conteos y formularios para crear/editar categorías y especialidades. La opción general se genera en la misma transacción que la categoría.
- La fila general (`es_general=true`) representa el estado del rubro. El catálogo público y la validación Spring combinan el estado del rubro y de la especialidad. Reactivar el rubro conserva los estados individuales; no se borran registros históricos. No se requieren columnas nuevas. El acceso directo a Supabase de módulos heredados sigue sujeto a sus RLS/RPC; verificar allí restricciones de catálogo si se exige protección ante clientes manipulados.
- Reportes en PDF paginado y Excel OOXML `.xlsx` con resumen, hojas por sección, encabezados fijos, autofiltros, filas alternadas y columnas ajustadas. Se eliminó la ruta CSV. Los textos de usuarios se exportan como texto, no fórmulas.
- La prueba real con la instancia requiere las credenciales del equipo. Ver `docs/VERIFICACION.md`.

## Recuperación, prioridad y sesiones

Si aún no aplicaste la migración de horarios, ejecutar en Supabase SQL Editor **`sql/2026-11-28-horarios.sql`** (una vez, tras realizar un respaldo). La migración añade `hora_requerida` opcional a `publicaciones` y `ayudantes` y reglas de vencimiento para nuevas publicaciones y postulaciones; no borra datos ni modifica categorías. Las solicitudes anteriores sin hora vencen al final del día de su fecha, en America/Lima.

- Recuperación de contraseña: tarjeta de 480 px, igual que inicio de sesión, adaptable a móvil. Navegación privada oculta mientras se restablece la contraseña. Tras guardar o cancelar, se vuelve a iniciar sesión.
- Ofertas y búsquedas de ayudantes: se muestran juntas, ordenadas primero por cercanía aproximada (GPS autorizado o distrito del perfil), después por fecha/hora de vencimiento. Sin ubicación conocida, por fecha y hora. Las solicitudes abiertas vencidas se excluyen de la búsqueda y se bloquean nuevas postulaciones en Spring y PostgreSQL. Las tarjetas visibles se revisan cada 15 segundos. El historial no se borra.
- El catálogo, perfiles multiespecialidad, chat, agenda y reportes PDF/XLSX se mantienen. Las cuentas ADMIN ya no aparecen en gestión de usuarios ni se cuentan como usuarios normales en el resumen de esa pantalla. Los reportes históricos por rol no cambian.
- Sesiones: Supabase Auth usa `sessionStorage` de la pestaña y limpia las antiguas claves de autenticación de localStorage. F5 recupera la sesión normal solo durante los primeros 30 minutos desde el login; luego solicita credenciales. La navegación interna no recarga el documento. La inactividad de 30 minutos cierra la sesión; ADMIN requiere OTP cada 15 minutos. Los navegadores pueden recuperar sessionStorage al restaurar pestañas cerradas; Salir revoca la sesión explícitamente. Las preferencias de modo pueden seguir en localStorage; no son credenciales. El inicio de sesión manual y el OTP administrativo se conservan. No se revocan automáticamente todos los tokens previamente emitidos por otros dispositivos; usar Salir para cerrar sesión de manera explícita.

Ver `docs/VERIFICACION_CIERRE.md` para pruebas y limitaciones. Para actualizar Netlify, el build genera los recursos estáticos y conserva las reglas de proxy.
