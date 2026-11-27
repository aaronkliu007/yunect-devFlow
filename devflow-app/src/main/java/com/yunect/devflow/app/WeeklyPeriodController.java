package com.yunect.devflow.app;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/weekly-period")
@ConditionalOnExpression("'${devflow.modules.weekly.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
public final class WeeklyPeriodController {
 private final ZoneId zone;
 public WeeklyPeriodController(Environment env){zone=ZoneId.of(env.getRequiredProperty("devflow.weekly.zone"));}
 public record Period(LocalDate week, String timezone){}
 static LocalDate previousWeek(ZoneId zone,Instant now){return now.atZone(zone).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1);}
 @GetMapping public ApiResponse<Period> current(){return ApiResponse.success(new Period(previousWeek(zone,Instant.now()),zone.getId()));}
}
