package com.yunect.devflow.app;
import com.yunect.devflow.capacity.api.ProjectCapacityPlanPort;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.time.api.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/capacity-plans/comparison")
@ConditionalOnExpression("'${devflow.modules.capacity.enabled:false}' == 'true' && '${devflow.modules.time.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class ProjectCapacityComparisonController {
 private final ProjectContextFactory contexts;private final ProjectAccessPort access;private final ProjectCapacityPlanPort plans;private final TimeEntryService time;
 private record Key(String issuer,String subject){}
 public record Row(String issuer,String subject,BigDecimal plannedHours,BigDecimal reportedHours){}
 public record Result(List<Row> items,boolean plansIncomplete){public Result{items=List.copyOf(items);}}
 public ProjectCapacityComparisonController(ProjectContextFactory contexts,ProjectAccessPort access,ProjectCapacityPlanPort plans,TimeEntryService time){this.contexts=contexts;this.access=access;this.plans=plans;this.time=time;}
 private void authorize(TrustedRequestContext actor,ProjectRef project){access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.VIEW_PROJECT_TIME);}
 @GetMapping public ApiResponse<Result> compare(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam LocalDate date){
  if(date==null)throw new IllegalArgumentException("date required");var project=new ProjectRef(new TenantId(tenantId),projectId);var actor=contexts.forProject(auth,project);authorize(actor,project);
  var planned=plans.list(actor,project,date);var reported=time.summary(actor,project,new TimeEntryFilter(date,date,null,null,null,null,true));var rows=new LinkedHashMap<Key,Row>();
  for(var plan:planned.items()){var key=new Key(plan.issuer(),plan.subject());if(rows.putIfAbsent(key,new Row(key.issuer(),key.subject(),plan.plannedHours(),null))!=null)throw new IllegalStateException("duplicate plan");}
  var seen=new HashSet<Key>();for(var person:reported.people()){var key=new Key(person.actorIssuer(),person.actorSubject());if(!seen.add(key))throw new IllegalStateException("duplicate time person");var previous=rows.get(key);rows.put(key,new Row(key.issuer(),key.subject(),previous==null?null:previous.plannedHours(),person.hours()));}
  authorize(actor,project);return ApiResponse.success(new Result(List.copyOf(rows.values()),planned.incomplete()));
 }
 @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class}) public ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
 @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
}
