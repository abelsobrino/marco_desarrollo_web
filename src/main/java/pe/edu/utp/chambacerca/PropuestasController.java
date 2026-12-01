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

record PropuestaInput(@NotBlank @Size(min=5,max=1000) String mensaje,
 @NotNull @DecimalMin("0.01") @DecimalMax("99999999.99") @Digits(integer=8,fraction=2) BigDecimal precio){}
@RestController @RequestMapping("/api/trabajador/propuestas")
class PropuestasController {
 private final JdbcTemplate jdbc;
 PropuestasController(JdbcTemplate jdbc){this.jdbc=jdbc;}
 @PostMapping("/{publicacionId}") @Transactional @ResponseStatus(HttpStatus.CREATED)
 Map<String,Object> apply(@PathVariable UUID publicacionId,JwtAuthenticationToken token,@Valid @RequestBody PropuestaInput body){
  UUID worker=UUID.fromString(token.getToken().getSubject());
  DatabaseActor.set(jdbc,token);
  String message=ApplicationRules.message(body.mensaje());
  var jobs=jdbc.queryForList("select cliente_id,oficio_id,titulo from public.publicaciones where id=? and estado='abierta' and "+JobDeadline.OPEN_SQL+" for update",publicacionId);
  if(jobs.isEmpty())throw new ResponseStatusException(HttpStatus.CONFLICT,"La solicitud venció o no está disponible");
  var job=jobs.get(0);
  if(worker.equals(job.get("cliente_id")))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"No puedes postularte a tu propio trabajo");
  ApplicationRules.requireEligible(jdbc,worker,((Number)job.get("oficio_id")).intValue());
  if(Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public.postulaciones where publicacion_id=? and trabajador_id=?)",Boolean.class,publicacionId,worker)))
   throw new ResponseStatusException(HttpStatus.CONFLICT,"Ya enviaste una propuesta a esta publicación");
  UUID id=jdbc.queryForObject("insert into public.postulaciones(publicacion_id,trabajador_id,mensaje,precio_propuesto) values(?,?,?,?) returning id",UUID.class,publicacionId,worker,message,body.precio());
  String nombre=jdbc.queryForObject("select nombre from public.perfiles where id=?",String.class,worker);
  WorkflowController.notify(jdbc,(UUID)job.get("cliente_id"),"Nueva postulación",nombre+" · "+job.get("titulo"),"publicacion",publicacionId);
  return Map.of("id",id,"ok",true,"postulado",true);
 }
}
