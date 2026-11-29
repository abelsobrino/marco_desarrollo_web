package pe.edu.utp.chambacerca;
import java.time.LocalDate;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
interface PerfilRepository extends JpaRepository<Perfil,UUID>{}
interface PublicacionRepository extends JpaRepository<Publicacion,UUID>{
 List<Publicacion> findByEstadoAndFechaGreaterThanEqualOrderByFechaAsc(String estado,LocalDate fecha);
 List<Publicacion> findByClienteIdOrderByFechaDesc(UUID id);
}
interface ExternoRepository extends JpaRepository<TrabajoExterno,UUID>{
 List<TrabajoExterno> findByTrabajadorIdAndFechaBetweenOrderByFechaAscHoraInicioAsc(UUID trabajador,LocalDate desde,LocalDate hasta);

}
interface DistritoRepository extends JpaRepository<Distrito,Integer>{List<Distrito> findAllByOrderByNombreAsc();}
interface OficioRepository extends JpaRepository<Oficio,Integer>{List<Oficio> findAllByOrderByNombreAsc();}
