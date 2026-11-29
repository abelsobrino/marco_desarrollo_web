package pe.edu.utp.chambacerca;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class BusinessAuthorizationTests {
 private static final UUID OWNER=UUID.fromString("00000000-0000-0000-0000-000000000001");
 private static final UUID OTHER=UUID.fromString("00000000-0000-0000-0000-000000000002");
 private final ObjectMapper mapper=new ObjectMapper();
 private final JdbcTemplate deny=new JdbcTemplate(){
  @Override public <T> T queryForObject(String sql,Class<T> type,Object...args){return type.cast(Boolean.FALSE);}
  @Override public <T> List<T> query(String sql,RowMapper<T> mapper,Object...args){return List.of();}
  @Override public int update(String sql,Object...args){throw new AssertionError("No debe realizar una escritura sin autorización");}
 };
 private JwtAuthenticationToken token(){
  Jwt jwt=Jwt.withTokenValue("fixture").header("alg","RS256").subject(OWNER.toString()).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
  return new JwtAuthenticationToken(jwt,List.of(new SimpleGrantedAuthority("ROLE_CLIENTE"),new SimpleGrantedAuthority("ROLE_TRABAJADOR")));
 }
 private void denied(int status,Runnable action){assertEquals(status,assertThrows(ResponseStatusException.class,action::run).getStatusCode().value());}
 @Test void chatAjenoNoSeLeeNiModifica(){
  var c=new BusinessController(deny,mapper,new Identity());
  denied(404,()->c.messages(token(),OTHER,0));
  denied(404,()->c.send(token(),OTHER,new MensajeRequest("Mensaje válido")));
  denied(404,()->c.readChat(token(),OTHER));
 }
 @Test void detalleAjenoYOficioInactivo(){
  var c=new BusinessController(deny,mapper,new Identity());
  denied(404,()->c.detail(token(),OTHER));
  denied(400,()->c.skill(token(),new BusinessController.Skill(999,4)));
 }
 @Test void rpcDesconocidaParametrosExtraYPropietarioAjeno(){
  var c=new SupabaseRpcController(mapper,deny,"https://example.invalid","fixture");
  denied(404,()->c.rpc("otra_funcion",mapper.createObjectNode(),token()));
  denied(400,()->c.rpc("aceptar_postulacion",mapper.createObjectNode().put("p_postulacion",OTHER.toString()).put("usuario_id",OWNER.toString()),token()));
  denied(404,()->c.rpc("aceptar_postulacion",mapper.createObjectNode().put("p_postulacion",OTHER.toString()),token()));
 }
}
