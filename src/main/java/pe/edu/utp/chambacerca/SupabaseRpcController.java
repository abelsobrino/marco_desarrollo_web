package pe.edu.utp.chambacerca;
import com.fasterxml.jackson.databind.*;
import java.net.*;
import java.net.http.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
class SupabaseRpcController {
 private static final Set<String> ALLOWED = Set.of(
 "postular","aceptar_postulacion","cambiar_estado","calificar","programar_publicacion",
 "iniciar_conversacion_directa","confirmar_servicio_directo","calificar_servicio_directo",
 "proponer_reserva_directa","responder_reserva_directa","cancelar_reserva_agenda",
 "bandeja_mensajes","marcar_mensajes_leidos");
 private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(7)).build();
 private final ObjectMapper mapper;
 private final JdbcTemplate jdbc;
 private final String supabaseUrl,apiKey;
 SupabaseRpcController(ObjectMapper mapper,JdbcTemplate jdbc,@Value("${app.supabase-url}")String url,@Value("${SUPABASE_PUBLISHABLE_KEY:}")String key){this.mapper=mapper;this.jdbc=jdbc;this.supabaseUrl=url;this.apiKey=key;}
 @PostMapping("/api/rpc/{function}")
 JsonNode rpc(@PathVariable String function, @RequestBody JsonNode body, JwtAuthenticationToken principal){
  if(!ALLOWED.contains(function))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Operación desconocida");
  if(apiKey.isBlank())throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Configura SUPABASE_PUBLISHABLE_KEY");
  if(body==null||!body.isObject()||body.size()>12||body.toString().length()>10000)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Solicitud inválida");
  String requiredRole=switch(function){
   case "postular","responder_reserva_directa" -> "ROLE_TRABAJADOR";
   case "aceptar_postulacion","cambiar_estado","calificar","programar_publicacion",
    "iniciar_conversacion_directa","calificar_servicio_directo","proponer_reserva_directa" -> "ROLE_CLIENTE";
   default -> null;
  };
  if(requiredRole!=null && principal.getAuthorities().stream().noneMatch(a->a.getAuthority().equals(requiredRole)))
   throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Operación no permitida para tu rol");
  validate(function,body);
  if("postular".equals(function)) {
   try {
    UUID id=UUID.fromString(body.path("p_publicacion").asText(""));
    UUID applicant=UUID.fromString(principal.getName());
    Boolean own=jdbc.queryForObject("select exists(select 1 from public.publicaciones where id=? and cliente_id=?)",Boolean.class,id,applicant);
    if(Boolean.TRUE.equals(own))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"No puedes postularte a tu propio trabajo");
    Boolean open=jdbc.queryForObject("select exists(select 1 from public.publicaciones where id=? and estado='abierta' and "+JobDeadline.OPEN_SQL+")",Boolean.class,id);
    if(!Boolean.TRUE.equals(open))throw new ResponseStatusException(HttpStatus.CONFLICT,"La solicitud ya venció o no está disponible");
   }catch(IllegalArgumentException ex){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Publicación inválida");}
  }
  try {
   HttpRequest req=HttpRequest.newBuilder(URI.create(supabaseUrl.replaceAll("/+$","")+"/rest/v1/rpc/"+function))
    .timeout(Duration.ofSeconds(13)).header("Content-Type","application/json")
    .header("apikey",apiKey).header("Authorization","Bearer "+principal.getToken().getTokenValue())
    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))).build();
   HttpResponse<String> res=client.send(req,HttpResponse.BodyHandlers.ofString());
   if(res.statusCode()<200||res.statusCode()>=300){

    if(res.statusCode()==401||res.statusCode()==403)throw new ResponseStatusException(HttpStatus.FORBIDDEN,"No tienes permiso para realizar esta acción");
    if(res.statusCode()==409)throw new ResponseStatusException(HttpStatus.CONFLICT,"La operación entra en conflicto con otra reserva o registro");
    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"No se pudo completar la operación; comprueba sus datos o disponibilidad");
   }
   if(res.body().isBlank())return mapper.getNodeFactory().nullNode();
   return mapper.readTree(res.body());
  }catch(InterruptedException ex){Thread.currentThread().interrupt();throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Operación interrumpida");}
   catch(java.io.IOException ex){throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"No se pudo consultar Supabase");}
 }
 private void validate(String name,JsonNode data){
  for(Iterator<String> it=data.fieldNames();it.hasNext();){String key=it.next();JsonNode v=data.path(key);if(v.isTextual()&&v.asText().length()>4000)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Texto demasiado largo");}
  if(name.equals("cambiar_estado")){
   String status=data.path("p_estado").asText("");
   if(!Set.of("asignada","finalizada","cancelada").contains(status))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Estado no válido");
  }
  if(name.equals("proponer_reserva_directa")||name.equals("programar_publicacion")){
   try {
    LocalTime start=LocalTime.parse(data.path("p_inicio").asText());LocalTime end=LocalTime.parse(data.path("p_fin").asText());
    if(!end.isAfter(start))throw new IllegalArgumentException();
    if(name.equals("proponer_reserva_directa") && LocalDate.parse(data.path("p_fecha").asText()).isBefore(LocalDate.now(ZoneId.of("America/Lima"))))throw new IllegalArgumentException();
   }catch(Exception ex){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Fecha u horario inválido");}
  }
  if(name.equals("calificar")||name.equals("calificar_servicio_directo")){
   int score=data.path("p_puntuacion").asInt(0);if(score<1||score>5)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Puntuación entre 1 y 5");
  }
 }
}
