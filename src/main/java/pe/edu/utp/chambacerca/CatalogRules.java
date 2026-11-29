package pe.edu.utp.chambacerca;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
final class CatalogRules {
 private CatalogRules(){}
 static List<Map<String,Object>> trades(JdbcTemplate jdbc, boolean activeOnly){
  return jdbc.queryForList("""
    select o.id,o.nombre,(o.activo and coalesce(g.activo,false)) as activo,o.activo as oficio_activo,coalesce(g.activo,false) as categoria_activa,o.categoria_id,o.es_general,o.especialidad,c.nombre as categoria,c.icono
    from public.oficios o join public.categorias_oficio c on c.id=o.categoria_id
    left join public.oficios g on g.categoria_id=c.id and g.es_general
    """+(activeOnly?" where o.activo and g.activo ":" ")+" order by c.id,o.es_general desc,o.nombre");
 }
 static void validate(JdbcTemplate jdbc,int oficio,int distrito){
  if(!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public.oficios o join public.oficios g on g.categoria_id=o.categoria_id and g.es_general where o.id=? and o.activo and g.activo)",Boolean.class,oficio)) ||
   !Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public.distritos where id=?)",Boolean.class,distrito)))
   throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Selecciona un oficio activo y un distrito válido");
 }
 static void category(JdbcTemplate jdbc,int id){
  if(!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public.categorias_oficio where id=?)",Boolean.class,id)))
   throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Categoría no válida");
 }
}
