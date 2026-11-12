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
 ClienteController(JdbcTemplate jdbc){this.jdbc=jdbc;}
 @PutMapping("/{id}") @Transactional
 Map<String,Object> edit(@PathVariable UUID id,JwtAuthenticationToken token,@Valid @RequestBody PublicacionRequest data){
  UUID owner=UUID.fromString(token.getName());
  if(data.fecha().isBefore(LocalDate.now(ZoneId.of("America/Lima"))))
   throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Fecha inválida");
  int edited=jdbc.update("""
   update public.publicaciones set titulo=?,descripcion=?,oficio_id=?,distrito_id=?,fecha=?,
    pago=?,modalidad_pago=?,precio_negociable=?
   where id=? and cliente_id=? and estado='abierta'
   """,data.titulo().trim(),data.descripcion().trim(),data.oficio_id(),data.distrito_id(),
   data.fecha(),data.pago(),data.modalidad_pago(),data.precio_negociable(),id,owner);
  if(edited==0)throw new ResponseStatusException(HttpStatus.CONFLICT,"Solo puedes editar tus publicaciones abiertas");
  return Map.of("ok",true);
 }
}
