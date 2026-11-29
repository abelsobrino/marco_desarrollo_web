package pe.edu.utp.chambacerca;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

final class ApplicationRules {
 static final String MATCH = "(m.id=o.id or (m.categoria_id=o.categoria_id and (m.es_general or o.es_general or (m.especialidad is not null and m.especialidad=o.especialidad))))";
 static void requireEligible(JdbcTemplate jdbc, UUID worker, int trade) {
  if(!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public.perfiles where id=? and ofrece_servicios=true)",Boolean.class,worker)))
   throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Activa tu perfil de trabajador antes de postular");
  if(!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public.perfil_oficios s join public.oficios m on m.id=s.oficio_id join public.oficios o on o.id=? where s.perfil_id=? and m.activo and o.activo and "+MATCH+")",Boolean.class,trade,worker)))
   throw new ResponseStatusException(HttpStatus.FORBIDDEN,"No tienes una especialidad compatible con esta solicitud");
 }
 static String message(String value) {
  String text=value==null?"":value.trim();
  if(text.length()<5||text.length()>1000)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"El mensaje debe tener entre 5 y 1000 caracteres");
  return text;
 }
}
