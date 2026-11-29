package pe.edu.utp.chambacerca;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
@RestController
class ReadController {
 private final DistritoRepository distritos;private final OficioRepository oficios;private final PerfilRepository perfiles;private final Identity identity;private final org.springframework.jdbc.core.JdbcTemplate jdbc;
 ReadController(DistritoRepository d,OficioRepository o,PerfilRepository p,Identity i,org.springframework.jdbc.core.JdbcTemplate jdbc){distritos=d;oficios=o;perfiles=p;identity=i;this.jdbc=jdbc;}
 @GetMapping("/api/health") Map<String,String> health(){return Map.of("estado","ok","backend","Spring Boot");}
 @GetMapping("/api/catalogos/distritos") List<Map<String,Object>> districts(){return distritos.findAllByOrderByNombreAsc().stream().map(d->{Map<String,Object> m=new LinkedHashMap<>();m.put("id",d.id);m.put("nombre",d.nombre);m.put("latitud",d.latitud);m.put("longitud",d.longitud);return m;}).toList();}
 @GetMapping("/api/catalogos/oficios") List<Map<String,Object>> trades(){return CatalogRules.trades(jdbc,false);}
 @GetMapping("/api/perfiles/{id}/publico") Map<String,Object> profile(@PathVariable UUID id){
  Perfil p=perfiles.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
  if(!p.ofreceServicios || !Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public.app_user_roles where usuario_id=? and activo and rol<>'ADMIN')",Boolean.class,id)))throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  Map<String,Object> m=new LinkedHashMap<>();m.put("id",p.id);m.put("nombre",p.nombre);m.put("presentacion",p.presentacion);m.put("ofrece_servicios",p.ofreceServicios);return m;
 }
 @GetMapping("/api/perfiles/me") Map<String,Object> me(JwtAuthenticationToken token){
  Perfil p=perfiles.findById(identity.current(token)).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Perfil no encontrado"));
  Map<String,Object> m=new LinkedHashMap<>();m.put("id",p.id);m.put("nombre",p.nombre);m.put("distrito_id",p.distritoId);m.put("presentacion",p.presentacion);m.put("ofrece_servicios",p.ofreceServicios);m.put("foto_path",p.fotoPath);return m;
 }
}
