package pe.edu.utp.chambacerca;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

final class AgendaRules {
 static final String MESSAGE="Debes dejar al menos 15 minutos entre compromisos.";
 private AgendaRules(){}
 static LocalDateTime conflict(JdbcTemplate jdbc,UUID uid,LocalDate date,LocalTime start,LocalTime end,UUID exclude){
  return jdbc.queryForObject("select cc_private.agenda_conflicto(ARRAY[?::uuid],?::date,?::time,?::time,'externo',?::uuid)",LocalDateTime.class,uid,date,start,end,exclude);
 }
 static void requireExternal(JdbcTemplate jdbc,UUID uid,LocalDate date,LocalTime start,LocalTime end,UUID exclude){
  LocalDateTime blockedUntil=conflict(jdbc,uid,date,start,end,exclude);
  if(blockedUntil==null)return;
  Duration length=Duration.between(start,end);
  String message=MESSAGE;
  for(int attempt=0;attempt<32;attempt++){
   LocalDateTime candidate=blockedUntil.truncatedTo(ChronoUnit.MINUTES);
   if(candidate.isBefore(blockedUntil))candidate=candidate.plusMinutes(1);
   LocalDateTime finish=candidate.plus(length);
   if(!candidate.toLocalDate().equals(date)||!finish.toLocalDate().equals(date))break;
   LocalDateTime next=conflict(jdbc,uid,date,candidate.toLocalTime(),finish.toLocalTime(),exclude);
   if(next==null){message+=" Horario sugerido: "+candidate.format(DateTimeFormatter.ofPattern("HH:mm"))+" – "+finish.format(DateTimeFormatter.ofPattern("HH:mm"))+" (sujeto a disponibilidad al guardar).";break;}
   if(!next.isAfter(blockedUntil))break;
   blockedUntil=next;
  }
  throw new ResponseStatusException(HttpStatus.CONFLICT,message);
 }
 static void requireRpc(JdbcTemplate jdbc,String function,UUID id,LocalTime start,LocalTime end){
  Boolean conflict=switch(function){
   case "programar_publicacion" -> jdbc.queryForObject("""
    select exists(select 1 from public.publicaciones p where p.id=? and
      cc_private.agenda_conflicto(ARRAY[p.cliente_id,p.trabajador_id],p.fecha,?::time,?::time,'reserva',
       (select r.id from public.reservas_agenda r where r.publicacion_id=p.id and r.estado in ('confirmada','finalizada') order by r.id limit 1)) is not null)
    """,Boolean.class,id,start,end);
   case "responder_reserva_directa" -> jdbc.queryForObject("""
    select exists(select 1 from public.reservas_agenda r where r.id=? and
      cc_private.agenda_conflicto(ARRAY[r.cliente_id,r.trabajador_id],r.fecha,r.hora_inicio,r.hora_fin,'reserva',r.id) is not null)
    """,Boolean.class,id);
   default -> false;
  };
  if(Boolean.TRUE.equals(conflict))throw new ResponseStatusException(HttpStatus.CONFLICT,MESSAGE);
 }
}
