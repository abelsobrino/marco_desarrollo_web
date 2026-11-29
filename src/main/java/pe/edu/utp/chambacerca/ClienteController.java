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
  int edited=jdbc.update("""
   update public.publicaciones set titulo=?,descripcion=?,oficio_id=?,distrito_id=?,fecha=?,hora_requerida=?,
    pago=?,modalidad_pago=?,precio_negociable=?
   where id=? and cliente_id=? and estado='abierta'
   """,data.titulo().trim(),data.descripcion().trim(),data.oficio_id(),data.distrito_id(),
   data.fecha(),data.hora_requerida(),data.pago(),data.modalidad_pago(),data.precio_negociable(),id,owner);
  if(edited==0)throw new ResponseStatusException(HttpStatus.CONFLICT,"Solo puedes editar tus publicaciones abiertas");
  return Map.of("ok",true);
 }
}
