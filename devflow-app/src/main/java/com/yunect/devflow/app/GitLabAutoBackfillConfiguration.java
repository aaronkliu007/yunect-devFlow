package com.yunect.devflow.app;

import com.yunect.devflow.code.internal.GitLabAutoBackfillRunner;
import com.yunect.devflow.code.internal.GitLabBackfillService;
import com.yunect.devflow.security.api.SubjectRef;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(prefix = "devflow.gitlab.auto-backfill", name = "enabled", havingValue = "true")
@org.springframework.boot.autoconfigure.condition.ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'shared'")
class GitLabAutoBackfillConfiguration {
    private static final Logger LOG = LoggerFactory.getLogger(GitLabAutoBackfillConfiguration.class);
    private final GitLabAutoBackfillRunner runner;

    GitLabAutoBackfillConfiguration(DataSource source, GitLabBackfillService recovery, Environment env) {
        var identity = new SubjectRef(env.getRequiredProperty("devflow.gitlab.auto-backfill.issuer"),
                env.getRequiredProperty("devflow.gitlab.auto-backfill.subject"), true);
        this.runner = new GitLabAutoBackfillRunner(source, recovery, identity);
    }

    @Scheduled(initialDelayString = "${devflow.gitlab.auto-backfill.initial-delay:PT1M}",
            fixedDelayString = "${devflow.gitlab.auto-backfill.interval:PT1M}")
    void recover() {
        var result = runner.run(1);
        if (result.attempted() > 0)
            LOG.info("GitLab automatic recovery attempted={} recovered={} retry={}",result.attempted(),result.recovered(),result.retry());
    }
}
