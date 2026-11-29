package pe.edu.utp.chambacerca;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

final class DatabaseActor {
 static void set(JdbcTemplate jdbc, JwtAuthenticationToken token) {
  String subject=token.getToken().getSubject();
  String session=OperationPermits.session(token).toString();
  try {
   String claims=new ObjectMapper().writeValueAsString(Map.of("sub",subject,"role","authenticated","session_id",session,"aud",token.getToken().getAudience()));
   jdbc.queryForObject("select set_config('request.jwt.claims',?,true)",String.class,claims);
   jdbc.queryForObject("select set_config('request.jwt.claim.sub',?,true)",String.class,subject);
   jdbc.queryForObject("select set_config('request.jwt.claim.role','authenticated',true)",String.class);
  } catch(com.fasterxml.jackson.core.JsonProcessingException ex){throw new IllegalStateException("No se pudo establecer la identidad de la operación",ex);}
 }
}
