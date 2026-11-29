package pe.edu.utp.chambacerca;
import java.time.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
final class JobDeadline {
 static final ZoneId LIMA=ZoneId.of("America/Lima");
 static boolean expired(LocalDate date, LocalTime time, LocalDateTime now){
  return time==null ? date.isBefore(now.toLocalDate()) : !date.atTime(time).isAfter(now);
 }
 static void requireFuture(LocalDate date,LocalTime time){
  if(expired(date,time,LocalDateTime.now(LIMA)))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"La fecha u hora de la solicitud ya pasó");
 }
 // Sin hora, permanece disponible hasta el final de la fecha (hora de Lima).
 static final String OPEN_SQL="(fecha > (now() at time zone 'America/Lima')::date or (fecha = (now() at time zone 'America/Lima')::date and (hora_requerida is null or hora_requerida > (now() at time zone 'America/Lima')::time)))";
}
