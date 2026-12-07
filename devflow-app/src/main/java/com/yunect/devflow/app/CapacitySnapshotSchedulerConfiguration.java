package com.yunect.devflow.app;
import com.yunect.devflow.capacity.api.*;
import com.yunect.devflow.capacity.internal.*;
import com.yunect.devflow.security.api.SubjectRef;
import java.time.*;
import javax.sql.DataSource;
import org.slf4j.*;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.*;
@Configuration(proxyBeanMethods=false)
@EnableScheduling
@ConditionalOnExpression("'${devflow.modules.capacity.enabled:false}' == 'true' && '${devflow.modules.time.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.capacity.snapshot.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
@ConditionalOnProperty(prefix="devflow.capacity.snapshot.scheduler",name="enabled",havingValue="true")
class CapacitySnapshotSchedulerConfiguration {
 private static final Logger LOG=LoggerFactory.getLogger(CapacitySnapshotSchedulerConfiguration.class);
 private final CapacitySnapshotRunner runner;
 CapacitySnapshotSchedulerConfiguration(DataSource ds,JdbcCapacitySnapshotPolicy policy,ProjectCapacitySnapshotPort snapshots,Environment env){var issuer=env.getRequiredProperty("devflow.capacity.snapshot.scheduler.issuer");var subject=env.getRequiredProperty("devflow.capacity.snapshot.scheduler.subject");var window=new DailyCaptureWindow(ZoneId.of(env.getRequiredProperty("devflow.capacity.snapshot.zone")),LocalTime.parse(env.getRequiredProperty("devflow.capacity.snapshot.start")),Duration.parse(env.getRequiredProperty("devflow.capacity.snapshot.duration")));runner=new CapacitySnapshotRunner(ds,policy,snapshots,window,Clock.systemUTC(),new SubjectRef(issuer,subject,true));}
 @Scheduled(initialDelayString="${devflow.capacity.snapshot.scheduler.initial-delay:PT1M}",fixedDelayString="${devflow.capacity.snapshot.scheduler.interval:PT15M}")
 void capture(){var result=runner.run();if(result.attempted()>0)LOG.info("capacity snapshot attempts={} succeeded={} failed={}",result.attempted(),result.succeeded(),result.failed());}
}
