package pe.edu.utp.chambacerca;
import java.time.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ChambaService {
 private final PerfilRepository perfiles;
 private final PublicacionRepository publicaciones;
 private final ExternoRepository externos;
 private final DistritoRepository distritos;
 private final OficioRepository oficios;
 private final JdbcTemplate jdbc;
 private final ObjectMapper mapper;
 ChambaService(PerfilRepository p,PublicacionRepository j,ExternoRepository e,DistritoRepository d,OficioRepository o,JdbcTemplate t,ObjectMapper mapper){perfiles=p;publicaciones=j;externos=e;distritos=d;oficios=o;jdbc=t;this.mapper=mapper;}
 private ResponseStatusException notFound(){return new ResponseStatusException(HttpStatus.NOT_FOUND,"Registro no encontrado");}
 @Transactional
 public Map<String,Object> updateProfile(UUID uid, PerfilRequest input){
  Perfil p=perfiles.findById(uid).orElseThrow(this::notFound);
  if(!distritos.existsById(input.distrito_id()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Distrito no válido");
  if(input.foto_path()!=null && !input.foto_path().isBlank() && !input.foto_path().startsWith(uid+"/"))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"La foto no pertenece al usuario");
  p.distritoId=input.distrito_id();p.presentacion=input.presentacion().trim();p.ofreceServicios=input.ofrece_servicios();p.fotoPath=input.foto_path();
  perfiles.save(p);
  return Map.of("ok",true);
 }
 @Transactional
 public Map<String,Object> publish(UUID uid, PublicacionRequest input){
  if(!perfiles.existsById(uid))throw notFound();
  CatalogRules.validate(jdbc,input.oficio_id(),input.distrito_id());
  JobDeadline.requireFuture(input.fecha(),input.hora_requerida());
  Publicacion job=new Publicacion();job.id=UUID.randomUUID();job.clienteId=uid;job.titulo=input.titulo().trim();job.descripcion=input.descripcion().trim();job.oficioId=input.oficio_id();job.distritoId=input.distrito_id();job.fecha=input.fecha();job.horaRequerida=input.hora_requerida();job.pago=input.pago();job.modalidadPago=input.modalidad_pago();job.estado="abierta";
  publicaciones.saveAndFlush(job);
  var images=input.imagen_paths()==null?java.util.List.<String>of():input.imagen_paths();
  for(String path:images){
   if(path==null||!path.matches("^"+uid.toString()+"/[a-f0-9-]{36}\\.(jpg|jpeg|png|webp)$"))
    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Ruta de imagen inválida");
  }
  try{jdbc.update("update public.publicaciones set precio_negociable=?,imagen_paths=?::jsonb where id=?",
    input.precio_negociable(),mapper.writeValueAsString(images),job.id);}
  catch(com.fasterxml.jackson.core.JsonProcessingException ex){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Imágenes inválidas");}
  return Map.of("id",job.id,"estado",job.estado);
 }
 public List<Map<String,Object>> openJobs(){return jdbc.queryForList("select id,titulo,descripcion,fecha::text as fecha,to_char(hora_requerida,'HH24:MI') as hora_requerida,pago,modalidad_pago,oficio_id,distrito_id,estado from public.publicaciones where estado='abierta' and "+JobDeadline.OPEN_SQL+" order by fecha,hora_requerida nulls last,id limit 100");}
 public Map<String,Object> agenda(UUID uid, LocalDate desde, LocalDate hasta){
  if(desde.isAfter(hasta)||desde.plusDays(31).isBefore(hasta))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Consulta como máximo 31 días");
  var reservas=jdbc.queryForList("""
    select id, titulo, fecha::text as fecha, to_char(hora_inicio,'HH24:MI') as hora_inicio,
    to_char(hora_fin,'HH24:MI') as hora_fin,estado,cliente_id,trabajador_id,publicacion_id,conversacion_id,
    (estado='confirmada' and cc_inicio_en is null and exists(select 1 from public.publicaciones p where p.id=reservas_agenda.publicacion_id and p.estado='asignada' and p.cc_inicio_en is null and p.cliente_id=reservas_agenda.cliente_id and p.trabajador_id=reservas_agenda.trabajador_id)) as puede_cancelar_publicacion
    from public.reservas_agenda where (cliente_id=? or trabajador_id=?) and fecha between ? and ?
    and estado<>'cancelada'
    union all
    select id,titulo,fecha::text,to_char(hora_inicio,'HH24:MI'),to_char(hora_fin,'HH24:MI'),estado,cliente_id,trabajador_id,publicacion_id,null::uuid,false
    from cc_private.horarios_publicacion where (cliente_id=? or trabajador_id=?) and fecha between ? and ? and estado='pendiente'
    order by fecha,hora_inicio
    """,uid,uid,desde,hasta,uid,uid,desde,hasta);
  var ex=externos.findByTrabajadorIdAndFechaBetweenOrderByFechaAscHoraInicioAsc(uid,desde,hasta).stream().filter(t->!"cancelado".equals(t.estado)).map(this::externoDto).toList();
  return Map.of("reservas",reservas,"externos",ex);
 }
 public Map<String,Object> externoDto(TrabajoExterno e){
  Map<String,Object> m=new LinkedHashMap<>();
  m.put("id",e.id);m.put("titulo",e.titulo);m.put("fecha",e.fecha.toString());m.put("hora_inicio",e.horaInicio.toString());m.put("hora_fin",e.horaFin.toString());m.put("lugar",e.lugar);m.put("cliente",e.cliente);m.put("detalles",e.detalles);m.put("estado",e.estado);return m;
 }


 private void validateOverlap(UUID uid,ExternoRequest r,UUID id){
  if(r.fecha().isBefore(LocalDate.now(ZoneId.of("America/Lima"))))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"La fecha no puede ser anterior a hoy");
  AgendaRules.requireExternal(jdbc,uid,r.fecha(),r.hora_inicio(),r.hora_fin(),id);
 }
 private void apply(TrabajoExterno e, ExternoRequest r){e.titulo=r.titulo().trim();e.fecha=r.fecha();e.horaInicio=r.hora_inicio();e.horaFin=r.hora_fin();e.lugar=r.lugar().trim();e.cliente=r.cliente().trim();e.detalles=r.detalles().trim();}
 @Transactional
 public Map<String,Object> createExternal(org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken token,ExternoRequest request){
  UUID uid=UUID.fromString(token.getToken().getSubject());
  DatabaseActor.set(jdbc,token);
  if(!perfiles.existsById(uid))throw notFound();
  validateOverlap(uid,request,null);
  TrabajoExterno e=new TrabajoExterno();e.id=UUID.randomUUID();e.trabajadorId=uid;e.estado="programado";apply(e,request);
  return saveExternal(e);
 }
 private Map<String,Object> saveExternal(TrabajoExterno e){
  try{return externoDto(externos.saveAndFlush(e));}
  catch(org.springframework.dao.DataAccessException ex){
   String state=null, constraint=null;
   for(Throwable cause=ex;cause!=null;cause=cause.getCause()){
    if(cause instanceof org.hibernate.exception.ConstraintViolationException cv)constraint=cv.getConstraintName();
    if(cause instanceof java.sql.SQLException sql){state=sql.getSQLState();break;}
   }
   if(state==null)throw ex;
   org.slf4j.LoggerFactory.getLogger(ChambaService.class).warn("Agenda externa: PostgreSQL rechazó escritura, SQLSTATE={}, restricción={}",state,constraint!=null&&constraint.matches("[a-zA-Z0-9_.-]{1,120}")?constraint:"no identificada");
   String message=switch(state){
    case "23P01" -> "cc_agenda_gap_15".equals(constraint) ? AgendaRules.MESSAGE : "El horario entra en conflicto con una reserva registrada en la base de datos";
    case "23505" -> "La base de datos detectó un registro duplicado";
    case "23514", "P0001" -> "Una regla de la base de datos rechazó el compromiso. Si el horario está libre, revisa las restricciones de agenda";
    case "23503" -> "No se encontró una referencia requerida para el compromiso";
    case "23502" -> "Falta un dato requerido por la base de datos";
    case "42501" -> "La base de datos no autorizó el registro en tu agenda";
    default -> "No se pudo guardar el compromiso por una restricción de la base de datos";
   };
   throw new ResponseStatusException("42501".equals(state)?HttpStatus.FORBIDDEN:HttpStatus.CONFLICT,message+" ("+state+")",ex);
  }
 }
 private TrabajoExterno own(UUID uid,UUID id){TrabajoExterno e=externos.findById(id).orElseThrow(this::notFound);if(!uid.equals(e.trabajadorId))throw notFound();return e;}
 @Transactional
 public Map<String,Object> editExternal(org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken token,UUID id,ExternoRequest request){
  UUID uid=UUID.fromString(token.getToken().getSubject());
  DatabaseActor.set(jdbc,token);
  TrabajoExterno e=own(uid,id);
  if(!"programado".equals(e.estado))throw new ResponseStatusException(HttpStatus.CONFLICT,"Solo se puede editar un trabajo programado");
  validateOverlap(uid,request,id);apply(e,request);return saveExternal(e);
 }
 @Transactional
 public Map<String,Object> stateExternal(org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken token,UUID id,EstadoExternoRequest request){
  UUID uid=UUID.fromString(token.getToken().getSubject());
  DatabaseActor.set(jdbc,token);
  TrabajoExterno e=own(uid,id);
  if(!"programado".equals(e.estado))throw new ResponseStatusException(HttpStatus.CONFLICT,"El trabajo ya fue finalizado o cancelado");
  e.estado=request.estado();return saveExternal(e);
 }
 @Transactional
 public void deleteExternal(org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken token,UUID id){
  UUID uid=UUID.fromString(token.getToken().getSubject());
  DatabaseActor.set(jdbc,token);
  TrabajoExterno e=own(uid,id);
  if(!"cancelado".equals(e.estado))throw new ResponseStatusException(HttpStatus.CONFLICT,"Solo se eliminan registros cancelados");
  externos.delete(e);externos.flush();
 }
}
