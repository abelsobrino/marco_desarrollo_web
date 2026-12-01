package pe.edu.utp.chambacerca;
import java.time.*;
import java.math.BigDecimal;
import java.util.*;
import java.lang.reflect.Proxy;
import org.springframework.jdbc.core.*;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;
import com.fasterxml.jackson.databind.ObjectMapper;
public class AgendaProposalSmokeTest {
 @org.junit.jupiter.api.Test void verificaFlujos(){main(new String[0]);}
 static UUID worker=UUID.randomUUID(),owner=UUID.randomUUID(),job=UUID.randomUUID(),sid=UUID.randomUUID(),result=UUID.randomUUID();
 static JwtAuthenticationToken token=new JwtAuthenticationToken(Jwt.withTokenValue("fixture").header("alg","RS256").subject(worker.toString()).claim("session_id",sid.toString()).audience(List.of("authenticated")).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build());
 static class Jdbc extends JdbcTemplate {
  int writes=0; boolean duplicate=false; LocalDate bookedDate; LocalTime bookedStart=LocalTime.of(10,0),bookedEnd=LocalTime.of(18,0);
  @Override public <T> T queryForObject(String sql,Class<T> type){if(sql.startsWith("select set_config"))return type.cast("ok");throw new AssertionError(sql);}
  @Override public <T> T queryForObject(String sql,Class<T> type,Object... args){
   if(sql.startsWith("select set_config"))return type.cast("ok");
   if(sql.startsWith("select cc_private.agenda_conflicto")){
    if(!args[0].equals(worker))throw new AssertionError("identity");
    LocalDate date=(LocalDate)args[1]; LocalDateTime start=date.atTime((LocalTime)args[2]),end=date.atTime((LocalTime)args[3]);
    LocalDateTime existingStart=bookedDate.atTime(bookedStart),existingEnd=bookedDate.atTime(bookedEnd);
    return type.cast(existingStart.isBefore(end.plusMinutes(15))&&start.isBefore(existingEnd.plusMinutes(15))?existingEnd.plusMinutes(15):null);
   }
   if(sql.contains("insert into public.postulaciones")){if(!args[1].equals(worker)||!args[3].equals(new BigDecimal("120.00")))throw new AssertionError("atomic insert");writes++;return type.cast(result);}
   if(sql.contains("from public.postulaciones"))return type.cast(duplicate);
   if(sql.contains("select nombre from public.perfiles"))return type.cast("Trabajador de prueba");
   if(type==Boolean.class)return type.cast(true);
   throw new AssertionError(sql);
  }
  @Override public List<Map<String,Object>> queryForList(String sql,Object...args){return List.of(Map.of("cliente_id",owner,"oficio_id",1,"titulo","Trabajo de prueba"));}
  @Override public int update(String sql,Object...args){if(sql.startsWith("update public.notificaciones"))return 0;if(sql.startsWith("insert into public.notificaciones"))return 1;throw new AssertionError(sql);}
  @Override public <T> T query(String sql, ResultSetExtractor<T> r,Object...args){return null;}
 }
 static void check(boolean value){if(!value)throw new AssertionError();}
 public static void main(String[] args){
  Jdbc jdbc=new Jdbc();
  PerfilRepository profile=(PerfilRepository)Proxy.newProxyInstance(PerfilRepository.class.getClassLoader(),new Class[]{PerfilRepository.class},(p,m,a)->{if(m.getName().equals("existsById"))return true;throw new AssertionError(m);});
  ExternoRepository external=(ExternoRepository)Proxy.newProxyInstance(ExternoRepository.class.getClassLoader(),new Class[]{ExternoRepository.class},(p,m,a)->{if(m.getName().equals("saveAndFlush"))return a[0];throw new AssertionError(m);});
  ChambaService service=new ChambaService(profile,null,external,null,null,jdbc,new ObjectMapper());
  LocalDate d=LocalDate.now(ZoneId.of("America/Lima")).plusDays(1);
  jdbc.bookedDate=d;
  for(String[] range:new String[][]{{"18:30","21:00"},{"18:15","21:00"},{"08:00","09:45"}}){
   check(service.createExternal(token,new ExternoRequest("X",d,LocalTime.parse(range[0]),LocalTime.parse(range[1]),"Cieneguilla","","Llevar herramientas")).get("titulo").equals("X"));
  }
  for(String[] range:new String[][]{{"18:00","21:00"},{"18:14","21:00"},{"17:30","21:00"},{"08:00","09:46"}}){
   try{service.createExternal(token,new ExternoRequest("X",d,LocalTime.parse(range[0]),LocalTime.parse(range[1]),"Lugar","",""));throw new AssertionError();}catch(ResponseStatusException e){check(e.getStatusCode().value()==409&&e.getReason().contains("15 minutos"));if(range[0].equals("18:00"))check(e.getReason().contains("18:15"));}
  }
  jdbc.bookedStart=LocalTime.of(22,0);jdbc.bookedEnd=LocalTime.of(23,55);
  try{service.createExternal(token,new ExternoRequest("X",d.plusDays(1),LocalTime.of(0,9),LocalTime.of(2,0),"Lugar","",""));throw new AssertionError();}catch(ResponseStatusException e){check(e.getStatusCode().value()==409&&e.getReason().contains("00:10"));}
  check(service.createExternal(token,new ExternoRequest("X",d.plusDays(1),LocalTime.of(0,10),LocalTime.of(2,0),"Lugar","","")).get("titulo").equals("X"));
  PropuestasController c=new PropuestasController(jdbc);
  var input=new PropuestaInput("Me interesa el trabajo",new BigDecimal("120.00"));
  check(c.apply(job,token,input).get("id").equals(result));check(jdbc.writes==1);
  jdbc.duplicate=true;try{c.apply(job,token,input);throw new AssertionError();}catch(ResponseStatusException e){check(e.getStatusCode().value()==409);}check(jdbc.writes==1);
  System.out.println("PASS: agenda: límites de 15 minutos, sugerencia y cambio de día; propuesta con precio y duplicado (repositorios/JDBC simulados).");
 }
}
