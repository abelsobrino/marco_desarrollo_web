# ChambaCerca v1.0.12 — Flujo de contratación

Base: ZIP privado ChambaCerca v1.0.11 Reputación, correspondiente a la versión publicada indicada por el usuario (commit 0dd24f8). No se pudo comparar el repositorio remoto desde el entorno de preparación.

## Flujo normal de una publicación

1. El trabajador envía propuesta; «Ver postulación» conduce a la tarjeta de seguimiento.
2. El contratante recibe una alerta con el nombre y trabajo; «Ver postulantes» conduce a la publicación. Puede abrir el chat del trabajo o proponer horario directamente. El chat es por postulación, no una segunda contratación privada.
3. La propuesta pendiente queda en `cc_private.horarios_publicacion` (RLS, sin acceso directo de roles web). Se permite una pendiente por publicación. No cuenta como reserva confirmada ni bloquea la agenda.
4. El trabajador recibe una alerta vinculada al identificador del horario, con nombre, título, fecha y hora. Desde la tarjeta puede abrir chat, consultar la agenda del día y aceptar o rechazar. La agenda también permite responder.
5. Al aceptar, Spring valida participante, estado, precio, fecha, ambas agendas y exclusión de 15 minutos. En una sola transacción asigna la publicación con fecha/horario/precio acordados, crea una reserva confirmada y marca la propuesta confirmada. El trigger preexistente de agenda mantiene la protección ante concurrencia. La reserva de una publicación no se contabiliza como segunda contratación en reputación.
6. Si el trabajador rechaza el horario, se conserva como cancelado y su postulación queda rechazada. El contratante puede elegir otro postulante. Si el contratante retira el horario antes de la respuesta, puede proponer otro a ese mismo postulante.
7. El contratante inicia y finaliza; las reseñas bidireccionales y fotografías de v1.0.11 se mantienen.

## Otros cambios

- Los chats activos y anteriores se agrupan por identificador de persona. No se fusionan sus mensajes. Las conversaciones directas sin reservas se conservan activas; si todas sus reservas terminan o se cancelan, pasan a anteriores. Una nueva reserva las reactiva.
- Las publicaciones pueden editarse mientras están abiertas y no tienen propuesta de horario pendiente (permiso temporal de 5 minutos existente). Para corregir una oferta ya enviada, retírala primero. «Cancelar y archivar» cancela solicitudes abiertas y oculta la publicación del panel del propietario. Finalizadas/canceladas se archivan sin eliminar registros. No se permite archivar una contratación activa. Restaurar visibilidad no reabre una publicación cancelada. Los datos y reseñas de terceros no se borran.
- Filtros de seguimiento: Activas, Todas, En negociación, Contratado, En curso, Finalizado, Rechazado/cancelado y opción de incluir archivadas. Se conserva el límite histórico del listado del backend (200 contratos y 200 postulaciones); el buzón conserva su límite anterior de 100 por tipo.
- Las reservas privadas existentes pueden responderse con el nuevo endpoint; este excluye la propia reserva y verifica separadamente ambas agendas. Si la otra parte tiene un conflicto no se exponen sus datos. Se conserva íntegra la regla SQL de 15 minutos de v1.0.10. No se puede confirmar un diagnóstico definitivo del caso de las capturas sin ejecutar pruebas en la BD real.
- Las alertas nuevas incluyen destinos exactos. Las antiguas sin identificador abren Mi actividad; no se intentan vincular por coincidencia de nombres o títulos. Si un trigger histórico genera una alerta idéntica dentro de la misma transacción se enriquece; avisos históricos con títulos distintos podrían coexistir.

## Instalación segura

1. Descomprime en una carpeta nueva. Compila: `mvnw.cmd -DskipTests compile` (CMD). Prueba `mvnw.cmd -Dtest=AgendaProposalSmokeTest,BusinessAuthorizationTests,LocalAgendaTimeTest test` si tienes Maven/Java y dependencias disponibles.
2. Haz respaldo de Supabase antes de tocar producción. En SQL Editor abre únicamente `sql/05-flujo-v1.0.12.sql`. Puedes probar reemplazando `COMMIT;` por `ROLLBACK;` en una copia; sin errores, vuelve a `COMMIT;`, ejecuta todo y verifica `archivo`, `notificaciones`, `propuestas` = true. No reejecutes 01–04. La migración añade objetos y columnas, no elimina ni transforma filas históricas. No publiques SQL ni credenciales en Git.
3. `powershell -ExecutionPolicy Bypass -File guardar-credenciales.ps1` (si no configuraste la nueva carpeta); `powershell -ExecutionPolicy Bypass -File iniciar.ps1`. Abre localhost:8080. Prueba con dos cuentas y una tercera ajena antes del push. Despliega backend/frontend juntos.

## Casos de prueba manuales antes de publicar

- Publicación nueva: trabajador postula; probar acceso a barra; contratante recibe aviso; abrir chat; proponer futuro; revisar alerta con nombre, trabajo y hora; trabajador acepta desde barra; ambos ven Contratado; solo una reserva en la agenda y una contratación para reputación.
- Horarios: ambos libres → aceptar; compromiso confirmado o externo de cualquiera de las partes → rechazar por conflicto sin exponer datos ajenos; distancia exactamente 15 minutos → permitir; distancia 14 minutos → bloquear; doble clic/segunda aceptación → no duplicar.
- Retirar una oferta y proponer otra, rechazar y ofrecer a un segundo postulante. No debe crearse una reserva confirmada para la oferta rechazada. Una tercera cuenta no debe poder leer ni aceptar la propuesta.
- Reserva directa: proponer desde chat, aceptar en seguimiento y en agenda; confirmar que queda Contratado. Verificar chat archivado al finalizar.
- Editar publicación abierta, cancelar y archivar, mostrar archivadas y restaurar visibilidad; comprobar historial, fotos y reseñas existentes.
- Inicio/finalización por contratante, calificación por ambas partes y fotografía. Repetir autenticación, catálogo, búsqueda, agenda externa y admin.

## Datos anteriores

La reserva directa antigua de las capturas puede estar separada de una publicación que lleva el mismo título. No se vincula automáticamente: coincidencia de títulos no prueba que sean el mismo servicio. Si ambas son el mismo trabajo y la reserva está pendiente, el contratante puede retirarla desde seguimiento y emitir la propuesta desde el postulante de la publicación. Si ya hay una reserva confirmada o histórica vinculada a la publicación, se conserva y no se sobrescribe; la conciliación debe hacerse verificando sus IDs. No se elimina una reserva confirmada para eludir un conflicto. Si persiste el aviso con ambas agendas libres, revisar la restricción real y las funciones históricas en Supabase.

## Verificación en el entorno de preparación

- Se ejecutan los scripts Node del proyecto y la comprobación de sintaxis JS; `test-flujo-v112.mjs` verifica filtros, agrupación y guardas estáticas.
- El build Netlify se comprueba con una URL de ejemplo, no con Railway real.
- No se pudo descargar Maven 3.9.9 (red no disponible); el código Java y la migración SQL requieren prueba real en el equipo del usuario. Los scripts estáticos no prueban integración SQL ni concurrencia en producción.
