package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.requirement.internal.RequirementExcelImportService;
import java.util.Objects;
import java.util.function.ToIntFunction;
import javax.sql.DataSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods=false)
@EnableScheduling
@ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'tenant-module' && '${devflow.modules.requirement.enabled:false}' == 'true' && ('${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true')")
@ConditionalOnProperty(prefix="devflow.requirement.import.cleanup",name="enabled",havingValue="true",matchIfMissing=true)
class TenantRequirementExcelExpiryConfiguration {
 private static final org.slf4j.Logger LOG=LoggerFactory.getLogger(TenantRequirementExcelExpiryConfiguration.class);
 private final TenantModuleDataSources sources;private final ToIntFunction<DataSource> clean;
 @Autowired TenantRequirementExcelExpiryConfiguration(TenantModuleDataSources sources,ProjectAccessPort access){this(sources,source->new RequirementExcelImportService(source,access).cleanupExpiredPreviews(100));}
 TenantRequirementExcelExpiryConfiguration(TenantModuleDataSources sources,ToIntFunction<DataSource> clean){this.sources=Objects.requireNonNull(sources);this.clean=Objects.requireNonNull(clean);}
 @Scheduled(initialDelayString="${devflow.requirement.import.cleanup.initial-delay:PT1M}",fixedDelayString="${devflow.requirement.import.cleanup.interval:PT1H}")
 void cleanup(){for(var source:sources.requirementSourcesForMaintenance()){try{clean.applyAsInt(source);}catch(RuntimeException failure){LOG.warn("Requirement import cleanup failed for a configured tenant store; will retry on the next run");}}}
}
