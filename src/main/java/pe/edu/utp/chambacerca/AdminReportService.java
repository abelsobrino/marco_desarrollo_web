package pe.edu.utp.chambacerca;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class AdminReportService {
 static final int PREVIEW_ROWS=12;
 static final int EXPORT_ROWS_PER_SECTION=10000;
 static final ZoneId LIMA=ZoneId.of("America/Lima");
 static final LinkedHashMap<String,SectionDef> DEFINITIONS = definitions();
 private final NamedParameterJdbcTemplate jdbc;
 AdminReportService(NamedParameterJdbcTemplate jdbc){this.jdbc=jdbc;}

 record Column(String key,String label) {}
 record SectionDef(String key,String title,String description,List<Column> columns,String sql,String order,String dateField,String searchExpression,String statusField,String oficioField,String roleField) {}
 record ReportSection(String key,String title,String description,List<Column> columns,List<Map<String,Object>> rows,long total,boolean truncated) {}
 record ReportResult(String title,String subtitle,String generatedAt,Map<String,String> filters,Map<String,Object> metrics,
                     List<Map<String,Object>> statuses,List<Map<String,Object>> topOficios,List<ReportSection> sections,
                     List<String> warnings,boolean includeSummary) {}

 private static SectionDef def(String key,String name,String desc,String columns,String sql,String order,String date,String search,String estado,String oficio,String rol){
  List<Column> result=new ArrayList<>();
  for(String c:columns.split(";")){String[] parts=c.split("=",2);result.add(new Column(parts[0],parts[1]));}
  return new SectionDef(key,name,desc,List.copyOf(result),sql,order,date,search,estado,oficio,rol);
 }
 private static LinkedHashMap<String,SectionDef> definitions(){
  var d=new LinkedHashMap<String,SectionDef>();
  d.put("usuarios",def("usuarios","Usuarios y perfiles","Cuentas registradas, rol, estado y nivel de perfil.",
    "nombre=Nombre;correo=Correo;rol=Modo inicial;estado=Cuenta;perfil=Perfil;foto=Foto;distrito=Distrito;registro=Registro;ultimo_acceso=Último acceso;id=ID", """
    SELECT r.usuario_id::text id, coalesce(p.nombre,'Sin nombre') nombre,u.email correo,r.rol,
      CASE WHEN NOT r.activo THEN 'Desactivada' WHEN r.bloqueado_login THEN 'Bloqueada' ELSE 'Activa' END estado,
      CASE WHEN p.id IS NULL OR p.distrito_id IS NULL OR nullif(trim(p.presentacion),'') IS NULL
        OR nullif(trim(coalesce(p.foto_path,'')),'') IS NULL THEN 'Incompleto' ELSE 'Completo' END perfil,
      CASE WHEN nullif(trim(coalesce(p.foto_path,'')),'') IS NULL THEN 'Sin foto' ELSE 'Con foto' END foto,
      coalesce(d.nombre,'Sin distrito') distrito,to_char(u.created_at,'YYYY-MM-DD') registro,
      coalesce(to_char(u.last_sign_in_at,'YYYY-MM-DD HH24:MI'),'Nunca') ultimo_acceso
    FROM public.app_user_roles r JOIN auth.users u ON u.id=r.usuario_id
    LEFT JOIN public.perfiles p ON p.id=r.usuario_id LEFT JOIN public.distritos d ON d.id=p.distrito_id
    WHERE r.rol IN ('CLIENTE','TRABAJADOR')
    ""","u.created_at DESC","u.created_at","lower(coalesce(p.nombre,'')||' '||coalesce(u.email,''))",null,null,"r.rol"));
  d.put("correos",def("correos","Correos y confirmaciones","Listado de direcciones, confirmación y último ingreso; no exporta credenciales.",
    "correo=Correo;nombre=Nombre;rol=Modo inicial;confirmacion=Confirmación;estado=Cuenta;registro=Registro;ultimo_acceso=Último acceso", """
    SELECT u.email correo,coalesce(p.nombre,'Sin nombre') nombre,r.rol,
      CASE WHEN u.email_confirmed_at IS NULL THEN 'Pendiente' ELSE 'Verificado' END confirmacion,
      CASE WHEN NOT r.activo THEN 'Desactivada' WHEN r.bloqueado_login THEN 'Bloqueada' ELSE 'Activa' END estado,
      to_char(u.created_at,'YYYY-MM-DD') registro,coalesce(to_char(u.last_sign_in_at,'YYYY-MM-DD HH24:MI'),'Nunca') ultimo_acceso
    FROM public.app_user_roles r JOIN auth.users u ON u.id=r.usuario_id
    LEFT JOIN public.perfiles p ON p.id=r.usuario_id WHERE r.rol IN ('CLIENTE','TRABAJADOR')
    ""","u.created_at DESC","u.created_at","lower(coalesce(p.nombre,'')||' '||coalesce(u.email,''))",null,null,"r.rol"));
  d.put("oficios",def("oficios","Catálogo y demanda de oficios","Oficios activos, especialistas, solicitudes y finalizaciones.",
    "categoria=Categoría;oficio=Oficio;estado=Estado;profesionales=Profesionales;trabajos=Trabajos;finalizados=Finalizados;ayudantes=Ayudantes;id=ID", """
    SELECT o.id::text id,c.nombre categoria,o.nombre oficio,CASE WHEN NOT g.activo THEN 'Categoría inactiva' WHEN o.activo THEN 'Activo' ELSE 'Inactivo' END estado,
      (SELECT count(*) FROM public.perfil_oficios po WHERE po.oficio_id=o.id) profesionales,
      (SELECT count(*) FROM public.publicaciones p WHERE p.oficio_id=o.id) trabajos,
      (SELECT count(*) FROM public.publicaciones p WHERE p.oficio_id=o.id AND p.estado='finalizada') finalizados,
      (SELECT count(*) FROM public.ayudantes a WHERE a.oficio_id=o.id) ayudantes
    FROM public.oficios o JOIN public.categorias_oficio c ON c.id=o.categoria_id JOIN public.oficios g ON g.categoria_id=c.id AND g.es_general WHERE 1=1
    ""","c.nombre ASC,o.nombre ASC",null,"lower(c.nombre||' '||o.nombre)",null,"o.id",null));
  d.put("trabajos",def("trabajos","Trabajos y contrataciones","Solicitudes realizadas, pendientes y canceladas, con presupuesto y responsables.",
    "titulo=Trabajo;oficio=Oficio;distrito=Distrito;cliente=Contratador;trabajador=Trabajador;estado=Estado;resultado=Resultado;fecha=Fecha del servicio;pago=Presupuesto S/;postulaciones=Postulaciones;negociable=Negociable;registro=Publicado;id=ID", """
    SELECT p.id::text id,p.titulo,coalesce(o.nombre,'Sin oficio') oficio,coalesce(d.nombre,'Sin distrito') distrito,
      coalesce(cl.nombre,'Sin nombre') cliente,coalesce(tr.nombre,'Sin asignar') trabajador,p.estado,
      CASE WHEN p.estado='finalizada' THEN 'Realizado' WHEN p.estado='cancelada' THEN 'No realizado'
           WHEN p.estado='asignada' THEN 'En curso' ELSE 'Pendiente' END resultado,
      p.fecha::text fecha,p.pago pago,
      (SELECT count(*) FROM public.postulaciones pp WHERE pp.publicacion_id=p.id) postulaciones,
      CASE WHEN p.precio_negociable THEN 'Sí' ELSE 'No' END negociable,
      to_char(p.creado_en,'YYYY-MM-DD HH24:MI') registro
    FROM public.publicaciones p LEFT JOIN public.oficios o ON o.id=p.oficio_id
    LEFT JOIN public.distritos d ON d.id=p.distrito_id
    LEFT JOIN public.perfiles cl ON cl.id=p.cliente_id LEFT JOIN public.perfiles tr ON tr.id=p.trabajador_id
    WHERE 1=1
    ""","p.creado_en DESC","p.creado_en","lower(coalesce(p.titulo,'')||' '||coalesce(cl.nombre,''))","p.estado","p.oficio_id",null));
  d.put("ayudantes",def("ayudantes","Solicitudes de ayudantes","Publicaciones de trabajadores que requieren apoyo adicional.",
    "titulo=Solicitud;oficio=Oficio;distrito=Distrito;solicitante=Solicitante;seleccionado=Ayudante elegido;estado=Estado;resultado=Resultado;fecha=Fecha;pago=Presupuesto S/;postulaciones=Postulaciones;registro=Publicado;id=ID", """
    SELECT a.id::text id,a.titulo,coalesce(o.nombre,'Sin oficio') oficio,coalesce(d.nombre,'Sin distrito') distrito,
      coalesce(t.nombre,'Sin nombre') solicitante,coalesce(e.nombre,'Sin asignar') seleccionado,a.estado,
      CASE WHEN a.estado='finalizada' THEN 'Realizado' WHEN a.estado='cancelada' THEN 'No realizado'
           WHEN a.estado='asignada' THEN 'En curso' ELSE 'Pendiente' END resultado,
      a.fecha::text fecha,a.pago pago,
      (SELECT count(*) FROM public.ayudante_postulaciones ap WHERE ap.ayudante_id=a.id) postulaciones,
      to_char(a.creado_en,'YYYY-MM-DD HH24:MI') registro
    FROM public.ayudantes a LEFT JOIN public.oficios o ON o.id=a.oficio_id
    LEFT JOIN public.distritos d ON d.id=a.distrito_id
    LEFT JOIN public.perfiles t ON t.id=a.trabajador_id LEFT JOIN public.perfiles e ON e.id=a.ayudante_seleccionado
    WHERE 1=1
    ""","a.creado_en DESC","a.creado_en","lower(coalesce(a.titulo,'')||' '||coalesce(t.nombre,''))","a.estado","a.oficio_id",null));
  d.put("postulaciones",def("postulaciones","Propuestas recibidas","Propuestas de trabajadores y su resultado deducido de la asignación del trabajo.",
    "trabajo=Trabajo;oficio=Oficio;trabajador=Trabajador;correo=Correo;precio=Precio propuesto S/;estado=Resultado;registro=Enviada;id=ID", """
    SELECT pp.id::text id,p.titulo trabajo,coalesce(o.nombre,'Sin oficio') oficio,
      coalesce(pr.nombre,'Sin nombre') trabajador,u.email correo,pp.precio_propuesto precio,
      CASE WHEN p.trabajador_id=pp.trabajador_id AND p.estado IN ('asignada','finalizada') THEN 'Seleccionada'
           WHEN p.estado IN ('cancelada','finalizada') OR (p.estado='asignada' AND p.trabajador_id<>pp.trabajador_id)
             THEN 'No seleccionada' ELSE 'Pendiente' END estado,
      to_char(pp.creado_en,'YYYY-MM-DD HH24:MI') registro
    FROM public.postulaciones pp JOIN public.publicaciones p ON p.id=pp.publicacion_id
    LEFT JOIN public.oficios o ON o.id=p.oficio_id
    LEFT JOIN public.perfiles pr ON pr.id=pp.trabajador_id LEFT JOIN auth.users u ON u.id=pp.trabajador_id
    WHERE EXISTS (SELECT 1 FROM public.app_user_roles rr WHERE rr.usuario_id=pp.trabajador_id AND rr.rol IN ('CLIENTE','TRABAJADOR'))
    ""","pp.creado_en DESC","pp.creado_en","lower(coalesce(p.titulo,'')||' '||coalesce(pr.nombre,'')||' '||coalesce(u.email,''))",null,"p.oficio_id",null));
  d.put("externos",def("externos","Trabajos externos registrados","Trabajos añadidos por los trabajadores a su agenda; no equivalen a contratos gestionados por ChambaCerca.",
    "titulo=Trabajo;trabajador=Trabajador;cliente=Cliente registrado;fecha=Fecha;estado=Estado;lugar=Lugar;registro=Creación;id=ID", """
    SELECT e.id::text id,e.titulo,coalesce(p.nombre,'Sin nombre') trabajador,e.cliente,
      e.fecha::text fecha,e.estado,e.lugar,to_char(e.creado_en,'YYYY-MM-DD HH24:MI') registro
    FROM public.trabajos_externos e LEFT JOIN public.perfiles p ON p.id=e.trabajador_id WHERE 1=1
    ""","e.creado_en DESC","e.creado_en","lower(coalesce(e.titulo,'')||' '||coalesce(e.cliente,''))","e.estado",null,null));
  d.put("directos",def("directos","Servicios directos","Reservas directas con progreso de contratación y registros históricos.",
    "cliente=Cliente;trabajador=Trabajador;estado=Estado;cliente_confirmo=Confirmó cliente;trabajador_confirmo=Confirmó trabajador;registro=Creación;id=ID", """
    SELECT s.id::text id,coalesce(c.nombre,'Sin nombre') cliente,coalesce(t.nombre,'Sin nombre') trabajador,
      CASE WHEN s.cliente_finalizo AND s.trabajador_finalizo THEN 'Finalizado' ELSE 'Pendiente' END estado,
      CASE WHEN s.cliente_finalizo THEN 'Sí' ELSE 'No' END cliente_confirmo,
      CASE WHEN s.trabajador_finalizo THEN 'Sí' ELSE 'No' END trabajador_confirmo,
      to_char(s.creado_en,'YYYY-MM-DD HH24:MI') registro
    FROM (SELECT id,cliente_id,trabajador_id,cliente_finalizo,trabajador_finalizo,creado_en FROM public.servicios_directos
      UNION ALL SELECT id,cliente_id,trabajador_id,estado='finalizada',estado='finalizada',creado_en FROM public.reservas_agenda WHERE conversacion_id IS NOT NULL AND publicacion_id IS NULL) s LEFT JOIN public.perfiles c ON c.id=s.cliente_id
    LEFT JOIN public.perfiles t ON t.id=s.trabajador_id WHERE 1=1
    ""","s.creado_en DESC","s.creado_en","lower(coalesce(c.nombre,'')||' '||coalesce(t.nombre,''))",null,null,null));
  d.put("notificaciones",def("notificaciones","Notificaciones","Avisos emitidos y estado de lectura de los destinatarios.",
    "titulo=Asunto;destinatario=Destinatario;correo=Correo;estado=Lectura;registro=Enviada;detalle=Mensaje;id=ID", """
    SELECT n.id::text id,n.titulo,coalesce(p.nombre,'Sin nombre') destinatario,u.email correo,
      CASE WHEN n.leida THEN 'Leída' ELSE 'No leída' END estado,
      to_char(n.creada_en,'YYYY-MM-DD HH24:MI') registro,n.detalle
    FROM public.notificaciones n LEFT JOIN auth.users u ON u.id=n.usuario_id
    LEFT JOIN public.perfiles p ON p.id=n.usuario_id
    WHERE EXISTS (SELECT 1 FROM public.app_user_roles rr WHERE rr.usuario_id=n.usuario_id AND rr.rol IN ('CLIENTE','TRABAJADOR'))
    ""","n.creada_en DESC","n.creada_en","lower(coalesce(n.titulo,'')||' '||coalesce(p.nombre,'')||' '||coalesce(u.email,''))",null,null,null));
  return d;
 }

 static List<String> parseCategories(String raw){
  if(raw==null||raw.isBlank())return List.of("usuarios","oficios","trabajos");
  LinkedHashSet<String> keys=new LinkedHashSet<>();
  for(String s:raw.split(",")){
   String key=s.trim();
   if(!DEFINITIONS.containsKey(key))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Sección de reporte no admitida: "+key);
   keys.add(key);
  }
  if(keys.isEmpty())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Selecciona al menos una sección");
  return List.copyOf(keys);
 }
 static LocalDate date(String raw,String key){
  if(raw==null||raw.isBlank())return null;
  try{return LocalDate.parse(raw);}catch(Exception e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Fecha inválida: "+key);}
 }
 static String safeTitle(String input,String categories){
  String fallback="Reporte - "+categories;
  String title=input==null||input.isBlank()?fallback:input.strip();
  title=title.replaceAll("[\\p{Cntrl}]"," ").replaceAll("\\s+"," ");
  return title.length()>120?title.substring(0,120):title;
 }
 static String safeFilter(String value,int max){return value==null?"":value.strip().substring(0,Math.min(value.strip().length(),max));}
 private static List<Column> selectedColumns(SectionDef def,Map<String,String> params){
  String raw=params.get("columnas_"+def.key());
  if(raw==null||raw.isBlank())return def.columns().stream().filter(c->!"id".equals(c.key())&& !"detalle".equals(c.key())).toList();
  Set<String> requested=new LinkedHashSet<>(Arrays.asList(raw.split(",")));
  if(requested.size()>def.columns().size())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Columnas inválidas");
  List<Column> selected=def.columns().stream().filter(c->requested.contains(c.key())).toList();
  if(selected.isEmpty()||selected.size()!=requested.size())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Selecciona columnas válidas");
  return selected;
 }
 record SqlSpec(String base,String order,MapSqlParameterSource bind) {}
 private static SqlSpec query(SectionDef d,LocalDate from,LocalDate to,String status,String role,Integer oficio,String search){
  StringBuilder sql=new StringBuilder(d.sql());
  var bind=new MapSqlParameterSource();
  if(d.dateField()!=null){
   if(from!=null){sql.append(" AND ").append(d.dateField()).append(" >= :desde");bind.addValue("desde",from);}
   if(to!=null){sql.append(" AND ").append(d.dateField()).append(" < :hasta");bind.addValue("hasta",to.plusDays(1));}
  }
  if(!status.isBlank()&&d.statusField()!=null){sql.append(" AND ").append(d.statusField()).append(" = :estado");bind.addValue("estado",status);}
  if(!role.isBlank()&&d.roleField()!=null){sql.append(" AND ").append(d.roleField()).append(" = :rol");bind.addValue("rol",role);}
  if(oficio!=null&&d.oficioField()!=null){sql.append(" AND ").append(d.oficioField()).append(" = :oficio");bind.addValue("oficio",oficio);}
  if(!search.isBlank()&&d.searchExpression()!=null){sql.append(" AND position(:buscar in ").append(d.searchExpression()).append(") > 0");bind.addValue("buscar",search.toLowerCase(Locale.ROOT));}
  return new SqlSpec(sql.toString()," ORDER BY "+d.order(),bind);
 }
 ReportResult create(Map<String,String> params,boolean preview){
  List<String> categories=parseCategories(params.get("categorias"));
  LocalDate from=date(params.get("desde"),"desde"),to=date(params.get("hasta"),"hasta");
  if(from!=null && to!=null && from.isAfter(to))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"El inicio no puede ser posterior al final");
  String estado=safeFilter(params.get("estado"),25).toLowerCase(Locale.ROOT);
  if(!estado.isBlank()&&!Set.of("abierta","asignada","finalizada","cancelada").contains(estado))
   throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Estado no válido");
  String role=safeFilter(params.get("rol"),30).toUpperCase(Locale.ROOT);
  if(!role.isBlank()&&!Set.of("CLIENTE","TRABAJADOR").contains(role))
   throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Rol no válido");
  Integer oficio=null;
  if(params.containsKey("oficio")&&!params.get("oficio").isBlank()){
   try{oficio=Integer.parseInt(params.get("oficio"));if(oficio<1)throw new NumberFormatException();}
   catch(NumberFormatException ex){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Oficio no válido");}
  }
  String search=safeFilter(params.get("buscar"),90);
  var filterLabels=new LinkedHashMap<String,String>();
  filterLabels.put("Fecha de registro",(from==null?"Inicio":from.toString())+" a "+(to==null?"Hoy":to.toString()));
  if(!estado.isBlank())filterLabels.put("Estado de trabajo",estado);
  filterLabels.put("Modo inicial de registro",role.isBlank()?"Cualquiera":role);
  if(oficio!=null)filterLabels.put("Oficio ID",String.valueOf(oficio));
  if(!search.isBlank())filterLabels.put("Buscar",search);
  List<ReportSection> sections=new ArrayList<>();
  List<String> warnings=new ArrayList<>();
  for(String key:categories){
   SectionDef d=DEFINITIONS.get(key);
   SqlSpec q=query(d,from,to,estado,role,oficio,search);
   long total=jdbc.queryForObject("SELECT count(*) FROM ("+q.base()+") t",q.bind(),Long.class);
   int cap=preview?PREVIEW_ROWS:EXPORT_ROWS_PER_SECTION;
   List<Map<String,Object>> fetched=jdbc.queryForList(q.base()+q.order()+" LIMIT :limite",
    new MapSqlParameterSource(q.bind().getValues()).addValue("limite",cap));
   List<Column> cols=selectedColumns(d,params);
   List<Map<String,Object>> cleaned=new ArrayList<>();
   for(Map<String,Object> row:fetched){
    var selected=new LinkedHashMap<String,Object>();
    for(Column c:cols)selected.put(c.key(),row.get(c.key()));
    cleaned.add(selected);
   }
   boolean cut=total>cap;
   if(!preview&&cut)warnings.add("La sección "+d.title()+" supera "+cap+" registros: reduce el periodo o los filtros para exportar el resto.");
   sections.add(new ReportSection(key,d.title(),d.description(),cols,cleaned,total,cut));
  }
  if(preview)warnings.add("Vista previa de hasta "+PREVIEW_ROWS+" registros por sección; la exportación vuelve a consultar los datos.");
  if(!search.isBlank())warnings.add("La búsqueda se aplica solo a las secciones que contienen texto identificable.");
  if(!estado.isBlank())warnings.add("El filtro de estado se aplica a trabajos, ayudantes y trabajos externos.");
  warnings.add("Privacidad: las cuentas ADMIN y sus correos no se incluyen en los reportes (tampoco en PDF ni Excel).");
  if(!role.isBlank())warnings.add("El filtro se refiere al modo elegido al registrarse, no limita las actividades que puede realizar cada persona.");
  if(oficio!=null)warnings.add("El filtro de oficio se aplica a oficios, trabajos, ayudantes y postulaciones.");
  String title=safeTitle(params.get("titulo"),categories.size()==1?DEFINITIONS.get(categories.get(0)).title():"General de ChambaCerca");
  String subtitle=safeFilter(params.get("descripcion"),220);
  String timestamp=ZonedDateTime.now(LIMA).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'PET'",new Locale("es","PE")));
  boolean includeSummary=!"false".equals(params.get("resumen"));
  Map<String,Object> metrics=includeSummary?metrics(from,to,oficio,role):Map.of();
  List<Map<String,Object>> states=includeSummary?statusBreakdown(from,to,oficio):List.of();
  List<Map<String,Object>> tops=includeSummary?topOffices(from,to,oficio):List.of();
  return new ReportResult(title,subtitle,timestamp,filterLabels,metrics,states,tops,sections,warnings,includeSummary);
 }
 private Map<String,Object> metrics(LocalDate from,LocalDate to,Integer oficio,String role){
  var map=new LinkedHashMap<String,Object>();
  var userBind=new MapSqlParameterSource();
  String userWhere=" WHERE r.rol IN ('CLIENTE','TRABAJADOR')";
  if(!role.isBlank()){userWhere+=" AND r.rol=:rol";userBind.addValue("rol",role);}
  if(from!=null){userWhere+=" AND u.created_at::date >= :desde";userBind.addValue("desde",from);}
  if(to!=null){userWhere+=" AND u.created_at::date <= :hasta";userBind.addValue("hasta",to);}
  String userFrom=" FROM public.app_user_roles r JOIN auth.users u ON u.id=r.usuario_id";
  map.put("usuarios",jdbc.queryForObject("SELECT count(*)"+userFrom+userWhere,userBind,Long.class));
  map.put("cuentasActivas",jdbc.queryForObject("SELECT count(*)"+userFrom+userWhere+" AND r.activo AND NOT r.bloqueado_login",userBind,Long.class));
  map.put("perfilesIncompletos",jdbc.queryForObject("""
    SELECT count(*) FROM public.app_user_roles r JOIN auth.users u ON u.id=r.usuario_id
    LEFT JOIN public.perfiles p ON p.id=r.usuario_id
    """+userWhere+" AND (p.id IS NULL OR p.distrito_id IS NULL OR nullif(trim(p.presentacion),'') IS NULL OR nullif(trim(coalesce(p.foto_path,'')),'') IS NULL)",userBind,Long.class));
  var bind=new MapSqlParameterSource();String where=" WHERE 1=1";
  if(from!=null){where+=" AND creado_en::date >= :desde";bind.addValue("desde",from);}
  if(to!=null){where+=" AND creado_en::date <= :hasta";bind.addValue("hasta",to);}
  if(oficio!=null){where+=" AND oficio_id=:oficio";bind.addValue("oficio",oficio);}
  Map<String,Object> j=jdbc.queryForMap("""
    SELECT count(*) total,
      count(*) FILTER (WHERE estado='finalizada') realizados,
      count(*) FILTER (WHERE estado='abierta') abiertos,
      count(*) FILTER (WHERE estado='asignada') en_curso,
      count(*) FILTER (WHERE estado='cancelada') cancelados,
      coalesce(sum(pago) FILTER (WHERE estado='finalizada'),0) presupuestos_finalizados
    FROM public.publicaciones
    """+where,bind);
  map.put("trabajos",j.get("total"));map.put("realizados",j.get("realizados"));
  map.put("abiertos",j.get("abiertos"));map.put("enCurso",j.get("en_curso"));
  map.put("cancelados",j.get("cancelados"));map.put("presupuestosFinalizados",j.get("presupuestos_finalizados"));
  Map<String,Object> h=jdbc.queryForMap("""
    SELECT count(*) total,count(*) FILTER (WHERE estado='finalizada') realizados
    FROM public.ayudantes
    """+where,bind);
  map.put("solicitudesAyudantes",h.get("total"));map.put("ayudantesFinalizados",h.get("realizados"));
  return map;
 }
 private List<Map<String,Object>> statusBreakdown(LocalDate from,LocalDate to,Integer oficio){
  var bind=new MapSqlParameterSource();String where=" WHERE 1=1";
  if(from!=null){where+=" AND creado_en::date >= :desde";bind.addValue("desde",from);}
  if(to!=null){where+=" AND creado_en::date <= :hasta";bind.addValue("hasta",to);}
  if(oficio!=null){where+=" AND oficio_id = :oficio";bind.addValue("oficio",oficio);}
  return jdbc.queryForList("SELECT estado,count(*) AS total FROM public.publicaciones"+where+" GROUP BY estado ORDER BY total DESC",bind);
 }
 private List<Map<String,Object>> topOffices(LocalDate from,LocalDate to,Integer oficio){
  var bind=new MapSqlParameterSource();String conditions=" WHERE 1=1";
  if(from!=null){conditions+=" AND p.creado_en::date >= :desde";bind.addValue("desde",from);}
  if(to!=null){conditions+=" AND p.creado_en::date <= :hasta";bind.addValue("hasta",to);}
  if(oficio!=null){conditions+=" AND p.oficio_id = :oficio";bind.addValue("oficio",oficio);}
  return jdbc.queryForList("""
    SELECT o.nombre, count(*) total FROM public.publicaciones p
    LEFT JOIN public.oficios o ON o.id=p.oficio_id
    """+conditions+" GROUP BY p.oficio_id,o.nombre ORDER BY total DESC LIMIT 6",bind);
 }
}
