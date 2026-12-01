package pe.edu.utp.chambacerca;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
@RestControllerAdvice
class RestErrors {
 @ExceptionHandler(MethodArgumentNotValidException.class)
 ResponseEntity<Map<String,Object>> invalid(MethodArgumentNotValidException e){
  var fields=e.getBindingResult().getFieldErrors().stream().collect(Collectors.toMap(f->f.getField(),f->f.getDefaultMessage()==null?"Inválido":f.getDefaultMessage(),(a,b)->a));
  return ResponseEntity.badRequest().body(Map.of("error","Revisa los datos enviados","fields",fields));
 }
 @ExceptionHandler(DataIntegrityViolationException.class)
 ResponseEntity<Map<String,String>> db(DataIntegrityViolationException e){
  for(Throwable cause=e;cause!=null;cause=cause.getCause())if(cause instanceof java.sql.SQLException sql&&"23P01".equals(sql.getSQLState()))return ResponseEntity.status(409).body(Map.of("error","El horario coincide con otro compromiso de una de las partes. Revisa la disponibilidad y deja al menos 15 minutos de separación."));
  return ResponseEntity.status(409).body(Map.of("error","Los datos incumplen una restricción o el horario está ocupado."));
 }
 @ExceptionHandler(ResponseStatusException.class)
 ResponseEntity<Map<String,String>> status(ResponseStatusException e){return ResponseEntity.status(e.getStatusCode()).body(Map.of("error",e.getReason()==null?"Error":e.getReason()));}
}
