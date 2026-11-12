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
  if(!oficios.existsById(input.oficio_id())||!distritos.existsById(input.distrito_id()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Oficio o distrito inválido");
  Publicacion job=new Publicacion();job.id=UUID.randomUUID();job.clienteId=uid;job.titulo=input.titulo().trim();job.descripcion=input.descripcion().trim();job.oficioId=input.oficio_id();job.distritoId=input.distrito_id();job.fecha=input.fecha();job.pago=input.pago();job.modalidadPago=input.modalidad_pago();job.estado="abierta";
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
 public List<Map<String,Object>> openJobs(){return publicaciones.findByEstadoAndFechaGreaterThanEqualOrderByFechaAsc("abierta",LocalDate.now(ZoneId.of("America/Lima"))).stream().limit(100).map(j->Map.<String,Object>of("id",j.id,"titulo",j.titulo,"descripcion",j.descripcion,"fecha",j.fecha.toString(),"pago",j.pago,"modalidad_pago",j.modalidadPago,"oficio_id",j.oficioId,"distrito_id",j.distritoId,"estado",j.estado)).toList();}
 public Map<String,Object> agenda(UUID uid, LocalDate desde, LocalDate hasta){
  if(desde.isAfter(hasta)||desde.plusDays(31).isBefore(hasta))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Consulta como máximo 31 días");
  var reservas=jdbc.queryForList("""
    select id, titulo, fecha::text as fecha, to_char(hora_inicio,'HH24:MI') as hora_inicio,
    to_char(hora_fin,'HH24:MI') as hora_fin,estado,cliente_id,trabajador_id,publicacion_id,conversacion_id
    from public.reservas_agenda where (cliente_id=? or trabajador_id=?) and fecha between ? and ?
    and estado<>'cancelada' order by fecha,hora_inicio
    """,uid,uid,desde,hasta);
  var ex=externos.findByTrabajadorIdAndFechaBetweenOrderByFechaAscHoraInicioAsc(uid,desde,hasta).stream().filter(t->!"cancelado".equals(t.estado)).map(this::externoDto).toList();
  return Map.of("reservas",reservas,"externos",ex);
 }
 public Map<String,Object> externoDto(TrabajoExterno e){
  Map<String,Object> m=new LinkedHashMap<>();
  m.put("id",e.id);m.put("titulo",e.titulo);m.put("fecha",e.fecha.toString());m.put("hora_inicio",e.horaInicio.toString());m.put("hora_fin",e.horaFin.toString());m.put("lugar",e.lugar);m.put("cliente",e.cliente);m.put("detalles",e.detalles);m.put("estado",e.estado);return m;
 }

 private void setClaims(UUID uid){jdbc.queryForObject("select set_config('request.jwt.claim.sub',?,true)",String.class,uid.toString());}
 private void lockDay(UUID uid,LocalDate fecha){jdbc.query("select pg_advisory_xact_lock(hashtext(?))",rs->null,uid+":"+fecha);}
 private void validateOverlap(UUID uid,ExternoRequest r,UUID id){
  if(r.fecha().isBefore(LocalDate.now(ZoneId.of("America/Lima"))))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"La fecha no puede ser anterior a hoy");
  lockDay(uid,r.fecha());
  if(externos.contarCruces(uid,r.fecha(),r.hora_inicio(),r.hora_fin(),id==null?new UUID(0,0):id)>0)
   throw new ResponseStatusException(HttpStatus.CONFLICT,"Tienes otro trabajo externo en ese horario");
  Long reservados=jdbc.queryForObject("""
     select count(*) from public.reservas_agenda where trabajador_id=? and fecha=? and estado='confirmada'
     and hora_inicio<? and ?<hora_fin
     """,Long.class,uid,r.fecha(),r.hora_fin(),r.hora_inicio());
  if(reservados!=null && reservados>0)throw new ResponseStatusException(HttpStatus.CONFLICT,"Ya tienes una reserva confirmada en ese horario");
 }
 private void apply(TrabajoExterno e, ExternoRequest r){e.titulo=r.titulo().trim();e.fecha=r.fecha();e.horaInicio=r.hora_inicio();e.horaFin=r.hora_fin();e.lugar=r.lugar().trim();e.cliente=r.cliente().trim();e.detalles=r.detalles().trim();}
 @Transactional
 public Map<String,Object> createExternal(UUID uid,ExternoRequest request){
  if(!perfiles.existsById(uid))throw notFound();
  setClaims(uid);validateOverlap(uid,request,null);
  TrabajoExterno e=new TrabajoExterno();e.id=UUID.randomUUID();e.trabajadorId=uid;e.estado="programado";apply(e,request);
  return externoDto(externos.saveAndFlush(e));
 }
 private TrabajoExterno own(UUID uid,UUID id){TrabajoExterno e=externos.findById(id).orElseThrow(this::notFound);if(!uid.equals(e.trabajadorId))throw notFound();return e;}
 @Transactional
 public Map<String,Object> editExternal(UUID uid,UUID id,ExternoRequest request){
  setClaims(uid);TrabajoExterno e=own(uid,id);
  if(!"programado".equals(e.estado))throw new ResponseStatusException(HttpStatus.CONFLICT,"Solo se puede editar un trabajo programado");
  validateOverlap(uid,request,id);apply(e,request);return externoDto(externos.saveAndFlush(e));
 }
 @Transactional
 public Map<String,Object> stateExternal(UUID uid,UUID id,EstadoExternoRequest request){
  setClaims(uid);TrabajoExterno e=own(uid,id);
  if(!"programado".equals(e.estado))throw new ResponseStatusException(HttpStatus.CONFLICT,"El trabajo ya fue finalizado o cancelado");
  e.estado=request.estado();return externoDto(externos.saveAndFlush(e));
 }
 @Transactional
 public void deleteExternal(UUID uid,UUID id){
  setClaims(uid);TrabajoExterno e=own(uid,id);
  if(!"cancelado".equals(e.estado))throw new ResponseStatusException(HttpStatus.CONFLICT,"Solo se eliminan registros cancelados");
  externos.delete(e);externos.flush();
 }
}
