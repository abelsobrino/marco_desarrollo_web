package pe.edu.utp.chambacerca;

import java.lang.reflect.Proxy;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.TimeZone;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.mapping.BasicValue;
import org.hibernate.type.descriptor.WrapperOptions;
import org.hibernate.type.descriptor.java.LocalDateJavaType;
import org.hibernate.type.descriptor.java.LocalTimeJavaType;
import org.hibernate.type.descriptor.jdbc.JdbcType;
import org.hibernate.type.descriptor.jdbc.LocalDateJdbcType;
import org.hibernate.type.descriptor.jdbc.LocalTimeJdbcType;

public class LocalAgendaTimeTest {
 @org.junit.jupiter.api.Test void preservaHorasLocales() throws Exception { main(new String[0]); }
 static void check(boolean value) { if (!value) throw new AssertionError("Fecha u hora local alterada"); }
 static JdbcType mapping(org.hibernate.boot.Metadata m,Class<?> entity,String field) {
  return ((BasicValue)m.getEntityBinding(entity.getName()).getProperty(field).getValue()).resolve().getJdbcMapping().getJdbcType();
 }
 public static void main(String[] args) throws Exception {
  TimeZone original=TimeZone.getDefault();
  var registry=new StandardServiceRegistryBuilder()
   .applySetting("hibernate.dialect","org.hibernate.dialect.PostgreSQLDialect")
   .applySetting("hibernate.boot.allow_jdbc_metadata_access",false)
   .applySetting("hibernate.jdbc.time_zone","UTC").build();
  try {
   var metadata=new MetadataSources(registry).addAnnotatedClass(TrabajoExterno.class).addAnnotatedClass(Publicacion.class).buildMetadata();
   check(mapping(metadata,TrabajoExterno.class,"horaInicio") instanceof LocalTimeJdbcType);
   check(mapping(metadata,TrabajoExterno.class,"horaFin") instanceof LocalTimeJdbcType);
   check(mapping(metadata,Publicacion.class,"horaRequerida") instanceof LocalTimeJdbcType);
   check(mapping(metadata,TrabajoExterno.class,"fecha") instanceof LocalDateJdbcType);
   check(mapping(metadata,Publicacion.class,"fecha") instanceof LocalDateJdbcType);
   var options=(WrapperOptions)Proxy.newProxyInstance(WrapperOptions.class.getClassLoader(),new Class[]{WrapperOptions.class},(p,m,a)->{
    if(m.getName().equals("getJdbcTimeZone"))return TimeZone.getTimeZone("UTC");
    throw new AssertionError(m.getName());
   });
   for(String zone:new String[]{"America/Lima","UTC"}) {
    TimeZone.setDefault(TimeZone.getTimeZone(zone));
    for(LocalTime time:new LocalTime[]{LocalTime.of(18,30),LocalTime.of(21,0),LocalTime.MIDNIGHT,LocalTime.of(23,55)}) {
     var ps=(PreparedStatement)Proxy.newProxyInstance(PreparedStatement.class.getClassLoader(),new Class[]{PreparedStatement.class},(p,m,a)->{
      check(m.getName().equals("setObject") && a[0].equals(1) && a[1].equals(time) && a[2].equals(Types.TIME));return null;
     });
     LocalTimeJdbcType.INSTANCE.getBinder(LocalTimeJavaType.INSTANCE).bind(ps,time,1,options);
     var rs=(ResultSet)Proxy.newProxyInstance(ResultSet.class.getClassLoader(),new Class[]{ResultSet.class},(p,m,a)->{
      if(m.getName().equals("wasNull"))return false;
      check(m.getName().equals("getObject") && a[1].equals(LocalTime.class));return time;
     });
     check(LocalTimeJdbcType.INSTANCE.getExtractor(LocalTimeJavaType.INSTANCE).extract(rs,1,options).equals(time));
    }
    LocalDate date=LocalDate.of(2026,11,29);
    var ps=(PreparedStatement)Proxy.newProxyInstance(PreparedStatement.class.getClassLoader(),new Class[]{PreparedStatement.class},(p,m,a)->{
     check(m.getName().equals("setObject") && a[1].equals(date) && a[2].equals(Types.DATE));return null;
    });
    LocalDateJdbcType.INSTANCE.getBinder(LocalDateJavaType.INSTANCE).bind(ps,date,1,options);
   }
   System.out.println("PASS: mapeos Hibernate y enlace/extracción JDBC local con UTC y America/Lima (JDBC simulado)");
  } finally { TimeZone.setDefault(original); StandardServiceRegistryBuilder.destroy(registry); }
 }
}
