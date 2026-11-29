package pe.edu.utp.chambacerca;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

record AyudanteInput(@NotBlank @Size(min=5,max=120) String titulo,
 @NotBlank @Size(min=20,max=4000) String descripcion,
 @NotNull Integer oficio_id,@NotNull Integer distrito_id,
 @NotNull LocalDate fecha, java.time.LocalTime hora_requerida,
 @NotNull @DecimalMin("0.01") @DecimalMax("99999999.99") BigDecimal pago,
 @NotBlank String modalidad_pago){}
record AyudantePostulacion(@NotBlank @Size(min=5,max=1000) String mensaje){}
record AyudanteEstado(@NotBlank String estado){}

@RestController @RequestMapping("/api/trabajador/ayudantes")
class AyudanteController {
 private final JdbcTemplate jdbc;
 private final OperationPermits permits;
 AyudanteController(JdbcTemplate jdbc,OperationPermits permits){this.jdbc=jdbc;this.permits=permits;}
 private UUID user(JwtAuthenticationToken token){return UUID.fromString(token.getName());}
 @GetMapping List<Map<String,Object>> available(JwtAuthenticationToken token){
  return jdbc.queryForList("""
   select a.id,a.trabajador_id,a.titulo,a.descripcion,a.oficio_id,a.distrito_id,a.fecha::text as fecha,to_char(a.hora_requerida,'HH24:MI:SS') as hora_requerida,
    a.pago,a.modalidad_pago,a.estado,coalesce(p.nombre,'Trabajador') as solicitante,
    exists(select 1 from public.ayudante_postulaciones po where po.ayudante_id=a.id and po.trabajador_id=?) as postulado
   from public.ayudantes a left join public.perfiles p on p.id=a.trabajador_id
   where a.estado='abierta' and a.trabajador_id<>? and
   """+JobDeadline.OPEN_SQL+" and (exists(select 1 from public.ayudante_postulaciones po where po.ayudante_id=a.id and po.trabajador_id=?) or exists(select 1 from public.perfil_oficios s join public.oficios m on m.id=s.oficio_id join public.oficios o on o.id=a.oficio_id where s.perfil_id=? and m.activo and o.activo and "+ApplicationRules.MATCH+")) order by postulado,a.fecha,a.hora_requerida nulls last,a.id",user(token),user(token),user(token),user(token));
 }
 @GetMapping("/mias") List<Map<String,Object>> mine(JwtAuthenticationToken token){
  return jdbc.queryForList("select * from public.ayudantes where trabajador_id=? order by creado_en desc limit 100",user(token));
 }
 @GetMapping("/postulaciones/mias") List<Map<String,Object>> myApplications(JwtAuthenticationToken token){
  return jdbc.queryForList("""
   select p.id,p.mensaje,p.creado_en,p.ayudante_id,a.titulo,a.descripcion,a.oficio_id,
    a.distrito_id,a.fecha::text as fecha,to_char(a.hora_requerida,'HH24:MI:SS') as hora_requerida,a.pago,a.modalidad_pago,a.estado,a.ayudante_seleccionado
   from public.ayudante_postulaciones p join public.ayudantes a on a.id=p.ayudante_id
   where p.trabajador_id=? order by p.creado_en desc limit 100
   """,user(token));
 }
 @PostMapping @Transactional @ResponseStatus(HttpStatus.CREATED)
 Map<String,Object> create(JwtAuthenticationToken token,@RequestHeader(value="X-Operation-Permit",required=false) String permit,@Valid @RequestBody AyudanteInput body){
  permits.consume(token,"ayudante",permit);
  JobDeadline.requireFuture(body.fecha(),body.hora_requerida());
  if(!Set.of("Por trabajo","Por día","Por hora").contains(body.modalidad_pago()))
   throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Modalidad inválida");
  CatalogRules.validate(jdbc,body.oficio_id(),body.distrito_id());
  UUID id=UUID.randomUUID();
  jdbc.update("""
   insert into public.ayudantes(id,trabajador_id,titulo,descripcion,oficio_id,distrito_id,fecha,hora_requerida,pago,modalidad_pago)
   values(?,?,?,?,?,?,?,?,?,?)
   """,id,user(token),body.titulo().trim(),body.descripcion().trim(),body.oficio_id(),body.distrito_id(),body.fecha(),body.hora_requerida(),body.pago(),body.modalidad_pago());
  return Map.of("id",id,"ok",true);
 }
 @PostMapping("/{id}/postulaciones") @Transactional
 Map<String,Object> apply(JwtAuthenticationToken token,@PathVariable UUID id,@Valid @RequestBody AyudantePostulacion body){
  UUID uid=user(token);
  DatabaseActor.set(jdbc,token);
  var check=jdbc.queryForList("select trabajador_id,oficio_id from public.ayudantes where id=? and estado='abierta' and "+JobDeadline.OPEN_SQL+" for update",id);
  if(check.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Solicitud no disponible");
  if(uid.equals(check.get(0).get("trabajador_id")))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"No puedes postularte a tu solicitud");
  ApplicationRules.requireEligible(jdbc,uid,((Number)check.get(0).get("oficio_id")).intValue());
  String message=ApplicationRules.message(body.mensaje());
  Long count=jdbc.queryForObject("select count(*) from public.ayudante_postulaciones where ayudante_id=? and trabajador_id=?",Long.class,id,uid);
  if(count!=null&&count>0)throw new ResponseStatusException(HttpStatus.CONFLICT,"Ya enviaste una propuesta");
  jdbc.update("insert into public.ayudante_postulaciones(id,ayudante_id,trabajador_id,mensaje) values(?,?,?,?)",
   UUID.randomUUID(),id,uid,message);
  return Map.of("ok",true);
 }
 @GetMapping("/{id}/postulaciones")
 List<Map<String,Object>> applicants(JwtAuthenticationToken token,@PathVariable UUID id){
  UUID uid=user(token);
  Long count=jdbc.queryForObject("select count(*) from public.ayudantes where id=? and trabajador_id=?",Long.class,id,uid);
  if(count==null||count==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  return jdbc.queryForList("""
   select a.id,a.trabajador_id,a.mensaje,a.creado_en,a.cc_rechazado_en,coalesce(p.nombre,'Trabajador') as nombre
   from public.ayudante_postulaciones a left join public.perfiles p on p.id=a.trabajador_id
   where a.ayudante_id=? order by a.creado_en desc
   """,id);
 }
 @PatchMapping("/{id}/estado") @Transactional
 Map<String,Object> change(JwtAuthenticationToken token,@PathVariable UUID id,@Valid @RequestBody AyudanteEstado data){
  if(!Set.of("cancelada").contains(data.estado()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Estado no permitido");
  int n=jdbc.update("update public.ayudantes set estado=? where id=? and trabajador_id=? and estado in ('abierta','asignada')",
   data.estado(),id,user(token));
  if(n==0)throw new ResponseStatusException(HttpStatus.CONFLICT,"No se puede cambiar el estado");
  return Map.of("ok",true);
 }
 @PostMapping("/{id}/seleccionar/{postulacionId}") @Transactional
 Map<String,Object> select(JwtAuthenticationToken token,@PathVariable UUID id,@PathVariable UUID postulacionId){
  UUID owner=user(token);
  var rows=jdbc.query("""
   select p.trabajador_id from public.ayudante_postulaciones p
   join public.ayudantes a on a.id=p.ayudante_id where p.id=? and a.id=? and a.trabajador_id=? and a.estado='abierta' and p.cc_rechazado_en is null
   """,(rs,n)->(UUID)rs.getObject(1),postulacionId,id,owner);
  if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.CONFLICT,"Propuesta no disponible");
  int n=jdbc.update("update public.ayudantes set ayudante_seleccionado=?,estado='asignada' where id=? and estado='abierta'",rows.get(0),id);
  if(n==0)throw new ResponseStatusException(HttpStatus.CONFLICT,"La solicitud ya fue asignada");
  jdbc.update("insert into public.notificaciones(id,usuario_id,titulo,detalle,leida,creada_en) values(?,?,?,?,false,now())",
   UUID.randomUUID(),rows.get(0),"Tu propuesta fue aceptada","Te han seleccionado como ayudante. Contacta al solicitante para coordinar el trabajo.");
  return Map.of("ok",true);
 }
}
