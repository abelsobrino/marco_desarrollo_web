package pe.edu.utp.chambacerca;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.List;

record PerfilRequest(
 @NotNull Integer distrito_id,
 @NotNull @Size(max=2000) String presentacion,
 boolean ofrece_servicios,
 @Size(max=300) String foto_path
){}
record PublicacionRequest(
 @NotBlank @Size(min=5,max=120) String titulo,
 @NotBlank @Size(min=20,max=4000) String descripcion,
 @NotNull Integer oficio_id,
 @NotNull Integer distrito_id,
 @NotNull LocalDate fecha,
 LocalTime hora_requerida,
 @NotNull @DecimalMin("0.01") @DecimalMax("99999999.99") BigDecimal pago,
 @NotNull @Pattern(regexp="Por trabajo|Por día|Por hora") String modalidad_pago,
 boolean precio_negociable,
 @Size(max=3) List<@Size(max=250) String> imagen_paths
){}
record ExternoRequest(
 @NotBlank @Size(min=5,max=120) String titulo,
 @NotNull LocalDate fecha,
 @NotNull LocalTime hora_inicio,
 @NotNull LocalTime hora_fin,
 @NotNull @Size(max=250) String lugar,
 @NotNull @Size(max=120) String cliente,
 @NotNull @Size(max=1500) String detalles
){
 @AssertTrue(message="La hora final debe ser posterior al inicio")
 public boolean isHorarioValido(){return hora_inicio==null||hora_fin==null||hora_fin.isAfter(hora_inicio);}
}
record EstadoExternoRequest(@NotNull @Pattern(regexp="finalizado|cancelado") String estado){}
