package pe.edu.utp.chambacerca;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api")
class ChambaController {
 private final ChambaService service;private final Identity identity;
 private final OperationPermits permits;
 ChambaController(ChambaService s,Identity i,OperationPermits permits){service=s;identity=i;this.permits=permits;}
 @PutMapping("/perfiles/me") Map<String,Object> updateProfile(JwtAuthenticationToken token,@Valid @RequestBody PerfilRequest data){if(data.ofrece_servicios() && token.getAuthorities().stream().noneMatch(a->a.getAuthority().equals("ROLE_TRABAJADOR")))
  throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN,"Solo cuentas de usuario pueden ofrecer servicios");
  return service.updateProfile(identity.current(token),data);}
 @PostMapping("/publicaciones") @org.springframework.transaction.annotation.Transactional @ResponseStatus(HttpStatus.CREATED) Map<String,Object> publish(JwtAuthenticationToken token,@RequestHeader(value="X-Operation-Permit",required=false) String permit,@Valid @RequestBody PublicacionRequest data){permits.consume(token,"publicar",permit);return service.publish(identity.current(token),data);}
 @GetMapping("/publicaciones/abiertas") List<Map<String,Object>> jobs(){return service.openJobs();}
 @GetMapping("/agenda") Map<String,Object> agenda(JwtAuthenticationToken token,@RequestParam LocalDate desde,@RequestParam LocalDate hasta){return service.agenda(identity.current(token),desde,hasta);}
 @PostMapping("/agenda/externos") @ResponseStatus(HttpStatus.CREATED) Map<String,Object> external(JwtAuthenticationToken token,@Valid @RequestBody ExternoRequest data){return service.createExternal(identity.current(token),data);}
 @PutMapping("/agenda/externos/{id}") Map<String,Object> edit(JwtAuthenticationToken token,@PathVariable UUID id,@Valid @RequestBody ExternoRequest data){return service.editExternal(identity.current(token),id,data);}
 @PatchMapping("/agenda/externos/{id}/estado") Map<String,Object> state(JwtAuthenticationToken token,@PathVariable UUID id,@Valid @RequestBody EstadoExternoRequest data){return service.stateExternal(identity.current(token),id,data);}
 @DeleteMapping("/agenda/externos/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) void delete(JwtAuthenticationToken token,@PathVariable UUID id){service.deleteExternal(identity.current(token),id);}
}
