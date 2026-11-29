package pe.edu.utp.chambacerca;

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
 @GetMapping("/xlsx")
 ResponseEntity<byte[]> excel(@RequestParam Map<String,String> params){
  var report=service.create(params,false);
  return file(AdminExcelWriter.generate(report),"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",fileName(report,"xlsx"));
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
}
