package pe.edu.utp.chambacerca;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.*;

class AdminReportsPdfTests {
 private AdminReportService.ReportResult sample() {
  var cols=List.of(new AdminReportService.Column("nombre","Nombre"),new AdminReportService.Column("correo","Correo"));
  var rows=List.of(Map.<String,Object>of("nombre","Marta", "correo","=1+1"),
   Map.<String,Object>of("nombre","Juan", "correo","juan@correo.pe"));
  var section=new AdminReportService.ReportSection("usuarios","Usuarios","Listado de prueba",cols,rows,2,false);
  return new AdminReportService.ReportResult("Reporte - Usuarios", "Prueba sin conexión externa", "2026-11-12 18:00 PET",
   Map.of("Periodo","Todos"),Map.of(),List.of(),List.of(),List.of(section),List.of(),false);
 }
 @Test void creaPDFConTablasSinDependenciasExternas(){
  byte[] bytes=AdminPdfWriter.generate(sample());
  String data=new String(bytes,StandardCharsets.ISO_8859_1);
  assertTrue(data.startsWith("%PDF-1.4"));
  assertTrue(data.contains("%%EOF"));
  assertTrue(bytes.length>500);
  assertTrue(data.contains("/Count 1") || data.contains("/Count 2"));
 }
 @Test void excelUsaTextoLiteralYHojasSeparadas() throws Exception {
  byte[] bytes=AdminExcelWriter.generate(sample());
  Map<String,String> entries=new HashMap<>();
  try(var zip=new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(bytes))){
   for(var entry=zip.getNextEntry();entry!=null;entry=zip.getNextEntry())entries.put(entry.getName(),new String(zip.readAllBytes(),StandardCharsets.UTF_8));
  }
  assertTrue(entries.get("xl/workbook.xml").contains("Resumen"));
  assertTrue(entries.get("xl/workbook.xml").contains("Usuarios"));
  String sheet=entries.get("xl/worksheets/sheet2.xml");
  assertTrue(sheet.contains("=1+1"));assertTrue(sheet.contains("inlineStr"));assertFalse(sheet.contains("<f>"));
  assertTrue(sheet.contains("autoFilter"));assertTrue(sheet.contains("state=\"frozen\""));
 }
 @Test void validaColumnasYSecciones(){
  assertEquals(List.of("usuarios","trabajos"),AdminReportService.parseCategories("usuarios,trabajos"));
  assertThrows(RuntimeException.class,()->AdminReportService.parseCategories("unknown"));
 }
 @Test void excluyeDatosAdministrativosDelCatalogoYFiltros(){
  assertTrue(AdminReportService.DEFINITIONS.get("usuarios").sql().contains("r.rol IN ('CLIENTE','TRABAJADOR')"));
  assertTrue(AdminReportService.DEFINITIONS.get("correos").sql().contains("r.rol IN ('CLIENTE','TRABAJADOR')"));
  assertTrue(AdminReportService.DEFINITIONS.get("notificaciones").sql().contains("rr.rol IN ('CLIENTE','TRABAJADOR')"));
  assertTrue(AdminReportService.DEFINITIONS.get("postulaciones").sql().contains("rr.rol='TRABAJADOR'"));
  assertThrows(RuntimeException.class,()->new AdminReportService(null).create(Map.of("rol","ADMIN"),true));
 }
 @Test void pdfDivideTablasAnchasSinPerderColumnas(){
  var columns=AdminReportService.DEFINITIONS.get("trabajos").columns();
  var row=new LinkedHashMap<String,Object>();
  for(var column:columns)row.put(column.key(),"Dato de prueba con varias palabras");
  var section=new AdminReportService.ReportSection("trabajos","Trabajos","Detalle",columns,List.of(row),1,false);
  var sample=new AdminReportService.ReportResult("Reporte - Trabajos","", "2026-11-12 17:00 PET",Map.of(),Map.of(),List.of(),List.of(),List.of(section),List.of(),false);
  var content=new String(AdminPdfWriter.generate(sample),StandardCharsets.ISO_8859_1);
  // Al menos portada + tres bloques de columnas para la tabla ancha.
  assertTrue(content.contains("/Count 4") || content.contains("/Count 5") || content.contains("/Count 6"));
 }

}
