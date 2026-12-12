package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import org.springframework.beans.factory.annotation.Autowired;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.design.api.*;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/my/design-reviews")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && '${devflow.modules.design-artifact.enabled:false}' == 'true'")
public final class PersonalDesignReviewsController {
    private static final Logger LOG=LoggerFactory.getLogger(PersonalDesignReviewsController.class);
    private final OidcContextFactory identities; private final ProjectContextFactory contexts; private final TenantMembershipDirectoryPort memberships;
    private final ProjectDirectoryPort projects; private final ProjectInvitationPort invitations; private final ProjectAccessPort access; private final DesignReviewQueryPort reviews;
    public PersonalDesignReviewsController(OidcContextFactory identities,ProjectContextFactory contexts,TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations,ProjectAccessPort access,DesignReviewQueryPort reviews) { this.identities=identities;this.contexts=contexts;this.memberships=memberships;this.projects=projects;this.invitations=invitations;this.access=access;this.reviews=reviews; }
    private DesignArtifactSearchPort numbers;
    @Autowired(required=false) void setNumbers(DesignArtifactSearchPort numbers){this.numbers=numbers;}
    public record Entry(ProjectSummary project,DesignReview review,Long publicNumber,DesignReviewDisposition disposition) {public Entry(ProjectSummary project,DesignReview review){this(project,review,null,null);} public Entry(ProjectSummary project,DesignReview review,Long number){this(project,review,number,null);}}
    public record Result(List<Entry> items,boolean incomplete) { public Result { items=List.copyOf(items); } }
    @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth) {return collect(auth,false);}
    @GetMapping("/requested-results") public ApiResponse<Result> requestedResults(JwtAuthenticationToken auth){return collect(auth,true);}
    private ApiResponse<Result> collect(JwtAuthenticationToken auth,boolean requested) {
        var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations);var result=new ArrayList<Entry>();boolean incomplete=discovery.incomplete();
        for(var project:discovery.projects()) {
            try { var context=contexts.forProject(auth,project);access.requireAccess(context,project,ProjectAction.VIEW);var summary=projects.get(context,project);var pending=new ArrayList<Entry>();UUID cursor=null;int pages=0;
                do {var page=requested?reviews.myRequestedReviewResults(contexts.forProject(auth,project),project,cursor,100):reviews.myReviews(contexts.forProject(auth,project),project,cursor,100);for(var row:page.items()){if(result.size()+pending.size()>=10000){incomplete=true;break;}pending.add(new Entry(summary,row));}
                    var next=page.nextCursor();if(next!=null && next.equals(cursor))throw new IllegalStateException("non-advancing cursor");cursor=next;pages++;if(cursor!=null && (pages>=100 || result.size()+pending.size()>=10000)){incomplete=true;break;}
                } while(cursor!=null);
                if(numbers!=null && !pending.isEmpty()){
                    try{var ids=pending.stream().map(row->row.review().artifactId()).distinct().toList();var values=new HashMap<UUID,Long>();for(int start=0;start<ids.size();start+=100)values.putAll(numbers.publicNumbers(context,project,ids.subList(start,Math.min(ids.size(),start+100))));for(int i=0;i<pending.size();i++){var row=pending.get(i);pending.set(i,new Entry(row.project(),row.review(),values.get(row.review().artifactId())));}if(ids.stream().anyMatch(id->!values.containsKey(id)))incomplete=true;}
                    catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied){throw denied;}
                    catch(RuntimeException unavailable){incomplete=true;LOG.warn("Personal design review numbers unavailable: {}",unavailable.getClass().getSimpleName());}
                } else if(numbers==null && !pending.isEmpty())incomplete=true;
                if(requested){try{var ids=pending.stream().map(row->row.review().id()).distinct().toList();var states=new HashMap<UUID,DesignReviewDisposition>();for(int start=0;start<ids.size();start+=100)states.putAll(reviews.myReviewDispositions(context,project,ids.subList(start,Math.min(start+100,ids.size()))));for(int i=0;i<pending.size();i++){var row=pending.get(i);pending.set(i,new Entry(row.project(),row.review(),row.publicNumber(),states.get(row.review().id())));}}catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied){throw denied;}catch(RuntimeException failure){incomplete=true;LOG.warn("Design review disposition unavailable: {}",failure.getClass().getSimpleName());}}
                projects.get(contexts.forProject(auth,project),project);access.requireAccess(contexts.forProject(auth,project),project,ProjectAction.VIEW);result.addAll(pending);if(result.size()>=10000){incomplete=true;break;}
            } catch(RuntimeException failure){LOG.warn("Personal design reviews project read failed: {}",failure.getClass().getSimpleName());incomplete=true;}
        }
        return ApiResponse.success(new Result(result,incomplete));
    }
}
