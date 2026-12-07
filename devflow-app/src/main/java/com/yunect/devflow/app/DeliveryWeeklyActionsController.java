package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.weekly.internal.*;
import com.yunect.devflow.workitem.api.WorkItemQueryService;
import java.time.*;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/delivery/weekly-actions")
@ConditionalOnExpression("'${devflow.modules.weekly.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
public final class DeliveryWeeklyActionsController {
 private static final int MAX_ITEMS=2000;
 private final OidcContextFactory identities;private final ProjectContextFactory contexts;private final TenantMembershipDirectoryPort memberships;private final ProjectDirectoryPort projects;private final ProjectInvitationPort invitations;private final ProjectAccessPort access;private final WeeklyProjectOperations weekly;private final WorkItemQueryService workItems;
 @org.springframework.beans.factory.annotation.Autowired public DeliveryWeeklyActionsController(OidcContextFactory identities,ProjectContextFactory contexts,TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations,ProjectAccessPort access,WeeklyProjectOperations weekly,WorkItemQueryService workItems){this.identities=identities;this.contexts=contexts;this.memberships=memberships;this.projects=projects;this.invitations=invitations;this.access=access;this.weekly=weekly;this.workItems=workItems;}
 DeliveryWeeklyActionsController(OidcContextFactory i,ProjectContextFactory c,TenantMembershipDirectoryPort m,ProjectDirectoryPort p,ProjectInvitationPort v,ProjectAccessPort a,JdbcWeeklyReport r,JdbcWeeklyActions w,WorkItemQueryService items){this(i,c,m,p,v,a,new SharedWeeklyServices(null,null,r,null,w),items);}
 public record Entry(ProjectSummary project,JdbcWeeklyActions.Action action,Long publicNumber){}
 public record Result(List<Entry> items,boolean incomplete,LocalDate week){public Result{items=List.copyOf(items);}}
 @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth,@RequestParam LocalDate week){
  if(week==null||week.getDayOfWeek()!=DayOfWeek.MONDAY)throw new IllegalArgumentException("invalid week");var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations);var rows=new ArrayList<Entry>();boolean incomplete=discovery.incomplete();
  for(var project:discovery.projects())try{var actor=contexts.forProject(auth,project);access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);var progress=weekly.progress(actor,project,week,true);if(!Set.of("DRAFT","SUBMITTED").contains(progress.state())){if(!Set.of("NOT_CONFIGURED","EXEMPT","MISSING_SNAPSHOT","NO_REPORT").contains(progress.state()))incomplete=true;continue;}var info=projects.get(actor,project);var linked=weekly.actions(actor,project,week,true);var ids=linked.stream().filter(item->item.item()!=null).map(JdbcWeeklyActions.Action::itemId).distinct().toList();var numbers=new HashMap<UUID,Long>();try{for(int offset=0;offset<ids.size();offset+=100)numbers.putAll(workItems.publicNumbers(actor,project,ids.subList(offset,Math.min(offset+100,ids.size()))));}catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){throw denied;}catch(RuntimeException unavailable){incomplete=true;numbers.clear();}access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);for(var item:linked){if(rows.size()>=MAX_ITEMS){incomplete=true;break;}var number=numbers.get(item.itemId());if(item.item()==null || number==null || number<1){incomplete=true;number=null;}rows.add(new Entry(info,item,number));}if(rows.size()>=MAX_ITEMS){incomplete=true;break;}}
  catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){}catch(RuntimeException failure){incomplete=true;}
  return ApiResponse.success(new Result(rows,incomplete,week));
 }
 @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
}
