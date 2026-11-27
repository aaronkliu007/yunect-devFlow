package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.time.internal.JdbcTimeApproval;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/my/time-approval-projects")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && '${devflow.modules.time.enabled:false}' == 'true'")
public final class PersonalTimeApprovalProjectsController {
 private static final Logger LOG=LoggerFactory.getLogger(PersonalTimeApprovalProjectsController.class);
 private final OidcContextFactory identities;private final ProjectContextFactory contexts;private final TenantMembershipDirectoryPort memberships;private final ProjectDirectoryPort projects;private final ProjectInvitationPort invitations;private final ProjectAccessPort access;private final JdbcTimeApproval approvals;
 public PersonalTimeApprovalProjectsController(OidcContextFactory identities,ProjectContextFactory contexts,TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations,ProjectAccessPort access,JdbcTimeApproval approvals){this.identities=identities;this.contexts=contexts;this.memberships=memberships;this.projects=projects;this.invitations=invitations;this.access=access;this.approvals=approvals;}
 public record Result(List<ProjectSummary> items,boolean incomplete){public Result{items=List.copyOf(items);}}
 @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth){
  var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations);var found=new ArrayList<ProjectSummary>();boolean incomplete=discovery.incomplete();
  for(var project:discovery.projects())try{var context=contexts.forProject(auth,project);access.requireAccess(context,project,ProjectAction.VIEW);access.requireAccess(context,project,ProjectAction.VIEW_PROJECT_TIME);access.requireAccess(context,project,ProjectAction.MANAGE_PROJECT_TIME);var summary=projects.get(context,project);access.requireAccess(context,project,ProjectAction.VIEW_PROJECT_TIME);access.requireAccess(context,project,ProjectAction.MANAGE_PROJECT_TIME);found.add(summary);}catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){/* not a current reviewer */}catch(RuntimeException failure){incomplete=true;LOG.warn("Personal approval project discovery failed: {}",failure.getClass().getSimpleName());}
  return ApiResponse.success(new Result(found,incomplete));
 }
 public record QueueGroup(ProjectSummary project,List<JdbcTimeApproval.PendingEntry> items,boolean hasMore){public QueueGroup{items=List.copyOf(items);}}
 public record QueueResult(List<QueueGroup> groups,boolean incomplete){public QueueResult{groups=List.copyOf(groups);}}
 @GetMapping("/queue") public ApiResponse<QueueResult> queue(JwtAuthenticationToken auth){
  var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations);var groups=new ArrayList<QueueGroup>();boolean incomplete=discovery.incomplete();
  for(var project:discovery.projects())try{var context=contexts.forProject(auth,project);var page=approvals.pending(context,project,null,50);if(!page.items().isEmpty()){var summary=projects.get(context,project);access.requireAccess(context,project,ProjectAction.VIEW_PROJECT_TIME);access.requireAccess(context,project,ProjectAction.MANAGE_PROJECT_TIME);groups.add(new QueueGroup(summary,page.items(),page.nextCursor()!=null));}}catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){/* exclude projects without current access */}catch(RuntimeException failure){incomplete=true;LOG.warn("Personal approval queue unavailable: {}",failure.getClass().getSimpleName());}
  return ApiResponse.success(new QueueResult(groups,incomplete));
 }
}
