package com.yunect.devflow.app;

import com.yunect.devflow.requirement.internal.RequirementExcelImportService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnExpression("('${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true') && '${devflow.data-isolation.mode:shared}' == 'shared'")
@ConditionalOnProperty(prefix = "devflow.requirement.import.cleanup", name = "enabled", havingValue = "true", matchIfMissing = true)
class RequirementExcelExpiryConfiguration {
    private final RequirementExcelImportService service;

    RequirementExcelExpiryConfiguration(RequirementExcelImportService service) {
        this.service = service;
    }

    @Scheduled(initialDelayString = "${devflow.requirement.import.cleanup.initial-delay:PT1M}",
            fixedDelayString = "${devflow.requirement.import.cleanup.interval:PT1H}")
    void cleanup() {
        service.cleanupExpiredPreviews(100);
    }
}
