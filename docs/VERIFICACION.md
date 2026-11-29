# Resultados y límites de verificación

- Java 21: compilación de todos los archivos Java de producción con `javac --release 21 -parameters` y el classpath extraído de `BOOT-INF/lib` del JAR original. **Correcta.** No equivale a un build Maven ni prueba de arranque.
- `node scripts/check-integridad.mjs`: **correcto para código y sintaxis**; omitido SQL histórico de OTP (no incluido en archivo original).
- `node scripts/check-modo-dual.mjs`: **correcto para código**; omitido SQL histórico de modo dual (no incluido).
- `node scripts/test-interfaz-modo.mjs`: **correcto** con entorno simulado.
- `node scripts/test-buzon-roles.mjs`: **correcto** (comprobaciones estáticas).
- `node scripts/test-categorias.mjs`: **correcto** (jerarquía, equivalencias y coincidencias, estructura de tarjetas y migración; SQL no ejecutado).
- Chromium: **correcto en prueba aislada** con HTML/JS/CSS reales, Bootstrap local y catálogo ficticio. Ocho categorías, select dependiente, opción general, modal, cierre X/Escape, descripción HTML escapada, retorno de foco y pantalla de 390 px. No se probó navegación integral con Supabase.
- Maven/Thymeleaf: pendiente descargar nueva dependencia y ejecutar `mvnw.cmd clean test` y `iniciar.ps1`; la red de este entorno no permite acceder a Maven Central.
- Supabase: **Migración confirmada por capturas del usuario** (no se accedió directamente a la BD). No se requiere otra migración para esta actualización. El CSV incluye metadatos, no los datos, políticas, funciones ni DDL completos. No hay credenciales privadas necesarias para una prueba real. Verificar restricciones, RPC heredadas, RLS, JWT, Auth, Storage, OTP, correo y proveedor DNI.
- MySQL: no implementado; se mantuvo PostgreSQL para conservar compatibilidad. Consultar aceptación de la tecnología con el docente.
- Se identificó una limitación heredada: propuesta y precio se envían en dos operaciones consecutivas; si la segunda falla, puede quedar la propuesta sin precio. También algunas búsquedas originales tienen límites de 100/150 registros. No se modificaron las funciones SQL históricas desconocidas, ni se afirma una auditoría completa.

El ZIP no contiene el JAR antiguo, `target/`, `.secrets` ni el CSV de la instancia. Los recursos estáticos de Netlify se sincronizaron con `src/main/resources/static`; el proxy debe regenerarse con el dominio real antes de publicar.

## Nueva versión: administración de catálogo y Excel
- Java 21: compilación de todas las fuentes de producción con `javac --release 21 -parameters` y las bibliotecas del JAR original: correcta.
- Node: `check-integridad`, `check-modo-dual`, `test-buzon-roles`, `test-categorias` y `test-interfaz-modo`: correctos (con omisiones de SQL histórico ya descritas).
- Chromium: `test-ui-admin-catalogo.py` (API simulada) pasó para agrupación, búsqueda, creación de rubro y especialidad y desactivación; `test-ui-categorias.py` pasó para el modal y el selector dependiente.
- Generación de reportes con datos ficticios: Excel validado con openpyxl (cinco hojas, texto literal que inicia con `=`, valores numéricos, acentos, filtros, panel fijo); PDF válido de dos páginas A4 comprobado con pdfinfo. No se ejecutó Microsoft Excel ni el backend conectado a Supabase.
- La categoría activa se representa mediante `oficios.activo` de su fila general, sin migración adicional. Las escrituras de catálogo son transaccionales y se protegen por ADMIN/OTP existente. El catálogo público y los validadores Java ocultan categorías inactivas para nuevas selecciones. Los accesos directos heredados a Supabase siguen dependiendo de sus políticas RLS y RPC, no aportadas; comprobarlos antes de producción.
- No se ejecutó Maven completo ni la nueva vista Thymeleaf en un servidor real. La migración ya ejecutada por el usuario se conserva corregida en el ZIP solo como referencia; no volver a ejecutarla en esta instancia.
