package pe.edu.utp.chambacerca;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;

record MensajeRequest(@NotBlank @Size(max=2000) String contenido){}
@RestController @RequestMapping("/api")
public class CommunicationController {
 private final JdbcTemplate jdbc; private final Identity identity;
 CommunicationController(JdbcTemplate jdbc,Identity identity){this.jdbc=jdbc;this.identity=identity;}
 @GetMapping("/resenas/{id}") List<Map<String,Object>> reviews(@PathVariable UUID id){
  Boolean visible=jdbc.queryForObject("select exists(select 1 from public.perfiles p join public.app_user_roles r on r.usuario_id=p.id where p.id=? and p.ofrece_servicios and r.activo and r.rol<>'ADMIN')",Boolean.class,id);
  if(!Boolean.TRUE.equals(visible))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Perfil no disponible");
  return reviewsFor(id);
 }
 @GetMapping("/perfiles/me/resenas") List<Map<String,Object>> myReviews(JwtAuthenticationToken token){return reviewsFor(identity.current(token));}
 private List<Map<String,Object>> reviewsFor(UUID id){
  return jdbc.queryForList("""
   select r.origen,r.puntuacion,r.comentario,r.creado_en,
    coalesce((select string_agg(f.id::text,',' order by f.orden) from cc_private.resena_fotos f where f.resena_id=r.id),'') as fotos
   from cc_private.resenas_trabajador r where r.trabajador_id=?
   order by r.creado_en desc limit 100
   """,id);
 }
 @GetMapping("/notificaciones") List<Map<String,Object>> notifications(JwtAuthenticationToken token){
  return jdbc.queryForList("select id,titulo,detalle,leida,creada_en,cc_tipo,cc_objetivo from public.notificaciones where usuario_id=? order by creada_en desc limit 60",identity.current(token));
 }
 @PatchMapping("/notificaciones/{id}/leida") @Transactional Map<String,Boolean> readOne(JwtAuthenticationToken token,@PathVariable UUID id){
  jdbc.update("update public.notificaciones set leida=true where id=? and usuario_id=?",id,identity.current(token));return Map.of("ok",true);
 }
 @PostMapping("/notificaciones/leer-todas") @Transactional Map<String,Boolean> readAll(JwtAuthenticationToken token){
  jdbc.update("update public.notificaciones set leida=true where usuario_id=? and leida=false",identity.current(token));return Map.of("ok",true);
 }
 @GetMapping("/chats/postulaciones") List<Map<String,Object>> jobInbox(JwtAuthenticationToken token){
  UUID uid=identity.current(token);
  return jdbc.queryForList("""
   select po.id as conversacion_id,
   case when po.trabajador_id=? then pub.cliente_id else po.trabajador_id end as persona_id,
   perfil.nombre, pub.titulo, pub.id as publicacion_id, pub.fecha::text as fecha, pub.estado, pub.cliente_id, po.precio_propuesto,pub.pago,
   (pub.estado in ('finalizada','cancelada') or po.cc_rechazado_en is not null or (pub.trabajador_id is not null and pub.trabajador_id<>po.trabajador_id)) as archivado,
   ultimo.contenido as ultimo_mensaje,
   ultimo.creado_en as ultima_fecha,
   (select count(*) from public.mensajes mm where mm.postulacion_id=po.id and mm.autor_id<>? and mm.leido_en is null) as no_leidos
   from public.postulaciones po
   join public.publicaciones pub on pub.id=po.publicacion_id
   join public.perfiles perfil on perfil.id=case when po.trabajador_id=? then pub.cliente_id else po.trabajador_id end
   join lateral(select contenido,creado_en from public.mensajes mm where mm.postulacion_id=po.id order by creado_en desc limit 1) ultimo on true
   where po.trabajador_id=? or pub.cliente_id=?
   order by ultima_fecha desc limit 100
   """,uid,uid,uid,uid,uid);
 }
 @GetMapping("/directas") List<Map<String,Object>> direct(JwtAuthenticationToken token){
  UUID u=identity.current(token);
  return jdbc.queryForList("""
   select c.id,c.cliente_id,c.trabajador_id,c.creado_en,p.nombre,p.id as persona_id,
   (exists(select 1 from public.reservas_agenda r where r.conversacion_id=c.id) and not exists(select 1 from public.reservas_agenda r where r.conversacion_id=c.id and r.estado in ('pendiente','confirmada'))) as archivado,
   (select r.titulo from public.reservas_agenda r where r.conversacion_id=c.id order by r.creado_en desc limit 1) as titulo,
   (select count(*) from public.mensajes_directos m where m.conversacion_id=c.id and m.autor_id<>? and m.leido_en is null) as no_leidos
   from public.conversaciones_directas c
   join public.perfiles p on p.id=case when c.cliente_id=? then c.trabajador_id else c.cliente_id end
   where c.cliente_id=? or c.trabajador_id=? order by c.creado_en desc limit 100
   """,u,u,u,u);
 }
 private void member(UUID uid,UUID cid){
  Boolean yes=jdbc.queryForObject("select exists(select 1 from public.conversaciones_directas where id=? and (cliente_id=? or trabajador_id=?))",Boolean.class,cid,uid,uid);
  if(!Boolean.TRUE.equals(yes))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Conversación no disponible");
 }
 @GetMapping("/directas/{id}/mensajes") @Transactional List<Map<String,Object>> messages(JwtAuthenticationToken token,@PathVariable UUID id){
  UUID uid=identity.current(token);member(uid,id);
  jdbc.update("update public.mensajes_directos set leido_en=now() where conversacion_id=? and autor_id<>? and leido_en is null",id,uid);
  return jdbc.queryForList("select id,autor_id,contenido,creado_en,leido_en from public.mensajes_directos where conversacion_id=? order by creado_en asc limit 500",id);
 }
 @PostMapping("/directas/{id}/mensajes") @ResponseStatus(HttpStatus.CREATED) @Transactional Map<String,Boolean> send(JwtAuthenticationToken token,@PathVariable UUID id,@Valid @RequestBody MensajeRequest req){
  UUID uid=identity.current(token);member(uid,id);
  jdbc.update("insert into public.mensajes_directos(id,conversacion_id,autor_id,contenido) values(gen_random_uuid(),?,?,?)",id,uid,req.contenido().trim());
  return Map.of("ok",true);
 }
}
