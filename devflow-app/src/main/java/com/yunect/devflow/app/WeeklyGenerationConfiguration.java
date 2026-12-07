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
@ConditionalOnProperty(prefix="devflow.weekly.generation.scheduler",name="enabled",havingValue="true")
class WeeklyGenerationConfiguration {
 private static final Logger LOG=LoggerFactory.getLogger(WeeklyGenerationConfiguration.class);
 private final WeeklyGenerationRunner runner;
 WeeklyGenerationConfiguration(DataSource ds,JdbcWeeklyPolicy policy,JdbcWeeklyReport reports,Environment env){
  String issuer=env.getRequiredProperty("devflow.weekly.generation.scheduler.issuer"),subject=env.getRequiredProperty("devflow.weekly.generation.scheduler.subject");
  if(issuer.isBlank() || subject.isBlank() || !issuer.equals(issuer.strip()) || !subject.equals(subject.strip()))throw new IllegalArgumentException("invalid weekly scheduler identity");
  var window=new WeeklySnapshotWindow(ZoneId.of(env.getRequiredProperty("devflow.weekly.zone")),LocalTime.parse(env.getRequiredProperty("devflow.weekly.generation.start")),Duration.parse(env.getRequiredProperty("devflow.weekly.generation.duration")));
  runner=new WeeklyGenerationRunner(ds,policy,reports,window,Clock.systemUTC(),new SubjectRef(issuer,subject,true));
 }
 @Scheduled(initialDelayString="${devflow.weekly.generation.scheduler.initial-delay:PT1M}",fixedDelayString="${devflow.weekly.generation.scheduler.interval:PT15M}")
 void generate(){var result=runner.run();if(result.attempted()>0)LOG.info("weekly draft attempts={} succeeded={} failed={}",result.attempted(),result.succeeded(),result.failed());}
}
