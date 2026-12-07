package com.yunect.devflow.attachment.internal;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
public final class AttachmentSchemaMigrator {
 private AttachmentSchemaMigrator() {}
 public static void migrate(DataSource dataSource){Flyway.configure().dataSource(dataSource).locations("classpath:db/migration/attachment").table("flyway_attachment_history").baselineOnMigrate(true).baselineVersion("0").load().migrate();}
}
