package com.yunect.devflow.tenant.internal;

import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.tenant.api.TenantMembershipPort;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.tenant.api.TenantChoice;
import com.yunect.devflow.tenant.api.TenantChoices;
import com.yunect.devflow.tenant.api.TenantMemberCandidate;
import com.yunect.devflow.tenant.api.TenantMemberCandidates;
import com.yunect.devflow.security.api.TenantBoundaryGuard;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcTenantMembershipRepository implements TenantMembershipPort, TenantMembershipDirectoryPort {
    private final JdbcTemplate jdbc;
    public JdbcTenantMembershipRepository(DataSource dataSource) {
        jdbc = new JdbcTemplate(Objects.requireNonNull(dataSource));
    }
    @Override
    public boolean isAllowed(SubjectRef subject, TenantId tenant) {
        Objects.requireNonNull(subject); Objects.requireNonNull(tenant);
        if (!subject.active()) return false;
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM tenant_memberships WHERE BINARY tenant_id=BINARY ? AND BINARY issuer=BINARY ? AND BINARY subject_id=BINARY ? AND status='ACTIVE'", Integer.class, tenant.value(), subject.issuer(), subject.subject());
        return count != null && count == 1;
    }
    @Override public TenantChoices choices(SubjectRef subject) {
        Objects.requireNonNull(subject);
        if (!subject.active()) return new TenantChoices(java.util.List.of(), false);
        var rows = jdbc.query("SELECT r.tenant_id,r.display_name FROM tenant_memberships m JOIN tenant_registry r ON BINARY r.tenant_id=BINARY m.tenant_id WHERE BINARY m.issuer=BINARY ? AND BINARY m.subject_id=BINARY ? AND m.status='ACTIVE' AND r.status='ACTIVE' ORDER BY BINARY r.tenant_id LIMIT 101",
            (rs,n) -> new TenantChoice(new TenantId(rs.getString(1)),rs.getString(2)), subject.issuer(), subject.subject());
        return new TenantChoices(rows.subList(0, Math.min(100, rows.size())), rows.size() > 100);
    }
    @Override public com.yunect.devflow.tenant.api.TenantChoicePage choicesPage(SubjectRef subject,String after,int limit){
        Objects.requireNonNull(subject);if(limit<1||limit>100||after!=null&&(after.isBlank()||after.length()>128))throw new IllegalArgumentException("invalid tenant page");if(!subject.active())return new com.yunect.devflow.tenant.api.TenantChoicePage(java.util.List.of(),null,false);
        var rows=jdbc.query("SELECT r.tenant_id,r.display_name FROM tenant_memberships m JOIN tenant_registry r ON BINARY r.tenant_id=BINARY m.tenant_id WHERE BINARY m.issuer=BINARY ? AND BINARY m.subject_id=BINARY ? AND m.status='ACTIVE' AND r.status='ACTIVE' AND (? IS NULL OR BINARY r.tenant_id>BINARY ?) ORDER BY BINARY r.tenant_id LIMIT ?",(rs,n)->new TenantChoice(new TenantId(rs.getString(1)),rs.getString(2)),subject.issuer(),subject.subject(),after,after,limit+1);var visible=rows.subList(0,Math.min(limit,rows.size()));return new com.yunect.devflow.tenant.api.TenantChoicePage(visible,rows.size()>limit?visible.getLast().id().value():null,false);
    }
    @Override public TenantMemberCandidates searchMembers(TrustedRequestContext context, TenantId tenant, String query) {
        new TenantBoundaryGuard().requireTenant(context, tenant);
        if (query == null || query.isBlank() || query.strip().length() > 80) throw new IllegalArgumentException("search text required");
        var rows=jdbc.query("SELECT m.issuer,m.subject_id FROM tenant_memberships m JOIN tenant_registry r ON BINARY r.tenant_id=BINARY m.tenant_id WHERE BINARY m.tenant_id=BINARY ? AND m.status='ACTIVE' AND r.status='ACTIVE' AND LOCATE(BINARY ?,BINARY m.subject_id)>0 ORDER BY BINARY m.subject_id,BINARY m.issuer LIMIT 51",(rs,n)->new TenantMemberCandidate(rs.getString(1),rs.getString(2)),tenant.value(),query.strip());
        return new TenantMemberCandidates(rows.subList(0,Math.min(50,rows.size())),rows.size()>50);
    }
    @Override public com.yunect.devflow.tenant.api.TenantMemberSubjectPage activeSubjects(TrustedRequestContext context,TenantId tenant,String issuer,String after,int limit) {
        new TenantBoundaryGuard().requireTenant(context,tenant);
        if(issuer==null||issuer.isBlank()||issuer.length()>255||limit<1||limit>100||after!=null&&(after.isBlank()||after.length()>255))throw new IllegalArgumentException("invalid tenant member page");
        var rows=jdbc.query("SELECT m.subject_id FROM tenant_memberships m JOIN tenant_registry r ON BINARY r.tenant_id=BINARY m.tenant_id WHERE BINARY m.tenant_id=BINARY ? AND BINARY m.issuer=BINARY ? AND m.status='ACTIVE' AND r.status='ACTIVE' AND (? IS NULL OR BINARY m.subject_id>BINARY ?) ORDER BY BINARY m.subject_id LIMIT ?",(rs,n)->rs.getString(1),tenant.value(),issuer,after,after,limit+1);
        var visible=rows.subList(0,Math.min(limit,rows.size()));return new com.yunect.devflow.tenant.api.TenantMemberSubjectPage(visible,rows.size()>limit?visible.getLast():null);
    }
}
