package com.yunect.devflow.app;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.MountableFile;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class MySqlBackupRestoreTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13")
            .withDatabaseName("source_db").withUsername("test").withPassword("test_password");

    @Test void backsUpAndRestoresOnlyIntoEmptyDatabaseWithIntegrityCheck(@org.junit.jupiter.api.io.TempDir Path sandbox) throws Exception {
        var backup=Path.of("..","deploy","backup-mysql.sh").toAbsolutePath().normalize();
        var restore=Path.of("..","deploy","restore-mysql.sh").toAbsolutePath().normalize();
        var restorePoint=Path.of("..","deploy","restore_point.py").toAbsolutePath().normalize();
        assertTrue(Files.isRegularFile(backup), "backup entry must exist");
        assertTrue(Files.isRegularFile(restore), "restore entry must exist");
        assertTrue(Files.isRegularFile(restorePoint), "paired restore point entry must exist");
        MYSQL.copyFileToContainer(MountableFile.forHostPath(backup),"/tmp/backup-mysql.sh");
        MYSQL.copyFileToContainer(MountableFile.forHostPath(restore),"/tmp/restore-mysql.sh");
        MYSQL.copyFileToContainer(Transferable.of("[client]\nhost=127.0.0.1\nuser=root\npassword=test_password\n",0600),"/tmp/client.cnf");
        var identity=MYSQL.execInContainer("mysql","--defaults-extra-file=/tmp/client.cnf","-N","-e","SELECT CURRENT_USER()");
        assertEquals(0,identity.getExitCode(),identity.getStderr());
        var account=identity.getStdout().strip().split("@",-1);
        assertEquals(2,account.length);assertEquals("root",account[0]);assertTrue(account[1].matches("[%A-Za-z0-9_.:-]+"));
        String grantee="'root'@'"+account[1]+"'";
        var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());
        CoreSchemaMigration.migrate(ds,java.util.List.of("core","requirement","time","attachments"));
        var setup=MYSQL.execInContainer("mysql","--defaults-extra-file=/tmp/client.cnf","-e","CREATE DATABASE restore_db; GRANT CREATE, CREATE ROUTINE, EVENT ON restore_db.* TO "+grantee+"; INSERT INTO source_db.tenant_registry VALUES('tenant-a','Tenant A','ACTIVE',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)); INSERT INTO source_db.project_grants VALUES('tenant-a','project-a','issuer','alice','VIEW'); INSERT INTO source_db.requirement_heads(id,tenant_id,project_id,current_version) VALUES('11111111-1111-1111-1111-111111111111','tenant-a','project-a',1); INSERT INTO source_db.requirement_versions VALUES('11111111-1111-1111-1111-111111111111',1,'sample','details');");
        assertEquals(0,setup.getExitCode(),setup.getStderr());
        var tenant=new com.yunect.devflow.security.api.TenantId("tenant-a");
        var project=new com.yunect.devflow.project.api.ProjectRef(tenant,"project-a");
        var user=new com.yunect.devflow.security.api.SubjectRef("issuer","alice",true);
        var actor=new com.yunect.devflow.security.api.TrustedRequestContext(user,tenant,"restore-test");
        var access=new com.yunect.devflow.project.internal.InMemoryProjectAccessService(new com.yunect.devflow.security.api.TenantBoundaryGuard());
        access.grant(user,project,java.util.Set.of(com.yunect.devflow.project.api.ProjectAction.VIEW,com.yunect.devflow.project.api.ProjectAction.EDIT_REQUIREMENT));
        var requirements=new com.yunect.devflow.requirement.internal.RequirementService(access,new com.yunect.devflow.requirement.internal.JdbcRequirementStore(ds));
        var root=Files.createDirectory(sandbox.resolve("source-files"));var attachment=java.util.UUID.randomUUID();var requirement=java.util.UUID.fromString("11111111-1111-1111-1111-111111111111");
        var files=new com.yunect.devflow.attachment.internal.RequirementAttachmentService(ds,root,1024,access,(a,p,id,version)->requirements.getVersion(a,p,id,version));
        files.upload(actor,project,attachment,requirement,1,org.yunect.foundation.file.FileUpload.fromBytes("notes.txt","text/plain","attachment evidence".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        var archive=sandbox.resolve("attachments.tar.gz");var target=Files.createDirectory(sandbox.resolve("restored-files"));
        var python=System.getProperty("os.name").toLowerCase(java.util.Locale.ROOT).contains("windows")?"python":"python3";
        var script=Path.of("..","deploy","attachment_archive.py").toAbsolutePath().normalize().toString();
        var archiveProcess=new ProcessBuilder(python,script,"backup",root.toString(),archive.toString()).redirectErrorStream(true).start();
        assertEquals(0,archiveProcess.waitFor(),new String(archiveProcess.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
        var dump=MYSQL.execInContainer("bash","/tmp/backup-mysql.sh","/tmp/client.cnf","source_db","/tmp/devflow-test.sql.gz");
        assertEquals(0,dump.getExitCode(),dump.getStderr());
        var copy=MYSQL.execInContainer("bash","/tmp/restore-mysql.sh","/tmp/client.cnf","restore_db","/tmp/devflow-test.sql.gz");
        assertEquals(0,copy.getExitCode(),copy.getStderr());
        var query=MYSQL.execInContainer("mysql","--defaults-extra-file=/tmp/client.cnf","-N","-e","SELECT v.title FROM restore_db.requirement_versions v JOIN restore_db.requirement_heads h ON h.id=v.requirement_id JOIN restore_db.project_grants g ON g.tenant_id=h.tenant_id AND g.project_id=h.project_id JOIN restore_db.tenant_registry t ON t.tenant_id=h.tenant_id WHERE g.subject_id='alice' AND g.action='VIEW'");
        assertEquals("sample",query.getStdout().strip());
        var restoreProcess=new ProcessBuilder(python,script,"restore",archive.toString(),target.toString()).redirectErrorStream(true).start();
        assertEquals(0,restoreProcess.waitFor(),new String(restoreProcess.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
        var restoredDs=new org.springframework.jdbc.datasource.DriverManagerDataSource(MYSQL.getJdbcUrl().replace("/source_db","/restore_db"),"root","test_password");
        var restoredRequirements=new com.yunect.devflow.requirement.internal.RequirementService(access,new com.yunect.devflow.requirement.internal.JdbcRequirementStore(restoredDs));
        var restoredFiles=new com.yunect.devflow.attachment.internal.RequirementAttachmentService(restoredDs,target,1024,access,(a,p,id,version)->restoredRequirements.getVersion(a,p,id,version));
        try(var content=restoredFiles.download(actor,project,attachment)){assertEquals("attachment evidence",new String(content.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}
        var point=sandbox.resolve("paired-point");
        var pairedBackup=new ProcessBuilder(python,restorePoint.toString(),"backup",MYSQL.getContainerId(),"/tmp/client.cnf","source_db",root.toString(),point.toString()).redirectErrorStream(true).start();
        assertEquals(0,pairedBackup.waitFor(),new String(pairedBackup.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
        assertTrue(Files.exists(point.resolve("manifest.json")));
        assertNotEquals(0,new ProcessBuilder(python,restorePoint.toString(),"backup",MYSQL.getContainerId(),"/tmp/client.cnf","source_db",root.toString(),point.toString()).redirectErrorStream(true).start().waitFor());
        assertEquals(0,MYSQL.execInContainer("mysql","--defaults-extra-file=/tmp/client.cnf","-e","CREATE DATABASE paired_db; CREATE DATABASE invalid_db; GRANT CREATE, CREATE ROUTINE, EVENT ON paired_db.* TO "+grantee+"; GRANT CREATE, CREATE ROUTINE, EVENT ON invalid_db.* TO "+grantee).getExitCode());
        var pairedRoot=Files.createDirectory(sandbox.resolve("paired-files"));
        var pairedRestore=new ProcessBuilder(python,restorePoint.toString(),"restore",MYSQL.getContainerId(),"/tmp/client.cnf","paired_db",point.toString(),pairedRoot.toString()).redirectErrorStream(true).start();
        assertEquals(0,pairedRestore.waitFor(),new String(pairedRestore.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
        var pairedDs=new org.springframework.jdbc.datasource.DriverManagerDataSource(MYSQL.getJdbcUrl().replace("/source_db","/paired_db"),"root","test_password");
        var pairedRequirements=new com.yunect.devflow.requirement.internal.RequirementService(access,new com.yunect.devflow.requirement.internal.JdbcRequirementStore(pairedDs));
        var pairedFiles=new com.yunect.devflow.attachment.internal.RequirementAttachmentService(pairedDs,pairedRoot,1024,access,(a,p,id,version)->pairedRequirements.getVersion(a,p,id,version));
        try(var content=pairedFiles.download(actor,project,attachment)){assertEquals("attachment evidence",new String(content.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}
        var anotherRoot=Files.createDirectory(sandbox.resolve("another-paired-files"));
        assertNotEquals(0,new ProcessBuilder(python,restorePoint.toString(),"restore",MYSQL.getContainerId(),"/tmp/client.cnf","paired_db",point.toString(),anotherRoot.toString()).redirectErrorStream(true).start().waitFor(),"paired restore must reject a nonempty database");
        try(var children=Files.list(anotherRoot)){assertEquals(0,children.count());}
        Files.write(point.resolve("attachments.tar.gz"),new byte[]{1},java.nio.file.StandardOpenOption.APPEND);
        var invalidRoot=Files.createDirectory(sandbox.resolve("invalid-files"));
        assertNotEquals(0,new ProcessBuilder(python,restorePoint.toString(),"restore",MYSQL.getContainerId(),"/tmp/client.cnf","invalid_db",point.toString(),invalidRoot.toString()).redirectErrorStream(true).start().waitFor());
        var count=MYSQL.execInContainer("mysql","--defaults-extra-file=/tmp/client.cnf","-N","-e","SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='invalid_db'");
        assertEquals("0",count.getStdout().strip(),"invalid paired backup must fail before database writes");
        assertNotEquals(0,MYSQL.execInContainer("bash","/tmp/restore-mysql.sh","/tmp/client.cnf","restore_db","/tmp/devflow-test.sql.gz").getExitCode(),"nonempty target must be rejected");
        assertNotEquals(0,MYSQL.execInContainer("bash","/tmp/backup-mysql.sh","/tmp/client.cnf","source_db","/tmp/devflow-test.sql.gz").getExitCode(),"existing backup must not be replaced");
        MYSQL.execInContainer("mysql","--defaults-extra-file=/tmp/client.cnf","-e","CREATE DATABASE another_empty_db");
        MYSQL.execInContainer("bash","-c","printf x >> /tmp/devflow-test.sql.gz");
        assertNotEquals(0,MYSQL.execInContainer("bash","/tmp/restore-mysql.sh","/tmp/client.cnf","another_empty_db","/tmp/devflow-test.sql.gz").getExitCode(),"corrupt backup must be rejected");
    }
}
