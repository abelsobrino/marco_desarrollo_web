# Agenda: intervalo mínimo de 15 minutos

## Instalación

Si ya está aplicada 01, no repetirla. Aplicar 02 si está pendiente y después 03. Hacer respaldo primero. Ejecutar cada archivo completo. 03 agrega dos triggers y una tabla privada de coordinación; devuelve `triggers_agenda_15 = 2`. No modifica reservas existentes, no elimina restricciones heredadas, ni cambia RLS o roles. Si la conexión JDBC no utiliza al propietario actual de `cc_private`, revisar permisos del rol de backend únicamente (no conceder acceso a anon/authenticated). No desplegar la nueva versión sin esta migración.

## Comportamiento

Las reservas confirmadas y finalizadas bloquean a ambas partes; los trabajos externos programados y finalizados bloquean a su propietario. Las reservas pendientes y los registros cancelados no bloquean. Las postulaciones no reservan horarios. Los ayudantes seleccionados no tienen un intervalo completo en la tabla `ayudantes`; se debe coordinar una reserva directa con inicio/fin y confirmarla para ocupar la agenda. Los intervalos son de un mismo día, pero la separación se comprueba también entre días consecutivos. No se cambian registros históricos que ya incumplan la regla; se valida al programar o modificar su horario. La sugerencia de un trabajo externo mantiene la duración, se comprueba contra la agenda y no garantiza disponibilidad hasta el guardado. Si no cabe en el mismo día, el usuario elige otra fecha. Los conflictos de otra persona no revelan su agenda privada.

Spring Boot valida antes de guardar externos, programar una publicación y aceptar una reserva directa. PostgreSQL vuelve a comprobar al escribir en ambas tablas, con coordinación por usuario en orden de UUID para concurrencia; una transacción que no pueda serializarse debe fallar, no ignorarse. No se eliminan reglas antiguas: si estas rechazan un horario válido, consultar `AJUSTES_V1.0.10.md` y revisar SQLSTATE/triggers. Las pruebas locales no prueban los cuerpos RPC ni las restricciones de la instancia real.

## Pruebas en tu Supabase de desarrollo

1. Reserva confirmada 10:00–18:00: externo 18:14–21:00 debe dar 409 y sugerir 18:15; 18:15–21:00 y 18:30–21:00 deben funcionar (probar por separado, cancelando entre pruebas).
2. Externo 08:00–09:45 debe funcionar; 08:00–09:46 debe rechazarse.
3. Proponer desde chat una reserva que comienza 14 minutos tras un externo; al aceptarla debe rechazarse. Con 15 minutos debe funcionar. Repetir para programar una publicación y para conflictos del cliente, no solo del trabajador.
4. Editar un externo sin cambiar su horario debe funcionar si no tiene conflicto previo; moverlo a un intervalo ocupado debe rechazarse. Cancelar el compromiso libera su intervalo.
5. Si un compromiso termina 23:55, otro al día siguiente a 00:09 debe rechazarse, a 00:10 debe funcionar.
6. Una reserva pendiente no bloquea hasta confirmación. Dos solicitudes simultáneas para intervalos incompatibles: como máximo una debe quedar confirmada/programada. Verificar en la instancia real con dos sesiones; la prueba local usa simulaciones.
7. Repetir las pruebas de postulaciones, chat y seguridad del documento anterior.

## Verificación local de esta revisión

- Compilación de todas las fuentes Java con `javac --release 21 -parameters` y dependencias disponibles del JAR anterior: correcta.
- Diez scripts Node.js (lógica y comprobaciones estáticas): correctos. Generación del frontend para Netlify con URL ficticia: correcta.
- Cuerpo de `AgendaProposalSmokeTest` ejecutado con repositorios y JDBC simulados: límites exactos de 15 minutos, sugerencia, cambio de día y regresión de postulaciones correctos.
- Pendientes: Maven completo, ejecución de la migración en PostgreSQL/Supabase y pruebas reales de concurrencia, reservas RPC y restricciones anteriores. No se ha realizado ninguna modificación a la base remota.

### Corrección de horas locales (v1.0.10)

Las fechas y horas de publicaciones y trabajos externos se mapean con `LocalDateJdbcType` y `LocalTimeJdbcType` de Hibernate 6.6 para evitar el desplazamiento al convertir horas locales de Lima a UTC. Los campos de auditoría conservan su configuración UTC. No requiere una migración adicional si los SQL 01–03 ya fueron aplicados. No se modifican los registros existentes. La prueba `LocalAgendaTimeTest` verifica los mapeos y el enlace/extracción JDBC simulados bajo America/Lima y UTC; la comprobación con PostgreSQL real sigue pendiente.
