package com.yunect.devflow.app;
import com.yunect.devflow.baseline.api.ProjectBaselinePort;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.RequirementChangePort;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.time.api.TimeEntryFilter;
import com.yunect.devflow.time.api.TimeEntryService;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/delivery/baselines")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && '${devflow.modules.baseline.enabled:false}' == 'true'")
public final class DeliveryBaselineOverviewController {
 private final OidcContextFactory identities;private final ProjectContextFactory contexts;private final TenantMembershipDirectoryPort memberships;private final ProjectDirectoryPort projects;private final ProjectInvitationPort invitations;private final ProjectAccessPort access;private final ProjectBaselinePort baselines;private final ObjectProvider<RequirementChangePort> changes;private final ObjectProvider<TimeEntryService> times;
 public DeliveryBaselineOverviewController(OidcContextFactory identities,ProjectContextFactory contexts,TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations,ProjectAccessPort access,ProjectBaselinePort baselines,ObjectProvider<RequirementChangePort> changes,ObjectProvider<TimeEntryService> times){this.identities=identities;this.contexts=contexts;this.memberships=memberships;this.projects=projects;this.invitations=invitations;this.access=access;this.baselines=baselines;this.changes=changes;this.times=times;}
 public record Entry(ProjectSummary project,BigDecimal initialPersonDays,BigDecimal currentPersonDays,Boolean pendingChanges,BigDecimal registeredHours,String registeredHoursStatus){}
 public record Result(List<Entry> items,boolean incomplete){public Result{items=List.copyOf(items);}}
 @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth){
  var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations);var found=new ArrayList<Entry>();boolean incomplete=discovery.incomplete();
  for(var project:discovery.projects())try{
   var actor=contexts.forProject(auth,project);access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.VIEW_PROJECT_BASELINE);
   var info=projects.get(actor,project);var base=baselines.get(actor,project);BigDecimal current=base==null?null:baselines.ledger(actor,project,null,1).currentPersonDays();
   Boolean pending=null;var source=changes.getIfAvailable();if(source!=null){try{pending=!source.pendingBaseline(actor,project,null,1).items().isEmpty();}catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){throw denied;}catch(RuntimeException failure){incomplete=true;}}
   BigDecimal hours=null;String hoursStatus="DISABLED";var time=times.getIfAvailable();
   if(time!=null){try{
    access.requireAccess(actor,project,ProjectAction.VIEW_PROJECT_TIME);
    var summary=time.summary(actor,project,new TimeEntryFilter(null,null,null,null,null,null,true));
    access.requireAccess(actor,project,ProjectAction.VIEW_PROJECT_TIME);
    if(summary==null || summary.hours()==null || summary.hours().signum()<0)throw new IllegalStateException("invalid time summary");
    hours=summary.hours();hoursStatus="AVAILABLE";
   }catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){hours=null;hoursStatus="NO_ACCESS";}catch(RuntimeException failure){hours=null;hoursStatus="UNAVAILABLE";incomplete=true;}}
   access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.VIEW_PROJECT_BASELINE);
   found.add(new Entry(info,base==null?null:base.initialPersonDays(),current,pending,hours,hoursStatus));
  }catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){}catch(RuntimeException failure){incomplete=true;}
  return ApiResponse.success(new Result(found,incomplete));
 }
}
