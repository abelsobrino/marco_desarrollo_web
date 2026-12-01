package pe.edu.utp.chambacerca;

import java.util.*;
import java.io.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
class ContractController {
 private final JdbcTemplate jdbc;
 private final Identity identity;
 ContractController(JdbcTemplate jdbc,Identity identity){this.jdbc=jdbc;this.identity=identity;}
 private record Source(String table,String column,String client,String worker,String assigned){}
 private Source source(String type){return switch(type){
  case "publicacion" -> new Source("publicaciones","publicacion_id","cliente_id","trabajador_id","asignada");
  case "ayudante" -> new Source("ayudantes","ayudante_id","trabajador_id","ayudante_seleccionado","asignada");
  case "reserva" -> new Source("reservas_agenda","reserva_id","cliente_id","trabajador_id","confirmada");
  default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Tipo de contratación inválido");};}
 private ResponseStatusException conflict(String message){return new ResponseStatusException(HttpStatus.CONFLICT,message);}
 private Map<String,Object> contract(String type,UUID id,UUID uid,boolean lock){
  Source s=source(type);
  var list=jdbc.queryForList("select id,"+s.client+" as cliente_id,"+s.worker+" as trabajador_id,titulo,fecha,estado,cc_inicio_en from public."+s.table+" where id=? and ("+s.client+"=? or "+s.worker+"=?)"+(type.equals("reserva")?" and conversacion_id is not null and publicacion_id is null":"")+(lock?" for update":""),id,uid,uid);
  if(list.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Contratación no disponible");return list.get(0);
 }
 private boolean reviewed(String type,UUID id,UUID uid){
  boolean exists=Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from cc_private.resenas_verificadas where "+source(type).column+"=? and autor_id=?)",Boolean.class,id,uid));
  return exists || (type.equals("publicacion") && Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public.calificaciones r join public.publicaciones p on p.id=r.publicacion_id and p.estado='finalizada' and p.trabajador_id=r.trabajador_id and p.cliente_id=r.cliente_id where r.publicacion_id=? and r.cliente_id=?)",Boolean.class,id,uid)));
 }
 private Map<String,Object> dto(String type,Map<String,Object> c,UUID uid){
  var out=new LinkedHashMap<>(c);String state=String.valueOf(c.get("estado"));boolean client=uid.equals(c.get("cliente_id"));
  String stage=switch(state){case "abierta","pendiente"->"negociacion";case "cancelada"->"rechazado";case "finalizada"->"finalizado";default->c.get("cc_inicio_en")==null?"contratado":"en_curso";};
  out.put("tipo",type);out.put("progreso",stage);out.put("es_cliente",client);out.put("puede_calificar",state.equals("finalizada")&&c.get("trabajador_id")!=null&&!reviewed(type,(UUID)c.get("id"),uid));return out;
 }
 @GetMapping("/api/contrataciones") List<Map<String,Object>> list(JwtAuthenticationToken token){
  UUID uid=identity.current(token);var list=jdbc.queryForList("select * from cc_private.contratos where cliente_id=? or trabajador_id=? order by fecha desc,id limit 200",uid,uid);
  var result=new ArrayList<Map<String,Object>>();for(var c:list)result.add(dto(String.valueOf(c.get("tipo")),c,uid));
  var pending=jdbc.queryForList("""
   select c.tipo,c.id,c.titulo,c.fecha,c.estado,a.cc_rechazado_en,a.id postulacion_id,c.cliente_id from cc_private.contratos c join public.postulaciones a on c.tipo='publicacion' and c.id=a.publicacion_id
   where a.trabajador_id=? and c.trabajador_id is distinct from ?
   union all select c.tipo,c.id,c.titulo,c.fecha,c.estado,a.cc_rechazado_en,a.id,c.cliente_id from cc_private.contratos c join public.ayudante_postulaciones a on c.tipo='ayudante' and c.id=a.ayudante_id
   where a.trabajador_id=? and c.trabajador_id is distinct from ? order by fecha desc limit 200
   """,uid,uid,uid,uid);
  for(var c:pending){var out=new LinkedHashMap<>(c);out.put("progreso","abierta".equals(c.get("estado"))&&c.get("cc_rechazado_en")==null?"negociacion":"rechazado");out.put("es_cliente",false);out.put("puede_calificar",false);result.add(out);}
  // Carga agrupada: no consulta cada reserva o chat por separado.
  var scheduleRows=jdbc.queryForList("""
   with agenda as (
    select id,publicacion_id,trabajador_id,cliente_id,fecha,hora_inicio,hora_fin,estado,conversacion_id,creado_en from public.reservas_agenda
    union all select id,publicacion_id,trabajador_id,cliente_id,fecha,hora_inicio,hora_fin,estado,null::uuid,creado_en from cc_private.horarios_publicacion where estado<>'confirmada'
   )
   select distinct on (r.publicacion_id is null,coalesce(r.publicacion_id,r.id))
   r.id,r.publicacion_id,r.trabajador_id,r.cliente_id,r.fecha::text fecha,to_char(r.hora_inicio,'HH24:MI') inicio,to_char(r.hora_fin,'HH24:MI') fin,r.estado,r.conversacion_id,p.nombre contacto
   from agenda r join public.perfiles p on p.id=case when r.cliente_id=? then r.trabajador_id else r.cliente_id end
   where (r.cliente_id=? or r.trabajador_id=?)
   order by r.publicacion_id is null,coalesce(r.publicacion_id,r.id),(r.estado='pendiente') desc,(r.estado='confirmada') desc,r.creado_en desc,r.id
   """,uid,uid,uid);
  var schedules=new HashMap<String,Map<String,Object>>();for(var r:scheduleRows)schedules.put(r.get("publicacion_id")==null?"reserva:"+r.get("id"):"publicacion:"+r.get("publicacion_id"),r);
  var chats=new HashMap<String,UUID>();for(var a:jdbc.queryForList("select a.id,a.publicacion_id,a.trabajador_id from public.postulaciones a join public.publicaciones p on p.id=a.publicacion_id where (p.cliente_id=? or a.trabajador_id=?) and exists(select 1 from public.mensajes m where m.postulacion_id=a.id)",uid,uid))chats.put(a.get("publicacion_id")+":"+a.get("trabajador_id"),(UUID)a.get("id"));
  var archived=new HashSet<>(jdbc.queryForList("select id from public.publicaciones where cliente_id=? and cc_archivada_en is not null",UUID.class,uid));
  for(var c:result){
   String type=String.valueOf(c.get("tipo"));UUID id=(UUID)c.get("id");boolean client=Boolean.TRUE.equals(c.get("es_cliente"));
   var h=schedules.get(type+":"+id);if(h!=null)c.put("horario",h);
   if(type.equals("publicacion")){
    c.put("archivada",client&&archived.contains(id));
    UUID peer=client?(UUID)c.get("trabajador_id"):uid;
    if(client&&peer==null&&h!=null)peer=(UUID)h.get("trabajador_id");
    UUID chat=chats.get(id+":"+peer);if(chat!=null)c.put("chat_id",chat);
   }
  }
  result.sort(Comparator.comparing(c->String.valueOf(c.get("fecha")),Comparator.reverseOrder()));return result;
 }
 @PatchMapping("/api/contrataciones/{tipo}/{id}/progreso") @Transactional Map<String,Object> progress(@PathVariable String tipo,@PathVariable UUID id,JwtAuthenticationToken token,@RequestBody Map<String,String> body){
  UUID uid=identity.current(token);DatabaseActor.set(jdbc,token);Source s=source(tipo);var c=contract(tipo,id,uid,true);
  if(!uid.equals(c.get("cliente_id")))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Solo el contratante puede marcar el progreso");
  String action=body.get("accion");if(!s.assigned.equals(c.get("estado"))||c.get("trabajador_id")==null)throw conflict("La contratación no está activa");
  if("iniciar".equals(action)&&c.get("cc_inicio_en")==null){
   if(!Boolean.TRUE.equals(jdbc.queryForObject("select ?::date <= (now() at time zone 'America/Lima')::date",Boolean.class,c.get("fecha"))))throw conflict("Todavía no llega la fecha acordada");
   jdbc.update("update public."+s.table+" set cc_inicio_en=now() where id=?",id);
  }else if("finalizar".equals(action)&&c.get("cc_inicio_en")!=null){
   jdbc.update("update public."+s.table+" set estado='finalizada' where id=?",id);
   if(tipo.equals("publicacion"))jdbc.update("update public.reservas_agenda set estado='finalizada' where publicacion_id=? and estado='confirmada'",id);
  }else throw conflict("La transición de estado no está disponible");
  jdbc.update("insert into public.notificaciones(id,usuario_id,titulo,detalle,leida,creada_en) values(gen_random_uuid(),?,?,?,false,now())",c.get("trabajador_id"),"iniciar".equals(action)?"Trabajo en curso":"Trabajo finalizado",String.valueOf(c.get("titulo")));
  return dto(tipo,contract(tipo,id,uid,false),uid);
 }
 @PatchMapping("/api/contrataciones/{tipo}/{id}/postulantes/{postulacion}/rechazar") @Transactional Map<String,Boolean> reject(@PathVariable String tipo,@PathVariable UUID id,@PathVariable UUID postulacion,JwtAuthenticationToken token){
  UUID uid=identity.current(token);DatabaseActor.set(jdbc,token);var c=contract(tipo,id,uid,true);
  if(!uid.equals(c.get("cliente_id")))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
  if(!"abierta".equals(c.get("estado"))||!Set.of("publicacion","ayudante").contains(tipo))throw conflict("La negociación ya terminó");
  String table=tipo.equals("publicacion")?"postulaciones":"ayudante_postulaciones",fk=tipo.equals("publicacion")?"publicacion_id":"ayudante_id";
  UUID peer=jdbc.query("update public."+table+" set cc_rechazado_en=now() where id=? and "+fk+"=? and cc_rechazado_en is null returning trabajador_id",(rs,n)->(UUID)rs.getObject(1),postulacion,id).stream().findFirst().orElseThrow(()->conflict("Propuesta no disponible"));
  if(tipo.equals("publicacion")){
   jdbc.update("update cc_private.horarios_publicacion set estado='cancelada' where publicacion_id=? and trabajador_id=? and estado='pendiente'",id,peer);
   jdbc.update("update public.reservas_agenda set estado='cancelada' where publicacion_id=? and trabajador_id=? and estado='pendiente'",id,peer);
  }
  jdbc.update("insert into public.notificaciones(id,usuario_id,titulo,detalle,leida,creada_en) values(gen_random_uuid(),?,?,?,false,now())",peer,"Propuesta rechazada",String.valueOf(c.get("titulo")));return Map.of("ok",true);
 }
 @PostMapping(value="/api/contrataciones/{tipo}/{id}/resena",consumes=MediaType.MULTIPART_FORM_DATA_VALUE) @Transactional @ResponseStatus(HttpStatus.CREATED)
 Map<String,Object> review(@PathVariable String tipo,@PathVariable UUID id,JwtAuthenticationToken token,@RequestParam int puntuacion,@RequestParam String comentario,@RequestParam(value="fotos",required=false) List<MultipartFile> fotos,@RequestParam(defaultValue="false") boolean autorizaFotos){
  UUID uid=identity.current(token);DatabaseActor.set(jdbc,token);Source s=source(tipo);var c=contract(tipo,id,uid,true);
  if(!"finalizada".equals(c.get("estado"))||c.get("trabajador_id")==null)throw conflict("Solo puedes calificar un servicio finalizado");
  if(reviewed(tipo,id,uid))throw conflict("Ya registraste tu calificación");
  if(puntuacion<1||puntuacion>5||comentario==null||comentario.strip().length()<5||comentario.strip().length()>1000)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Calificación o comentario inválido");
  boolean client=uid.equals(c.get("cliente_id"));var files=fotos==null?List.<MultipartFile>of():fotos.stream().filter(f->!f.isEmpty()).toList();
  if(files.size()>5||files.stream().mapToLong(MultipartFile::getSize).sum()>5242880||(!files.isEmpty()&&(!client||!autorizaFotos)))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Solo el cliente puede publicar hasta cinco fotos autorizadas (5 MB en total)");
  var images=files.stream().map(ContractController::cleanImage).toList();
  UUID review=jdbc.queryForObject("insert into cc_private.resenas_verificadas("+s.column+",autor_id,destinatario_id,rol_destinatario,puntuacion,comentario) values(?,?,?,?,?,?) returning id",UUID.class,id,uid,c.get(client?"trabajador_id":"cliente_id"),client?"trabajador":"cliente",puntuacion,comentario.strip());
  for(int i=0;i<images.size();i++)jdbc.update("insert into cc_private.resena_fotos(resena_id,orden,contenido) values(?,?,?)",review,i+1,images.get(i));
  jdbc.update("insert into public.notificaciones(id,usuario_id,titulo,detalle,leida,creada_en) values(gen_random_uuid(),?,?,?,false,now())",c.get(client?"trabajador_id":"cliente_id"),"Nueva calificación", "Recibiste una calificación por: "+c.get("titulo"));
  return Map.of("ok",true,"id",review);
 }
 static byte[] cleanImage(MultipartFile file){
  if(file.getSize()>2097152)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Cada foto debe pesar como máximo 2 MB");
  try(InputStream raw=file.getInputStream();ImageInputStream input=ImageIO.createImageInputStream(raw)){
   if(input==null)throw new IOException();Iterator<ImageReader> readers=ImageIO.getImageReaders(input);if(!readers.hasNext())throw new IOException();ImageReader reader=readers.next();
   try{reader.setInput(input,true,true);String format=reader.getFormatName();int w=reader.getWidth(0),h=reader.getHeight(0);if(!Set.of("JPEG","PNG").contains(format.toUpperCase(Locale.ROOT))||w<1||h<1||w>4096||h>4096||(long)w*h>12000000)throw new IOException();
    BufferedImage image=reader.read(0);double scale=Math.min(1,1600.0/Math.max(w,h));BufferedImage cleaned=new BufferedImage(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)),BufferedImage.TYPE_INT_RGB);var g=cleaned.createGraphics();try{g.setColor(java.awt.Color.WHITE);g.fillRect(0,0,cleaned.getWidth(),cleaned.getHeight());g.drawImage(image,0,0,cleaned.getWidth(),cleaned.getHeight(),null);}finally{g.dispose();}ByteArrayOutputStream out=new ByteArrayOutputStream();if(!ImageIO.write(cleaned,"jpeg",out)||out.size()>2097152)throw new IOException();return out.toByteArray();
   }finally{reader.dispose();}
  }catch(IOException|RuntimeException ex){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Foto inválida. Usa JPEG o PNG de hasta 2 MB y 12 megapíxeles");}
 }
 @GetMapping("/api/resenas/foto/{id}") ResponseEntity<byte[]> photo(@PathVariable UUID id){
  var rows=jdbc.query("select f.contenido from cc_private.resena_fotos f join cc_private.resenas_trabajador r on r.id=f.resena_id join public.perfiles p on p.id=r.trabajador_id where f.id=? and p.ofrece_servicios and exists(select 1 from public.app_user_roles a where a.usuario_id=p.id and a.activo and a.rol<>'ADMIN')",(rs,n)->rs.getBytes(1),id);
  if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff").body(rows.get(0));
 }
 @GetMapping("/api/contrataciones/reputacion") Map<String,Object> ownReputation(JwtAuthenticationToken token){UUID id=identity.current(token);var m=new LinkedHashMap<>(reputation(id));m.put("cliente",jdbc.queryForList("select puntuacion,comentario,creado_en from cc_private.resenas_verificadas where destinatario_id=? and rol_destinatario='cliente' order by creado_en desc limit 30",id));return m;}
 @GetMapping("/api/resenas/reputacion/{id}") Map<String,Object> publicReputation(@PathVariable UUID id){if(!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public.perfiles p join public.app_user_roles r on r.usuario_id=p.id where p.id=? and p.ofrece_servicios and r.activo and r.rol<>'ADMIN')",Boolean.class,id)))throw new ResponseStatusException(HttpStatus.NOT_FOUND);return reputation(id);}
 private Map<String,Object> reputation(UUID id){var m=new LinkedHashMap<>(jdbc.queryForMap("select completados,cancelados,total_resenas,promedio,cumplimiento from cc_private.reputacion where id=?",id));m.put("nivel",ReputationRules.level(((Number)m.get("completados")).longValue(),((Number)m.get("total_resenas")).longValue(),((Number)m.get("promedio")).doubleValue(),m.get("cumplimiento") instanceof Number n?n.doubleValue():0));return m;}
}
