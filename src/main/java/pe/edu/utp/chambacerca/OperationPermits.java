package pe.edu.utp.chambacerca;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Service
class OperationPermits {
 private final JdbcTemplate jdbc;
 OperationPermits(JdbcTemplate jdbc){this.jdbc=jdbc;}
 static UUID session(JwtAuthenticationToken t){
  try{return UUID.fromString(t.getToken().getClaimAsString("session_id"));}
  catch(Exception ex){throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Sesión inválida");}
 }
 @Transactional
 Map<String,Object> issue(JwtAuthenticationToken token,String scope){
  if(!Set.of("publicar","ayudante","editar").contains(scope))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Operación desconocida");
  UUID uid=UUID.fromString(token.getName()),sid=session(token),id=UUID.randomUUID();
  jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?::text, 1))",(rs,n)->true,sid.toString());
  jdbc.update("DELETE FROM public.cc_operation_permits WHERE session_id=? AND (scope=? OR expires_at<=clock_timestamp())",sid,scope);
  jdbc.update("INSERT INTO public.cc_operation_permits(id,usuario_id,session_id,scope,expires_at) VALUES(?,?,?,?,clock_timestamp()+interval '5 minutes')",id,uid,sid,scope);
  return Map.of("permit",id,"expires_in",300);
 }
 void consume(JwtAuthenticationToken token,String scope,String permit){
  UUID id;
  try{id=UUID.fromString(permit);}catch(Exception ex){throw denied();}
  int n=jdbc.update("DELETE FROM public.cc_operation_permits WHERE id=? AND usuario_id=? AND session_id=? AND scope=? AND expires_at>clock_timestamp()",id,UUID.fromString(token.getName()),session(token),scope);
  if(n!=1)throw denied();
 }
 private ResponseStatusException denied(){return new ResponseStatusException(HttpStatus.FORBIDDEN,"Permiso de operación vencido, usado o inválido. Renueva el permiso.");}
}
@RestController
class OperationPermitController {
 private final OperationPermits permits;
 private final JdbcTemplate jdbc;
 OperationPermitController(OperationPermits permits,JdbcTemplate jdbc){this.permits=permits;this.jdbc=jdbc;}
 @PostMapping("/api/sesion/actividad") Map<String,Object> activity(JwtAuthenticationToken token){
  int n=jdbc.update("UPDATE public.cc_session_activity SET last_activity=clock_timestamp() WHERE session_id=? AND usuario_id=? AND last_activity+interval '30 minutes'>clock_timestamp()",OperationPermits.session(token),UUID.fromString(token.getName()));
  if(n!=1)throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Sesión vencida por inactividad");
  return Map.of("ok",true);
 }
 @GetMapping("/api/sesion/restaurar") Map<String,Object> restore(JwtAuthenticationToken token){
  UUID uid=UUID.fromString(token.getName());
  Boolean allowed=jdbc.queryForObject("""
   SELECT EXISTS(SELECT 1 FROM auth.sessions s JOIN public.app_user_roles r ON r.usuario_id=s.user_id
    WHERE s.id=? AND s.user_id=? AND (r.rol='ADMIN' OR s.created_at+interval '30 minutes'>clock_timestamp()))
   """,Boolean.class,OperationPermits.session(token),uid);
  if(!Boolean.TRUE.equals(allowed))throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Han transcurrido 30 minutos. Inicia sesión nuevamente.");
  return Map.of("ok",true);
 }
 @PostMapping("/api/permisos/{scope}") Map<String,Object> issue(JwtAuthenticationToken token,@PathVariable String scope){return permits.issue(token,scope);}
}
