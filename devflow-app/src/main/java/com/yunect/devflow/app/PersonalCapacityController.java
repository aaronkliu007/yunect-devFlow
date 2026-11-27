package com.yunect.devflow.app;

import com.yunect.devflow.capacity.internal.DailyCapacityCalculator;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.project.api.ProjectSummary;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/my/capacity")
@ConditionalOnExpression("'${devflow.modules.capacity.enabled:false}' == 'true' && '${devflow.modules.time.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class PersonalCapacityController {
    private final PersonalTimeController time;
    private final DailyCapacityCalculator calculator=new DailyCapacityCalculator();
    public record ProjectHours(ProjectSummary project, BigDecimal reportedHours) {}
    public record Day(LocalDate date,List<ProjectHours> projects,BigDecimal reportedHours,boolean scopeIncomplete,
            BigDecimal availableHours,BigDecimal unattributedHours,boolean attendanceAvailable,boolean reportingComplete) {
        public Day { projects=List.copyOf(projects); }
    }
    public PersonalCapacityController(PersonalTimeController time){this.time=time;}
    @GetMapping("/day") public ApiResponse<Day> day(JwtAuthenticationToken auth,@RequestParam LocalDate date){
        var entries=time.collect(auth,date,date,"active",null,null,null,false,false);
        var totals=new LinkedHashMap<ProjectRef,BigDecimal>();var projects=new LinkedHashMap<ProjectRef,ProjectSummary>();
        for(var row:entries.items()) {var project=row.project().project();projects.put(project,row.project());totals.merge(project,row.entry().hours(),BigDecimal::add);}
        // The visible project set is not proof that all actual work or attendance was recorded.
        var calculated=calculator.calculate(null,null,null,totals,false);
        var rows=totals.entrySet().stream().map(e->new ProjectHours(projects.get(e.getKey()),e.getValue())).toList();
        return ApiResponse.success(new Day(date,rows,calculated.totalReportedHours(),entries.incomplete(),null,null,false,false));
    }
}
