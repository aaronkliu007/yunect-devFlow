package com.yunect.devflow.requirement.internal;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.RequirementVersion;
import com.yunect.devflow.requirement.api.RequirementConclusion;
import com.yunect.devflow.security.api.SubjectRef;
import java.util.UUID;
import java.util.List;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcRequirementStore {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    public JdbcRequirementStore(DataSource dataSource) {
        jdbc = new JdbcTemplate(dataSource);
        transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    }
    public long publicNumber(ProjectRef p,UUID id){var rows=jdbc.query("SELECT public_number FROM requirement_heads WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?",(r,n)->r.getLong(1),id.toString(),p.tenantId().value(),p.localId());if(rows.size()!=1)throw new IllegalArgumentException("requirement not found");return rows.getFirst();}
    public java.util.Map<UUID,Long> publicNumbers(ProjectRef p,List<UUID> ids){Objects.requireNonNull(ids);if(ids.size()>100||ids.stream().anyMatch(Objects::isNull))throw new IllegalArgumentException("invalid ids");if(ids.isEmpty())return java.util.Map.of();var args=new java.util.ArrayList<Object>();args.add(p.tenantId().value());args.add(p.localId());ids.forEach(id->args.add(id.toString()));var slots=String.join(",",java.util.Collections.nCopies(ids.size(),"?"));var rows=jdbc.query("SELECT id,public_number FROM requirement_heads WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND id IN ("+slots+")",(r,n)->java.util.Map.entry(UUID.fromString(r.getString(1)),r.getLong(2)),args.toArray());var result=new java.util.HashMap<UUID,Long>();rows.forEach(e->result.put(e.getKey(),e.getValue()));return java.util.Map.copyOf(result);}
    public UUID findByPublicNumber(ProjectRef p,long number){if(number<1)throw new IllegalArgumentException("invalid number");var rows=jdbc.query("SELECT id FROM requirement_heads WHERE public_number=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?",(r,n)->UUID.fromString(r.getString(1)),number,p.tenantId().value(),p.localId());if(rows.size()!=1)throw new IllegalArgumentException("requirement not found");return rows.getFirst();}
    public RequirementVersion create(RequirementVersion value) {
        return transactions.execute(status -> {
            jdbc.update("INSERT INTO requirement_heads (id,tenant_id,project_id,current_version) VALUES (?,?,?,?)", value.id().toString(), value.project().tenantId().value(), value.project().localId(), value.version());
            insertVersion(value);
            return value;
        });
    }
    public RequirementVersion revise(RequirementVersion value, long previousVersion) {
        return transactions.execute(status -> {
            int changed = jdbc.update("UPDATE requirement_heads SET current_version=? WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND current_version=?", value.version(), value.id().toString(), value.project().tenantId().value(), value.project().localId(), previousVersion);
            if (changed != 1) throw new RequirementConflictException();
            insertVersion(value);
            copyCriteria(value.id(),previousVersion,value.version());
            return value;
        });
    }
    public RequirementVersion appendConclusion(ProjectRef project, UUID id, long previousVersion, String body, String source, SubjectRef actor, UUID requestId) {
        try { return transactions.execute(status -> {
            int changed = jdbc.update("UPDATE requirement_heads SET current_version=? WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND current_version=?", Math.addExact(previousVersion, 1), id.toString(), project.tenantId().value(), project.localId(), previousVersion);
            if (changed != 1) {
                var matches = jdbc.query("SELECT c.requirement_id,c.version,c.body,c.source,c.actor_issuer,c.actor_subject,h.tenant_id,h.project_id FROM requirement_conclusions c JOIN requirement_heads h ON h.id=c.requirement_id WHERE c.request_id=? FOR UPDATE", (rs,n) -> id.toString().equals(rs.getString(1)) && Math.addExact(previousVersion, 1) == rs.getLong(2) && body.equals(rs.getString(3)) && source.equals(rs.getString(4)) && actor.issuer().equals(rs.getString(5)) && actor.subject().equals(rs.getString(6)) && project.tenantId().value().equals(rs.getString(7)) && project.localId().equals(rs.getString(8)), requestId.toString());
                if (matches.size() == 1 && matches.getFirst()) return get(project, id, Math.addExact(previousVersion, 1));
                throw new RequirementConflictException();
            }
            var previous = get(project, id, previousVersion);
            String description = (previous.description().isEmpty() ? "" : previous.description() + "\n\n") + "业务结论：\n" + body;
            var version = new RequirementVersion(id, project, Math.addExact(previousVersion, 1), previous.title(), description);
            insertVersion(version);
            copyCriteria(id,previousVersion,version.version());
            jdbc.update("INSERT INTO requirement_conclusions (requirement_id,version,body,source,actor_issuer,actor_subject,occurred_at,request_id) VALUES (?,?,?,?,?,?,UTC_TIMESTAMP(6),?)", id.toString(), version.version(), body, source, actor.issuer(), actor.subject(), requestId.toString());
            return version;
        }); } catch (DuplicateKeyException duplicate) { throw new RequirementConflictException(); }
    }
    public List<RequirementConclusion> conclusions(ProjectRef project, UUID id, Long before, int limit) {
        return jdbc.query("SELECT c.version,c.body,c.source,c.actor_issuer,c.actor_subject,c.occurred_at FROM requirement_conclusions c JOIN requirement_heads h ON h.id=c.requirement_id WHERE h.id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND (? IS NULL OR c.version < ?) ORDER BY c.version DESC LIMIT ?", (rs,n) -> new RequirementConclusion(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toLocalDateTime()), id.toString(), project.tenantId().value(), project.localId(), before, before, limit);
    }
    private void copyCriteria(UUID id,long oldVersion,long newVersion) {
        jdbc.update("INSERT INTO requirement_acceptance_criteria(requirement_id,version,criteria) SELECT requirement_id,?,criteria FROM requirement_acceptance_criteria WHERE requirement_id=? AND version=?",newVersion,id.toString(),oldVersion);
    }
    private void insertVersion(RequirementVersion value) {
        jdbc.update("INSERT INTO requirement_versions VALUES (?,?,?,?)", value.id().toString(), value.version(), value.title(), value.description());
    }
    public RequirementVersion get(ProjectRef project, UUID id, long version) {
        var values = jdbc.query("SELECT v.title, v.description FROM requirement_versions v JOIN requirement_heads h ON h.id=v.requirement_id WHERE h.id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND v.version=?", (rs, n) -> new RequirementVersion(id, project, version, rs.getString(1), rs.getString(2)), id.toString(), project.tenantId().value(), project.localId(), version);
        return values.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("requirement version not found"));
    }
    public RequirementVersion current(ProjectRef project, UUID id) {
        var values = jdbc.query("SELECT h.current_version,v.title,v.description FROM requirement_heads h JOIN requirement_versions v ON v.requirement_id=h.id AND v.version=h.current_version WHERE h.id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ?",
                (rs, n) -> new RequirementVersion(id, project, rs.getLong(1), rs.getString(2), rs.getString(3)), id.toString(), project.tenantId().value(), project.localId());
        return values.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("requirement not found"));
    }
    public List<RequirementVersion> list(ProjectRef project) {
        return jdbc.query("SELECT h.id,h.current_version,v.title,v.description FROM requirement_heads h JOIN requirement_versions v ON v.requirement_id=h.id AND v.version=h.current_version WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? ORDER BY h.id LIMIT 100",
                (rs,n) -> new RequirementVersion(UUID.fromString(rs.getString(1)), project, rs.getLong(2), rs.getString(3), rs.getString(4)), project.tenantId().value(), project.localId());
    }
    static String expandedCode(String keyword) {
        if (keyword.matches("[0-9]+")) return keyword.replaceFirst("^0+(?!$)", "");
        if (!keyword.matches("(?i)REQ-[0-9]+")) return keyword;
        return keyword.substring(4).replaceFirst("^0+(?!$)", "");
    }
    private static String formattedCodeQuery(String keyword) { return keyword.matches("(?i)(?:REQ-)?[0-9]+") ? "!" : keyword; }
    public List<RequirementVersion> listPage(ProjectRef project, UUID after, int limit, String keyword) {
        return jdbc.query("SELECT h.id,h.current_version,v.title,v.description FROM requirement_heads h JOIN requirement_versions v ON v.requirement_id=h.id AND v.version=h.current_version WHERE BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND (? IS NULL OR h.id > ?) AND (? = '' OR INSTR(v.title, ?) > 0 OR INSTR(CONCAT('REQ-',LPAD(CAST(h.public_number AS CHAR),GREATEST(5,CHAR_LENGTH(CAST(h.public_number AS CHAR))),'0')),UPPER(?)) > 0 OR INSTR(CAST(h.public_number AS CHAR),UPPER(?)) > 0) ORDER BY h.id LIMIT ?",
                (rs,n) -> new RequirementVersion(UUID.fromString(rs.getString(1)), project, rs.getLong(2), rs.getString(3), rs.getString(4)), project.tenantId().value(), project.localId(), after == null ? null : after.toString(), after == null ? null : after.toString(), keyword, keyword, formattedCodeQuery(keyword), expandedCode(keyword), limit);
    }
    public List<RequirementVersion> history(ProjectRef project, UUID id) {
        return jdbc.query("SELECT v.version,v.title,v.description FROM requirement_versions v JOIN requirement_heads h ON h.id=v.requirement_id WHERE h.id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? ORDER BY v.version DESC LIMIT 100",
                (rs,n) -> new RequirementVersion(id, project, rs.getLong(1), rs.getString(2), rs.getString(3)), id.toString(), project.tenantId().value(), project.localId());
    }
    public List<RequirementVersion> historyPage(ProjectRef project, UUID id, Long before, int limit) {
        return jdbc.query("SELECT v.version,v.title,v.description FROM requirement_versions v JOIN requirement_heads h ON h.id=v.requirement_id WHERE h.id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND (? IS NULL OR v.version < ?) ORDER BY v.version DESC LIMIT ?",
                (rs,n) -> new RequirementVersion(id, project, rs.getLong(1), rs.getString(2), rs.getString(3)), id.toString(), project.tenantId().value(), project.localId(), before, before, limit);
    }
}
