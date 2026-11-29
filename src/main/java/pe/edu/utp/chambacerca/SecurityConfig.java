package pe.edu.utp.chambacerca;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jwt.SignedJWT;
import java.util.Arrays;
import java.util.UUID;
import java.util.Map;
import java.time.Instant;
import java.time.Duration;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.core.annotation.Order;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;

@Configuration @EnableWebSecurity
public class SecurityConfig {
 // Supabase Auth es el proveedor de contraseñas; BCrypt es su algoritmo de hash.
 // El PasswordEncoder queda disponible para credenciales locales futuras, sin duplicar hashes.
 @Bean PasswordEncoder passwordEncoder(){return new BCryptPasswordEncoder(12);}
 @Bean @Order(1)
 SecurityFilterChain publicFilterChain(HttpSecurity http) throws Exception {
  return http.securityMatcher("/api/auth/login","/api/auth/admin/verify","/api/auth/admin/resend","/api/auth/desbloquear","/api/health", "/api/registro-dni", "/actuator/health", "/", "/index.html", "/css/**", "/js/**", "/vistas/**", "/img/**", "/vendor/**", "/favicon.ico", "/api/catalogos/**", "/catalogo", "/api/publicaciones/abiertas", "/api/resenas/*", "/api/perfiles/*/publico")
   .csrf(c->c.disable()).cors(Customizer.withDefaults())
   .authorizeHttpRequests(r->r.anyRequest().permitAll()).build();
 }
 @Bean @Order(2)
 SecurityFilterChain filterChain(HttpSecurity http, JwtAuthenticationConverter rolesConverter) throws Exception {
  return http.csrf(c->c.disable()).cors(Customizer.withDefaults())
   .sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
   .authorizeHttpRequests(r->r
    .requestMatchers(HttpMethod.OPTIONS,"/**").permitAll()
    .requestMatchers("/api/auth/admin/renew","/api/auth/admin/status").hasAnyRole("ADMIN","ADMIN_REAUTH")
    .requestMatchers("/api/permisos/**").hasAnyRole("CLIENTE","TRABAJADOR")
    .requestMatchers("/api/sesion/actividad").hasAnyRole("CLIENTE","TRABAJADOR","ADMIN","ADMIN_REAUTH")
    .requestMatchers("/admin/**","/api/admin/**").hasRole("ADMIN")
    .requestMatchers("/cliente/**","/contratador/**","/api/cliente/**").hasRole("CLIENTE")
    .requestMatchers("/trabajador/**","/api/trabajador/**").hasRole("TRABAJADOR")
    .requestMatchers(HttpMethod.POST,"/api/publicaciones").hasRole("CLIENTE")
    .requestMatchers("/api/agenda/externos/**").hasRole("TRABAJADOR")
    .requestMatchers("/api/agenda/externos").hasRole("TRABAJADOR")
    .requestMatchers(HttpMethod.PUT,"/api/perfiles/me").hasAnyRole("CLIENTE","TRABAJADOR")
    .requestMatchers("/api/cuenta/rol","/api/notificaciones/**","/api/notificaciones","/api/perfiles/me").hasAnyRole("CLIENTE","TRABAJADOR","ADMIN")
    .requestMatchers("/api/rpc/**","/api/agenda/**","/api/agenda","/api/chats/**","/api/directas/**","/api/directas").hasAnyRole("CLIENTE","TRABAJADOR")
    .anyRequest().denyAll())
   .oauth2ResourceServer(o->o.jwt(j->j.jwtAuthenticationConverter(rolesConverter)))
   .build();
 }
 @Bean JwtAuthenticationConverter rolesConverter(JdbcTemplate jdbc) {
  JwtAuthenticationConverter c=new JwtAuthenticationConverter();
  c.setJwtGrantedAuthoritiesConverter(jwt->{
   UUID userId;
   try { userId=UUID.fromString(jwt.getSubject()); }
   catch(Exception e){throw new BadCredentialsException("Sesión inválida");}
   var matches=jdbc.query("select rol,activo,bloqueado_login from public.app_user_roles where usuario_id=?",
    (rs,n)->new Object[]{rs.getString(1),rs.getBoolean(2),rs.getBoolean(3)},userId);
   if(matches.size()!=1 || !(Boolean)matches.get(0)[1] || (Boolean)matches.get(0)[2])
    throw new BadCredentialsException("Cuenta sin permiso o bloqueada");
   UUID activitySid;
   try { activitySid=UUID.fromString(jwt.getClaimAsString("session_id")); }
   catch(Exception ex){throw new BadCredentialsException("Sesión inválida");}
   // La actividad de fondo no extiende el acceso: solo /api/sesion/actividad lo hace.
   jdbc.update("""
    INSERT INTO public.cc_session_activity(session_id,usuario_id,last_activity)
    SELECT id,user_id,created_at FROM auth.sessions WHERE id=? AND user_id=? AND created_at>clock_timestamp()-interval '20 minutes'
    ON CONFLICT(session_id) DO NOTHING
    """,activitySid,userId);
   Boolean activeSession=jdbc.queryForObject("""
    SELECT EXISTS(SELECT 1 FROM public.cc_session_activity a JOIN auth.sessions s ON s.id=a.session_id
      WHERE a.session_id=? AND a.usuario_id=? AND s.user_id=? AND a.last_activity+interval '20 minutes'>clock_timestamp())
    """,Boolean.class,activitySid,userId,userId);
   if(!Boolean.TRUE.equals(activeSession))throw new BadCredentialsException("Sesión vencida por inactividad");
   String role=(String)matches.get(0)[0];
   if(!java.util.Set.of("ADMIN","CLIENTE","TRABAJADOR").contains(role))
    throw new BadCredentialsException("Rol no válido");
   if ("ADMIN".equals(role)) {
    String sessionId=jwt.getClaimAsString("session_id");
    UUID uuid;
    try { uuid=UUID.fromString(sessionId); }
    catch(Exception ex){throw new BadCredentialsException("Segundo factor requerido");}
    Boolean verified=jdbc.queryForObject("""
      SELECT EXISTS(SELECT 1 FROM public.admin_verified_sessions a
      JOIN auth.sessions s ON s.id=a.session_id
      WHERE a.session_id=? AND a.usuario_id=? AND s.user_id=?)
      """,Boolean.class,uuid,userId,userId);
    if(!Boolean.TRUE.equals(verified))throw new BadCredentialsException("Segundo factor requerido");
    Boolean fresh=jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM public.admin_verified_sessions WHERE session_id=? AND usuario_id=? AND verificado_en+interval '10 minutes'>clock_timestamp())",Boolean.class,uuid,userId);
    if(!Boolean.TRUE.equals(fresh))return java.util.List.of(new SimpleGrantedAuthority("ROLE_ADMIN_REAUTH"));
   }
   // Rol ADMIN estricto y exclusivo. Las cuentas de usuarios comunes obtienen
   // las dos capacidades; el modo visible se selecciona desde el frontend.
   if("ADMIN".equals(role)) return java.util.List.of(new SimpleGrantedAuthority("ROLE_ADMIN"));
   return java.util.List.of(new SimpleGrantedAuthority("ROLE_CLIENTE"),
                            new SimpleGrantedAuthority("ROLE_TRABAJADOR"));
  });
  return c;
 }
 @Bean JwtDecoder jwtDecoder(@Value("${app.supabase-url}") String base,@Value("${app.jwt-secret}") String secret) {
  String issuer=base.replaceAll("/+$","")+"/auth/v1";
  NimbusJwtDecoder asymmetric=NimbusJwtDecoder.withJwkSetUri(issuer+"/.well-known/jwks.json").build();
  OAuth2TokenValidator<Jwt> audience = jwt -> jwt.getAudience().contains("authenticated") ? OAuth2TokenValidatorResult.success() : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token","Audiencia no permitida",null));
  OAuth2TokenValidator<Jwt> lifetime = jwt -> jwt.getIssuedAt()!=null && jwt.getExpiresAt()!=null && jwt.getExpiresAt().isAfter(Instant.now()) && jwt.getIssuedAt().plus(Duration.ofMinutes(15)).isAfter(Instant.now()) ? OAuth2TokenValidatorResult.success() : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token","Token vencido",null));
  OAuth2TokenValidator<Jwt> validator=new org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(issuer),audience,lifetime);
  asymmetric.setJwtValidator(validator);
  NimbusJwtDecoder hmac=null;
  if(secret!=null && !secret.isBlank()){
   hmac=NimbusJwtDecoder.withSecretKey(new SecretKeySpec(secret.getBytes(java.nio.charset.StandardCharsets.UTF_8),"HmacSHA256")).macAlgorithm(MacAlgorithm.HS256).build();
   hmac.setJwtValidator(validator);
  }
  final NimbusJwtDecoder hs=hmac;
  final HttpClient authClient=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
  final ObjectMapper authJson=new ObjectMapper();
  return token -> {
   try {
    JWSAlgorithm algorithm=SignedJWT.parse(token).getHeader().getAlgorithm();
    if(JWSAlgorithm.HS256.equals(algorithm) && hs!=null) return hs.decode(token);
    if(!JWSAlgorithm.HS256.equals(algorithm)) {
     try { return asymmetric.decode(token); }
     catch(JwtException ex) { return verifyWithSupabase(token, issuer, authClient, authJson); }
    }
    return verifyWithSupabase(token, issuer, authClient, authJson);
   } catch(java.text.ParseException ex) { throw new JwtException("Token inválido",ex); }
  };
 }
 private Jwt verifyWithSupabase(String token, String issuer, HttpClient client, ObjectMapper mapper) {
  try {
   String key=System.getenv().getOrDefault("SUPABASE_PUBLISHABLE_KEY","");
   if(key.isBlank()) throw new JwtException("Falta SUPABASE_PUBLISHABLE_KEY en el servidor");
   HttpRequest request=HttpRequest.newBuilder(URI.create(issuer+"/user"))
    .timeout(Duration.ofSeconds(8)).header("Authorization","Bearer "+token)
    .header("apikey",key).GET().build();
   HttpResponse<String> response=client.send(request,HttpResponse.BodyHandlers.ofString());
   if(response.statusCode()!=200) throw new JwtException("Supabase Auth rechazó la sesión");
   JsonNode user=mapper.readTree(response.body());
   String id=user.path("id").asText();
   UUID.fromString(id);
   var parsed=SignedJWT.parse(token).getJWTClaimsSet();
   if(!issuer.equals(parsed.getIssuer()) || parsed.getExpirationTime()==null
    || !parsed.getExpirationTime().after(new java.util.Date())
    || parsed.getNotBeforeTime()!=null && parsed.getNotBeforeTime().after(new java.util.Date())
    || !parsed.getAudience().contains("authenticated") || !id.equals(parsed.getSubject()))
    throw new JwtException("Token inválido");
   Instant issued=parsed.getIssueTime()==null?Instant.EPOCH:parsed.getIssueTime().toInstant();
   if(!issued.plus(Duration.ofMinutes(15)).isAfter(Instant.now()))throw new JwtException("Token vencido");
   return new Jwt(token,issued,parsed.getExpirationTime().toInstant(),
    Map.of("alg",SignedJWT.parse(token).getHeader().getAlgorithm().getName()),
    Map.of("sub",id,"iss",issuer,"aud",parsed.getAudience(),"role","authenticated","session_id",parsed.getStringClaim("session_id") == null ? "" : parsed.getStringClaim("session_id")));
  } catch(JwtException ex) { throw ex; }
    catch(Exception ex) { throw new JwtException("No se pudo verificar la sesión con Supabase",ex); }
  }
 @Bean CorsConfigurationSource corsConfigurationSource(@Value("${app.allowed-origins}") String origins){
  CorsConfiguration c=new CorsConfiguration();
  c.setAllowedOrigins(Arrays.stream(origins.split(",")).map(String::trim).toList());
  c.setAllowedMethods(java.util.List.of("GET","POST","PUT","PATCH","DELETE","OPTIONS"));
  c.setAllowedHeaders(java.util.List.of("Authorization","Content-Type","X-Operation-Permit"));
  c.setMaxAge(3600L);
  UrlBasedCorsConfigurationSource source=new UrlBasedCorsConfigurationSource();source.registerCorsConfiguration("/**",c);return source;
 }
}
