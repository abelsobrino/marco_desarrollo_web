package pe.edu.utp.chambacerca;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jwt.SignedJWT;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

record AdminOtpInput(@NotNull UUID challenge_id, @NotBlank @Pattern(regexp="[0-9]{6}") String codigo) {}

/**
 * Dos factores de acceso para ADMIN, obligatorio también al llamar a la API directamente.
 * El primer factor lo valida AuthenticationManager/SupabasePasswordProvider.
 * El segundo es un OTP enviado y validado por Supabase Auth; jamás se envía un JWT
 * de administrador al navegador hasta completar AMBOS factores.
 */
@Service
class AdminOtpService {
 private static final Duration OTP_WINDOW = Duration.ofMinutes(5);
 private final JdbcTemplate jdbc;
 private final ObjectMapper json;
 private final String authUrl, publishableKey;
 private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

 AdminOtpService(JdbcTemplate jdbc, ObjectMapper json,
     @Value("${app.supabase-url}") String url,
     @Value("${SUPABASE_PUBLISHABLE_KEY:}") String key) {
  this.jdbc = jdbc;
  this.json = json;
  this.authUrl = url.replaceAll("/+$", "") + "/auth/v1";
  this.publishableKey = key;
 }

 @Transactional
 UUID begin(UUID userId, String email) {
  if (publishableKey == null || publishableKey.isBlank())
   throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Falta configuración de Supabase");
  // Serializar envíos por usuario, incluyendo nuevos intentos de login.
  jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?::text, 0))", (rs,n)->true, userId.toString());
  Boolean cooldown=jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM public.admin_login_challenges WHERE usuario_id=? AND creado_en>clock_timestamp()-interval '2 minutes')",Boolean.class,userId);
  if(Boolean.TRUE.equals(cooldown))throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Espera dos minutos desde el último envío del código");
  // Invalidar intentos previos de este usuario; sólo el último desafío se acepta.
  jdbc.update("DELETE FROM public.admin_login_challenges WHERE usuario_id=?", userId);
  UUID challengeId = UUID.randomUUID();
  jdbc.update("""
   INSERT INTO public.admin_login_challenges(id,usuario_id,vence_en)
   VALUES(?,?,now() + interval '5 minutes')
   """, challengeId, userId);
  try {
   // create_user=false: este endpoint NUNCA crea un usuario nuevo.
   HttpResponse<String> response = call("/otp", Map.of("email", email, "create_user", false));
   if (response.statusCode() < 200 || response.statusCode() >= 300) {
    // Supabase puede aplicar sus límites de reenvío de 60 segundos.
    throw new ResponseStatusException(
     response.statusCode() == 429 ? HttpStatus.TOO_MANY_REQUESTS : HttpStatus.BAD_GATEWAY,
     "No se pudo enviar el código. Revisa SMTP y la plantilla Magic Link de Supabase.");
   }
   return challengeId;
  } catch (ResponseStatusException ex) {
   jdbc.update("DELETE FROM public.admin_login_challenges WHERE id=?", challengeId);
   throw ex;
  } catch (Exception ex) {
   if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
   jdbc.update("DELETE FROM public.admin_login_challenges WHERE id=?", challengeId);
   throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "No se pudo solicitar el código");
  }
 }

 @Transactional
 UUID resend(UUID id) {
  var rows=jdbc.query("""
   SELECT c.usuario_id,lower(u.email) FROM public.admin_login_challenges c
   JOIN auth.users u ON u.id=c.usuario_id JOIN public.app_user_roles r ON r.usuario_id=c.usuario_id
   WHERE c.id=? AND NOT c.consumido AND c.creado_en>now()-interval '30 minutes'
    AND r.rol='ADMIN' AND r.activo AND NOT r.bloqueado_login
   """,(rs,n)->Map.entry((UUID)rs.getObject(1),rs.getString(2)),id);
  if(rows.size()!=1)throw invalidCode();
  return begin(rows.get(0).getKey(),rows.get(0).getValue());
 }

 @Transactional(noRollbackFor = ResponseStatusException.class)
 Map<String, Object> verify(UUID challengeId, String code) {
  var rows = jdbc.query("""
   SELECT c.usuario_id, lower(u.email), c.vence_en, c.intentos, c.consumido,
          r.activo, r.bloqueado_login, r.rol
   FROM public.admin_login_challenges c
   JOIN auth.users u ON u.id=c.usuario_id
   JOIN public.app_user_roles r ON r.usuario_id=c.usuario_id
   WHERE c.id=? FOR UPDATE OF c
   """, (rs, n) -> new Challenge(
     (UUID) rs.getObject(1),rs.getString(2),rs.getObject(3, OffsetDateTime.class),
     rs.getInt(4),rs.getBoolean(5),rs.getBoolean(6),rs.getBoolean(7),rs.getString(8)), challengeId);
  if (rows.size() != 1) throw invalidCode();
  Challenge c = rows.get(0);
  if (c.consumed() || c.attempts() >= 3 || !c.deadline().isAfter(OffsetDateTime.now()) ||
      !c.active() || c.locked() || !"ADMIN".equals(c.role())) throw invalidCode();
  try {
   HttpResponse<String> response = call("/verify", Map.of(
    "email", c.email(), "token", code, "type", "email"));
   if (response.statusCode() != 200) {
    jdbc.update("UPDATE public.admin_login_challenges SET intentos=intentos+1 WHERE id=?",challengeId);
    throw invalidCode();
   }
   JsonNode payload = json.readTree(response.body());
   String token = payload.path("access_token").asText("");
   String refresh = payload.path("refresh_token").asText("");
   String returnedId = payload.path("user").path("id").asText("");
   if (token.isBlank() || refresh.isBlank() || !c.userId().toString().equals(returnedId))
    throw invalidCode();
   // Solo se admiten sesiones NUEVAS emitidas por Supabase para el OTP verificado.
   var claims = SignedJWT.parse(token).getJWTClaimsSet();
   UUID sessionId = UUID.fromString(claims.getStringClaim("session_id"));
   if (!c.userId().toString().equals(claims.getSubject())) throw invalidCode();
   int inserted = jdbc.update("""
    INSERT INTO public.admin_verified_sessions(session_id,usuario_id)
    SELECT ?,? WHERE EXISTS (
      SELECT 1 FROM auth.sessions WHERE id=? AND user_id=?)
    ON CONFLICT(session_id) DO UPDATE SET usuario_id=excluded.usuario_id,verificado_en=now()
    """, sessionId, c.userId(), sessionId, c.userId());
   if (inserted != 1) throw invalidCode();
   jdbc.update("UPDATE public.admin_login_challenges SET consumido=true WHERE id=?",challengeId);
   return Map.of("access_token",token,"refresh_token",refresh,"token_type","bearer","admin_expires_in",600);
  } catch (ResponseStatusException ex) { throw ex; }
    catch (InterruptedException ex) { Thread.currentThread().interrupt();throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Error de verificación"); }
    catch (Exception ex) { throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"No se pudo validar el segundo factor"); }
 }

 private HttpResponse<String> call(String endpoint, Map<String, ?> body) throws Exception {
  HttpRequest request = HttpRequest.newBuilder(URI.create(authUrl + endpoint))
    .timeout(Duration.ofSeconds(10)).header("apikey",publishableKey)
    .header("Content-Type","application/json")
    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
  return http.send(request, HttpResponse.BodyHandlers.ofString());
 }
 private ResponseStatusException invalidCode() {
  return new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Código incorrecto, vencido o intentos agotados");
 }
 private record Challenge(UUID userId, String email, OffsetDateTime deadline, int attempts,
                          boolean consumed, boolean active, boolean locked, String role) {}
}
