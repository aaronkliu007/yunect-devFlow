package com.yunect.devflow.app;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.assertThat;

class MsgFlowDiscussionConfigurationTest {
    @Test void invalidIntegrationIsDisabledWithoutFailingTheApplication() {
        var runner=new ApplicationContextRunner().withUserConfiguration(MsgFlowDiscussionConfiguration.class).withPropertyValues("devflow.project.api.enabled=true","devflow.work-item.api.enabled=true");
        runner.run(context->assertThat(context).doesNotHaveBean(MsgFlowDiscussionClient.class));
        var enabled=runner.withPropertyValues("devflow.msgflow.open-api.enabled=true","devflow.msgflow.open-api.origin=https://msgflow.test");
        enabled.run(context->{assertThat(context).hasNotFailed();assertThat(context).doesNotHaveBean(MsgFlowDiscussionClient.class);});
        enabled.withPropertyValues("devflow.msgflow.open-api.key=integration-test-key","devflow.msgflow.open-api.networks=invalid")
            .run(context->{assertThat(context).hasNotFailed();assertThat(context).doesNotHaveBean(MsgFlowDiscussionClient.class);});
        enabled.withPropertyValues("devflow.msgflow.open-api.key=integration-test-key")
            .run(context->assertThat(context).hasSingleBean(MsgFlowDiscussionClient.class));
    }
}
