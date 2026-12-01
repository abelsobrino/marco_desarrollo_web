package pe.edu.utp.chambacerca;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
class BusinessController {
 private final JdbcTemplate jdbc;
 private final ObjectMapper mapper;
 private final Identity identity;
 private static final String JOB="p.id,p.cliente_id,p.trabajador_id,p.oficio_id,p.distrito_id,p.titulo,p.descripcion,p.fecha,p.hora_requerida,p.pago,p.modalidad_pago,p.estado,p.creado_en,p.precio_negociable,p.imagen_paths,p.cc_archivada_en,(exists(select 1 from public.reservas_agenda ar where ar.publicacion_id=p.id and ar.cc_propuesta_publicacion and ar.estado='confirmada')) as horario_acordado,(select count(*) from cc_private.resenas_verificadas r where r.destinatario_id=p.cliente_id and r.rol_destinatario='cliente') as cliente_resenas,(select round(avg(r.puntuacion),2) from cc_private.resenas_verificadas r where r.destinatario_id=p.cliente_id and r.rol_destinatario='cliente') as cliente_promedio";
 private static final String VISIBLE="p.ofrece_servicios and exists(select 1 from public.app_user_roles r where r.usuario_id=p.id and r.activo and r.rol<>'ADMIN')";
 BusinessController(JdbcTemplate jdbc,ObjectMapper mapper,Identity identity){this.jdbc=jdbc;this.mapper=mapper;this.identity=identity;}
 private JsonNode parse(String s){try{return mapper.readTree(s);}catch(java.io.IOException ex){throw new IllegalStateException("Respuesta de datos inválida",ex);}}
 private List<JsonNode> rows(String query,Object...args){return jdbc.query("select row_to_json(q)::text from ("+query+") q",(rs,n)->parse(rs.getString(1)),args);}
 private JsonNode one(String query,Object...args){return rows(query,args).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Registro no disponible"));}
 @GetMapping("/explorar/trabajadores") List<JsonNode> workers(@RequestParam(required=false) Integer distrito){
  return rows("""
   select p.id,p.nombre,p.distrito_id,p.foto_path,p.presentacion,
   coalesce((select jsonb_agg(jsonb_build_object('oficio_id',s.oficio_id,'experiencia',s.experiencia)) from public.perfil_oficios s where s.perfil_id=p.id),'[]'::jsonb) as perfil_oficios,
   coalesce((select jsonb_agg(jsonb_build_object('puntuacion',c.puntuacion)) from cc_private.resenas_trabajador c where c.trabajador_id=p.id),'[]'::jsonb) as calificaciones,
   '[]'::jsonb as calificaciones_directas,
   (select completados from cc_private.reputacion r where r.id=p.id) as trabajos_realizados,
   (select total_resenas from cc_private.reputacion r where r.id=p.id) as total_resenas,
   (select promedio from cc_private.reputacion r where r.id=p.id) as promedio,
   (select cumplimiento from cc_private.reputacion r where r.id=p.id) as cumplimiento
   from public.perfiles p where
   """+VISIBLE+(distrito==null?"":" and p.distrito_id=?")+" order by p.nombre,p.id limit 100",distrito==null?new Object[]{}:new Object[]{distrito});
 }
 @GetMapping("/explorar/trabajadores/{id}") JsonNode worker(@PathVariable UUID id){
  return one("""
   select p.id,p.nombre,p.presentacion,p.distrito_id,p.foto_path,p.ofrece_servicios,
   coalesce((select jsonb_agg(jsonb_build_object('oficio_id',s.oficio_id,'experiencia',s.experiencia)) from public.perfil_oficios s where s.perfil_id=p.id),'[]'::jsonb) as especialidades
   from public.perfiles p where p.id=? and
   """+VISIBLE,id);
 }
 @GetMapping("/perfiles/me/oficios") List<JsonNode> skills(JwtAuthenticationToken token){return rows("select s.oficio_id,s.experiencia,jsonb_build_object('nombre',o.nombre) as oficios from public.perfil_oficios s join public.oficios o on o.id=s.oficio_id where s.perfil_id=? order by o.nombre",identity.current(token));}
 record Skill(@NotNull @Positive Integer oficio_id,@NotNull @Min(0) @Max(70) Integer experiencia){}
 @PutMapping("/perfiles/me/oficios") @Transactional Map<String,Boolean> skill(JwtAuthenticationToken token,@Valid @RequestBody Skill skill){
  UUID uid=identity.current(token);
  if(!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public.oficios o join public.oficios g on g.categoria_id=o.categoria_id and g.es_general where o.id=? and o.activo and g.activo)",Boolean.class,skill.oficio_id())))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Oficio no disponible");
  jdbc.update("insert into public.perfil_oficios(perfil_id,oficio_id,experiencia) values(?,?,?) on conflict(perfil_id,oficio_id) do update set experiencia=excluded.experiencia",uid,skill.oficio_id(),skill.experiencia());return Map.of("ok",true);
 }
 @DeleteMapping("/perfiles/me/oficios/{id}") @Transactional Map<String,Boolean> remove(JwtAuthenticationToken token,@PathVariable int id){jdbc.update("delete from public.perfil_oficios where perfil_id=? and oficio_id=?",identity.current(token),id);return Map.of("ok",true);}
 @GetMapping("/explorar/trabajos") List<JsonNode> jobs(JwtAuthenticationToken token,@RequestParam(required=false) Integer distrito,@RequestParam(defaultValue="0") int offset){
  if(offset<0||offset>100000)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Página inválida");
  String sql="select "+JOB+",exists(select 1 from public.postulaciones a where a.publicacion_id=p.id and a.trabajador_id=?) as postulado from public.publicaciones p where p.cliente_id<>? and p.estado='abierta' and "+JobDeadline.OPEN_SQL+" and (exists(select 1 from public.postulaciones a where a.publicacion_id=p.id and a.trabajador_id=?) or exists(select 1 from public.perfil_oficios s join public.oficios m on m.id=s.oficio_id join public.oficios o on o.id=p.oficio_id where s.perfil_id=? and m.activo and o.activo and "+ApplicationRules.MATCH+"))";
  UUID u=identity.current(token);return rows(sql+(distrito==null?"":" and p.distrito_id=?")+" order by postulado,p.fecha,p.hora_requerida nulls last,p.id limit 500 offset ?",distrito==null?new Object[]{u,u,u,u,offset}:new Object[]{u,u,u,u,distrito,offset});
 }
 @GetMapping("/actividad/publicaciones") List<JsonNode> ownJobs(JwtAuthenticationToken token){return rows("select "+JOB+" from public.publicaciones p where p.cliente_id=? order by p.creado_en desc",identity.current(token));}
 @GetMapping("/actividad/postulaciones") List<JsonNode> ownApplications(JwtAuthenticationToken token){return rows("select a.id,a.mensaje,a.precio_propuesto,a.creado_en,row_to_json(p) as publicaciones from public.postulaciones a join (select "+JOB+" from public.publicaciones p) p on p.id=a.publicacion_id where a.trabajador_id=? order by a.creado_en desc",identity.current(token));}
 @GetMapping("/actividad/calificaciones") List<JsonNode> ownRatings(JwtAuthenticationToken token){return rows("select puntuacion from cc_private.resenas_trabajador where trabajador_id=?",identity.current(token));}
 @GetMapping("/actividad/publicaciones/{id}") Map<String,Object> detail(JwtAuthenticationToken token,@PathVariable UUID id){
  UUID u=identity.current(token);JsonNode job=one("select "+JOB+" from public.publicaciones p where p.id=? and p.cliente_id=?",id,u);
  return Map.of("publicacion",job,"postulaciones",rows("select a.id,a.trabajador_id,a.mensaje,a.precio_propuesto,a.creado_en,a.cc_rechazado_en,exists(select 1 from public.mensajes m where m.postulacion_id=a.id) as tiene_chat,jsonb_build_object('nombre',p.nombre) as perfiles from public.postulaciones a join public.perfiles p on p.id=a.trabajador_id join public.publicaciones j on j.id=a.publicacion_id where j.id=? and j.cliente_id=? order by a.creado_en",id,u),"calificaciones",rows("select r.puntuacion,r.comentario from (select publicacion_id,autor_id cliente_id,puntuacion,comentario from cc_private.resenas_verificadas where rol_destinatario='trabajador' union all select c.publicacion_id,c.cliente_id,c.puntuacion,c.comentario from public.calificaciones c join public.publicaciones j on j.id=c.publicacion_id and j.estado='finalizada' and j.trabajador_id=c.trabajador_id and j.cliente_id=c.cliente_id) r join public.publicaciones p on p.id=r.publicacion_id where p.id=? and p.cliente_id=? and r.cliente_id=p.cliente_id",id,u));
 }
 private void chatMember(UUID u,UUID id){if(!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public.postulaciones a join public.publicaciones p on p.id=a.publicacion_id where a.id=? and (a.trabajador_id=? or p.cliente_id=?) and exists(select 1 from public.mensajes m where m.postulacion_id=a.id))",Boolean.class,id,u,u)))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Conversación no disponible");}
 @GetMapping("/chats/postulaciones/{id}/mensajes") List<JsonNode> messages(JwtAuthenticationToken token,@PathVariable UUID id,@RequestParam(defaultValue="0") int offset){
  UUID u=identity.current(token);chatMember(u,id);if(offset<0||offset>100000)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Página inválida");
  return rows("select m.id,m.autor_id,m.contenido,m.creado_en,m.leido_en,jsonb_build_object('nombre',p.nombre) as perfiles from public.mensajes m join public.perfiles p on p.id=m.autor_id join public.postulaciones a on a.id=m.postulacion_id join public.publicaciones j on j.id=a.publicacion_id where m.postulacion_id=? and (a.trabajador_id=? or j.cliente_id=?) order by m.creado_en,m.id limit 500 offset ?",id,u,u,offset);
 }
 @PostMapping("/chats/postulaciones/{id}/mensajes") @Transactional @ResponseStatus(HttpStatus.CREATED) Map<String,Boolean> send(JwtAuthenticationToken token,@PathVariable UUID id,@Valid @RequestBody MensajeRequest req){UUID u=identity.current(token);chatMember(u,id);jdbc.update("insert into public.mensajes(id,postulacion_id,autor_id,contenido) values(gen_random_uuid(),?,?,?)",id,u,req.contenido().trim());return Map.of("ok",true);}
 @PostMapping("/chats/postulaciones/{id}/leidos") @Transactional Map<String,Boolean> readChat(JwtAuthenticationToken token,@PathVariable UUID id){UUID u=identity.current(token);chatMember(u,id);jdbc.update("update public.mensajes set leido_en=now() where postulacion_id=? and autor_id<>? and leido_en is null",id,u);return Map.of("ok",true);}
 @GetMapping("/directas/no-leidos") Map<String,Long> unread(JwtAuthenticationToken token){UUID u=identity.current(token);return Map.of("count",jdbc.queryForObject("select count(*) from public.mensajes_directos m join public.conversaciones_directas c on c.id=m.conversacion_id where (c.cliente_id=? or c.trabajador_id=?) and m.autor_id<>? and m.leido_en is null",Long.class,u,u,u));}
}
