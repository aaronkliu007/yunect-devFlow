package com.yunect.devflow.capacity.internal;
import com.yunect.devflow.security.api.SubjectRef;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;
@Testcontainers class PersonalCapacityRecordServiceTest {
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("capacity_test").withUsername("capacity").withPassword("test_password");
 @Test void recordsAreScopedVersionedAndRetriesAreIdempotent(){var ds=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());CapacitySchemaMigrator.migrate(ds);var service=new PersonalCapacityRecordService(ds);var user=new SubjectRef("issuer","alice",true);var other=new SubjectRef("issuer","bob",true);var date=LocalDate.of(2026,11,22);var id=UUID.randomUUID();var first=service.save(user,date,id,0,new BigDecimal("8"),new BigDecimal("2"),new BigDecimal("1"),"待核验");assertEquals(1,first.version());assertEquals(first,service.save(user,date,id,0,new BigDecimal("8"),new BigDecimal("2"),new BigDecimal("1"),"待核验"));assertNull(service.get(other,date));assertThrows(RuntimeException.class,()->service.save(user,date,UUID.randomUUID(),0,new BigDecimal("8"),BigDecimal.ZERO,BigDecimal.ZERO,""));var second=service.save(user,date,UUID.randomUUID(),1,new BigDecimal("8"),BigDecimal.ZERO,BigDecimal.ZERO,"");assertEquals(2,second.version());assertEquals(2,service.history(user,date).size());}
}
