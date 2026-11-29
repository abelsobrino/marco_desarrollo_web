package pe.edu.utp.chambacerca;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.*;
import org.springframework.security.core.*;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

record LoginInput(@NotBlank @Email String email,@NotBlank String password){}
record AdminChallengeInput(@NotNull UUID challenge_id){}
record UnlockInput(@NotBlank @Email String email,@NotBlank @Pattern(regexp="[0-9]{6}") String codigo){}
record AccountState(UUID id,String email,String rol,boolean activo,boolean bloqueado,int intentos){}

@Configuration
class AuthManagementConfiguration {
 @Bean UserDetailsService userDetailsService(JdbcTemplate jdbc){
  return email -> {
   var rows=jdbc.query("""
    select u.id, lower(u.email), r.rol, r.activo, r.bloqueado_login, r.intentos_fallidos
    from auth.users u join public.app_user_roles r on r.usuario_id=u.id
    where lower(u.email)=lower(?)
    """,(rs,i)->new AccountState((UUID)rs.getObject(1),rs.getString(2),rs.getString(3),rs.getBoolean(4),rs.getBoolean(5),rs.getInt(6)),email);
   if(rows.isEmpty())throw new UsernameNotFoundException("Credenciales incorrectas");
   var row=rows.get(0);
   return User.withUsername(row.email()).password("[HASH ADMINISTRADO POR SUPABASE]")
    .authorities("ADMIN".equals(row.rol()) ? new String[]{"ROLE_ADMIN"}
      : new String[]{"ROLE_CLIENTE","ROLE_TRABAJADOR"})
    .accountLocked(!row.activo()||row.bloqueado()).build();
  };
 }
 @Bean AuthenticationManager authenticationManager(SupabasePasswordProvider provider){return new ProviderManager(provider);}
}

// Spring AuthenticationManager usa este proveedor; Supabase Auth comprueba BCrypt.
@org.springframework.stereotype.Component
class SupabasePasswordProvider implements AuthenticationProvider {
 private final JdbcTemplate jdbc;
 private final UserDetailsService users;
 private final ObjectMapper mapper;
 private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
 private final String url,key;
 SupabasePasswordProvider(JdbcTemplate jdbc,UserDetailsService users,ObjectMapper mapper,
  @Value("${app.supabase-url}") String url,
  @Value("${SUPABASE_PUBLISHABLE_KEY:}") String key){
  this.jdbc=jdbc;this.users=users;this.mapper=mapper;this.url=url.replaceAll("/+$","");this.key=key;
 }
 @Override public boolean supports(Class<?> cls){return UsernamePasswordAuthenticationToken.class.isAssignableFrom(cls);}
 @Override public Authentication authenticate(Authentication input) throws AuthenticationException {
  String email=String.valueOf(input.getPrincipal()).trim().toLowerCase(Locale.ROOT);
  String password=String.valueOf(input.getCredentials());
  if(key.isBlank())throw new AuthenticationServiceException("Falta configuración del servidor");
  var state=jdbc.query(""" 
    select r.usuario_id,r.rol,r.activo,r.bloqueado_login,r.intentos_fallidos
    from auth.users u join public.app_user_roles r on r.usuario_id=u.id where lower(u.email)=?
    """,(rs,i)->new AccountState((UUID)rs.getObject(1),email,rs.getString(2),rs.getBoolean(3),rs.getBoolean(4),rs.getInt(5)),email);
  if(!state.isEmpty() && (!state.get(0).activo()||state.get(0).bloqueado()))
   throw new BadCredentialsException("Usuario o contraseña incorrectos");
  try {
   var payload=mapper.writeValueAsString(Map.of("email",email,"password",password));
   var request=HttpRequest.newBuilder(URI.create(url+"/auth/v1/token?grant_type=password"))
    .timeout(Duration.ofSeconds(10)).header("apikey",key).header("Content-Type","application/json")
    .POST(HttpRequest.BodyPublishers.ofString(payload)).build();
   var result=http.send(request,HttpResponse.BodyHandlers.ofString());
   if(result.statusCode()!=200){
    if(!state.isEmpty())jdbc.update("""
      update public.app_user_roles set intentos_fallidos=least(3,intentos_fallidos+1),
      bloqueado_login=(intentos_fallidos+1>=3) where usuario_id=?
      """,state.get(0).id());
    if(result.statusCode()==429)throw new AuthenticationServiceException("Demasiados intentos de acceso");
    throw new BadCredentialsException("Usuario o contraseña incorrectos");
   }
   JsonNode resultBody=mapper.readTree(result.body());
   String confirmedId=resultBody.path("user").path("id").asText("");
   if(state.isEmpty() || !state.get(0).id().toString().equals(confirmedId))
    throw new BadCredentialsException("Usuario o contraseña incorrectos");
   UserDetails details=users.loadUserByUsername(email);
   if(!details.isAccountNonLocked())throw new BadCredentialsException("Usuario o contraseña incorrectos");
   jdbc.update("update public.app_user_roles set intentos_fallidos=0 where usuario_id=?",state.get(0).id());
   var auth=UsernamePasswordAuthenticationToken.authenticated(details,null,details.getAuthorities());
   auth.setDetails(resultBody);
   return auth;
  }catch(BadCredentialsException|AuthenticationServiceException e){throw e;}
   catch(InterruptedException e){Thread.currentThread().interrupt();throw new AuthenticationServiceException("Servicio de acceso temporalmente no disponible",e);}
   catch(Exception e){throw new AuthenticationServiceException("Servicio de acceso temporalmente no disponible",e);}
 }
 JsonNode verifyRecoveryCode(String email,String otp){
  if(key.isBlank())throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Configuración incompleta");
  try {
   var request=HttpRequest.newBuilder(URI.create(url+"/auth/v1/verify"))
    .timeout(Duration.ofSeconds(9)).header("apikey",key).header("Content-Type","application/json")
    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(
     Map.of("email",email,"token",otp,"type","recovery")))).build();
   var response=http.send(request,HttpResponse.BodyHandlers.ofString());
   if(response.statusCode()!=200)throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Código inválido o caducado");
   return mapper.readTree(response.body());
  }catch(ResponseStatusException ex){throw ex;}
   catch(Exception ex){throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"No se pudo confirmar el código");}
 }

}

@RestController
class AuthController {
 private final AuthenticationManager authenticationManager;
 private final SupabasePasswordProvider provider;
 private final JdbcTemplate jdbc;
 private final AdminOtpService adminOtp;
 AuthController(AuthenticationManager manager,SupabasePasswordProvider provider,JdbcTemplate jdbc,AdminOtpService adminOtp){
  this.authenticationManager=manager;this.provider=provider;this.jdbc=jdbc;this.adminOtp=adminOtp;
 }
 @PostMapping("/api/auth/login")
 Map<String,Object> login(@Valid @RequestBody LoginInput body){
  try {
   var result=authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(body.email(),body.password()));
   JsonNode tokens=(JsonNode)result.getDetails();
   if (result.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()))) {
    UUID id=UUID.fromString(tokens.path("user").path("id").asText());
    UUID challenge=adminOtp.begin(id,body.email().trim().toLowerCase(Locale.ROOT));
    return Map.of("requires_admin_otp",true,"challenge_id",challenge.toString(),"expires_in",300,"resend_in",120);
   }
   return Map.of("access_token",tokens.path("access_token").asText(),
    "refresh_token",tokens.path("refresh_token").asText(),"token_type","bearer");
  }catch(AuthenticationServiceException ex){throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Acceso temporalmente no disponible");}
   catch(AuthenticationException ex){throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Usuario o contraseña incorrectos");}
 }
 @PostMapping("/api/auth/admin/verify")
 Map<String,Object> verifyAdmin(@Valid @RequestBody AdminOtpInput body){
  return adminOtp.verify(body.challenge_id(),body.codigo());
 }
 @PostMapping("/api/auth/admin/resend")
 Map<String,Object> resendAdmin(@Valid @RequestBody AdminChallengeInput body){
  UUID challenge=adminOtp.resend(body.challenge_id());
  return Map.of("challenge_id",challenge,"expires_in",300,"resend_in",120);
 }
 @PostMapping("/api/auth/admin/renew")
 Map<String,Object> renewAdmin(JwtAuthenticationToken token){
  UUID uid=UUID.fromString(token.getName());
  String email=jdbc.queryForObject("SELECT lower(email) FROM auth.users WHERE id=?",String.class,uid);
  UUID challenge=adminOtp.begin(uid,email);
  return Map.of("challenge_id",challenge,"expires_in",300,"resend_in",120);
 }
 @GetMapping("/api/auth/admin/status")
 Map<String,Object> adminStatus(JwtAuthenticationToken token){
  UUID sid=UUID.fromString(token.getToken().getClaimAsString("session_id"));
  Long remaining=jdbc.queryForObject("SELECT greatest(0, floor(extract(epoch from (verificado_en+interval '10 minutes'-clock_timestamp()))))::bigint FROM public.admin_verified_sessions WHERE session_id=? AND usuario_id=?",Long.class,sid,UUID.fromString(token.getName()));
  return Map.of("remaining_seconds",remaining==null?0:remaining);
 }
 @PostMapping("/api/auth/desbloquear")
 Map<String,Object> unlock(@Valid @RequestBody UnlockInput body){
  String email=body.email().trim().toLowerCase(Locale.ROOT);
  JsonNode verified=provider.verifyRecoveryCode(email,body.codigo());
  if(!email.equals(verified.path("user").path("email").asText("").toLowerCase(Locale.ROOT)))
   throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Código inválido o caducado");
  var id=verified.path("user").path("id").asText("");
  int changed=jdbc.update("""
   update public.app_user_roles set bloqueado_login=false,intentos_fallidos=0
   where usuario_id=?::uuid and activo=true
   """,id);
  if(changed==0)throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Cuenta desactivada; contacta al administrador");
  return Map.of("ok",true,"access_token",verified.path("access_token").asText(),
   "refresh_token",verified.path("refresh_token").asText());
 }
 @GetMapping("/api/cuenta/rol")
 Map<String,Object> role(JwtAuthenticationToken user){
  // El campo rol mantiene la preferencia inicial de registro para la interfaz;
  // las capacidades reales se asignan únicamente en Spring Security.
  UUID id=UUID.fromString(user.getName());
  String role=jdbc.queryForObject("select rol from public.app_user_roles where usuario_id=?",
   String.class,id);
  if(role==null)throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Cuenta inválida");
  return Map.of("rol",role,"modos", "ADMIN".equals(role) ? List.of() : List.of("contratar","trabajar"));
 }
}
