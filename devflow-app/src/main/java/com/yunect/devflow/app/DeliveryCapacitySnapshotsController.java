package com.yunect.devflow.app;
import com.yunect.devflow.capacity.api.*;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import java.time.*;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/delivery/capacity-snapshots")
@ConditionalOnExpression("'${devflow.modules.capacity.enabled:false}' == 'true' && '${devflow.modules.time.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.capacity.snapshot.enabled:false}' == 'true'")
public final class DeliveryCapacitySnapshotsController {
 private final OidcContextFactory identities;private final ProjectContextFactory contexts;private final TenantMembershipDirectoryPort memberships;private final ProjectDirectoryPort projects;private final ProjectInvitationPort invitations;private final ProjectAccessPort access;private final ProjectCapacitySnapshotPort snapshots;private final ProjectCapacitySnapshotAttemptsPort attempts;
 public record Entry(ProjectSummary project,String snapshotState,Instant capturedAt,String latestOutcome,String latestReason,Instant latestAttempt,boolean attemptsAvailable,boolean attemptsIncomplete){}
 public record Result(List<Entry> items,boolean incomplete){public Result{items=List.copyOf(items);}}
 public DeliveryCapacitySnapshotsController(OidcContextFactory identities,ProjectContextFactory contexts,TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations,ProjectAccessPort access,ProjectCapacitySnapshotPort snapshots,ProjectCapacitySnapshotAttemptsPort attempts){this.identities=identities;this.contexts=contexts;this.memberships=memberships;this.projects=projects;this.invitations=invitations;this.access=access;this.snapshots=snapshots;this.attempts=attempts;}
 private void authorize(TrustedRequestContext actor,ProjectRef project){access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.VIEW_PROJECT_TIME);}
 @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth,@RequestParam LocalDate date){if(date==null)throw new IllegalArgumentException("date required");var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations);var items=new ArrayList<Entry>();boolean incomplete=discovery.incomplete();
  for(var project:discovery.projects())try{var actor=contexts.forProject(auth,project);authorize(actor,project);var info=projects.get(actor,project);String state="UNAVAILABLE",outcome=null,reason=null;Instant captured=null,attempted=null;boolean attemptAvailable=false,attemptIncomplete=false;
   try{var snapshot=snapshots.get(actor,project,date);state=snapshot==null?"NOT_CAPTURED":"READY";if(snapshot!=null)captured=snapshot.capturedAt();}catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){throw denied;}catch(RuntimeException unavailable){incomplete=true;}
   try{var history=attempts.list(actor,project,date);attemptAvailable=true;attemptIncomplete=history.incomplete();if(attemptIncomplete)incomplete=true;if(!history.items().isEmpty()){var latest=history.items().getFirst();outcome=latest.outcome();reason=latest.reasonCode();attempted=latest.attemptedAt();}}catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){throw denied;}catch(RuntimeException unavailable){incomplete=true;}
   authorize(actor,project);items.add(new Entry(info,state,captured,outcome,reason,attempted,attemptAvailable,attemptIncomplete));
  }catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){}catch(RuntimeException unavailable){incomplete=true;}
  for(var iterator=items.iterator();iterator.hasNext();){var row=iterator.next();try{var project=row.project().project();authorize(contexts.forProject(auth,project),project);}catch(RuntimeException revoked){iterator.remove();incomplete=true;}}
  return ApiResponse.success(new Result(items,incomplete));
 }
}
