package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.weekly.internal.JdbcWeeklyAttempts;
import java.time.*;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/delivery/weekly-attempts")
@ConditionalOnExpression("'${devflow.modules.weekly.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
public final class DeliveryWeeklyAttemptsController {
 private static final int MAX_ITEMS=2000;
 private final OidcContextFactory identities;private final ProjectContextFactory contexts;private final TenantMembershipDirectoryPort memberships;private final ProjectDirectoryPort projects;private final ProjectInvitationPort invitations;private final ProjectAccessPort access;private final WeeklyProjectOperations weekly;
 @org.springframework.beans.factory.annotation.Autowired public DeliveryWeeklyAttemptsController(OidcContextFactory identities,ProjectContextFactory contexts,TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations,ProjectAccessPort access,WeeklyProjectOperations weekly){this.identities=identities;this.contexts=contexts;this.memberships=memberships;this.projects=projects;this.invitations=invitations;this.access=access;this.weekly=weekly;}
 DeliveryWeeklyAttemptsController(OidcContextFactory i,ProjectContextFactory c,TenantMembershipDirectoryPort m,ProjectDirectoryPort p,ProjectInvitationPort v,ProjectAccessPort a,JdbcWeeklyAttempts t){this(i,c,m,p,v,a,new SharedWeeklyServices(null,null,null,t,null));}
 public record Entry(ProjectSummary project,JdbcWeeklyAttempts.Attempt attempt){}
 public record Result(List<Entry> items,boolean incomplete,LocalDate week){public Result{items=List.copyOf(items);}}
 @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth,@RequestParam LocalDate week){
  if(week==null||week.getDayOfWeek()!=DayOfWeek.MONDAY)throw new IllegalArgumentException("invalid week");var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations);var rows=new ArrayList<Entry>();boolean incomplete=discovery.incomplete();
  for(var project:discovery.projects())try{var actor=contexts.forProject(auth,project);access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);var info=projects.get(actor,project);var page=weekly.attempts(actor,project,week,null,100);access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);if(page.next()!=null)incomplete=true;for(var entry:page.items()){if(rows.size()>=MAX_ITEMS){incomplete=true;break;}rows.add(new Entry(info,entry));}if(rows.size()>=MAX_ITEMS){incomplete=true;break;}}
  catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){}catch(RuntimeException failure){incomplete=true;}
  rows.sort(Comparator.comparing((Entry row)->row.attempt().at()).reversed().thenComparing(row->row.attempt().id()));return ApiResponse.success(new Result(rows,incomplete,week));
 }
 @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
}
