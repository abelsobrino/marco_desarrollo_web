package pe.edu.utp.chambacerca;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

record PrecioPropuestaInput(@NotNull @DecimalMin("0.01") @DecimalMax("99999999.99") BigDecimal precio){}
@RestController @RequestMapping("/api/trabajador/propuestas")
class PropuestasController {
 private final JdbcTemplate jdbc;
 PropuestasController(JdbcTemplate jdbc){this.jdbc=jdbc;}
 @PostMapping("/{publicacionId}/precio") @Transactional
 Map<String,Object> price(@PathVariable UUID publicacionId,JwtAuthenticationToken token,
 @Valid @RequestBody PrecioPropuestaInput body){
  UUID worker=UUID.fromString(token.getName());
  int updated=jdbc.update("""
    update public.postulaciones set precio_propuesto=?
    where publicacion_id=? and trabajador_id=?
    """,body.precio(),publicacionId,worker);
  if(updated==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Primero envía una propuesta para esta solicitud");
  return Map.of("ok",true);
 }
}
