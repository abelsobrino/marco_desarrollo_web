package pe.edu.utp.chambacerca;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

/** Sólo /api/admin/** (SecurityConfig exige ROLE_ADMIN y el OTP de la sesión). */
@RestController
@RequestMapping("/api/admin/informes")
class AdminReportsController {
 private final AdminReportService service;
 AdminReportsController(AdminReportService service){this.service=service;}

 @GetMapping("/catalogo")
 Map<String,Object> catalog(){
  var list=new ArrayList<Map<String,Object>>();
  for(var d:AdminReportService.DEFINITIONS.values()){
   list.add(Map.of("key",d.key(),"title",d.title(),"description",d.description(),"columns",d.columns()));
  }
  return Map.of("sections",list,"exportMaxRowsPerSection",AdminReportService.EXPORT_ROWS_PER_SECTION);
 }
 @GetMapping("/preview")
 AdminReportService.ReportResult preview(@RequestParam Map<String,String> params){
  return service.create(params,true);
 }
 @GetMapping("/pdf")
 ResponseEntity<byte[]> pdf(@RequestParam Map<String,String> params){
  var report=service.create(params,false);
  byte[] content=AdminPdfWriter.generate(report);
  return file(content,"application/pdf",fileName(report,"pdf"));
 }
 @GetMapping("/csv")
 ResponseEntity<byte[]> csv(@RequestParam Map<String,String> params){
  var report=service.create(params,false);
  byte[] content=csvBytes(report);
  return file(content,"text/csv; charset=utf-8",fileName(report,"csv"));
 }
 private static String fileName(AdminReportService.ReportResult r,String format){
  String suffix=r.title().toLowerCase(Locale.ROOT)
   .replace('ñ','n').replaceAll("[^a-z0-9]+","-").replaceAll("^-|-$","");
  if(suffix.length()>65)suffix=suffix.substring(0,65);
  return (suffix.isBlank()?"reporte-chambacerca":suffix)+"-"+LocalDate.now(AdminReportService.LIMA)+"."+format;
 }
 private static ResponseEntity<byte[]> file(byte[] data,String type,String fileName){
  return ResponseEntity.ok()
   .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\""+fileName+"\"")
   .header(HttpHeaders.CACHE_CONTROL,"no-store, private")
   .header("X-Content-Type-Options","nosniff")
   .contentType(MediaType.parseMediaType(type)).body(data);
 }
 private static String value(Object o){
  if(o==null)return "";
  String value=String.valueOf(o);
  // Evitar fórmula CSV cuando se abre con Excel/LibreOffice (por ejemplo nombres de usuarios maliciosos).
  if(value.matches("(?s)^\\s*[=+@\\-].*"))value="'"+value;
  return value;
 }
 private static String csvField(Object data){return "\""+value(data).replace("\"","\"\"")+"\"";}
 static byte[] csvBytes(AdminReportService.ReportResult r){
  var s=new StringBuilder(20480);
  s.append('\uFEFF');
  s.append("ChambaCerca | Informe administrativo\r\n");
  s.append("Título;").append(csvField(r.title())).append("\r\n");
  s.append("Generado;").append(csvField(r.generatedAt())).append("\r\n");
  if(!r.subtitle().isBlank())s.append("Observaciones;").append(csvField(r.subtitle())).append("\r\n");
  for(var f:r.filters().entrySet())s.append(csvField(f.getKey())).append(';').append(csvField(f.getValue())).append("\r\n");
  if(r.includeSummary()){
   s.append("\r\nINDICADORES\r\nIndicador;Valor\r\n");
   for(var e:r.metrics().entrySet())s.append(csvField(e.getKey())).append(';').append(csvField(e.getValue())).append("\r\n");
   s.append("\r\nESTADOS DE TRABAJOS\r\nEstado;Total\r\n");
   for(var e:r.statuses())s.append(csvField(e.get("estado"))).append(';').append(csvField(e.get("total"))).append("\r\n");
   s.append("\r\nOFICIOS MÁS SOLICITADOS\r\nOficio;Total\r\n");
   for(var e:r.topOficios())s.append(csvField(e.get("nombre"))).append(';').append(csvField(e.get("total"))).append("\r\n");
  }
  for(var section:r.sections()){
   s.append("\r\n\r\n").append(csvField(section.title())).append(';').append("Total: ").append(section.total()).append("\r\n");
   for(int i=0;i<section.columns().size();i++){
    if(i>0)s.append(';');s.append(csvField(section.columns().get(i).label()));
   }
   s.append("\r\n");
   for(var row:section.rows()){
    for(int i=0;i<section.columns().size();i++){
     if(i>0)s.append(';');s.append(csvField(row.get(section.columns().get(i).key())));
    }
    s.append("\r\n");
   }
  }
  for(String warning:r.warnings())s.append("\r\nAVISO;").append(csvField(warning)).append("\r\n");
  return s.toString().getBytes(StandardCharsets.UTF_8);
 }
}
