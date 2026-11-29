# Ajustes de postulaciones, mensajes y agenda · v1.0.10

## Actualización

Para la base centralizada existente, ejecutar `sql/02-ajuste-postulaciones-v1.0.10.sql` si aún no se aplicó, y luego `sql/03-agenda-15-min-v1.0.10.sql`. No volver a ejecutar 01 si ya está aplicada. 02 no cambia datos, ni elimina funciones, ni deshabilita RLS: retira `rpc/postular` de la lista de rutas internas admitidas. La nueva API de propuestas escribe mensaje y precio en una sola transacción; no se necesita volver a editar `public.postular`.

## Prueba funcional

1. Con una cuenta trabajadora activa, selecciona Limpieza y hogar (general); con otra publica Limpieza de casas. Envía mensaje y precio. Debe aparecer Postulado y Propuesta enviada; el precio debe verse en Mi actividad, también después de F5.
2. Otra cuenta compatible debe seguir viendo la publicación disponible. Una cuenta sin especialidad compatible, un autor de su propia publicación o una oferta vencida deben ser rechazados. Repetir el POST debe devolver 409 mientras la oferta siga abierta. Una propuesta inválida no debe insertar un registro parcial.
3. Repite para ayudantes. El ofertante ve las propuestas en su publicación, no en el buzón. Si pulsa Enviar mensaje privado, se abre una conversación directa. Los chats anteriores con mensajes reales no se eliminan.
4. Cierra sesión mientras carga el perfil: las peticiones pendientes se cancelan y no se deben reintentar con el token anterior. Una petición sin JWT debe seguir devolviendo 401.
5. Agenda: para una reserva confirmada de 10:00 a 18:00, registra un compromiso de 18:30 a 21:00. Debe aceptarse si no existe otro cruce. 18:15–19:00 es válido si no hay otro conflicto. 18:00–19:00, 18:14–19:00 y 17:30–19:00 deben rechazarse. Una reserva cancelada no bloquea. Título y lugar son texto libre (título obligatorio, máximo 120; lugar máximo 250); no requieren categoría ni distrito del catálogo. El formulario registra intervalos de un mismo día.

## Diagnóstico si la agenda devuelve 409

La revisión del código y de las columnas exportadas no revela las definiciones de las restricciones y triggers ya instalados en la base real. El backend anterior ya aplicaba comparaciones de intervalos estrictas para el trabajador, así que no se puede atribuir el 409 de un horario libre a solapamiento sin más evidencia. Se amplió la comprobación a reservas del usuario como cliente y trabajador; se suministra el contexto de identidad JWT validada en la transacción, y se informa el SQLSTATE sin exponer datos privados. No se eliminan triggers ni restricciones desconocidas. El log de Spring indica el código SQLSTATE y, si Hibernate lo proporciona, el identificador de restricción. Si persiste el rechazo de un horario libre, ejecuta esta consulta de solo lectura y comparte el resultado (no contiene filas de usuarios ni credenciales):

```sql
SELECT c.conrelid::regclass::text AS tabla,
       'restriccion' AS tipo, c.conname AS nombre,
       pg_get_constraintdef(c.oid) AS definicion
FROM pg_constraint c
WHERE c.conrelid IN ('public.trabajos_externos'::regclass,
                     'public.reservas_agenda'::regclass)
UNION ALL
SELECT t.tgrelid::regclass::text, 'trigger', t.tgname,
       pg_get_triggerdef(t.oid) || E'\n' || pg_get_functiondef(t.tgfoid)
FROM pg_trigger t
WHERE NOT t.tgisinternal
  AND t.tgrelid IN ('public.trabajos_externos'::regclass,
                    'public.reservas_agenda'::regclass)
ORDER BY tabla, tipo, nombre;
```

No modificar las restricciones hasta conocer cuál falló. La migración 03 agrega triggers y una fila de bloqueo transaccional por usuario que serializa cambios de agenda; debe verificarse en la base real, incluidos triggers heredados. Las pruebas locales de Java/JS no sustituyen una prueba de integración con Supabase.

## Comprobaciones realizadas en el paquete

- Compilación de fuentes Java con `javac --release 21` y dependencias locales extraídas del JAR anterior.
- Diez comprobaciones Node.js y cinco pruebas de interfaz Chromium (datos simulados); build de Netlify con una URL de prueba.
- Prueba Java aislada `AgendaProposalSmokeTest`: 18:30–21:00 y 18:15–21:00 después de una reserva 10:00–18:00; rechazo de 18:00 y 18:14, límite anterior y cambio de día; propuesta con precio en una escritura y rechazo del duplicado. JDBC y repositorios simulados; no prueba las restricciones reales de PostgreSQL ni el commit/rollback.
- Pendiente: Maven completo, SQL real, integración con dos cuentas y restricciones de agenda de Supabase.
