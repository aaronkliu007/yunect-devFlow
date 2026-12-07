package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.weekly.internal.*;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/weekly-reports")
@ConditionalOnExpression("'${devflow.modules.weekly.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
public final class WeeklyReportController {
 private final ProjectContextFactory contexts;private final WeeklyProjectOperations weekly;
 @org.springframework.beans.factory.annotation.Autowired public WeeklyReportController(ProjectContextFactory contexts,WeeklyProjectOperations weekly){this.contexts=contexts;this.weekly=weekly;}
 WeeklyReportController(ProjectContextFactory contexts,JdbcWeeklyPolicy policies,JdbcWeeklySnapshot snapshots,JdbcWeeklyReport reports,JdbcWeeklyAttempts attempts){this(contexts,new SharedWeeklyServices(policies,snapshots,reports,attempts,null));}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 public record PolicyInput(Long expectedVersion,Boolean required,String ownerIssuer,String ownerSubject,Boolean testMetricsEnabled){}
 public record EditInput(Long expectedVersion,String summary,String risks){}
 public record SubmitInput(Long expectedVersion,UUID requestId){}
 public record PolicyView(JdbcWeeklyPolicy.Policy policy){}
 public record ReportView(JdbcWeeklyReport.Report report,JdbcWeeklySnapshot.Snapshot snapshot){}
 @GetMapping("/policy") public ApiResponse<PolicyView> policy(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId){var p=project(tenantId,projectId);return ApiResponse.success(new PolicyView(weekly.policy(contexts.forProject(auth,p),p)));}
 @PutMapping("/policy") public ApiResponse<JdbcWeeklyPolicy.Policy> savePolicy(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody PolicyInput input){if(input==null || input.expectedVersion()==null || input.required()==null)throw new IllegalArgumentException("invalid policy");var p=project(tenantId,projectId);return ApiResponse.success(weekly.savePolicy(contexts.forProject(auth,p),p,input.expectedVersion(),input.required(),input.ownerIssuer(),input.ownerSubject(),input.testMetricsEnabled()));}
 @GetMapping("/history") public ApiResponse<JdbcWeeklyReport.HistoryPage> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) LocalDate before,@RequestParam(defaultValue="20") int limit){var p=project(tenantId,projectId);return ApiResponse.success(weekly.history(contexts.forProject(auth,p),p,before,limit));}
 @GetMapping("/{week}") public ApiResponse<ReportView> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable LocalDate week){var p=project(tenantId,projectId);var actor=contexts.forProject(auth,p);return ApiResponse.success(new ReportView(weekly.report(actor,p,week,false),weekly.snapshot(actor,p,week,false)));}
 @GetMapping("/{week}/attempts") public ApiResponse<JdbcWeeklyAttempts.Page> attempts(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable LocalDate week,@RequestParam(required=false) java.time.Instant beforeAt,@RequestParam(required=false) String beforeKind,@RequestParam(required=false) UUID beforeId,@RequestParam(defaultValue="50") int limit){if((beforeAt!=null||beforeKind!=null||beforeId!=null)&&(beforeAt==null||beforeKind==null||beforeId==null))throw new IllegalArgumentException("invalid cursor");var p=project(tenantId,projectId);var cursor=beforeAt==null?null:new JdbcWeeklyAttempts.Cursor(beforeAt,beforeKind,beforeId);return ApiResponse.success(weekly.attempts(contexts.forProject(auth,p),p,week,cursor,limit));}
 @GetMapping("/{week}/management") public ApiResponse<ReportView> management(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable LocalDate week){var p=project(tenantId,projectId);var actor=contexts.forProject(auth,p);return ApiResponse.success(new ReportView(weekly.report(actor,p,week,true),weekly.snapshot(actor,p,week,true)));}
 @PostMapping("/{week}/generate") public ApiResponse<JdbcWeeklyReport.Report> generate(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable LocalDate week){var p=project(tenantId,projectId);return ApiResponse.success(weekly.generate(contexts.forProject(auth,p),p,week));}
 @PutMapping("/{week}") public ApiResponse<JdbcWeeklyReport.Report> update(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable LocalDate week,@RequestBody EditInput input){if(input==null || input.expectedVersion()==null || input.expectedVersion()<1 || input.summary()==null || input.risks()==null)throw new IllegalArgumentException("invalid report");var p=project(tenantId,projectId);return ApiResponse.success(weekly.update(contexts.forProject(auth,p),p,week,input.expectedVersion(),input.summary(),input.risks()));}
 @PostMapping("/{week}/submit") public ApiResponse<JdbcWeeklyReport.Report> submit(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable LocalDate week,@RequestBody SubmitInput input){if(input==null || input.expectedVersion()==null || input.expectedVersion()<1 || input.requestId()==null)throw new IllegalArgumentException("invalid submit");var p=project(tenantId,projectId);return ApiResponse.success(weekly.submit(contexts.forProject(auth,p),p,week,input.expectedVersion(),input.requestId()));}
 @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class}) public ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
 @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
 @ExceptionHandler(IllegalStateException.class) public ResponseEntity<Void> conflict(){return ResponseEntity.status(HttpStatus.CONFLICT).build();}
}
