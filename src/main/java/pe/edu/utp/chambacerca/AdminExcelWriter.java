package pe.edu.utp.chambacerca;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** OOXML (.xlsx) real, sin dependencias adicionales. Texto siempre como inlineStr, nunca como fórmula. */
final class AdminExcelWriter {
 private AdminExcelWriter() {}
 private static final String NS="http://schemas.openxmlformats.org/spreadsheetml/2006/main";
 private static final String REL="http://schemas.openxmlformats.org/officeDocument/2006/relationships";
 private static final String PKG="http://schemas.openxmlformats.org/package/2006/relationships";
 private static final String XML="<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>";
 private record Sheet(String name,String title,String note,List<String> headers,List<List<Object>> rows){}
 static byte[] generate(AdminReportService.ReportResult report){
  List<Sheet> sheets=new ArrayList<>();
  List<List<Object>> summary=new ArrayList<>();
  summary.add(List.of("Generado",report.generatedAt()));
  if(!report.subtitle().isBlank())summary.add(List.of("Observaciones",report.subtitle()));
  report.filters().forEach((k,v)->summary.add(Arrays.asList(k,v)));
  for(var s:report.sections())summary.add(List.of(s.title(),s.total()));
  for(String w:report.warnings())summary.add(List.of("Aviso",w));
  sheets.add(new Sheet("Resumen",report.title(),"ChambaCerca · Informe administrativo · Filtros y totales",List.of("Concepto","Valor"),summary));
  if(report.includeSummary()){
   Map<String,String> labels=Map.ofEntries(Map.entry("usuarios","Clientes y trabajadores"),Map.entry("cuentasActivas","Cuentas activas"),Map.entry("perfilesIncompletos","Perfiles incompletos"),Map.entry("trabajos","Trabajos publicados"),Map.entry("realizados","Trabajos realizados"),Map.entry("abiertos","Trabajos abiertos"),Map.entry("enCurso","Trabajos en curso"),Map.entry("cancelados","Trabajos cancelados"),Map.entry("solicitudesAyudantes","Solicitudes de ayudantes"),Map.entry("presupuestosFinalizados","Presupuesto finalizado (S/)"));
   List<List<Object>> metrics=new ArrayList<>();report.metrics().forEach((k,v)->metrics.add(Arrays.asList(labels.getOrDefault(k,k),v)));
   sheets.add(new Sheet("Indicadores","Indicadores generales","Los presupuestos no equivalen a pagos cobrados.",List.of("Indicador","Valor"),metrics));
   sheets.add(new Sheet("Estados","Estados de trabajos","Distribución de publicaciones",List.of("Estado","Total"),report.statuses().stream().map(r->Arrays.asList(r.get("estado"),r.get("total"))).toList()));
   sheets.add(new Sheet("Demanda","Oficios más solicitados","Cantidad de publicaciones",List.of("Oficio","Total"),report.topOficios().stream().map(r->Arrays.asList(r.get("nombre"),r.get("total"))).toList()));
  }
  Set<String> used=new HashSet<>();sheets.forEach(s->used.add(s.name.toLowerCase(Locale.ROOT)));
  for(var section:report.sections()){
   String base=section.title().replaceAll("[\\[\\]:*?/\\\\]"," ").trim();if(base.isBlank())base="Detalle";if(base.length()>31)base=base.substring(0,31);
   String name=base;int n=2;while(!used.add(name.toLowerCase(Locale.ROOT))){String suffix=" "+n++;name=base.substring(0,Math.min(base.length(),31-suffix.length()))+suffix;}
   List<List<Object>> data=new ArrayList<>();for(var row:section.rows()){List<Object> values=new ArrayList<>();for(var col:section.columns())values.add(row.get(col.key()));data.add(values);}
   sheets.add(new Sheet(name,section.title(),section.description()+" · Total: "+section.total()+(section.truncated()?" · Exportación limitada":""),section.columns().stream().map(AdminReportService.Column::label).toList(),data));
  }
  try(var bytes=new ByteArrayOutputStream();var zip=new ZipOutputStream(bytes,StandardCharsets.UTF_8)){
   StringBuilder types=new StringBuilder(XML+"<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>");
   StringBuilder book=new StringBuilder(XML+"<workbook xmlns=\""+NS+"\" xmlns:r=\""+REL+"\"><sheets>");
   StringBuilder rels=new StringBuilder(XML+"<Relationships xmlns=\""+PKG+"\">");
   for(int i=0;i<sheets.size();i++){int num=i+1;types.append("<Override PartName=\"/xl/worksheets/sheet"+num+".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");book.append("<sheet name=\""+esc(sheets.get(i).name)+"\" sheetId=\""+num+"\" r:id=\"rId"+num+"\"/>");rels.append("<Relationship Id=\"rId"+num+"\" Type=\""+REL+"/worksheet\" Target=\"worksheets/sheet"+num+".xml\"/>");put(zip,"xl/worksheets/sheet"+num+".xml",worksheet(sheets.get(i)));}
   rels.append("<Relationship Id=\"rIdStyles\" Type=\""+REL+"/styles\" Target=\"styles.xml\"/></Relationships>");
   put(zip,"[Content_Types].xml",types+"</Types>");put(zip,"_rels/.rels",XML+"<Relationships xmlns=\""+PKG+"\"><Relationship Id=\"rId1\" Type=\""+REL+"/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");
   put(zip,"xl/workbook.xml",book+"</sheets></workbook>");put(zip,"xl/_rels/workbook.xml.rels",rels.toString());put(zip,"xl/styles.xml",styles());zip.finish();return bytes.toByteArray();
  }catch(IOException ex){throw new UncheckedIOException(ex);}
 }
 private static String worksheet(Sheet s){
  int count=s.headers.size();String last=col(count-1);
  StringBuilder x=new StringBuilder(XML+"<worksheet xmlns=\""+NS+"\"><sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"4\" topLeftCell=\"A5\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews><sheetFormatPr defaultRowHeight=\"18\"/><cols>");
  double[] widths=new double[count];for(int i=0;i<count;i++){int width=s.headers.get(i).length()+3;for(var row:s.rows){Object value=row.get(i);if(value!=null)width=Math.max(width,Math.min(62,value.toString().length()+2));}widths[i]=Math.max(14,Math.min(62,width));x.append("<col min=\""+(i+1)+"\" max=\""+(i+1)+"\" width=\""+widths[i]+"\" customWidth=\"1\"/>");}
  x.append("</cols><sheetData><row r=\"1\" ht=\"30\" customHeight=\"1\">");cell(x,0,1,s.title,1);x.append("</row><row r=\"2\" ht=\"36\" customHeight=\"1\">");cell(x,0,2,s.note,2);x.append("</row><row r=\"4\" ht=\"24\" customHeight=\"1\">");for(int i=0;i<count;i++)cell(x,i,4,s.headers.get(i),3);x.append("</row>");
  int r=5;for(var row:s.rows){int lines=1;for(int i=0;i<count;i++){Object v=row.get(i);if(v!=null){int chars=Math.max(10,(int)widths[i]-3);int total=0;for(String line:v.toString().split("\\R",-1))total+=Math.max(1,(line.length()+chars-1)/chars);lines=Math.max(lines,total);}}int height=Math.min(360,Math.max(20,lines*16+4));x.append("<row r=\""+r+"\" ht=\""+height+"\" customHeight=\"1\">");for(int i=0;i<count;i++)cell(x,i,r,row.get(i),r%2==0?5:4);x.append("</row>");r++;}
  x.append("</sheetData><autoFilter ref=\"A4:"+last+Math.max(4,r-1)+"\"/>");if(count>1)x.append("<mergeCells count=\"2\"><mergeCell ref=\"A1:"+last+"1\"/><mergeCell ref=\"A2:"+last+"2\"/></mergeCells>");return x+"</worksheet>";
 }
 private static String col(int i){StringBuilder b=new StringBuilder();for(int n=i+1;n>0;n=(n-1)/26)b.append((char)('A'+(n-1)%26));return b.reverse().toString();}
 private static void cell(StringBuilder x,int c,int r,Object value,int style){String ref=col(c)+r;if(value instanceof Number n && Double.isFinite(n.doubleValue())){x.append("<c r=\""+ref+"\" s=\""+style+"\"><v>"+n+"</v></c>");return;}String text=value==null?"":String.valueOf(value);if(text.length()>32767)text=text.substring(0,32767);x.append("<c r=\""+ref+"\" s=\""+style+"\" t=\"inlineStr\"><is><t xml:space=\"preserve\">"+esc(text)+"</t></is></c>");}
 private static String esc(String s){StringBuilder b=new StringBuilder();s.codePoints().forEach(cp->{if(cp==9||cp==10||cp==13||cp>=32&&cp<=0xD7FF||cp>=0xE000&&cp<=0xFFFD||cp>=0x10000&&cp<=0x10FFFF)b.appendCodePoint(cp);});return b.toString().replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&apos;");}
 private static void put(ZipOutputStream z,String name,String value)throws IOException{z.putNextEntry(new ZipEntry(name));z.write(value.getBytes(StandardCharsets.UTF_8));z.closeEntry();}
 private static String styles(){return XML+"<styleSheet xmlns=\""+NS+"\">"+"""
 <fonts count="4"><font><sz val="11"/><name val="Calibri"/><color rgb="FF24354A"/></font><font><b/><sz val="17"/><name val="Calibri"/><color rgb="FFFFFFFF"/></font><font><sz val="11"/><name val="Calibri"/><color rgb="FF53677A"/></font><font><b/><sz val="11"/><name val="Calibri"/><color rgb="FFFFFFFF"/></font></fonts>
 <fills count="5"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FF163758"/><bgColor indexed="64"/></patternFill></fill><fill><patternFill patternType="solid"><fgColor rgb="FF216BC4"/><bgColor indexed="64"/></patternFill></fill><fill><patternFill patternType="solid"><fgColor rgb="FFEAF2FA"/><bgColor indexed="64"/></patternFill></fill></fills>
 <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
 <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
 <cellXfs count="6"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf><xf numFmtId="0" fontId="2" fillId="0" borderId="0" xfId="0" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf><xf numFmtId="0" fontId="3" fillId="3" borderId="0" xfId="0" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf><xf numFmtId="0" fontId="0" fillId="4" borderId="0" xfId="0" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf></cellXfs>
 <cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>
 </styleSheet>
 """;}
}
