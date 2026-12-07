package com.yunect.devflow.app;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.weekly.api.WeeklySnapshotWindow;
import com.yunect.devflow.weekly.internal.*;
import java.time.*;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.*;

@Configuration(proxyBeanMethods=false)
@EnableScheduling
@ConditionalOnExpression("'${devflow.modules.weekly.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
@ConditionalOnProperty(prefix="devflow.weekly.capture.scheduler",name="enabled",havingValue="true")
class WeeklyCaptureConfiguration {
 private static final Logger LOG=LoggerFactory.getLogger(WeeklyCaptureConfiguration.class);
 private final WeeklyCaptureRunner runner;
 WeeklyCaptureConfiguration(DataSource ds,JdbcWeeklyPolicy policy,JdbcWeeklySnapshot snapshots,Environment env){
  String issuer=env.getRequiredProperty("devflow.weekly.capture.scheduler.issuer"),subject=env.getRequiredProperty("devflow.weekly.capture.scheduler.subject");
  if(issuer.isBlank() || subject.isBlank() || !issuer.equals(issuer.strip()) || !subject.equals(subject.strip()))throw new IllegalArgumentException("invalid weekly scheduler identity");
  var window=new WeeklySnapshotWindow(ZoneId.of(env.getRequiredProperty("devflow.weekly.zone")),LocalTime.parse(env.getRequiredProperty("devflow.weekly.capture.start")),Duration.parse(env.getRequiredProperty("devflow.weekly.capture.duration")));
  runner=new WeeklyCaptureRunner(ds,policy,snapshots,window,Clock.systemUTC(),new SubjectRef(issuer,subject,true));
 }
 @Scheduled(initialDelayString="${devflow.weekly.capture.scheduler.initial-delay:PT1M}",fixedDelayString="${devflow.weekly.capture.scheduler.interval:PT1M}")
 void capture(){var result=runner.run();if(result.attempted()>0)LOG.info("weekly snapshot attempts={} succeeded={} failed={}",result.attempted(),result.succeeded(),result.failed());}
}
