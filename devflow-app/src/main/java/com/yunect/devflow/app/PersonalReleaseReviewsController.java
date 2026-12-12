package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.release.api.ReleaseAssignmentPort;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/my/release-reviews")
@ConditionalOnExpression("'${devflow.modules.release.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class PersonalReleaseReviewsController {
 private final OidcContextFactory identities;private final ProjectContextFactory contexts;private final TenantMembershipDirectoryPort memberships;private final ProjectDirectoryPort projects;private final ProjectInvitationPort invitations;private final ReleaseAssignmentPort assignments;
 public PersonalReleaseReviewsController(OidcContextFactory identities,ProjectContextFactory contexts,TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations,ReleaseAssignmentPort assignments){this.identities=identities;this.contexts=contexts;this.memberships=memberships;this.projects=projects;this.invitations=invitations;this.assignments=assignments;}
 public record Entry(ProjectSummary project,ReleaseAssignmentPort.Assignment assignment,ReleaseAssignmentPort.Disposition disposition){public Entry(ProjectSummary project,ReleaseAssignmentPort.Assignment assignment){this(project,assignment,null);}}
 public record Result(List<Entry> items,boolean incomplete){public Result{items=List.copyOf(items);}}
 @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth){return collect(auth,false);}
 @GetMapping("/requested-results") public ApiResponse<Result> requestedResults(JwtAuthenticationToken auth){return collect(auth,true);}
 private ApiResponse<Result> collect(JwtAuthenticationToken auth,boolean requested){
  var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations);var rows=new ArrayList<Entry>();boolean incomplete=discovery.incomplete();
  for(var project:discovery.projects())try{
   var actor=contexts.forProject(auth,project);var info=projects.get(actor,project);var pending=new ArrayList<Entry>();Long cursor=null;var seen=new HashSet<Long>();
   do{var page=requested?assignments.myRequestedResults(actor,project,cursor,100):assignments.mine(actor,project,cursor,100);for(var entry:page.items()){if(rows.size()+pending.size()>=2000){incomplete=true;break;}pending.add(new Entry(info,entry));}cursor=page.next();if(cursor!=null&&(!requested||!seen.add(cursor))){incomplete=true;break;}}while(cursor!=null&&rows.size()+pending.size()<2000);
   if(requested&&!pending.isEmpty()){
    var withDisposition=new ArrayList<Entry>();
    for(int start=0;start<pending.size();start+=100){var batch=pending.subList(start,Math.min(start+100,pending.size()));var statuses=assignments.myDispositions(actor,project,batch.stream().map(entry->entry.assignment().id()).toList());if(statuses==null)throw new IllegalStateException("dispositions unavailable");for(var entry:batch)withDisposition.add(new Entry(info,entry.assignment(),statuses.get(entry.assignment().id())));}
    pending=withDisposition;
   }
   projects.get(contexts.forProject(auth,project),project);rows.addAll(pending);if(cursor!=null)incomplete=true;if(rows.size()>=2000){incomplete=true;break;}
  }catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){}catch(RuntimeException failure){incomplete=true;}
  return ApiResponse.success(new Result(rows,incomplete));
 }
}
