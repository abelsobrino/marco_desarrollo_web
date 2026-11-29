# Verificación de la actualización de cierre

## Comprobaciones locales realizadas

- Compilación de todos los archivos Java con javac --release 21 y bibliotecas disponibles del proyecto: correcta.
- Sintaxis de los scripts JavaScript: correcta.
- Pruebas de categorías, cambio de modo, buzón y lógica de vencimiento/orden: correctas (datos simulados o análisis estático).
- Chromium: recuperación y login con igual ancho de 480 px, recuperación adaptable a 390 px, navegación privada oculta; catálogo administrativo y selección dependiente; tarjetas y modal de detalles con cierre y recuperación de foco. API simulada en las pruebas de catálogo.
- No se ejecutó Maven completo ni se conectó a Supabase real desde el entorno de edición. El SQL se preparó a partir de la estructura CSV aportada; políticas, RPC existentes y disparadores deben comprobarse en la base real. La política de sesión se comprobó en código, no con tokens reales de Supabase.

## Pasos de prueba real

1. Respaldar Supabase. Ejecutar `sql/2026-11-28-horarios.sql` íntegro. Debe devolver dos filas con `hora_requerida` y tipo `time without time zone`. No repetir el SQL de categorías.
2. Detener Spring anterior y ejecutar el proyecto nuevo, usando credenciales locales del mismo usuario de Windows.
3. Recuperar la contraseña de una cuenta de prueba con su código; comprobar que no aparece navegación privada y que vuelve al login. Acceder con la nueva contraseña.
4. Cerrar pestaña, volver a abrir y comprobar que no se restaura la sesión; probar recarga (restaura sesión normal hasta 30 minutos; después requiere iniciar sesión). Probar salida manual y OTP ADMIN.
5. Publicar solicitudes próximas en dos distritos, con horas distintas en el mismo distrito; buscar con perfil trabajador y comprobar orden global. Probar hora pasada (debe rechazarse). Esperar el vencimiento de una solicitud de prueba o probar desde otra cuenta tras vencimiento; no debe aceptar propuesta. Probar solicitud sin hora, que vence al finalizar el día.
6. Revisar historial, chat, agenda, especialidades múltiples, catálogo administrativo, recuperación y exportaciones PDF/XLSX. Verificar que ADMIN no sale en la lista de usuarios.

No se afirma que toda la integración esté verificada hasta completar estos pasos.
