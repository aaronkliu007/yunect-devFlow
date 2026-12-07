package com.yunect.devflow.app;

import com.yunect.devflow.code.internal.GitLabBackfillService;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class GitLabAutoBackfillConfigurationTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(GitLabAutoBackfillConfiguration.class);

    @Test void schedulerIsDisabledByDefault() {
        runner.run(context -> assertThat(context).doesNotHaveBean(GitLabAutoBackfillConfiguration.class));
    }

    @Test void enabledSchedulerRequiresBackfillAndServiceIdentity() {
        runner.withBean(DataSource.class, () -> mock(DataSource.class))
                .withPropertyValues("devflow.gitlab.auto-backfill.enabled=true", "devflow.gitlab.auto-backfill.issuer=iss", "devflow.gitlab.auto-backfill.subject=bot")
                .run(context -> assertThat(context).hasFailed());
        runner.withBean(DataSource.class, () -> mock(DataSource.class))
                .withBean(GitLabBackfillService.class, () -> mock(GitLabBackfillService.class))
                .withPropertyValues("devflow.gitlab.auto-backfill.enabled=true", "devflow.gitlab.auto-backfill.issuer=iss", "devflow.gitlab.auto-backfill.subject=bot")
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(GitLabAutoBackfillConfiguration.class));
    }
}
