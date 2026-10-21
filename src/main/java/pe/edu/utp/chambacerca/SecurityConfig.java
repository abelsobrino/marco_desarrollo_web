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
 @Bean @Order(1)
 SecurityFilterChain publicFilterChain(HttpSecurity http) throws Exception {
  return http.securityMatcher("/api/health", "/api/registro-dni", "/actuator/health", "/", "/index.html", "/css/**", "/js/**", "/vistas/**", "/img/**", "/favicon.ico", "/api/catalogos/**", "/api/publicaciones/abiertas", "/api/resenas/*", "/api/perfiles/*/publico")
   .csrf(c->c.disable())
   .cors(Customizer.withDefaults())
   .authorizeHttpRequests(r->r.anyRequest().permitAll())
   .build();
 }
 @Bean @Order(2)
 SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
  return http.csrf(c->c.disable())
   .cors(Customizer.withDefaults())
   .sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
   .authorizeHttpRequests(r->r.requestMatchers(HttpMethod.OPTIONS,"/**").permitAll()
    .requestMatchers("/api/health","/api/registro-dni","/actuator/health","/","/index.html","/css/**","/js/**","/vistas/**","/img/**","/favicon.ico").permitAll()
    .requestMatchers(HttpMethod.GET,"/api/catalogos/**","/api/publicaciones/abiertas","/api/perfiles/*/publico","/api/resenas/*").permitAll()
    .anyRequest().authenticated())
   .oauth2ResourceServer(o->o.jwt(Customizer.withDefaults()))
   .build();
 }
 @Bean JwtDecoder jwtDecoder(@Value("${app.supabase-url}") String base,@Value("${app.jwt-secret}") String secret) {
  String issuer=base.replaceAll("/+$","")+"/auth/v1";
  NimbusJwtDecoder asymmetric=NimbusJwtDecoder.withJwkSetUri(issuer+"/.well-known/jwks.json").build();
  OAuth2TokenValidator<Jwt> audience = jwt -> jwt.getAudience().contains("authenticated") ? OAuth2TokenValidatorResult.success() : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token","Audiencia no permitida",null));
  OAuth2TokenValidator<Jwt> validator=new org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(issuer),audience);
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
   Instant issued=parsed.getIssueTime()==null?Instant.now():parsed.getIssueTime().toInstant();
   return new Jwt(token,issued,parsed.getExpirationTime().toInstant(),
    Map.of("alg",SignedJWT.parse(token).getHeader().getAlgorithm().getName()),
    Map.of("sub",id,"iss",issuer,"aud",parsed.getAudience(),"role","authenticated"));
  } catch(JwtException ex) { throw ex; }
    catch(Exception ex) { throw new JwtException("No se pudo verificar la sesión con Supabase",ex); }
  }
 @Bean CorsConfigurationSource corsConfigurationSource(@Value("${app.allowed-origins}") String origins){
  CorsConfiguration c=new CorsConfiguration();
  c.setAllowedOrigins(Arrays.stream(origins.split(",")).map(String::trim).toList());
  c.setAllowedMethods(java.util.List.of("GET","POST","PUT","PATCH","DELETE","OPTIONS"));
  c.setAllowedHeaders(java.util.List.of("Authorization","Content-Type"));
  c.setMaxAge(3600L);
  UrlBasedCorsConfigurationSource source=new UrlBasedCorsConfigurationSource();source.registerCorsConfiguration("/**",c);return source;
 }
}
