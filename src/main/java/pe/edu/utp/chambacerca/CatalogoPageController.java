package pe.edu.utp.chambacerca;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
@Controller
class CatalogoPageController {
 private final JdbcTemplate jdbc;
 CatalogoPageController(JdbcTemplate jdbc){this.jdbc=jdbc;}
 @GetMapping("/catalogo") String page(@RequestParam(required=false) Integer categoria, Model model){
  var all=CatalogRules.trades(jdbc,true);
  var categories=jdbc.queryForList("select c.id,c.nombre from public.categorias_oficio c join public.oficios g on g.categoria_id=c.id and g.es_general and g.activo order by c.id");
  if(categoria!=null) CatalogRules.category(jdbc,categoria);
  model.addAttribute("categorias",categories);
  model.addAttribute("seleccion",categoria);
  model.addAttribute("oficios",all.stream().filter(o->categoria==null||categoria.equals(o.get("categoria_id"))).toList());
  return "catalogo";
 }
}
