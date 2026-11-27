package com.yunect.devflow.time.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.time.api.TimeActivityDirectory;
import com.yunect.devflow.time.api.TimeActivityConflictException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Stores only project-specific configuration; time entries retain their recorded text. */
public final class JdbcTimeActivityDirectory implements TimeActivityDirectory {
    private final JdbcTemplate jdbc;
    private final ProjectAccessPort access;
    private final TransactionTemplate transactions;
    public JdbcTimeActivityDirectory(DataSource source, ProjectAccessPort access) { this.jdbc=new JdbcTemplate(Objects.requireNonNull(source));this.access=Objects.requireNonNull(access);this.transactions=new TransactionTemplate(new DataSourceTransactionManager(source)); }
    @Override public List<Activity> list(TrustedRequestContext actor, ProjectRef project) {
        access.requireAccess(actor,project,ProjectAction.VIEW);
        var rows=jdbc.query("SELECT activity_id,name,active,version FROM time_activities WHERE scope_key=? ORDER BY name,activity_id",(rs,n)->new Activity(UUID.fromString(rs.getString(1)),rs.getString(2),rs.getBoolean(3),rs.getLong(4)),scope(project));
        access.requireAccess(actor,project,ProjectAction.VIEW);return rows;
    }
    @Override public Activity create(TrustedRequestContext actor,ProjectRef project,UUID id,String name) {
        access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);Objects.requireNonNull(id);
        if(name==null || name.isBlank() || name.strip().length()>80)throw new IllegalArgumentException("activity name required");
        var normalized=name.strip();var key=scope(project);
        return transactions.execute(tx->{TimeActivityPolicy.lock(jdbc,project);access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);try{jdbc.update("INSERT INTO time_activities (scope_key,activity_id,name,active,version) VALUES (?,?,?,true,1)",key,id.toString(),normalized);}
        catch(DuplicateKeyException duplicate){var rows=read(key,id);if(rows.size()!=1 || !rows.getFirst().name().equals(normalized))throw new TimeActivityConflictException();return rows.getFirst();}
        audit(key,"TYPE_CREATED",normalized,actor);return new Activity(id,normalized,true,1);});
    }
    @Override public Activity setActive(TrustedRequestContext actor,ProjectRef project,UUID id,long expectedVersion,boolean active) {
        access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);Objects.requireNonNull(id);if(expectedVersion<1)throw new IllegalArgumentException("version required");
        return transactions.execute(tx->{var policy=TimeActivityPolicy.lock(jdbc,project);access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);var key=scope(project);var existing=read(key,id);if(existing.size()!=1||existing.getFirst().version()!=expectedVersion)throw new TimeActivityConflictException();if(policy.strict()&&!active&&existing.getFirst().active()){var count=jdbc.queryForObject("SELECT COUNT(*) FROM time_activities WHERE scope_key=? AND active=true",Integer.class,key);if(count==null||count<=1)throw new IllegalArgumentException("strict mode needs an active work type");}int updated=jdbc.update("UPDATE time_activities SET active=?,version=version+1 WHERE scope_key=? AND activity_id=? AND version=?",active,key,id.toString(),expectedVersion);if(updated!=1)throw new TimeActivityConflictException();audit(key,active?"TYPE_ENABLED":"TYPE_DISABLED",existing.getFirst().name(),actor);return read(key,id).getFirst();});
    }
    @Override public Policy policy(TrustedRequestContext actor,ProjectRef project){access.requireAccess(actor,project,ProjectAction.VIEW);var rows=jdbc.query("SELECT strict_mode,version FROM time_activity_policies WHERE scope_key=?",(rs,n)->new Policy(rs.getBoolean(1),rs.getLong(2)),scope(project));access.requireAccess(actor,project,ProjectAction.VIEW);return rows.isEmpty()?new Policy(false,0):rows.getFirst();}
    @Override public Policy setStrict(TrustedRequestContext actor,ProjectRef project,long expectedVersion,boolean strict){access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);if(expectedVersion<0)throw new IllegalArgumentException("version required");return transactions.execute(tx->{var current=TimeActivityPolicy.lock(jdbc,project);access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);if(current.version()!=expectedVersion)throw new TimeActivityConflictException();if(strict){var count=jdbc.queryForObject("SELECT COUNT(*) FROM time_activities WHERE scope_key=? AND active=true",Integer.class,scope(project));if(count==null||count==0)throw new IllegalArgumentException("at least one active work type required");}jdbc.update("UPDATE time_activity_policies SET strict_mode=?,version=version+1 WHERE scope_key=?",strict,scope(project));audit(scope(project),strict?"STRICT_ENABLED":"STRICT_DISABLED",null,actor);return new Policy(strict,expectedVersion+1);});}
    @Override public HistoryPage history(TrustedRequestContext actor,ProjectRef project,Long before,int limit){access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);if(limit<1||limit>100||(before!=null&&before<1))throw new IllegalArgumentException("invalid history page");String key=scope(project);var rows=jdbc.query("SELECT id,action,type_name,actor_issuer,actor_subject,changed_at FROM time_activity_history WHERE scope_key=? AND (? IS NULL OR id<?) ORDER BY id DESC LIMIT ?",(rs,n)->new HistoryEntry(rs.getLong(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getTimestamp(6).toInstant()),key,before,before,limit+1);access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);boolean more=rows.size()>limit;var page=more?rows.subList(0,limit):rows;return new HistoryPage(page,more?page.getLast().id():null);}
    private void audit(String key,String action,String name,TrustedRequestContext actor){jdbc.update("INSERT INTO time_activity_history (scope_key,action,type_name,actor_issuer,actor_subject,changed_at) VALUES (?,?,?,?,?,UTC_TIMESTAMP(6))",key,action,name,actor.subject().issuer(),actor.subject().subject());}
    private List<Activity> read(String key,UUID id){return jdbc.query("SELECT activity_id,name,active,version FROM time_activities WHERE scope_key=? AND activity_id=?",(rs,n)->new Activity(UUID.fromString(rs.getString(1)),rs.getString(2),rs.getBoolean(3),rs.getLong(4)),key,id.toString());}
    static String scope(ProjectRef project){try{var digest=MessageDigest.getInstance("SHA-256");for(var value:List.of(project.tenantId().value(),project.localId())){var bytes=value.getBytes(StandardCharsets.UTF_8);digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array());digest.update(bytes);}return HexFormat.of().formatHex(digest.digest());}catch(NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}}
}
