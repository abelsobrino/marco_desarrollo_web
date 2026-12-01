package pe.edu.utp.chambacerca;

import java.time.*;
import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController @RequestMapping("/api/contrataciones")
class WorkflowController {
 private final JdbcTemplate jdbc; private final Identity identity;
 WorkflowController(JdbcTemplate jdbc,Identity identity){this.jdbc=jdbc;this.identity=identity;}
 record Schedule(@NotNull LocalDate fecha,@NotNull LocalTime inicio,@NotNull LocalTime fin,@Size(max=120) String titulo){}
 record Answer(@NotNull Boolean aceptar){}
 record Archive(@NotNull Boolean archivar){}
 private ResponseStatusException conflict(String text){return new ResponseStatusException(HttpStatus.CONFLICT,text);}
 private Map<String,Object> one(String sql,Object...args){var rows=jdbc.queryForList(sql,args);if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Registro no disponible");return rows.get(0);}
 private void valid(Schedule s){if(!s.fin().isAfter(s.inicio())||!s.fecha().atTime(s.inicio()).isAfter(LocalDateTime.now(JobDeadline.LIMA)))throw conflict("El horario debe ser futuro y la hora final posterior a la inicial.");}
 static void notify(JdbcTemplate jdbc,UUID uid,String title,String detail,String type,UUID target){
  // Si una regla histórica ya generó esta misma alerta dentro de esta transacción,
  // se completa su contenido en vez de mostrar dos avisos idénticos.
  int enriched=jdbc.update("update public.notificaciones set detalle=?,cc_tipo=?,cc_objetivo=? where id=(select id from public.notificaciones where usuario_id=? and titulo=? and cc_objetivo is null and xmin::text::bigint=mod(txid_current(),4294967296::bigint) order by creada_en desc,id limit 1)",detail,type,target,uid,title);
  if(enriched==0)jdbc.update("insert into public.notificaciones(usuario_id,titulo,detalle,cc_tipo,cc_objetivo) values(?,?,?,?,?)",uid,title,detail,type,target);
 }
 private String name(UUID id){return jdbc.queryForObject("select nombre from public.perfiles where id=?",String.class,id);}
 private String description(UUID actor,String title,Object date,Object start,Object end){return name(actor)+" · "+title+" · "+date+" · "+start.toString().substring(0,5)+" – "+end.toString().substring(0,5);}
 @PostMapping("/postulaciones/{id}/chat") @Transactional Map<String,Object> openChat(@PathVariable UUID id,JwtAuthenticationToken token){
  UUID uid=identity.current(token);DatabaseActor.set(jdbc,token);
  var a=one("select a.id,p.titulo from public.postulaciones a join public.publicaciones p on p.id=a.publicacion_id where a.id=? and p.cliente_id=? and a.cc_rechazado_en is null and (p.estado='abierta' or (p.estado='asignada' and p.trabajador_id=a.trabajador_id)) for update of p,a",id,uid);
  if(!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public.mensajes where postulacion_id=?)",Boolean.class,id)))jdbc.update("insert into public.mensajes(postulacion_id,autor_id,contenido) values(?,?,?)",id,uid,"Hola, coordinemos los detalles de: "+a.get("titulo"));
  return Map.of("id",id);
 }
 @PostMapping("/postulaciones/{id}/horario") @Transactional Map<String,Object> proposeJob(@PathVariable UUID id,JwtAuthenticationToken token,@Valid @RequestBody Schedule s){
  UUID uid=identity.current(token);DatabaseActor.set(jdbc,token);valid(s);
  var a=one("select p.id,p.titulo,p.estado,p.cliente_id,p.trabajador_id,a.trabajador_id as postulante from public.postulaciones a join public.publicaciones p on p.id=a.publicacion_id where a.id=? and p.cliente_id=? and a.cc_rechazado_en is null and p.estado='abierta' and "+JobDeadline.OPEN_SQL+" for update of p,a",id,uid);
  UUID job=(UUID)a.get("id"),worker=(UUID)a.get("postulante");
  if(Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public.reservas_agenda where publicacion_id=? and estado in ('pendiente','confirmada') union all select 1 from cc_private.horarios_publicacion where publicacion_id=? and estado='pendiente')",Boolean.class,job,job)))throw conflict("Ya existe un horario pendiente o confirmado para esta publicación. Cancela la propuesta anterior antes de enviar otra.");
  UUID reservation=jdbc.queryForObject("insert into cc_private.horarios_publicacion(cliente_id,trabajador_id,publicacion_id,postulacion_id,titulo,fecha,hora_inicio,hora_fin) values(?,?,?,?,?,?,?,?) returning id",UUID.class,uid,worker,job,id,a.get("titulo"),s.fecha(),s.inicio(),s.fin());
  // El contratante inicia explícitamente el chat al enviar una propuesta de horario.
  if(!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public.mensajes where postulacion_id=?)",Boolean.class,id)))jdbc.update("insert into public.mensajes(postulacion_id,autor_id,contenido) values(?,?,?)",id,uid,"Te propongo un horario para: "+a.get("titulo"));
  notify(jdbc,worker,"Nueva propuesta de horario",description(uid,String.valueOf(a.get("titulo")),s.fecha(),s.inicio(),s.fin()),"reserva",reservation);
  return Map.of("id",reservation);
 }
 @PostMapping("/directas/{id}/horario") @Transactional Map<String,Object> proposeDirect(@PathVariable UUID id,JwtAuthenticationToken token,@Valid @RequestBody Schedule s){
  UUID uid=identity.current(token);DatabaseActor.set(jdbc,token);valid(s);
  if(s.titulo()==null||s.titulo().strip().length()<5)throw conflict("Indica el servicio (mínimo 5 caracteres)");
  var a=one("select trabajador_id from public.conversaciones_directas where id=? and cliente_id=? for update",id,uid);UUID worker=(UUID)a.get("trabajador_id");
  if(Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public.reservas_agenda where conversacion_id=? and fecha=? and hora_inicio=? and hora_fin=? and estado in ('pendiente','confirmada'))",Boolean.class,id,s.fecha(),s.inicio(),s.fin())))throw conflict("Ya existe una propuesta o reserva para ese horario en esta conversación.");
  UUID reservation=jdbc.queryForObject("insert into public.reservas_agenda(cliente_id,trabajador_id,conversacion_id,titulo,fecha,hora_inicio,hora_fin,estado) values(?,?,?,?,?,?,?,'pendiente') returning id",UUID.class,uid,worker,id,s.titulo().strip(),s.fecha(),s.inicio(),s.fin());
  notify(jdbc,worker,"Nueva propuesta de horario",description(uid,s.titulo(),s.fecha(),s.inicio(),s.fin()),"reserva",reservation);return Map.of("id",reservation);
 }
 @PatchMapping("/reservas/{id}/respuesta") @Transactional Map<String,Object> answer(@PathVariable UUID id,JwtAuthenticationToken token,@Valid @RequestBody Answer answer){
  UUID uid=identity.current(token);
  var offers=jdbc.queryForList("select publicacion_id from cc_private.horarios_publicacion where id=? and trabajador_id=?",id,uid);
  if(!offers.isEmpty())return answerJob(id,uid,(UUID)offers.get(0).get("publicacion_id"),token,answer.aceptar());
  var preview=one("select publicacion_id from public.reservas_agenda where id=? and trabajador_id=?",id,uid);
  UUID job=(UUID)preview.get("publicacion_id");Map<String,Object> p=null;
  if(job!=null)p=one("select id,estado,cliente_id,trabajador_id from public.publicaciones where id=? for update",job);
  var r=one("select *,fecha::text dia,to_char(hora_inicio,'HH24:MI') inicio,to_char(hora_fin,'HH24:MI') fin from public.reservas_agenda where id=? and trabajador_id=? for update",id,uid);
  if(!"pendiente".equals(r.get("estado")))throw conflict("Esta propuesta ya fue respondida.");
  UUID client=(UUID)r.get("cliente_id");
  if(answer.aceptar()){
   if(!Boolean.TRUE.equals(jdbc.queryForObject("select fecha+hora_inicio > (now() at time zone 'America/Lima') from public.reservas_agenda where id=?",Boolean.class,id)))throw conflict("La fecha u hora propuesta ya pasó. Solicita un nuevo horario.");
   if(job!=null){
    if(!client.equals(p.get("cliente_id")))throw conflict("Los participantes no coinciden con la publicación");
    if(!"asignada".equals(p.get("estado"))||!uid.equals(p.get("trabajador_id")))throw conflict("La publicación no está asignada a este trabajador");
   }
   DatabaseActor.set(jdbc,token);
   verifyAvailability(id,uid,client);
   jdbc.update("update public.reservas_agenda set estado='confirmada' where id=?",id);
  }else {DatabaseActor.set(jdbc,token);jdbc.update("update public.reservas_agenda set estado='cancelada' where id=?",id);

  }
  notify(jdbc,client,answer.aceptar()?"Horario aceptado":"Horario rechazado",description(uid,String.valueOf(r.get("titulo")),r.get("dia"),r.get("inicio"),r.get("fin")),"reserva",id);
  return Map.of("ok",true);
 }
 private Map<String,Object> answerJob(UUID id,UUID uid,UUID job,JwtAuthenticationToken token,boolean accept){
  var p=one("select id,estado,cliente_id,trabajador_id from public.publicaciones where id=? for update",job);
  var r=one("select *,fecha::text dia,to_char(hora_inicio,'HH24:MI') inicio,to_char(hora_fin,'HH24:MI') fin from cc_private.horarios_publicacion where id=? and trabajador_id=? for update",id,uid);
  UUID client=(UUID)r.get("cliente_id");
  if(!"pendiente".equals(r.get("estado"))||!"abierta".equals(p.get("estado"))||!client.equals(p.get("cliente_id")))throw conflict("Esta propuesta ya no está disponible.");
  if(accept){
   if(!Boolean.TRUE.equals(jdbc.queryForObject("select fecha+hora_inicio > (now() at time zone 'America/Lima') from cc_private.horarios_publicacion where id=?",Boolean.class,id)))throw conflict("La fecha u hora propuesta ya pasó. Solicita un nuevo horario.");
   var app=one("select precio_propuesto from public.postulaciones where id=? and publicacion_id=? and trabajador_id=? and cc_rechazado_en is null",r.get("postulacion_id"),job,uid);
   String query="select cc_private.agenda_conflicto(ARRAY[?::uuid],fecha,hora_inicio,hora_fin,'reserva',null::uuid) is not null from cc_private.horarios_publicacion where id=?";
   availability(query,id,uid,client);
   // Una reserva pública antigua puede tener unicidad por publicación. No se
   // sobrescribe ni se elimina; ese caso necesita conciliación explícita.
   if(Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public.reservas_agenda where publicacion_id=?)",Boolean.class,job)))throw conflict("Esta publicación tiene una reserva histórica. Revisa su agenda antes de crear una nueva contratación.");
   // Igual que ClienteController: la escritura de campos de publicación la
   // realiza JDBC de confianza, después de validar identidad y participantes.
   jdbc.update("update public.publicaciones set trabajador_id=?,estado='asignada',fecha=(select fecha from cc_private.horarios_publicacion where id=?),hora_requerida=(select hora_inicio from cc_private.horarios_publicacion where id=?),pago=coalesce(?,pago) where id=?",uid,id,id,app.get("precio_propuesto"),job);
   DatabaseActor.set(jdbc,token);
   UUID reservation=jdbc.queryForObject("insert into public.reservas_agenda(cliente_id,trabajador_id,publicacion_id,titulo,fecha,hora_inicio,hora_fin,estado,cc_propuesta_publicacion) select cliente_id,trabajador_id,publicacion_id,titulo,fecha,hora_inicio,hora_fin,'confirmada',true from cc_private.horarios_publicacion where id=? returning id",UUID.class,id);
   jdbc.update("update cc_private.horarios_publicacion set estado='confirmada',reserva_id=? where id=?",reservation,id);
  }else{
   DatabaseActor.set(jdbc,token);
   jdbc.update("update cc_private.horarios_publicacion set estado='cancelada' where id=?",id);
   jdbc.update("update public.postulaciones set cc_rechazado_en=now() where id=? and cc_rechazado_en is null",r.get("postulacion_id"));
  }
  notify(jdbc,client,accept?"Horario aceptado":"Horario rechazado",description(uid,String.valueOf(r.get("titulo")),r.get("dia"),r.get("inicio"),r.get("fin")),"reserva",id);return Map.of("ok",true);
 }
 private void verifyAvailability(UUID id,UUID worker,UUID client){
  // No se consulta ni expone título, identidad o detalles de los compromisos ajenos.
  String query="select cc_private.agenda_conflicto(ARRAY[?::uuid],fecha,hora_inicio,hora_fin,'reserva',id) is not null from public.reservas_agenda where id=?";
  availability(query,id,worker,client);
 }
 private void availability(String query,UUID id,UUID worker,UUID client){
  boolean mine=Boolean.TRUE.equals(jdbc.queryForObject(query,Boolean.class,worker,id));
  boolean other=Boolean.TRUE.equals(jdbc.queryForObject(query,Boolean.class,client,id));
  if(mine||other)throw conflict(AgendaRules.MESSAGE+(mine&&other?" Ambas agendas tienen un conflicto.":mine?" Tu agenda tiene un compromiso confirmado o externo en ese intervalo.":" El contratante tiene un compromiso en su agenda. Solicita otro horario."));
 }
 @GetMapping("/reservas/{id}/destino") Map<String,Object> destination(@PathVariable UUID id,JwtAuthenticationToken token){
  UUID uid=identity.current(token);var r=one("select publicacion_id,fecha::text fecha from public.reservas_agenda where id=? and (cliente_id=? or trabajador_id=?) union all select publicacion_id,fecha::text from cc_private.horarios_publicacion where id=? and (cliente_id=? or trabajador_id=?)",id,uid,uid,id,uid,uid);
  Object job=r.get("publicacion_id");return Map.of("tipo",job==null?"reserva":"publicacion","id",job==null?id:job,"fecha",r.get("fecha"));
 }
 @PatchMapping("/reservas/{id}/cancelar") @Transactional Map<String,Object> cancelOffer(@PathVariable UUID id,JwtAuthenticationToken token){
  UUID uid=identity.current(token);DatabaseActor.set(jdbc,token);
  var offers=jdbc.queryForList("select publicacion_id from cc_private.horarios_publicacion where id=? and cliente_id=?",id,uid);
  if(!offers.isEmpty()){
   one("select id from public.publicaciones where id=? for update",offers.get(0).get("publicacion_id"));
   var r=one("select * from cc_private.horarios_publicacion where id=? and cliente_id=? and estado='pendiente' for update",id,uid);
   jdbc.update("update cc_private.horarios_publicacion set estado='cancelada' where id=?",id);
   notify(jdbc,(UUID)r.get("trabajador_id"),"Propuesta de horario retirada",String.valueOf(r.get("titulo")),"reserva",id);return Map.of("ok",true);
  }
  var r=one("select * from public.reservas_agenda where id=? and cliente_id=? and estado='pendiente' for update",id,uid);
  jdbc.update("update public.reservas_agenda set estado='cancelada' where id=?",id);
  notify(jdbc,(UUID)r.get("trabajador_id"),"Propuesta de horario retirada",String.valueOf(r.get("titulo")),"reserva",id);return Map.of("ok",true);
 }
 // Cancela una contratación confirmada desde la agenda, sin borrar su historial.
 @PatchMapping("/reservas/{id}/cancelar-confirmada") @Transactional Map<String,Object> cancelConfirmedJob(@PathVariable UUID id,JwtAuthenticationToken token){
  UUID uid=identity.current(token);DatabaseActor.set(jdbc,token);
  var preview=one("select publicacion_id from public.reservas_agenda where id=? and publicacion_id is not null and (cliente_id=? or trabajador_id=?)",id,uid,uid);
  UUID job=(UUID)preview.get("publicacion_id");
  // Mismo orden de bloqueo que la confirmación y el progreso: publicación, reserva.
  var p=one("select estado,cc_inicio_en,cliente_id,trabajador_id,titulo from public.publicaciones where id=? and (cliente_id=? or trabajador_id=?) for update",job,uid,uid);
  var r=one("select estado,cc_inicio_en,cliente_id,trabajador_id from public.reservas_agenda where id=? and publicacion_id=? and (cliente_id=? or trabajador_id=?) for update",id,job,uid,uid);
  if(!"asignada".equals(p.get("estado"))||!"confirmada".equals(r.get("estado"))||p.get("cc_inicio_en")!=null||r.get("cc_inicio_en")!=null||!Objects.equals(p.get("cliente_id"),r.get("cliente_id"))||!Objects.equals(p.get("trabajador_id"),r.get("trabajador_id")))throw conflict("Solo puedes cancelar una contratación confirmada que aún no ha iniciado.");
  jdbc.update("update public.publicaciones set estado='cancelada' where id=?",job);
  jdbc.update("update public.reservas_agenda set estado='cancelada' where id=?",id);
  UUID peer=(UUID)r.get(uid.equals(r.get("cliente_id"))?"trabajador_id":"cliente_id");
  notify(jdbc,peer,"Reserva cancelada",String.valueOf(p.get("titulo")),"seguimiento",job);
  return Map.of("ok",true);
 }
 @PatchMapping("/publicacion/{id}/archivo") @Transactional Map<String,Object> archive(@PathVariable UUID id,JwtAuthenticationToken token,@Valid @RequestBody Archive request){
  UUID uid=identity.current(token);DatabaseActor.set(jdbc,token);
  var p=one("select estado,titulo from public.publicaciones where id=? and cliente_id=? for update",id,uid);
  String state=String.valueOf(p.get("estado"));
  if(request.archivar()){
   if("asignada".equals(state))throw conflict("No puedes eliminar una contratación activa");
   if("abierta".equals(state)){
    for(var a:jdbc.queryForList("select trabajador_id from public.postulaciones where publicacion_id=? and cc_rechazado_en is null",id))notify(jdbc,(UUID)a.get("trabajador_id"),"Publicación cancelada",String.valueOf(p.get("titulo")),"seguimiento",id);
    jdbc.update("update cc_private.horarios_publicacion set estado='cancelada' where publicacion_id=? and estado='pendiente'",id);
    jdbc.update("update public.reservas_agenda set estado='cancelada' where publicacion_id=? and estado='pendiente'",id);

    jdbc.update("update public.publicaciones set estado='cancelada' where id=?",id);
   }
   jdbc.update("update public.publicaciones set cc_archivada_en=now() where id=?",id);
  }else jdbc.update("update public.publicaciones set cc_archivada_en=null where id=?",id);
  return Map.of("ok",true);
 }
}
