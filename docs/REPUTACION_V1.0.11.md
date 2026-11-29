# Seguimiento, reseñas y reputación — v1.0.11

## Instalación

1. Conserva el ZIP de HorasCorregidas y respalda Supabase. No ejecutes los SQL anteriores si ya están instalados.
2. Ejecuta `mvnw.cmd -DskipTests compile` en el nuevo proyecto antes de modificar la BD.
3. Ejecuta todo `sql/04-reputacion-v1.0.11.sql` en SQL Editor. Deben salir `resenas`, `fotos`, `reputacion` en true. Usa el frontend y backend nuevos conjuntamente; los endpoints antiguos de calificación y confirmación directa quedan deshabilitados.
4. Configura credenciales localmente con `guardar-credenciales.ps1`, inicia con `iniciar.ps1` y comprueba `http://localhost:8080`.

## Reglas

- Publicaciones, ayudantes y reservas privadas aceptadas cuentan como contrataciones. Los compromisos externos son privados y no generan reseñas. En Mi actividad, la selección de un postulante lleva a Contratado; el rechazo de una propuesta es individual. Solo el contratante puede iniciar a partir de la fecha pactada y finalizar después de iniciar. Se actualiza el estado de la publicación y su reserva asociada si existe. No se cambia la regla de separación de agenda.
- Una contratación finalizada admite una reseña por participante. La reseña del contratante aparece en el perfil del trabajador; las reseñas del trabajador al cliente se ven en Mi actividad del cliente y su promedio en las ofertas de trabajo. No se expone la identidad privada de quien reseña en el perfil público. Las fotografías se admiten solo en la reseña del contratante hacia el trabajador, con consentimiento explícito. Se guardan recodificadas en el esquema privado de PostgreSQL, no en Storage; esto permite guardado atómico con la reseña. Vigilar el espacio de BD; para volumen alto conviene trasladar binarios a Storage privado. No se implementa moderación de fotos en esta entrega: publicar solo imágenes autorizadas sin datos personales.
- Las calificaciones directas antiguas se conservan físicamente pero no cuentan en la reputación; no se puede verificar su vínculo a una reserva específica con el esquema anterior. Las calificaciones antiguas de publicaciones finalizadas se consideran si ambas identidades coinciden. No se cambian los registros anteriores. Las confirmaciones del trabajo son declaraciones de las partes, no prueba independiente de presencia o pago.
- Cumplimiento = finalizados / (finalizados + cancelados con trabajador asignado), sin contar negociaciones ni trabajos en curso. No mide puntualidad y no distingue quién causó la cancelación. Las reservas duplicadas de publicaciones no se cuentan dos veces. Los umbrales se aplican conjuntamente, no basta llegar a un número de trabajos.

| Nivel | Finalizados | Reseñas | Promedio | Cumplimiento |
|---|---:|---:|---:|---:|
| Principiante | Sin requisitos | — | — | — |
| Experimentado | 5 | 3 | 4.0 | 80% |
| Profesional | 15 | 8 | 4.2 | 85% |
| Destacado | 30 | 15 | 4.5 | 90% |

## Pruebas reales requeridas

- Usar dos cuentas normales distintas y una tercera sin relación. Crear una oferta para hoy, postular, rechazar otra propuesta, seleccionar, comprobar progreso de ambas cuentas. No debe permitir calificar antes de finalizar. Iniciar y finalizar como contratante; intentar hacerlo como trabajador y tercero debe fallar. Comprobar una reseña en cada dirección, duplicado rechazado, fotos válidas e inválidas, visibilidad del perfil y persistencia con F5. Probar la misma secuencia con ayudante y reserva directa. No debe haber botón para calificar un chat libre. Comprobar calendario y separación 15 minutos, chat, inicio/cierre sesión, exportación y administración.
- Verificar que las RPC antiguas `calificar`, `calificar_servicio_directo` y `confirmar_servicio_directo` sean rechazadas. Verificar 401 sin token y 403/404 con un usuario ajeno; no deben aparecer claves internas en Network. Ejecutar con la configuración real de Supabase antes de publicar.
- Comprobaciones locales de sintaxis y scripts no equivalen a pruebas de integración. El entorno de preparación no pudo descargar Maven; falta compilar localmente y ejecutar migración y pruebas reales.
