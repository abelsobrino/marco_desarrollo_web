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
 "aceptar_postulacion","cambiar_estado","programar_publicacion",
 "iniciar_conversacion_directa",
 "proponer_reserva_directa","responder_reserva_directa","cancelar_reserva_agenda");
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
   case "responder_reserva_directa" -> "ROLE_TRABAJADOR";
   case "aceptar_postulacion","cambiar_estado","calificar","programar_publicacion",
    "iniciar_conversacion_directa","calificar_servicio_directo","proponer_reserva_directa" -> "ROLE_CLIENTE";
   default -> null;
  };
  if(requiredRole!=null && principal.getAuthorities().stream().noneMatch(a->a.getAuthority().equals(requiredRole)))
   throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Operación no permitida para tu rol");
  validate(function,body);
  authorize(function,body,UUID.fromString(principal.getName()));
  if(function.equals("programar_publicacion"))AgendaRules.requireRpc(jdbc,function,id(body,"p_publicacion"),LocalTime.parse(body.path("p_inicio").asText()),LocalTime.parse(body.path("p_fin").asText()));
  if(function.equals("responder_reserva_directa")&&body.path("p_aceptar").asBoolean())AgendaRules.requireRpc(jdbc,function,id(body,"p_reserva"),null,null);
  try {
   String gatewayKey=jdbc.queryForObject("select secret from cc_private.gateway_secret where singleton=true",String.class);
   if(gatewayKey==null||gatewayKey.length()<64)throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Falta la migración de seguridad centralizada");
   HttpRequest req=HttpRequest.newBuilder(URI.create(supabaseUrl.replaceAll("/+$","")+"/rest/v1/rpc/"+function))
    .timeout(Duration.ofSeconds(13)).header("Content-Type","application/json")
    .header("apikey",apiKey).header("X-CC-Backend",gatewayKey).header("Authorization","Bearer "+principal.getToken().getTokenValue())
    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))).build();
   HttpResponse<String> res=client.send(req,HttpResponse.BodyHandlers.ofString());
   if(res.statusCode()<200||res.statusCode()>=300){
    JsonNode error=null;try{error=mapper.readTree(res.body());}catch(java.io.IOException ignored){}
    if(error!=null && "23P01".equals(error.path("code").asText()) && AgendaRules.MESSAGE.equals(error.path("message").asText()))
     throw new ResponseStatusException(HttpStatus.CONFLICT,AgendaRules.MESSAGE);

    if(res.statusCode()==401||res.statusCode()==403)throw new ResponseStatusException(HttpStatus.FORBIDDEN,"No tienes permiso para realizar esta acción");
    if(res.statusCode()==409)throw new ResponseStatusException(HttpStatus.CONFLICT,"La operación entra en conflicto con otra reserva o registro");
    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"No se pudo completar la operación; comprueba sus datos o disponibilidad");
   }
   if(res.body().isBlank())return mapper.getNodeFactory().nullNode();
   return mapper.readTree(res.body());
  }catch(InterruptedException ex){Thread.currentThread().interrupt();throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Operación interrumpida");}
   catch(java.io.IOException ex){throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"No se pudo consultar Supabase");}
 }
 private UUID id(JsonNode body,String key){try{return UUID.fromString(body.path(key).asText());}catch(Exception ex){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Identificador inválido");}}
 private void require(String sql,Object...args){if(!Boolean.TRUE.equals(jdbc.queryForObject(sql,Boolean.class,args)))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Operación o registro no disponible");}
 private void authorize(String name,JsonNode body,UUID u){
  switch(name){
   case "aceptar_postulacion" -> require("select exists(select 1 from public.postulaciones a join public.publicaciones p on p.id=a.publicacion_id where a.id=? and p.cliente_id=? and p.estado='abierta' and a.cc_rechazado_en is null and not exists(select 1 from public.reservas_agenda r where r.publicacion_id=p.id and r.estado='pendiente') and not exists(select 1 from cc_private.horarios_publicacion h where h.publicacion_id=p.id and h.estado='pendiente') and "+JobDeadline.OPEN_SQL+")",id(body,"p_postulacion"),u);
   case "cambiar_estado" -> require("select exists(select 1 from public.publicaciones where id=? and cliente_id=? and (?='cancelada' and estado='abierta') and not exists(select 1 from public.reservas_agenda r where r.publicacion_id=publicaciones.id and r.estado='pendiente') and not exists(select 1 from cc_private.horarios_publicacion h where h.publicacion_id=publicaciones.id and h.estado='pendiente'))",id(body,"p_publicacion"),u,body.path("p_estado").asText());
   case "calificar" -> require("select exists(select 1 from public.publicaciones where id=? and cliente_id=? and estado='finalizada' and trabajador_id is not null)",id(body,"p_publicacion"),u);
   case "programar_publicacion" -> require("select exists(select 1 from public.publicaciones where id=? and cliente_id=? and estado='asignada' and trabajador_id is not null and not exists(select 1 from public.reservas_agenda r where r.publicacion_id=publicaciones.id and r.cc_propuesta_publicacion and r.estado='confirmada'))",id(body,"p_publicacion"),u);
   case "iniciar_conversacion_directa" -> {UUID peer=id(body,"p_destinatario");if(peer.equals(u))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"No puedes contactar tu propia cuenta");require("select exists(select 1 from public.perfiles p join public.app_user_roles r on r.usuario_id=p.id where p.id=? and p.ofrece_servicios and r.activo and r.rol<>'ADMIN')",peer);}
   case "confirmar_servicio_directo" -> require("select exists(select 1 from public.conversaciones_directas where id=? and (cliente_id=? or trabajador_id=?))",id(body,"p_conversacion"),u,u);
   case "calificar_servicio_directo","proponer_reserva_directa" -> require("select exists(select 1 from public.conversaciones_directas where id=? and cliente_id=?)",id(body,"p_conversacion"),u);
   case "responder_reserva_directa" -> require("select exists(select 1 from public.reservas_agenda where id=? and trabajador_id=? and estado='pendiente' and not cc_propuesta_publicacion)",id(body,"p_reserva"),u);
   case "cancelar_reserva_agenda" -> require("select exists(select 1 from public.reservas_agenda where id=? and (cliente_id=? or trabajador_id=?) and estado in ('pendiente','confirmada') and (publicacion_id is null or estado='pendiente'))",id(body,"p_reserva"),u,u);
   default -> { }
  }
 }
 private void validate(String name,JsonNode data){
  Set<String> expected=switch(name){
   case "aceptar_postulacion" -> Set.of("p_postulacion");
   case "cambiar_estado" -> Set.of("p_publicacion","p_estado");
   case "calificar" -> Set.of("p_publicacion","p_puntuacion","p_comentario");
   case "programar_publicacion" -> Set.of("p_publicacion","p_inicio","p_fin");
   case "iniciar_conversacion_directa" -> Set.of("p_destinatario");
   case "confirmar_servicio_directo" -> Set.of("p_conversacion");
   case "calificar_servicio_directo" -> Set.of("p_conversacion","p_puntuacion","p_comentario");
   case "proponer_reserva_directa" -> Set.of("p_conversacion","p_titulo","p_fecha","p_inicio","p_fin");
   case "responder_reserva_directa" -> Set.of("p_reserva","p_aceptar");
   case "cancelar_reserva_agenda" -> Set.of("p_reserva");
   default -> Set.of();
  };
  Set<String> actual=new HashSet<>();data.fieldNames().forEachRemaining(actual::add);
  if(!expected.equals(actual))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Parámetros inválidos");

  if(name.equals("responder_reserva_directa")&&!data.path("p_aceptar").isBoolean())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Respuesta inválida");

  for(Iterator<String> it=data.fieldNames();it.hasNext();){String key=it.next();JsonNode v=data.path(key);if(v.isTextual()&&v.asText().length()>4000)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Texto demasiado largo");}
  if(name.equals("cambiar_estado")){
   String status=data.path("p_estado").asText("");
   if(!Set.of("cancelada").contains(status))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Estado no válido");
  }
  if(name.equals("proponer_reserva_directa")||name.equals("programar_publicacion")){
   try {
    LocalTime start=LocalTime.parse(data.path("p_inicio").asText());LocalTime end=LocalTime.parse(data.path("p_fin").asText());
    if(!end.isAfter(start))throw new IllegalArgumentException();
    if(name.equals("proponer_reserva_directa") && LocalDate.parse(data.path("p_fecha").asText()).isBefore(LocalDate.now(ZoneId.of("America/Lima"))))throw new IllegalArgumentException();
   }catch(Exception ex){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Fecha u horario inválido");}
  }
  if(name.equals("calificar")||name.equals("calificar_servicio_directo")){
   String review=data.path("p_comentario").asText("").trim();if(!data.path("p_comentario").isTextual()||review.length()<5||review.length()>1000)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Comentario inválido");
   int score=data.path("p_puntuacion").asInt(0);if(!data.path("p_puntuacion").isIntegralNumber()||score<1||score>5)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Puntuación entre 1 y 5");
  }
 }
}
