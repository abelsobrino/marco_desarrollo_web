package pe.edu.utp.chambacerca;
import java.time.LocalDate;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
interface PerfilRepository extends JpaRepository<Perfil,UUID>{}
interface PublicacionRepository extends JpaRepository<Publicacion,UUID>{
 List<Publicacion> findByEstadoAndFechaGreaterThanEqualOrderByFechaAsc(String estado,LocalDate fecha);
 List<Publicacion> findByClienteIdOrderByFechaDesc(UUID id);
}
interface ExternoRepository extends JpaRepository<TrabajoExterno,UUID>{
 List<TrabajoExterno> findByTrabajadorIdAndFechaBetweenOrderByFechaAscHoraInicioAsc(UUID trabajador,LocalDate desde,LocalDate hasta);
 @Query(value="select count(*) from public.trabajos_externos where trabajador_id=:id and fecha=:fecha and estado='programado' and id <> :exclude and hora_inicio<:fin and :inicio<hora_fin",nativeQuery=true)
 long contarCruces(@Param("id") UUID id, @Param("fecha") LocalDate fecha, @Param("inicio") java.time.LocalTime inicio,@Param("fin") java.time.LocalTime fin, @Param("exclude") UUID exclude);
}
interface DistritoRepository extends JpaRepository<Distrito,Integer>{List<Distrito> findAllByOrderByNombreAsc();}
interface OficioRepository extends JpaRepository<Oficio,Integer>{List<Oficio> findAllByOrderByNombreAsc();}
