package pe.edu.utp.chambacerca;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcType;
import org.hibernate.type.descriptor.jdbc.LocalDateJdbcType;
import org.hibernate.type.descriptor.jdbc.LocalTimeJdbcType;
import java.math.BigDecimal;
import java.time.*;
import java.util.UUID;

@Entity @Table(name="perfiles",schema="public")
class Perfil {
 @Id UUID id;
 String nombre;
 @Column(name="distrito_id") Integer distritoId;
 String presentacion;
 @Column(name="ofrece_servicios") boolean ofreceServicios;
 @Column(name="foto_path") String fotoPath;
 @Column(name="creado_en", insertable=false,updatable=false) OffsetDateTime creadoEn;
 protected Perfil(){}
}
@Entity @Table(name="publicaciones",schema="public")
class Publicacion {
 @Id UUID id;
 @Column(name="cliente_id") UUID clienteId;
 @Column(name="trabajador_id") UUID trabajadorId;
 @Column(name="oficio_id") Integer oficioId;
 @Column(name="distrito_id") Integer distritoId;
 String titulo;
 @Column(length=4000) String descripcion;
 @JdbcType(LocalDateJdbcType.class) LocalDate fecha;
 @Column(name="hora_requerida") @JdbcType(LocalTimeJdbcType.class) LocalTime horaRequerida;
 BigDecimal pago;
 @Column(name="modalidad_pago") String modalidadPago;
 String estado;
 @Column(name="creado_en",insertable=false,updatable=false) OffsetDateTime creadoEn;
 protected Publicacion(){}
}
@Entity @Table(name="trabajos_externos",schema="public")
class TrabajoExterno {
 @Id UUID id;
 @Column(name="trabajador_id") UUID trabajadorId;
 String titulo;
 @JdbcType(LocalDateJdbcType.class) LocalDate fecha;
 @Column(name="hora_inicio") @JdbcType(LocalTimeJdbcType.class) LocalTime horaInicio;
 @Column(name="hora_fin") @JdbcType(LocalTimeJdbcType.class) LocalTime horaFin;
 String lugar;
 String cliente;
 String detalles;
 String estado;
 @Column(name="creado_en",insertable=false,updatable=false) OffsetDateTime creadoEn;
 @Column(name="actualizado_en",insertable=false,updatable=false) OffsetDateTime actualizadoEn;
 protected TrabajoExterno(){}
}
@Entity @Table(name="distritos",schema="public")
class Distrito {
 @Id Integer id;
 String nombre;
 String provincia;
 String departamento;
 BigDecimal latitud;
 BigDecimal longitud;
 protected Distrito(){}
}
@Entity @Table(name="oficios",schema="public")
class Oficio {
 @Id Integer id;
 String nombre;
 boolean activo;
 @Column(name="categoria_id") Integer categoriaId;
 @Column(name="es_general") boolean general;
 String especialidad;
 protected Oficio(){}
}
