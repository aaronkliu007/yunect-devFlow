package com.yunect.devflow.app;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.images.builder.Transferable;
import static org.junit.jupiter.api.Assertions.*;

/** Opt-in: build the executable jar first, then exercise its real command entry points. */
@Testcontainers
@EnabledIfSystemProperty(named="devflow.packaged-commands-test", matches="true")
class TenantModulePackagedCommandsTest {
    private static final String PASSWORD = "temporary_command_test_password";
    @Container static final MySQLContainer DB = new MySQLContainer("mysql:8.4.13")
            .withDatabaseName("command_control").withUsername("command_control").withPassword(PASSWORD);

    @Test void generatedConfigBindsAndMigratesTheSameDatabase(@TempDir Path directory) throws Exception {
        try (var connection=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var sql=connection.createStatement()) {
            sql.execute("CREATE DATABASE df_genteam_project");
            sql.execute("CREATE USER 'generated_runtime'@'%' IDENTIFIED BY '"+PASSWORD+"'");
            sql.execute("CREATE USER 'generated_migrate'@'%' IDENTIFIED BY '"+PASSWORD+"'");
            sql.execute("GRANT SELECT ON df_genteam_project.* TO 'generated_runtime'@'%'");
            sql.execute("GRANT ALL ON df_genteam_project.* TO 'generated_migrate'@'%'");
        }
        var python=System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win")?"python":"python3";
        var script=Path.of("..","deploy","generate-isolation-config.py").toAbsolutePath().normalize();
        var config=directory.resolve("application.properties");var generatorLog=directory.resolve("generator.log");
        var generate=new ProcessBuilder(python,script.toString(),"--tenant","genteam","--module","project","--jdbc-template",DB.getJdbcUrl().replace("/command_control","/{database}"),"--output",config.toString()).redirectErrorStream(true).redirectOutput(generatorLog.toFile());
        generate.environment().put("PYTHONIOENCODING","utf-8");var generated=generate.start();
        try{assertTrue(generated.waitFor(30,TimeUnit.SECONDS));assertEquals(0,generated.exitValue(),()->readLog(generatorLog));}finally{if(generated.isAlive())generated.destroyForcibly();}
        assertFalse(Files.readString(config,StandardCharsets.UTF_8).contains(PASSWORD));
        var jar=Path.of("target","devflow-app-1.0.0-SNAPSHOT.jar").toAbsolutePath();assertTrue(Files.isRegularFile(jar));
        var java=Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win")?"java.exe":"java");
        var log=directory.resolve("generated-migration.log");var builder=new ProcessBuilder(java.toString(),"-Dspring.config.location="+directory.toUri(),"-jar",jar.toString(),"--devflow-migrate-tenant-modules").redirectErrorStream(true).redirectOutput(log.toFile());
        builder.environment().keySet().removeIf(key->{var k=key.toUpperCase(Locale.ROOT);return k.startsWith("DEVFLOW_")||k.startsWith("SPRING_")||k.startsWith("DF_DB_")||k.equals("JAVA_TOOL_OPTIONS");});
        builder.environment().put("DF_DB_GENTEAM_PROJECT_RUNTIME_USER","generated_runtime");builder.environment().put("DF_DB_GENTEAM_PROJECT_RUNTIME_PASSWORD",PASSWORD);
        builder.environment().put("DF_DB_GENTEAM_PROJECT_MIGRATION_USER","generated_migrate");builder.environment().put("DF_DB_GENTEAM_PROJECT_MIGRATION_PASSWORD",PASSWORD);
        var command=builder.start();try{assertTrue(command.waitFor(90,TimeUnit.SECONDS));var output=readLog(log);assertFalse(output.contains(PASSWORD));assertEquals(0,command.exitValue(),output);assertTrue(output.contains("Migration targets match configured runtime databases."));}finally{if(command.isAlive())command.destroyForcibly();}
        try(var connection=DriverManager.getConnection(DB.getJdbcUrl().replace("/command_control","/df_genteam_project"),"generated_runtime",PASSWORD);var sql=connection.createStatement();var result=sql.executeQuery("SELECT COUNT(*) FROM project_catalog")){assertTrue(result.next());}
    }

    @Test void generatedTenantLayoutMigratesTwoModulesWithSeparateRuntimeAccounts(@TempDir Path directory) throws Exception {
        try(var connection=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var sql=connection.createStatement()){
            sql.execute("CREATE DATABASE df_sharedteam");
            sql.execute("CREATE TABLE df_sharedteam.project_probe (id INT)");sql.execute("CREATE TABLE df_sharedteam.work_probe (id INT)");
            for(var user:java.util.List.of("shared_project_run","shared_work_run","shared_project_mig","shared_work_mig"))sql.execute("CREATE USER '"+user+"'@'%' IDENTIFIED BY '"+PASSWORD+"'");
            sql.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON df_sharedteam.project_probe TO 'shared_project_run'@'%'");sql.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON df_sharedteam.work_probe TO 'shared_work_run'@'%'");
            sql.execute("GRANT ALL ON df_sharedteam.* TO 'shared_project_mig'@'%'");sql.execute("GRANT ALL ON df_sharedteam.* TO 'shared_work_mig'@'%'");
        }
        var python=System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win")?"python":"python3";
        var script=Path.of("..","deploy","generate-isolation-config.py").toAbsolutePath().normalize();var config=directory.resolve("application.properties");var generatorLog=directory.resolve("generator.log");
        var generate=new ProcessBuilder(python,script.toString(),"--tenant","sharedteam","--module","project","--module","work-item","--layout","tenant","--jdbc-template",DB.getJdbcUrl().replace("/command_control","/{database}"),"--output",config.toString()).redirectErrorStream(true).redirectOutput(generatorLog.toFile());
        generate.environment().put("PYTHONIOENCODING","utf-8");var generated=generate.start();try{assertTrue(generated.waitFor(30,TimeUnit.SECONDS));assertEquals(0,generated.exitValue(),()->readLog(generatorLog));}finally{if(generated.isAlive())generated.destroyForcibly();}
        assertFalse(Files.readString(config,StandardCharsets.UTF_8).contains(PASSWORD));
        var jar=Path.of("target","devflow-app-1.0.0-SNAPSHOT.jar").toAbsolutePath();assertTrue(Files.isRegularFile(jar));var javaExecutable=Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win")?"java.exe":"java");
        var log=directory.resolve("migration.log");var builder=new ProcessBuilder(javaExecutable.toString(),"-Dspring.config.location="+directory.toUri(),"-jar",jar.toString(),"--devflow-migrate-tenant-modules").redirectErrorStream(true).redirectOutput(log.toFile());
        builder.environment().keySet().removeIf(key->{var k=key.toUpperCase(Locale.ROOT);return k.startsWith("DEVFLOW_")||k.startsWith("SPRING_")||k.startsWith("DF_DB_")||k.equals("JAVA_TOOL_OPTIONS");});
        for(var module:java.util.List.of("PROJECT","WORK_ITEM")){String prefix="DF_DB_SHAREDTEAM_"+module;String name=module.equals("PROJECT")?"shared_project":"shared_work";builder.environment().put(prefix+"_RUNTIME_USER",name+"_run");builder.environment().put(prefix+"_RUNTIME_PASSWORD",PASSWORD);builder.environment().put(prefix+"_MIGRATION_USER",name+"_mig");builder.environment().put(prefix+"_MIGRATION_PASSWORD",PASSWORD);}
        var command=builder.start();try{assertTrue(command.waitFor(90,TimeUnit.SECONDS));var output=readLog(log);assertFalse(output.contains(PASSWORD));assertEquals(0,command.exitValue(),output);assertTrue(output.contains("Migration targets match configured runtime databases."));}finally{if(command.isAlive())command.destroyForcibly();}
        try(var connection=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var sql=connection.createStatement()){
            sql.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON df_sharedteam.project_catalog TO 'shared_project_run'@'%'");sql.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON df_sharedteam.work_items TO 'shared_work_run'@'%'");
        }
        String sharedUrl=DB.getJdbcUrl().replace("/command_control","/df_sharedteam");
        try(var project=DriverManager.getConnection(sharedUrl,"shared_project_run",PASSWORD);var work=DriverManager.getConnection(sharedUrl,"shared_work_run",PASSWORD);var p=project.createStatement();var w=work.createStatement()){
            try(var result=p.executeQuery("SELECT COUNT(*) FROM project_catalog")){assertTrue(result.next());}
            try(var result=w.executeQuery("SELECT COUNT(*) FROM work_items")){assertTrue(result.next());}
            assertThrows(java.sql.SQLException.class,()->p.executeQuery("SELECT * FROM work_items"));assertThrows(java.sql.SQLException.class,()->w.executeQuery("SELECT * FROM project_catalog"));
            // Exercise migrated business tables, with valid rows, in both directions.
            String projectInsert="INSERT INTO project_catalog (tenant_id,project_id,name,creator_issuer,creator_subject,created_at) VALUES ('sharedteam','p1','Project','local','user',UTC_TIMESTAMP(6))";
            String workInsert="INSERT INTO work_items (id,tenant_id,project_id,title,original_title,creator_issuer,creator_subject,created_at) VALUES ('00000000-0000-0000-0000-000000000001','sharedteam','p1','Task','Task','local','user',UTC_TIMESTAMP(6))";
            assertEquals(1,p.executeUpdate(projectInsert));assertEquals(1,w.executeUpdate(workInsert));
            assertEquals(1,p.executeUpdate("UPDATE project_catalog SET name='Updated' WHERE project_id='p1'"));assertEquals(1,w.executeUpdate("UPDATE work_items SET title='Updated' WHERE project_id='p1'"));
            for(var statement:java.util.List.of(workInsert,"UPDATE work_items SET title='wrong' WHERE project_id='p1'","DELETE FROM work_items WHERE project_id='p1'")) assertEquals(1142,assertThrows(java.sql.SQLException.class,()->p.executeUpdate(statement)).getErrorCode());
            for(var statement:java.util.List.of(projectInsert,"UPDATE project_catalog SET name='wrong' WHERE project_id='p1'","DELETE FROM project_catalog WHERE project_id='p1'")) assertEquals(1142,assertThrows(java.sql.SQLException.class,()->w.executeUpdate(statement)).getErrorCode());
            assertEquals(1,w.executeUpdate("DELETE FROM work_items WHERE project_id='p1'"));assertEquals(1,p.executeUpdate("DELETE FROM project_catalog WHERE project_id='p1'"));
            // Table-scoped runtime grants must allow own writes while rejecting cross-module writes.
            assertEquals(1,p.executeUpdate("INSERT INTO project_probe VALUES (1)"));
            assertEquals(1,w.executeUpdate("INSERT INTO work_probe VALUES (1)"));
            assertEquals(1,p.executeUpdate("UPDATE project_probe SET id=2 WHERE id=1"));
            assertEquals(1,w.executeUpdate("UPDATE work_probe SET id=2 WHERE id=1"));
            for(var statement:java.util.List.of("INSERT INTO work_probe VALUES (3)","UPDATE work_probe SET id=3 WHERE id=2","DELETE FROM work_probe WHERE id=2")) assertThrows(java.sql.SQLException.class,()->p.executeUpdate(statement));
            for(var statement:java.util.List.of("INSERT INTO project_probe VALUES (3)","UPDATE project_probe SET id=3 WHERE id=2","DELETE FROM project_probe WHERE id=2")) assertThrows(java.sql.SQLException.class,()->w.executeUpdate(statement));
            assertEquals(1,p.executeUpdate("DELETE FROM project_probe WHERE id=2"));
            assertEquals(1,w.executeUpdate("DELETE FROM work_probe WHERE id=2"));
        }
    }

    @Test void jarReadsConfigAndMigratesTheVerifiedTenantDatabase(@TempDir Path directory) throws Exception {
        try (var connection = DriverManager.getConnection(DB.getJdbcUrl(), "root", PASSWORD);
             var statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE command_tenant");
            statement.execute("CREATE USER 'command_runtime'@'%' IDENTIFIED BY '" + PASSWORD + "'");
            statement.execute("CREATE USER 'command_migrate'@'%' IDENTIFIED BY '" + PASSWORD + "'");
            statement.execute("GRANT SELECT ON command_tenant.* TO 'command_runtime'@'%'");
            statement.execute("GRANT ALL ON command_tenant.* TO 'command_migrate'@'%'");
            statement.execute("CREATE TABLE command_control.tenant_registry (tenant_id VARCHAR(64) PRIMARY KEY, status VARCHAR(16))");
            statement.execute("INSERT INTO command_control.tenant_registry VALUES ('team','ACTIVE')");
        }
        var jar = Path.of("target", "devflow-app-1.0.0-SNAPSHOT.jar").toAbsolutePath();
        assertTrue(Files.isRegularFile(jar), "Build the executable jar before running this test");
        var tenantUrl = DB.getJdbcUrl().replace("/command_control", "/command_tenant");
        var config = """
            spring:
              datasource:
                url: '%s'
                username: command_control
                password: '%s'
            devflow:
              backup:
                inventory-path: '%s'
              modules:
                work-item:
                  enabled: false
              data-isolation:
                mode: tenant-module
                max-connections: 1
                resources:
                  - tenant: team
                    module: project
                    url: '%s'
                    username: command_runtime
                    password: '%s'
                    max-pool-size: 1
              migration:
                verify-runtime-targets: true
                max-connections: 1
                resources:
                  - tenant: team
                    module: project
                    url: '%s'
                    username: command_migrate
                    password: '%s'
                    max-pool-size: 1
            """.formatted(DB.getJdbcUrl(), PASSWORD, directory.resolve("inventory.json").toString().replace("\\", "/"), tenantUrl, PASSWORD, tenantUrl, PASSWORD);
        Files.writeString(directory.resolve("application.yml"), config);
        run(jar, directory, "--devflow-validate-resources", "Tenant resource identity check passed");
        run(jar, directory, "--devflow-backup-inventory", "");
        var inventory = Files.readString(directory.resolve("inventory.json"), StandardCharsets.UTF_8);
        var parsed = tools.jackson.databind.json.JsonMapper.builder().build().readTree(inventory);
        assertTrue(parsed.get("serverUuid").asString().matches("[0-9a-f-]{36}"));
        assertEquals(2, parsed.get("databases").size());
        assertTrue(inventory.contains("command_control"));
        assertTrue(inventory.contains("command_tenant"));
        assertTrue(inventory.contains("team"));
        assertFalse(inventory.contains(PASSWORD));
        run(jar, directory, "--devflow-migrate-tenant-modules", "Module schema migrations completed");
        run(jar, directory, "--devflow-migrate-tenant-modules", "Module schema migrations completed");
        try (var connection = DriverManager.getConnection(tenantUrl, "command_runtime", PASSWORD);
             var statement = connection.prepareStatement("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name=?")) {
            statement.setString(1, "project_catalog");
            try (var result = statement.executeQuery()) { assertTrue(result.next()); assertEquals(1, result.getInt(1)); }
        }
        try (var connection = DriverManager.getConnection(DB.getJdbcUrl(), "root", PASSWORD);
             var sql = connection.createStatement()) {
            sql.execute("CREATE DATABASE restored_control");
            sql.execute("CREATE DATABASE restored_tenant");
            sql.execute("GRANT CREATE, CREATE ROUTINE, EVENT ON restored_control.* TO 'root'@'localhost'");
            sql.execute("GRANT CREATE, CREATE ROUTINE, EVENT ON restored_tenant.* TO 'root'@'localhost'");
            sql.execute("CREATE TABLE command_tenant.backup_check (id INT PRIMARY KEY)");
            sql.execute("INSERT INTO command_tenant.backup_check VALUES (42)");
        }
        DB.copyFileToContainer(Transferable.of("[client]\nuser=root\npassword=" + PASSWORD + "\n", 0600), "/tmp/backup-test.cnf");
        var source = Files.createDirectory(directory.resolve("attachments"));
        Files.writeString(source.resolve("example.txt"), "attachment", StandardCharsets.UTF_8);
        var target = Files.createDirectory(directory.resolve("restored-attachments"));
        var point = directory.resolve("restore-point");
        runBackupTool(directory, "backup", DB.getContainerId(), "/tmp/backup-test.cnf", directory.resolve("inventory.json"), source, point);
        var databases = parsed.get("databases");
        var targets = new java.util.ArrayList<java.util.Map<String, Object>>();
        for (var entry : databases) {
            boolean isControl = entry.get("tenant").isNull();
            var item = new java.util.LinkedHashMap<String, Object>();
            item.put("name", entry.get("name").asString());
            item.put("database", isControl ? "restored_control" : "restored_tenant");
            item.put("tenant", isControl ? null : entry.get("tenant").asString());
            targets.add(item);
        }
        var targetMap = directory.resolve("target-map.json");
        Files.write(targetMap, tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsBytes(targets));
        runBackupTool(directory, "restore", DB.getContainerId(), "/tmp/backup-test.cnf", targetMap, point, target);
        assertEquals("attachment", Files.readString(target.resolve("example.txt"), StandardCharsets.UTF_8));
        try (var connection = DriverManager.getConnection(DB.getJdbcUrl(), "root", PASSWORD);
             var sql = connection.createStatement();
             var result = sql.executeQuery("SELECT id FROM restored_tenant.backup_check")) {
            assertTrue(result.next()); assertEquals(42, result.getInt(1)); assertFalse(result.next());
        }
    }

    private static void runBackupTool(Path directory, String action, String container, String cnf, Path mapping, Path source, Path target) throws Exception {
        var python = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win") ? "python" : "python3";
        var script = Path.of("..", "deploy", "isolated_restore_point.py").toAbsolutePath().normalize();
        var log = directory.resolve("backup-" + action + ".log");
        var builder = new ProcessBuilder(python, script.toString(), action, container, cnf, mapping.toString(), source.toString(), target.toString())
                .redirectErrorStream(true).redirectOutput(log.toFile());
        builder.environment().put("PYTHONIOENCODING", "utf-8");
        var process = builder.start();
        try {
            assertTrue(process.waitFor(60, TimeUnit.SECONDS), "Backup command timed out");
            assertEquals(0, process.exitValue(), () -> "Backup command failed: " + readLog(log));
        } finally { if (process.isAlive()) process.destroyForcibly(); }
    }
    private static String readLog(Path log) {
        try { return Files.readString(log, StandardCharsets.UTF_8); }
        catch (java.io.IOException failure) { return "log unavailable"; }
    }

    private static void run(Path jar, Path directory, String command, String expected) throws Exception {
        var java = Path.of(System.getProperty("java.home"), "bin", System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win") ? "java.exe" : "java");
        var output = directory.resolve(command.substring(2) + ".log");
        var builder = new ProcessBuilder(java.toString(), "-Dspring.config.location=" + directory.toUri(), "-jar", jar.toString(), command)
                .redirectErrorStream(true).redirectOutput(output.toFile());
        builder.environment().keySet().removeIf(key -> { var k=key.toUpperCase(Locale.ROOT); return k.startsWith("DEVFLOW_") || k.startsWith("SPRING_") || k.equals("JAVA_TOOL_OPTIONS"); });
        var process = builder.start();
        try {
            assertTrue(process.waitFor(60, TimeUnit.SECONDS), "Packaged command timed out: " + command);
            var log = Files.readString(output, StandardCharsets.UTF_8);
            assertFalse(log.contains(PASSWORD), "Command output exposed credentials");
            assertEquals(0, process.exitValue(), "Packaged command failed: " + command + "\n" + log);
            assertTrue(log.contains(expected), "Expected success output missing: " + command);
        } finally { if (process.isAlive()) process.destroyForcibly(); }
    }
}
