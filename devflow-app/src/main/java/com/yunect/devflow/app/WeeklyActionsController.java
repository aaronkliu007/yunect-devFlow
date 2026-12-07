package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.weekly.internal.JdbcWeeklyActions;
import java.time.LocalDate;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/weekly-reports/{week}/actions")
@ConditionalOnExpression("'${devflow.modules.weekly.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
public final class WeeklyActionsController {
 private final ProjectContextFactory contexts;private final WeeklyProjectOperations weekly;
 public WeeklyActionsController(ProjectContextFactory contexts,WeeklyProjectOperations weekly){this.contexts=contexts;this.weekly=weekly;}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 public record Input(Long expectedVersion,Boolean active,UUID requestId){}
 public record CreateInput(UUID itemId,String title,UUID requestId,String assigneeIssuer,String assigneeSubject,LocalDate dueDate,Boolean withPlan){}
 @GetMapping public ApiResponse<List<JdbcWeeklyActions.Action>> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable LocalDate week){var p=project(tenantId,projectId);return ApiResponse.success(weekly.actions(contexts.forProject(auth,p),p,week,false));}
 @GetMapping("/management") public ApiResponse<List<JdbcWeeklyActions.Action>> management(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable LocalDate week){var p=project(tenantId,projectId);return ApiResponse.success(weekly.actions(contexts.forProject(auth,p),p,week,true));}
 @PostMapping public ApiResponse<JdbcWeeklyActions.Change> create(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable LocalDate week,@RequestBody CreateInput input){if(input==null||input.itemId()==null||input.title()==null||input.requestId()==null||(input.assigneeIssuer()==null)!=(input.assigneeSubject()==null)||(!Boolean.TRUE.equals(input.withPlan())&&(input.assigneeIssuer()!=null||input.dueDate()!=null)))throw new IllegalArgumentException("invalid creation");var p=project(tenantId,projectId);var assignee=input.assigneeIssuer()==null?null:new SubjectRef(input.assigneeIssuer(),input.assigneeSubject(),true);return ApiResponse.success(weekly.createAction(contexts.forProject(auth,p),p,week,input.itemId(),input.title(),input.requestId(),assignee,input.dueDate(),Boolean.TRUE.equals(input.withPlan())));}
 @PutMapping("/{itemId}") public ApiResponse<JdbcWeeklyActions.Change> change(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable LocalDate week,@PathVariable UUID itemId,@RequestBody Input input){if(input==null||input.expectedVersion()==null||input.active()==null||input.requestId()==null)throw new IllegalArgumentException("invalid action");var p=project(tenantId,projectId);return ApiResponse.success(weekly.changeAction(contexts.forProject(auth,p),p,week,itemId,input.expectedVersion(),input.active(),input.requestId()));}
 @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class}) public ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
 @ExceptionHandler(com.yunect.devflow.weekly.internal.WeeklyActionCreationPendingException.class) public ResponseEntity<Void> pending(){return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();}
 @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
 @ExceptionHandler({IllegalStateException.class,com.yunect.devflow.workitem.api.WorkItemOperationConflictException.class}) public ResponseEntity<Void> conflict(){return ResponseEntity.status(HttpStatus.CONFLICT).build();}
}
