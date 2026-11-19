package com.yunect.devflow.attachment.internal;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
final class AttachmentSchemaMigrator {
 private AttachmentSchemaMigrator() {}
 static void migrate(DataSource dataSource){Flyway.configure().dataSource(dataSource).locations("classpath:db/migration/attachment").table("flyway_attachment_history").baselineOnMigrate(true).baselineVersion("0").load().migrate();}
}
