package pe.edu.utp.chambacerca;

import jakarta.validation.Valid;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController @RequestMapping("/api/cliente/publicaciones")
class ClienteController {
 private final JdbcTemplate jdbc;
 private final OperationPermits permits;
 ClienteController(JdbcTemplate jdbc,OperationPermits permits){this.jdbc=jdbc;this.permits=permits;}
 @PutMapping("/{id}") @Transactional
 Map<String,Object> edit(@PathVariable UUID id,JwtAuthenticationToken token,@RequestHeader(value="X-Operation-Permit",required=false) String permit,@Valid @RequestBody PublicacionRequest data){
  permits.consume(token,"editar",permit);
  UUID owner=UUID.fromString(token.getName());
  JobDeadline.requireFuture(data.fecha(),data.hora_requerida());
  CatalogRules.validate(jdbc,data.oficio_id(),data.distrito_id());
  if(jdbc.queryForList("select id from public.publicaciones where id=? and cliente_id=? and estado='abierta' for update",id,owner).isEmpty())throw new ResponseStatusException(HttpStatus.CONFLICT,"Solo puedes editar tus publicaciones abiertas");
  int edited=jdbc.update("""
   update public.publicaciones set titulo=?,descripcion=?,oficio_id=?,distrito_id=?,fecha=?,hora_requerida=?,
    pago=?,modalidad_pago=?,precio_negociable=?
   where id=? and cliente_id=? and estado='abierta' and cc_archivada_en is null and not exists(select 1 from public.reservas_agenda r where r.publicacion_id=publicaciones.id and r.estado='pendiente') and not exists(select 1 from cc_private.horarios_publicacion h where h.publicacion_id=publicaciones.id and h.estado='pendiente')
   """,data.titulo().trim(),data.descripcion().trim(),data.oficio_id(),data.distrito_id(),
   data.fecha(),data.hora_requerida(),data.pago(),data.modalidad_pago(),data.precio_negociable(),id,owner);
  if(edited==0)throw new ResponseStatusException(HttpStatus.CONFLICT,"Solo puedes editar publicaciones abiertas sin una propuesta de horario pendiente");
  return Map.of("ok",true);
 }
}
