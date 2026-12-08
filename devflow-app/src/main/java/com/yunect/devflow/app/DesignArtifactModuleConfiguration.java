package com.yunect.devflow.app;

import com.yunect.devflow.design.internal.DesignArtifactSchemaMigrator;
import com.yunect.devflow.design.internal.DesignArtifactService;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectSubjectEligibilityPort;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Shared-database wiring of the optional design-artifact module.
 *
 * <p>Extracted from {@link DevFlowCoreConfiguration}; bean name, conditions and behaviour are unchanged.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "devflow.modules.design-artifact", name = "enabled", havingValue = "true")
@ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'shared'")
class DesignArtifactModuleConfiguration {

    @Bean
    DesignArtifactService designArtifactService(
            DataSource dataSource,
            ProjectAccessPort access,
            RequirementReadPort requirements,
            ProjectSubjectEligibilityPort eligibility) {
        DesignArtifactSchemaMigrator.migrate(dataSource);
        return new DesignArtifactService(dataSource, access, requirements::getVersion, eligibility);
    }
}
