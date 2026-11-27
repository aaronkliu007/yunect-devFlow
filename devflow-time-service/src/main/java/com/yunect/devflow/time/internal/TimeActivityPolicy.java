package com.yunect.devflow.time.internal;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.time.api.TimeActivityDirectory.Policy;
import org.springframework.jdbc.core.JdbcTemplate;

/** Caller holds a transaction: all configuration changes and time writes lock the same project row. */
final class TimeActivityPolicy {
    static Policy lock(JdbcTemplate jdbc,ProjectRef project){var key=JdbcTimeActivityDirectory.scope(project);jdbc.update("INSERT INTO time_activity_policies(scope_key,strict_mode,version) VALUES (?,false,0) ON DUPLICATE KEY UPDATE scope_key=scope_key",key);return jdbc.queryForObject("SELECT strict_mode,version FROM time_activity_policies WHERE scope_key=? FOR UPDATE",(rs,n)->new Policy(rs.getBoolean(1),rs.getLong(2)),key);}
    static void validate(JdbcTemplate jdbc,ProjectRef project,Policy policy,String activity){if(!policy.strict())return;var count=jdbc.queryForObject("SELECT COUNT(*) FROM time_activities WHERE scope_key=? AND BINARY name=BINARY ? AND active=true",Integer.class,JdbcTimeActivityDirectory.scope(project),activity);if(count==null||count!=1)throw new IllegalArgumentException("work type must be active in this project");}
}
