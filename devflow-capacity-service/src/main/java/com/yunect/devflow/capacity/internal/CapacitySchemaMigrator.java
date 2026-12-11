package com.yunect.devflow.capacity.internal;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
public final class CapacitySchemaMigrator {
 private CapacitySchemaMigrator(){}
 public static void migrate(DataSource ds){Flyway.configure().dataSource(ds).locations("classpath:db/migration/capacity").table("flyway_capacity_schema_history").baselineOnMigrate(true).baselineVersion("0").load().migrate();}
 public static void requireSplitCompatible(DataSource ds){
  try(var c=ds.getConnection();var s=c.prepareStatement("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='flyway_capacity_schema_history'");var rs=s.executeQuery()){
   if(rs.next() && rs.getInt(1)!=0)throw new IllegalStateException("legacy capacity schema requires an explicit data migration");
  }catch(java.sql.SQLException e){throw new IllegalStateException("cannot inspect capacity schema history",e);}
 }
 public static void migrateGlobal(DataSource ds){requireSplitCompatible(ds);migrateSplit(ds,"capacity_global","flyway_capacity_global_history");}
 public static void migrateTenant(DataSource ds){requireSplitCompatible(ds);migrateSplit(ds,"capacity_tenant","flyway_capacity_tenant_history");}
 private static void migrateSplit(DataSource ds,String location,String history){Flyway.configure().dataSource(ds).locations("classpath:db/migration/"+location).table(history).baselineOnMigrate(true).baselineVersion("0").load().migrate();}
}
