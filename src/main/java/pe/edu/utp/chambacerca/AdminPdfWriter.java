package pe.edu.utp.chambacerca;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;

/** Generador PDF autocontenido: sin CDNs ni dependencias adicionales. PDF multipágina con tablas completas. */
final class AdminPdfWriter {
 private static final int PAGE_W=842,PAGE_H=595;
 private static final float LEFT=35,RIGHT=807,BOTTOM=48,TOP=503;
 private static final Charset PDF_CHARSET=Charset.forName("windows-1252");
 private final List<StringBuilder> pages=new ArrayList<>();
 private StringBuilder content;
 private float y;
 private int colorIndex=0;
 private final String issuedAt;

 private AdminPdfWriter(String issuedAt){this.issuedAt=issuedAt;}
 static byte[] generate(AdminReportService.ReportResult report){
  AdminPdfWriter p=new AdminPdfWriter(report.generatedAt());
  p.cover(report);
  for(AdminReportService.ReportSection section:report.sections())p.writeSection(section);
  p.writeWarnings(report.warnings());
  return p.finish();
 }
 private static String num(Object o){return o==null?"0":String.valueOf(o);}
 private static String clean(Object raw){
  if(raw==null)return "—";
  String input=String.valueOf(raw).replace('\r',' ').replace('\n',' ').replace('\t',' ').trim();
  return input.isEmpty()?"—":input.replaceAll("[\\p{Cntrl}]"," ");
 }
 private static String pdfString(String str){
  // WinAnsiEncoding supports accents/ñ; substitute glyphs not representable by Helvetica.
  String normalized=str.replace('→','>').replace('•','-').replace('≤','<').replace('≥','>')
    .replace(' ',' ').replace('—','-').replace('✓','V').replace('✗','X');
  var b=PDF_CHARSET.encode(normalized);
  StringBuilder out=new StringBuilder("<");
  while(b.hasRemaining())out.append(String.format(Locale.ROOT,"%02X",b.get() & 0xff));
  return out.append('>').toString();
 }
 private void addPage(){
  content=new StringBuilder(9000);pages.add(content);y=TOP;
  fill(0,0,PAGE_W,PAGE_H,"#ffffff");
  fill(0,PAGE_H-64,PAGE_W,64,"#0b2959");
  text("CHAMBA CERCA",LEFT,PAGE_H-32,16,true,"#ffffff");
  text("INFORMES · PANEL ADMINISTRATIVO",230,PAGE_H-29,9,false,"#c8dfff");
  line(LEFT,37,RIGHT,37,"#dce6f4");
 }
 private void text(String t,float x,float atY,float size,boolean bold,String color){
  content.append("BT /F").append(bold?"B":"R").append(' ').append(n(size)).append(" Tf ")
   .append(rgb(color)).append(" rg 1 0 0 1 ").append(n(x)).append(' ').append(n(atY))
   .append(" Tm ").append(pdfString(clean(t))).append(" Tj ET\n");
 }
 private static String n(float f){return String.format(Locale.ROOT,"%.2f",f);}
 private static String rgb(String color){
  int hex=Integer.parseInt(color.substring(1),16);
  return n(((hex>>16)&255)/255f)+" "+n(((hex>>8)&255)/255f)+" "+n((hex&255)/255f);
 }
 private void fill(float x,float bottom,float width,float height,String color){
  content.append(rgb(color)).append(" rg ").append(n(x)).append(' ').append(n(bottom)).append(' ')
   .append(n(width)).append(' ').append(n(height)).append(" re f\n");
 }
 private void line(float x,float atY,float x2,float y2,String color){
  content.append(rgb(color)).append(" RG 0.65 w ").append(n(x)).append(' ').append(n(atY))
    .append(" m ").append(n(x2)).append(' ').append(n(y2)).append(" l S\n");
 }
 private void heading(String title,String description){
  if(y<130)addPage();
  text(title,LEFT,y,17,true,"#0b2959");y-=23;
  if(description!=null&&!description.isBlank()){
   for(String s:wrap(description,112)){
    if(y<70)addPage();text(s,LEFT,y,8.5f,false,"#536781");y-=12;
   }
  }
  y-=10;
 }
 private void cover(AdminReportService.ReportResult data){
  addPage();
  fill(LEFT,y-79,RIGHT-LEFT,89,"#edf5ff");
  List<String> titleLines=wrap(data.title(),68);
  for(int i=0;i<Math.min(2,titleLines.size());i++)text(titleLines.get(i),LEFT+18,y-23-i*21,18,true,"#0b2959");
  if(!data.subtitle().isBlank()){
   List<String> lines=wrap(data.subtitle(),120);
   int count=Math.min(2,lines.size());
   for(int i=0;i<count;i++)text(lines.get(i),LEFT+18,y-(titleLines.size()>1?62:45)-i*11,9,false,"#335474");
  }
  text("Emitido: "+data.generatedAt(),LEFT+18,y-74,8,false,"#41678a");
  y-=115;
  text("FILTROS APLICADOS",LEFT,y,10,true,"#0b2959");y-=17;
  for(var filter:data.filters().entrySet()){
   if(y<140)addPage();
   text(filter.getKey()+": "+filter.getValue(),LEFT+7,y,8,false,"#3f5974");y-=14;
  }
  y-=12;
  if(data.includeSummary()){
   if(y<225)addPage();
   text("INDICADORES GENERALES",LEFT,y,11,true,"#0b2959");y-=22;
   Map<String,String> labels=new LinkedHashMap<>();
   labels.put("usuarios","Clientes y trabajadores");labels.put("cuentasActivas","Cuentas activas");
   labels.put("perfilesIncompletos","Perfiles por completar");labels.put("trabajos","Trabajos publicados");
   labels.put("realizados","Trabajos realizados");labels.put("abiertos","Trabajos abiertos");
   labels.put("enCurso","Trabajos en curso");labels.put("cancelados","Trabajos cancelados");
   labels.put("solicitudesAyudantes","Solicitudes de ayudantes");labels.put("ayudantesFinalizados","Ayudantes finalizados");
   int i=0;
   for(var entry:labels.entrySet()){
    int col=i%5,row=i/5;
    float w=145,x=LEFT+(w+11)*col, top=y-69*row;
    fill(x,top-57,w,57,"#f0f6fc");
    text(entry.getValue(),x+8,top-17,7.5f,false,"#4a6281");
    text(num(data.metrics().get(entry.getKey())),x+8,top-39,16,true,"#1668ad");i++;
   }
   y-=149;
   if(y<140)addPage();
   text("Presupuestos en trabajos finalizados: S/ "+num(data.metrics().get("presupuestosFinalizados")),LEFT,y,9,true,"#0b2959");
   text("Monto presupuestado; no representa pagos verificados.",LEFT,y-14,8,false,"#697991");y-=34;
   if(!data.statuses().isEmpty() || !data.topOficios().isEmpty()) {
    addPage();heading("Análisis de actividad", "Indicadores de evolución según estado y demanda de oficios.");
   }
   if(!data.statuses().isEmpty()){
    if(y<135)addPage();
    text("ESTADO DE TRABAJOS",LEFT,y,10,true,"#0b2959");y-=17;
    long max=1;for(Map<String,Object> s:data.statuses())max=Math.max(max,Long.parseLong(num(s.get("total"))));
    for(Map<String,Object> s:data.statuses()){
     if(y<70)addPage();
     long v=Long.parseLong(num(s.get("total")));
     text(clean(s.get("estado")),LEFT+3,y,8,false,"#335474");
     fill(LEFT+105,y-3,Math.max(1,(float)v/max*420),10,"#67a6e7");
     text(String.valueOf(v),LEFT+535,y,8,true,"#0b2959");y-=18;
    }
   }
   if(!data.topOficios().isEmpty()){
    if(y<120)addPage();
    text("OFICIOS MÁS SOLICITADOS",LEFT,y,10,true,"#0b2959");y-=16;
    for(Map<String,Object> o:data.topOficios()){
     if(y<70)addPage();
     text(clean(o.get("nombre")),LEFT+6,y,8,false,"#335474");
     fill(LEFT+160,y-3,Math.max(2,Math.min(340,Float.parseFloat(num(o.get("total")))*16)),10,"#5d9dd8");
     text(num(o.get("total")),LEFT+510,y,8,true,"#0b2959");y-=22;
    }
   }
  }
 }
 // Al imprimir muchas columnas, las distribuimos en páginas horizontales separadas.
 // La primera columna identificadora se repite en cada bloque para facilitar la lectura.
 private static List<List<AdminReportService.Column>> columnGroups(List<AdminReportService.Column> cols){
  if(cols.size()<=5)return List.of(cols);
  int groups=(int)Math.ceil((cols.size()-1)/4.0);
  int perGroup=(int)Math.ceil((cols.size()-1)/(double)groups);
  List<List<AdminReportService.Column>> parts=new ArrayList<>();
  for(int at=1;at<cols.size();at+=perGroup){
   List<AdminReportService.Column> part=new ArrayList<>();
   part.add(cols.get(0));
   part.addAll(cols.subList(at,Math.min(cols.size(),at+perGroup)));
   parts.add(part);
  }
  return parts;
 }
 private static int cellChars(float width,float fontSize){
  // Cálculo conservador (1em por carácter) para evitar que palabras largas se desborden.
  return Math.max(3,(int)Math.floor((width-14)/(fontSize*1.0f)));
 }
 private void writeSection(AdminReportService.ReportSection section){
  List<List<AdminReportService.Column>> groups=columnGroups(section.columns());
  for(int groupNo=0;groupNo<groups.size();groupNo++){
   if(y<240 || pages.size()==1 || groupNo>0)addPage();
   else y-=22;
   String title=section.title()+" ("+section.total()+" registros)";
   if(groups.size()>1)title+=" · columnas "+(groupNo+1)+" de "+groups.size();
   heading(title,section.description());
   if(groups.size()>1){
    text("Las columnas se presentan por bloques para evitar recortes. La primera identifica cada fila.",LEFT,y,8,false,"#456381");y-=16;
   }
   if(section.truncated()){
    text("AVISO: exportación limitada; filtra por fechas para incluir registros restantes.",LEFT,y,8,true,"#a44239");y-=16;
   }
   if(section.rows().isEmpty()){
    text("No se encontraron registros con los filtros seleccionados.",LEFT+7,y,10,false,"#536781");
    break;
   }
   List<AdminReportService.Column> cols=groups.get(groupNo);
   float[] widths=widths(cols);
   drawTableHeader(cols,widths);
   int rowIndex=0;
   for(Map<String,Object> row:section.rows()){
    List<List<String>> cells=new ArrayList<>();
    for(int j=0;j<cols.size();j++){
     String val=clean(row.get(cols.get(j).key()));
     cells.add(wrap(val,cellChars(widths[j],7)));
    }
    int[] offsets=new int[cols.size()];boolean more=true;
    while(more){
     if(y<70){addPage();heading(section.title()+" (continuación, bloque "+(groupNo+1)+"/"+groups.size()+")",null);drawTableHeader(cols,widths);}
     int linesAvailable=Math.max(1,(int)((y-BOTTOM-10)/9f));
     int needed=1;
     for(int j=0;j<cols.size();j++)needed=Math.max(needed,cells.get(j).size()-offsets[j]);
     int lines=Math.min(needed,linesAvailable);
     float h=lines*9+9;
     if(rowIndex%2==0)fill(LEFT,y-h,RIGHT-LEFT,h,"#f2f7ff");
     float x=LEFT;
     for(int j=0;j<cols.size();j++){
      List<String> linesCell=cells.get(j);
      int count=Math.min(lines,linesCell.size()-offsets[j]);
      for(int k=0;k<count;k++){
       text(linesCell.get(offsets[j]+k),x+5,y-13-k*9,7,false,"#1c334d");
      }
      offsets[j]+=count;x+=widths[j];
     }
     y-=h;line(LEFT,y,RIGHT,y,"#dce7f3");
     more=false;for(int j=0;j<cols.size();j++)if(offsets[j]<cells.get(j).size())more=true;
     if(more){addPage();heading(section.title()+" (continuación, bloque "+(groupNo+1)+"/"+groups.size()+")",null);drawTableHeader(cols,widths);}
    }
    rowIndex++;
   }
  }
 }
 private float[] widths(List<AdminReportService.Column> columns){
  double sum=0;double[] weights=new double[columns.size()];
  for(int i=0;i<columns.size();i++){
   String key=columns.get(i).key();
   double w=(key.equals("titulo")||key.equals("trabajo")||key.equals("detalle"))?2.05:
      (key.equals("correo")||key.equals("nombre")||key.equals("id")||key.equals("solicitante")||key.equals("destinatario"))?1.55:1;
   weights[i]=w;sum+=w;
  }
  float[] widths=new float[columns.size()];
  for(int i=0;i<columns.size();i++)widths[i]=(float)((RIGHT-LEFT)*weights[i]/sum);
  return widths;
 }
 private void drawTableHeader(List<AdminReportService.Column> cols,float[] widths){
  List<List<String>> headers=new ArrayList<>();
  int lineCount=1;
  for(int i=0;i<cols.size();i++){
   List<String> wrapped=wrap(cols.get(i).label(),cellChars(widths[i],7.5f));
   headers.add(wrapped);lineCount=Math.max(lineCount,wrapped.size());
  }
  float h=13+10*lineCount;
  fill(LEFT,y-h,RIGHT-LEFT,h,"#dcecff");
  float x=LEFT;
  for(int i=0;i<cols.size();i++){
   List<String> labels=headers.get(i);
   for(int j=0;j<labels.size();j++)text(labels.get(j),x+5,y-15-j*10,7.5f,true,"#0b2959");
   x+=widths[i];
  }
  y-=h;line(LEFT,y,RIGHT,y,"#a9cce9");
 }
 private void writeWarnings(List<String> warnings){
  if(warnings.isEmpty())return;
  if(y<100)addPage();
  y-=13;heading("Notas y límites del reporte",null);
  for(String warning:warnings){
   for(String line:wrap("- "+warning,125)){
    if(y<70)addPage();text(line,LEFT+5,y,8,false,"#5f7189");y-=12;
   }
  }
 }
 private static List<String> wrap(String value,int limit){
  value=clean(value);
  var result=new ArrayList<String>();
  if(value.length()<=limit)return List.of(value);
  StringBuilder line=new StringBuilder();
  for(String word:value.split("\\s+")){
   while(word.length()>limit){
    if(line.length()>0){result.add(line.toString());line.setLength(0);}
    result.add(word.substring(0,limit));word=word.substring(limit);
   }
   if(line.length()>0&&line.length()+1+word.length()>limit){result.add(line.toString());line.setLength(0);}
   if(line.length()>0)line.append(' ');
   line.append(word);
  }
  if(line.length()>0)result.add(line.toString());
  if(result.isEmpty())result.add("");
  return result;
 }
 private byte[] finish(){
  for(int i=0;i<pages.size();i++){
   StringBuilder page=pages.get(i);
   page.append("BT /FR 8 Tf ").append(rgb("#5e6f84"))
       .append(" rg 1 0 0 1 ").append(n(LEFT)).append(" 22 Tm ")
       .append(pdfString("ChambaCerca | confidencial - uso administrativo | "+issuedAt)).append(" Tj ET\n");
   page.append("BT /FB 8 Tf ").append(rgb("#5e6f84"))
       .append(" rg 1 0 0 1 732 22 Tm ")
       .append(pdfString("Página "+(i+1)+" / "+pages.size())).append(" Tj ET\n");
  }
  try{
   var out=new ByteArrayOutputStream();
   write(out,"%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n");
   int n=4+pages.size()*2;
   long[] offsets=new long[n+1];
   offsets[1]=out.size();write(out,"1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n");
   StringBuilder kids=new StringBuilder();for(int i=0;i<pages.size();i++)kids.append(5+2*i).append(" 0 R ");
   offsets[2]=out.size();write(out,"2 0 obj << /Type /Pages /Kids ["+kids+"] /Count "+pages.size()+" >> endobj\n");
   offsets[3]=out.size();write(out,"3 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >> endobj\n");
   offsets[4]=out.size();write(out,"4 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >> endobj\n");
   for(int i=0;i<pages.size();i++){
    int pageId=5+i*2,streamId=pageId+1;
    offsets[pageId]=out.size();
    write(out,pageId+" 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 "+PAGE_W+" "+PAGE_H+"] /Resources << /Font << /FR 3 0 R /FB 4 0 R >> >> /Contents "+streamId+" 0 R >> endobj\n");
    byte[] bytes=pages.get(i).toString().getBytes(StandardCharsets.ISO_8859_1);
    offsets[streamId]=out.size();
    write(out,streamId+" 0 obj << /Length "+bytes.length+" >> stream\n");out.write(bytes);write(out,"\nendstream endobj\n");
   }
   long xref=out.size();write(out,"xref\n0 "+(n+1)+"\n0000000000 65535 f \n");
   for(int i=1;i<=n;i++)write(out,String.format(Locale.ROOT,"%010d 00000 n \n",offsets[i]));
   write(out,"trailer << /Size "+(n+1)+" /Root 1 0 R >>\nstartxref\n"+xref+"\n%%EOF\n");
   return out.toByteArray();
  }catch(java.io.IOException ex){throw new IllegalStateException("Error al generar PDF",ex);}
 }
 private static void write(ByteArrayOutputStream o,String s)throws java.io.IOException{o.write(s.getBytes(StandardCharsets.ISO_8859_1));}
}
