package com.yunect.devflow.requirement.internal;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.RequirementVersion;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcRequirementStore {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    public JdbcRequirementStore(DataSource dataSource) {
        jdbc = new JdbcTemplate(dataSource);
        transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    }
    public RequirementVersion create(RequirementVersion value) {
        return transactions.execute(status -> {
            jdbc.update("INSERT INTO requirement_heads VALUES (?,?,?,?)", value.id().toString(), value.project().tenantId().value(), value.project().localId(), value.version());
            insertVersion(value);
            return value;
        });
    }
    public RequirementVersion revise(RequirementVersion value, long previousVersion) {
        return transactions.execute(status -> {
            int changed = jdbc.update("UPDATE requirement_heads SET current_version=? WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND current_version=?", value.version(), value.id().toString(), value.project().tenantId().value(), value.project().localId(), previousVersion);
            if (changed != 1) throw new IllegalStateException("requirement missing or version conflict");
            insertVersion(value);
            return value;
        });
    }
    private void insertVersion(RequirementVersion value) {
        jdbc.update("INSERT INTO requirement_versions VALUES (?,?,?,?)", value.id().toString(), value.version(), value.title(), value.description());
    }
    public RequirementVersion get(ProjectRef project, UUID id, long version) {
        var values = jdbc.query("SELECT v.title, v.description FROM requirement_versions v JOIN requirement_heads h ON h.id=v.requirement_id WHERE h.id=? AND BINARY h.tenant_id=BINARY ? AND BINARY h.project_id=BINARY ? AND v.version=?", (rs, n) -> new RequirementVersion(id, project, version, rs.getString(1), rs.getString(2)), id.toString(), project.tenantId().value(), project.localId(), version);
        return values.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("requirement version not found"));
    }
}
