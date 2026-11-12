package pe.edu.utp.chambacerca;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import jakarta.servlet.http.HttpServletRequest;

record DniInput(@NotBlank @Pattern(regexp="\\d{8}") String dni,
 @NotNull @Pattern(regexp="validar|registrar") String accion,
 String email,String password,LocalDate fecha_nacimiento,Boolean acepto,String rol){}
@RestController
class DniController {
 private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(7)).build();
 private final ObjectMapper mapper;
 private final String dniUrl,dniToken,supabaseUrl,publishable;
 private final ConcurrentHashMap<String,Attempt> attempts=new ConcurrentHashMap<>();
 record Attempt(long bucket,int count){}
 DniController(ObjectMapper mapper,
   @Value("${DNI_PROVIDER_URL:https://api.apiperu.dev/dni}") String dniUrl,
   @Value("${DNI_PROVIDER_TOKEN:}") String dniToken,
   @Value("${app.supabase-url}") String supabaseUrl,
   @Value("${SUPABASE_PUBLISHABLE_KEY:}") String publishable){
  this.mapper=mapper;this.dniUrl=dniUrl;this.dniToken=dniToken;this.supabaseUrl=supabaseUrl;this.publishable=publishable;
 }
 private void throttle(HttpServletRequest req){
  String ip=req.getRemoteAddr();long bucket=System.currentTimeMillis()/3_600_000;
  Attempt a=attempts.compute(ip,(k,v)->v==null||v.bucket()!=bucket?new Attempt(bucket,1):new Attempt(bucket,v.count()+1));
  if(a.count()>12)throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Demasiados intentos. Vuelve a intentar más tarde.");
 }
 private JsonNode send(HttpRequest req){
  try{
   HttpResponse<String> r=http.send(req,HttpResponse.BodyHandlers.ofString());
   if(r.statusCode()==429)throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Límite de consultas alcanzado");
   if(r.statusCode()<200||r.statusCode()>=300)throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"El proveedor no pudo procesar la solicitud");
   return mapper.readTree(r.body());
  }catch(InterruptedException ex){Thread.currentThread().interrupt();throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Consulta interrumpida");}
   catch(java.io.IOException ex){throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Servicio de DNI temporalmente no disponible");}
 }
 private String text(JsonNode node,String field){return node.path(field).asText("").trim();}
 @PostMapping("/api/registro-dni")
 Map<String,Object> validate(@Valid @RequestBody DniInput data,HttpServletRequest req){
  throttle(req);
  if(dniToken.isBlank())throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Configura DNI_PROVIDER_TOKEN en Spring Boot");
  String email=data.email()==null?"":data.email().trim().toLowerCase(Locale.ROOT);
  if("registrar".equals(data.accion())){
   if(data.rol()==null||!Set.of("CLIENTE","TRABAJADOR").contains(data.rol()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Elige un rol válido");
   if(!Boolean.TRUE.equals(data.acepto()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Debes aceptar los términos");
   if(data.fecha_nacimiento()==null||data.fecha_nacimiento().isAfter(LocalDate.now(ZoneId.of("America/Lima")).minusYears(18)))
    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Debes declarar una edad de 18 años o más");
   if(!email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Correo inválido");
   if(!goodPassword(data.password()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Contraseña insegura: utiliza 12–72 caracteres, mayúscula, minúscula, número y símbolo");
  }
  String name=lookup(data.dni());
  if("validar".equals(data.accion()))return Map.of("ok",true,"nombre",name,"mayorEdadVerificada",false,"requiereFechaNacimiento",true);
  if(publishable.isBlank())throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Configura SUPABASE_PUBLISHABLE_KEY");
  try{
   Map<String,Object> metadata=new LinkedHashMap<>();metadata.put("nombre",name);metadata.put("rol_inicial",data.rol());metadata.put("dni_consultado",true);metadata.put("identidad_verificada",false);
   metadata.put("mayor_edad_declarada",true);metadata.put("fecha_nacimiento_declarada",data.fecha_nacimiento().toString());metadata.put("acepto_terminos_en",Instant.now().toString());
   var payload=Map.of("email",email,"password",data.password(),"data",metadata);
   HttpRequest request=HttpRequest.newBuilder(URI.create(supabaseUrl.replaceAll("/+$","")+"/auth/v1/signup"))
      .timeout(Duration.ofSeconds(12)).header("Content-Type","application/json")
      .header("apikey",publishable).POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload))).build();
   HttpResponse<String> response=http.send(request,HttpResponse.BodyHandlers.ofString());
   if(response.statusCode()==429)throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Demasiados registros, intenta más tarde");
   if(response.statusCode()<200||response.statusCode()>=300)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"No se pudo completar el registro; revisa el correo y contraseña");
   return Map.of("ok",true,"mensaje","Introduce el código de seis dígitos enviado a tu correo");
  }catch(InterruptedException e){Thread.currentThread().interrupt();throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Registro interrumpido");}
   catch(java.io.IOException e){throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"No se pudo conectar con Supabase Auth");}
 }
 private String lookup(String dni){
  try{
   HttpRequest request=HttpRequest.newBuilder(URI.create(dniUrl)).timeout(Duration.ofSeconds(10))
    .header("Authorization","Bearer "+dniToken).header("Content-Type","application/json")
    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(Map.of("dni",dni)))).build();
   JsonNode result=send(request);
   if(!result.path("success").asBoolean(false)||result.path("data").isMissingNode())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"No se encontraron datos para este DNI");
   JsonNode v=result.path("data");String name=String.join(" ",List.of(text(v,"nombres"),text(v,"apellido_paterno"),text(v,"apellido_materno"))).trim().replaceAll(" +"," ");
   if(name.isBlank()||text(v,"apellido_paterno").isBlank())throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"El proveedor no devolvió los nombres completos");
   StringBuilder resultName=new StringBuilder();boolean capitalize=true;
   for(char c:name.toLowerCase(new Locale("es","PE")).toCharArray()){
    resultName.append(capitalize?Character.toUpperCase(c):c);capitalize=Character.isWhitespace(c)||c=='-'||c=='\'';
   }
   return resultName.toString();
  }catch(java.io.IOException e){throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"No se pudo consultar el DNI");}
 }
 private boolean goodPassword(String password){return password!=null && password.length()>=12 && password.length()<=72 && password.matches("(?s).*[A-ZÁÉÍÓÚÑ].*") && password.matches("(?s).*[a-záéíóúñ].*") && password.matches("(?s).*\\d.*") && password.matches("(?s).*[^\\p{L}\\p{N}\\s].*");}
}
