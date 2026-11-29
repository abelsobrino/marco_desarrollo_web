package pe.edu.utp.chambacerca;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

record OficioAdminInput(@NotBlank @Size(min=3,max=90) String nombre,boolean activo,@NotNull Integer categoria_id){}
record CategoriaAdminInput(@NotBlank @Size(min=3,max=80) String nombre,boolean activo){}
record EstadoCuentaInput(boolean activo){}
record PlantillaAdminInput(@NotBlank @Size(min=4,max=120) String titulo,
 @NotBlank @Size(min=10,max=1000) String detalle, boolean activa){}
record AvisoAdminInput(@NotNull Long plantilla_id){}
record ModerarInput(@NotBlank @Size(min=10,max=500) String motivo){}

@RestController @RequestMapping("/api/admin")
class AdminController {
 private final JdbcTemplate jdbc;
 private final String supabaseUrl,serviceKey;
 private final HttpClient adminHttp=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build();
 AdminController(JdbcTemplate jdbc,@Value("${app.supabase-url}")String base,
 @Value("${SUPABASE_SERVICE_ROLE_KEY:}")String serviceKey){
  this.jdbc=jdbc;this.supabaseUrl=base.replaceAll("/+$","");this.serviceKey=serviceKey;
 }
 private void existsUser(UUID id){
  Long total=jdbc.queryForObject("select count(*) from public.app_user_roles where usuario_id=? and rol<>'ADMIN'",Long.class,id);
  if(total==null||total==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Usuario no encontrado");
 }
 @GetMapping("/resumen") Map<String,Object> summary(){
  var summary=new LinkedHashMap<String,Object>();
  summary.put("usuarios",jdbc.queryForObject("select count(*) from public.app_user_roles where rol<>'ADMIN'",Long.class));
  summary.put("activos",jdbc.queryForObject("select count(*) from public.app_user_roles where activo=true and rol<>'ADMIN'",Long.class));
  summary.put("trabajadores",jdbc.queryForObject("select count(*) from public.app_user_roles where rol='TRABAJADOR'",Long.class));
  summary.put("clientes",jdbc.queryForObject("select count(*) from public.app_user_roles where rol='CLIENTE'",Long.class));
  summary.put("oficios",jdbc.queryForObject("select count(*) from public.oficios o join public.oficios g on g.categoria_id=o.categoria_id and g.es_general where o.activo and g.activo and not o.es_general",Long.class));
  summary.put("solicitudes",jdbc.queryForObject("select count(*) from public.publicaciones",Long.class));
  summary.put("contrataciones",jdbc.queryForObject("select count(*) from public.publicaciones where estado in ('asignada','finalizada')",Long.class));
  summary.put("ayudantes",jdbc.queryForObject("select count(*) from public.ayudantes",Long.class));
  return summary;
 }
 @GetMapping("/usuarios") List<Map<String,Object>> users(@RequestParam(defaultValue="") String buscar){
  String term="%"+buscar.trim().toLowerCase(Locale.ROOT).replace("%","\\%").replace("_","\\_")+"%";
  return jdbc.queryForList("""
   select r.usuario_id as id, coalesce(p.nombre,'Sin nombre') as nombre, u.email, r.rol,
   r.activo,r.bloqueado_login,r.intentos_fallidos,
   (p.foto_path is not null and p.foto_path <> '') as tiene_foto,
   (p.distrito_id is not null and length(trim(p.presentacion))>0) as perfil_completo
   from public.app_user_roles r join auth.users u on u.id=r.usuario_id
   left join public.perfiles p on p.id=r.usuario_id
   where r.rol<>'ADMIN' and (lower(coalesce(p.nombre,'')) like ? or lower(u.email) like ?)
   order by u.created_at desc limit 150
   """,term,term);
 }
 @PatchMapping("/usuarios/{id}/estado") @Transactional
 Map<String,Object> state(@PathVariable UUID id,@Valid @RequestBody EstadoCuentaInput input,
  org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken token){
  if(id.toString().equals(token.getName()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"No puedes desactivar tu propia cuenta");
  existsUser(id);
  jdbc.update("update public.app_user_roles set activo=? where usuario_id=? and rol<>'ADMIN'",input.activo(),id);
  return Map.of("ok",true);
 }
 @PostMapping("/usuarios/{id}/desbloquear") @Transactional
 Map<String,Object> unlock(@PathVariable UUID id){
  existsUser(id);
  jdbc.update("update public.app_user_roles set intentos_fallidos=0,bloqueado_login=false where usuario_id=?",id);
  return Map.of("ok",true);
 }
 @DeleteMapping("/usuarios/{id}")
 Map<String,Object> remove(@PathVariable UUID id,@RequestParam String confirmar,
   org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken token){
  if(!"ELIMINAR".equals(confirmar))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Confirmación inválida");
  if(id.toString().equals(token.getName()))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"No puedes eliminarte");
  var roles=jdbc.queryForList("select rol from public.app_user_roles where usuario_id=?",id);
  if(roles.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Cuenta no encontrada");
  if("ADMIN".equals(roles.get(0).get("rol")))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"No se eliminan administradores desde el panel");
  if(serviceKey.isBlank())throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Configura SUPABASE_SERVICE_ROLE_KEY en el servidor para eliminar usuarios");
  try {
   var request=HttpRequest.newBuilder(URI.create(supabaseUrl+"/auth/v1/admin/users/"+id))
    .timeout(Duration.ofSeconds(12)).header("apikey",serviceKey).header("Authorization","Bearer "+serviceKey)
    .DELETE().build();
   var response=adminHttp.send(request,HttpResponse.BodyHandlers.ofString());
   if(response.statusCode()<200||response.statusCode()>=300)
    throw new ResponseStatusException(HttpStatus.CONFLICT,"No se pudo eliminar la cuenta; revisa los registros y relaciones existentes");
   return Map.of("ok",true);
  }catch(ResponseStatusException ex){throw ex;}
   catch(InterruptedException ex){Thread.currentThread().interrupt();throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Eliminación interrumpida");}
   catch(java.io.IOException ex){throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"No hay conexión con Supabase Auth");}
 }
 @GetMapping("/reportes") Map<String,Object> report(){
  return Map.of("porRol",jdbc.queryForList("select rol,count(*) total from public.app_user_roles group by rol order by rol"),
   "porEstado",jdbc.queryForList("select estado,count(*) total from public.publicaciones group by estado order by estado"),
   "porOficio",jdbc.queryForList("select o.nombre,count(p.id) total from public.oficios o left join public.publicaciones p on p.oficio_id=o.id group by o.id,o.nombre order by total desc limit 30"));
 }
 @GetMapping("/oficios") List<Map<String,Object>> trades(){
  return CatalogRules.trades(jdbc,false);
 }
 @GetMapping("/categorias") List<Map<String,Object>> categories(){
  return jdbc.queryForList("""
   select c.id,c.nombre,c.icono,coalesce(g.activo,false) activo
   from public.categorias_oficio c left join public.oficios g on g.categoria_id=c.id and g.es_general
   order by c.id
   """);
 }
 private void catalogLock(){
  // Serializar modificaciones de catálogo, incluida la asignación de IDs sin secuencia de categorías.
  jdbc.execute("lock table public.categorias_oficio in share row exclusive mode");
  jdbc.execute("lock table public.oficios in share row exclusive mode");
 }
 private void categoryName(String name,Integer id){
  if(name.length()<3||name.length()>80)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Nombre de categoría inválido");
  if(Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public.categorias_oficio where lower(trim(nombre))=lower(?) and id<>?)",Boolean.class,name,id==null?-1:id)))
   throw new ResponseStatusException(HttpStatus.CONFLICT,"Ya existe una categoría con ese nombre");
 }
 private void tradeName(String name,Integer id){
  if(name.length()<3||name.length()>90)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Nombre de oficio inválido");
  if(Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public.oficios where (lower(trim(nombre))=lower(?) or lower(trim(especialidad))=lower(?)) and id<>?)",Boolean.class,name,name,id==null?-1:id)))
   throw new ResponseStatusException(HttpStatus.CONFLICT,"Ya existe un oficio con ese nombre");
 }
 @PostMapping("/categorias") @Transactional
 Map<String,Object> createCategory(@Valid @RequestBody CategoriaAdminInput input){
  catalogLock();String name=input.nombre().trim();categoryName(name,null);tradeName(name+" (general)",null);
  Integer id=jdbc.queryForObject("insert into public.categorias_oficio(id,nombre,icono) select coalesce(max(id),0)+1,?,'fa-ellipsis' from public.categorias_oficio returning id",Integer.class,name);
  jdbc.update("insert into public.oficios(nombre,activo,categoria_id,es_general) values(?,?,?,true)",name+" (general)",input.activo(),id);
  return Map.of("id",id,"ok",true);
 }
 @PatchMapping("/categorias/{id}") @Transactional
 Map<String,Object> updateCategory(@PathVariable int id,@Valid @RequestBody CategoriaAdminInput input){
  catalogLock();CatalogRules.category(jdbc,id);String name=input.nombre().trim();categoryName(name,id);
  Integer general=jdbc.queryForObject("select id from public.oficios where categoria_id=? and es_general",Integer.class,id);
  tradeName(name+" (general)",general);
  jdbc.update("update public.categorias_oficio set nombre=? where id=?",name,id);
  jdbc.update("update public.oficios set nombre=?,activo=? where id=?",name+" (general)",input.activo(),general);
  return Map.of("ok",true);
 }
 @PostMapping("/oficios") @Transactional
 Map<String,Object> createTrade(@Valid @RequestBody OficioAdminInput input){
  catalogLock();String name=input.nombre().trim();CatalogRules.category(jdbc,input.categoria_id());tradeName(name,null);
  Integer id=jdbc.queryForObject("insert into public.oficios(nombre,activo,categoria_id,especialidad) values (?,?,?,?) returning id",Integer.class,name,input.activo(),input.categoria_id(),name);
  return Map.of("id",id,"ok",true);
 }
 @PatchMapping("/oficios/{id}") @Transactional
 Map<String,Object> updateTrade(@PathVariable int id,@Valid @RequestBody OficioAdminInput input){
  catalogLock();CatalogRules.category(jdbc,input.categoria_id());String name=input.nombre().trim();
  var current=jdbc.queryForList("select nombre from public.oficios where id=? and not es_general",id);
  if(current.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Oficio no encontrado o categoría general protegida");
  if(!name.equals(current.get(0).get("nombre")))tradeName(name,id);
  jdbc.update("update public.oficios set especialidad=case when nombre=? and categoria_id=? then especialidad else ? end,nombre=?,activo=?,categoria_id=? where id=? and not es_general",name,input.categoria_id(),name,name,input.activo(),input.categoria_id(),id);
  return Map.of("ok",true);
 }
 @GetMapping("/plantillas") List<Map<String,Object>> templates(){
  return jdbc.queryForList("select id,titulo,detalle,activa from public.admin_plantillas_notificacion order by id");
 }
 @PostMapping("/plantillas") @Transactional
 Map<String,Object> createTemplate(@Valid @RequestBody PlantillaAdminInput data){
  jdbc.update("insert into public.admin_plantillas_notificacion(titulo,detalle,activa) values(?,?,?)",
   data.titulo().trim(),data.detalle().trim(),data.activa());
  return Map.of("ok",true);
 }
 @PatchMapping("/plantillas/{id}") @Transactional
 Map<String,Object> editTemplate(@PathVariable long id,@Valid @RequestBody PlantillaAdminInput data){
  int updated=jdbc.update("update public.admin_plantillas_notificacion set titulo=?,detalle=?,activa=? where id=?",
   data.titulo().trim(),data.detalle().trim(),data.activa(),id);
  if(updated==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Plantilla no encontrada");
  return Map.of("ok",true);
 }
 @PostMapping("/usuarios/{id}/notificar") @Transactional
 Map<String,Object> sendNotification(@PathVariable UUID id,@Valid @RequestBody AvisoAdminInput body){
  existsUser(id);
  var templates=jdbc.queryForList("select titulo,detalle from public.admin_plantillas_notificacion where id=? and activa=true",body.plantilla_id());
  if(templates.isEmpty())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"La plantilla no existe o está inactiva");
  var template=templates.get(0);
  jdbc.update("insert into public.notificaciones(id,usuario_id,titulo,detalle,leida,creada_en) values(?,?,?,?,false,now())",
   UUID.randomUUID(),id,template.get("titulo"),template.get("detalle"));
  return Map.of("ok",true);
 }
 @GetMapping("/solicitudes") List<Map<String,Object>> requests(){
  return jdbc.queryForList("""
   select p.id,p.titulo,p.estado,p.fecha,p.creado_en,coalesce(c.nombre,'Cliente') as cliente
   from public.publicaciones p left join public.perfiles c on c.id=p.cliente_id
   order by p.creado_en desc limit 100
   """);
 }
 @PostMapping("/solicitudes/{id}/moderar") @Transactional
 Map<String,Object> moderate(@PathVariable UUID id,@Valid @RequestBody ModerarInput data){
  var owners=jdbc.query("select cliente_id from public.publicaciones where id=? and estado='abierta'",
   (rs,n)->(UUID)rs.getObject(1),id);
  if(owners.isEmpty())throw new ResponseStatusException(HttpStatus.CONFLICT,"Solo se moderan solicitudes abiertas");
  jdbc.update("update public.publicaciones set estado='cancelada' where id=?",id);
  jdbc.update("insert into public.notificaciones(id,usuario_id,titulo,detalle,leida,creada_en) values(?,?,?,?,false,now())",
   UUID.randomUUID(),owners.get(0),"Publicación moderada","Tu solicitud fue retirada por moderación. Motivo: "+data.motivo().trim());
  return Map.of("ok",true);
 }
}
