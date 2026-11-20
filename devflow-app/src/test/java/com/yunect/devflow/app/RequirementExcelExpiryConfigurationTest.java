package com.yunect.devflow.app;

import com.yunect.devflow.requirement.internal.RequirementExcelImportService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

class RequirementExcelExpiryConfigurationTest {
    private final RequirementExcelImportService service = mock(RequirementExcelImportService.class);
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(RequirementExcelExpiryConfiguration.class)
            .withBean(RequirementExcelImportService.class, () -> service);

    @Test void activatesOnlyWithRequirementApiAndCanBeDisabled() {
        runner.run(context -> assertThat(context).doesNotHaveBean(RequirementExcelExpiryConfiguration.class));
        runner.withPropertyValues("devflow.requirement.api.enabled=true", "devflow.requirement.import.cleanup.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(RequirementExcelExpiryConfiguration.class));
        runner.withPropertyValues("devflow.requirement.api.enabled=true")
                .run(context -> {
                    assertThat(context).hasSingleBean(RequirementExcelExpiryConfiguration.class);
                    context.getBean(RequirementExcelExpiryConfiguration.class).cleanup();
                    verify(service).cleanupExpiredPreviews(100);
                });
    }

    @Test void scheduledTaskActuallyRunsWhenEnabled() {
        runner.withPropertyValues("devflow.requirement.api.enabled=true", "devflow.requirement.import.cleanup.initial-delay=PT0S")
                .run(context -> verify(service, timeout(3000)).cleanupExpiredPreviews(100));
    }
}
