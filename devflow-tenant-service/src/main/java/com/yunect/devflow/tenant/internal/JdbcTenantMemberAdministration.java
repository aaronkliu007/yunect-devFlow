package com.yunect.devflow.tenant.internal;

import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.tenant.api.TenantAdministrationPort;
import com.yunect.devflow.tenant.api.TenantMemberAdministrationPort;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcTenantMemberAdministration implements TenantMemberAdministrationPort {
    private final JdbcTemplate jdbc;
    private final TenantAdministrationPort administrators;
    private final TransactionTemplate transactions;
    public JdbcTenantMemberAdministration(DataSource source,TenantAdministrationPort administrators){
        this.jdbc=new JdbcTemplate(Objects.requireNonNull(source));this.administrators=Objects.requireNonNull(administrators);this.transactions=new TransactionTemplate(new DataSourceTransactionManager(source));
    }
    @Override public void addMember(TrustedRequestContext actor,TenantId tenant,SubjectRef member){
        Objects.requireNonNull(member);if(!member.active()||member.issuer().length()>255||member.subject().length()>255)throw new IllegalArgumentException("invalid member");
        administrators.requireAdministrator(actor,tenant);
        jdbc.update("INSERT INTO tenant_memberships (tenant_id,issuer,subject_id,status) VALUES (?,?,?,'ACTIVE')",tenant.value(),member.issuer(),member.subject());
    }
    @Override public Page list(TrustedRequestContext actor,TenantId tenant,String issuer,String after,int limit){
        if(issuer==null||issuer.isBlank()||issuer.length()>255||limit<1||limit>100||after!=null&&(after.isBlank()||after.length()>255))throw new IllegalArgumentException("invalid member page");
        administrators.requireAdministrator(actor,tenant);
        var rows=jdbc.query("SELECT m.subject_id,m.status,EXISTS(SELECT 1 FROM tenant_administrators a WHERE BINARY a.tenant_id=BINARY m.tenant_id AND BINARY a.issuer=BINARY m.issuer AND BINARY a.subject_id=BINARY m.subject_id AND a.enabled=TRUE) FROM tenant_memberships m WHERE BINARY m.tenant_id=BINARY ? AND BINARY m.issuer=BINARY ? AND (? IS NULL OR BINARY m.subject_id>BINARY ?) ORDER BY BINARY m.subject_id LIMIT ?",(rs,n)->new Member(rs.getString(1),rs.getString(2),rs.getBoolean(3)),tenant.value(),issuer,after,after,limit+1);
        administrators.requireAdministrator(actor,tenant);var page=rows.subList(0,Math.min(limit,rows.size()));return new Page(page,rows.size()>limit?page.getLast().subject():null);
    }
    @Override public java.util.Optional<Member> find(TrustedRequestContext actor,TenantId tenant,SubjectRef member){
        Objects.requireNonNull(member);administrators.requireAdministrator(actor,tenant);
        var rows=jdbc.query("SELECT m.subject_id,m.status,EXISTS(SELECT 1 FROM tenant_administrators a WHERE BINARY a.tenant_id=BINARY m.tenant_id AND BINARY a.issuer=BINARY m.issuer AND BINARY a.subject_id=BINARY m.subject_id AND a.enabled=TRUE) FROM tenant_memberships m WHERE BINARY m.tenant_id=BINARY ? AND BINARY m.issuer=BINARY ? AND BINARY m.subject_id=BINARY ?",(rs,n)->new Member(rs.getString(1),rs.getString(2),rs.getBoolean(3)),tenant.value(),member.issuer(),member.subject());
        administrators.requireAdministrator(actor,tenant);return rows.stream().findFirst();
    }
    @Override public java.util.Map<String,Member> findMany(TrustedRequestContext actor,TenantId tenant,String issuer,java.util.List<String> subjects){
        if(issuer==null||issuer.isBlank()||issuer.length()>255||subjects==null||subjects.size()>102||subjects.stream().anyMatch(s->s==null||s.isBlank()||s.length()>255)||new java.util.HashSet<>(subjects).size()!=subjects.size())throw new IllegalArgumentException("invalid member selection");
        administrators.requireAdministrator(actor,tenant);if(subjects.isEmpty()){administrators.requireAdministrator(actor,tenant);return java.util.Map.of();}
        var args=new java.util.ArrayList<Object>();args.add(tenant.value());args.add(issuer);args.addAll(subjects);
        var slots=String.join(",",java.util.Collections.nCopies(subjects.size(),"?"));
        var rows=jdbc.query("SELECT m.subject_id,m.status,EXISTS(SELECT 1 FROM tenant_administrators a WHERE BINARY a.tenant_id=BINARY m.tenant_id AND BINARY a.issuer=BINARY m.issuer AND BINARY a.subject_id=BINARY m.subject_id AND a.enabled=TRUE) FROM tenant_memberships m WHERE BINARY m.tenant_id=BINARY ? AND BINARY m.issuer=BINARY ? AND BINARY m.subject_id IN ("+slots+")",(rs,n)->new Member(rs.getString(1),rs.getString(2),rs.getBoolean(3)),args.toArray());
        administrators.requireAdministrator(actor,tenant);var result=new java.util.HashMap<String,Member>();rows.forEach(row->result.put(row.subject(),row));return java.util.Map.copyOf(result);
    }
    @Override public void suspend(TrustedRequestContext actor,TenantId tenant,SubjectRef member){
        changeStatus(actor,tenant,member,"SUSPENDED","SUSPENDED");
    }
    @Override public void restore(TrustedRequestContext actor,TenantId tenant,SubjectRef member){
        changeStatus(actor,tenant,member,"ACTIVE","RESTORED");
    }
    private void changeStatus(TrustedRequestContext actor,TenantId tenant,SubjectRef member,String target,String action){
        Objects.requireNonNull(member);if(!member.active()||member.issuer().length()>255||member.subject().length()>255)throw new IllegalArgumentException("invalid member");
        transactions.executeWithoutResult(status->{
            administrators.requireAdministrator(actor,tenant);
            if(actor.subject().issuer().equals(member.issuer())&&actor.subject().subject().equals(member.subject()))throw new IllegalArgumentException("cannot suspend yourself");
            var rows=jdbc.query("SELECT status FROM tenant_memberships WHERE BINARY tenant_id=BINARY ? AND BINARY issuer=BINARY ? AND BINARY subject_id=BINARY ? FOR UPDATE",(rs,n)->rs.getString(1),tenant.value(),member.issuer(),member.subject());
            administrators.requireAdministrator(actor,tenant);
            var admins=jdbc.queryForObject("SELECT COUNT(*) FROM tenant_administrators WHERE BINARY tenant_id=BINARY ? AND BINARY issuer=BINARY ? AND BINARY subject_id=BINARY ? AND enabled=TRUE",Integer.class,tenant.value(),member.issuer(),member.subject());
            if(admins!=null&&admins>0)throw new IllegalArgumentException("cannot suspend tenant administrator");
            if(rows.isEmpty()||target.equals(rows.getFirst()))return;
            jdbc.update("UPDATE tenant_memberships SET status=? WHERE BINARY tenant_id=BINARY ? AND BINARY issuer=BINARY ? AND BINARY subject_id=BINARY ?",target,tenant.value(),member.issuer(),member.subject());
            jdbc.update("INSERT INTO tenant_membership_events(tenant_id,issuer,subject_id,action,actor_issuer,actor_subject,created_at) VALUES (?,?,?,?,?,?,UTC_TIMESTAMP(6))",tenant.value(),member.issuer(),member.subject(),action,actor.subject().issuer(),actor.subject().subject());
        });
    }
}
