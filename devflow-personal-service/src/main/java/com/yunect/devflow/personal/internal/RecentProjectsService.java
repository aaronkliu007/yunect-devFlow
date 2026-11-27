package com.yunect.devflow.personal.internal;

import com.yunect.devflow.personal.api.RecentProjectsPort;
import com.yunect.devflow.security.api.SubjectRef;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class RecentProjectsService implements RecentProjectsPort {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    public RecentProjectsService(DataSource ds) { jdbc=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds)); }
    private static void validate(SubjectRef user) {
        if(user==null || !user.active() || user.issuer().length()>255 || user.subject().length()>255 || !user.issuer().equals(user.issuer().strip()) || !user.subject().equals(user.subject().strip())) throw new SecurityException("invalid subject");
    }
    private static void checkKey(String value) { if(value==null || value.isBlank() || value.length()>128 || !value.equals(value.strip()))throw new IllegalArgumentException("invalid project key"); }
    @Override public List<ProjectKey> list(SubjectRef user) {
        validate(user);
        return jdbc.query("SELECT p.tenant_id,p.project_id FROM personal_recent_projects p JOIN personal_recent_owners o ON o.id=p.owner_id WHERE o.issuer=? AND o.subject_id=? ORDER BY p.visited_at DESC,p.tenant_id,p.project_id LIMIT 50",(rs,n)->new ProjectKey(rs.getString(1),rs.getString(2)),user.issuer(),user.subject());
    }
    @Override public void visit(SubjectRef user,String tenant,String project) {
        validate(user);checkKey(tenant);checkKey(project);
        tx.executeWithoutResult(status->{
            jdbc.update("INSERT INTO personal_recent_owners(issuer,subject_id) VALUES (?,?) ON DUPLICATE KEY UPDATE id=id",user.issuer(),user.subject());
            Long owner=jdbc.queryForObject("SELECT id FROM personal_recent_owners WHERE issuer=? AND subject_id=? FOR UPDATE",Long.class,user.issuer(),user.subject());
            jdbc.update("INSERT INTO personal_recent_projects(owner_id,tenant_id,project_id,visited_at) VALUES (?,?,?,UTC_TIMESTAMP(6)) ON DUPLICATE KEY UPDATE visited_at=UTC_TIMESTAMP(6)",owner,tenant,project);
            var excess=jdbc.query("SELECT tenant_id,project_id FROM personal_recent_projects WHERE owner_id=? ORDER BY visited_at DESC,tenant_id,project_id LIMIT 50,1",(rs,n)->new ProjectKey(rs.getString(1),rs.getString(2)),owner);
            for(var item:excess)jdbc.update("DELETE FROM personal_recent_projects WHERE owner_id=? AND tenant_id=? AND project_id=?",owner,item.tenant(),item.project());
        });
    }
    @Override public void remove(SubjectRef user,String tenant,String project) {
        validate(user);checkKey(tenant);checkKey(project);
        jdbc.update("DELETE FROM personal_recent_projects WHERE owner_id IN (SELECT id FROM personal_recent_owners WHERE issuer=? AND subject_id=?) AND tenant_id=? AND project_id=?",user.issuer(),user.subject(),tenant,project);
    }
}
