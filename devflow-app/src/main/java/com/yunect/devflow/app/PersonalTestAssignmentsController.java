package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.test.api.*;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/my/test-assignments")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && '${devflow.modules.test-management.enabled:false}' == 'true'")
public final class PersonalTestAssignmentsController {
    private static final Logger LOG = LoggerFactory.getLogger(PersonalTestAssignmentsController.class);
    private final OidcContextFactory identities; private final ProjectContextFactory contexts; private final TenantMembershipDirectoryPort memberships;
    private final ProjectDirectoryPort projects; private final ProjectInvitationPort invitations; private final ProjectAccessPort access; private final TestAssignmentQueryPort tests;
    public PersonalTestAssignmentsController(OidcContextFactory identities, ProjectContextFactory contexts, TenantMembershipDirectoryPort memberships, ProjectDirectoryPort projects, ProjectInvitationPort invitations, ProjectAccessPort access, TestAssignmentQueryPort tests) { this.identities=identities; this.contexts=contexts; this.memberships=memberships; this.projects=projects; this.invitations=invitations; this.access=access; this.tests=tests; }
    private TestCaseSearchPort caseNumbers;
    @org.springframework.beans.factory.annotation.Autowired(required=false) void setCaseNumbers(TestCaseSearchPort service){this.caseNumbers=service;}
    public record Entry(ProjectSummary project, TestAssignment assignment,Long caseNumber) { public Entry(ProjectSummary project,TestAssignment assignment){this(project,assignment,null);} }
    public record Result(List<Entry> items, boolean incomplete) { public Result { items=List.copyOf(items); } }
    @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth) {
        var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations); var result=new ArrayList<Entry>(); boolean incomplete=discovery.incomplete();
        for (var project:discovery.projects()) {
            try {
                var context=contexts.forProject(auth,project);
                try { access.requireAccess(context,project,ProjectAction.EXECUTE_TESTS); } catch (ProjectAccessDeniedException noExecutionPermission) { continue; }
                var summary=projects.get(context,project); var pending=new ArrayList<Entry>(); UUID cursor=null; int pages=0;
                do {
                    var page=tests.myAssignmentsPage(contexts.forProject(auth,project),project,cursor,100);
                    for (var row:page.items()) { if (result.size()+pending.size() >= 10000) { incomplete=true; break; } pending.add(new Entry(summary,row)); }
                    var next=page.nextCursor();
                    if (next != null && next.equals(cursor)) throw new IllegalStateException("non-advancing cursor");
                    cursor=next; pages++;
                    if (cursor != null && (pages >= 100 || result.size()+pending.size() >= 10000)) { incomplete=true; break; }
                } while (cursor != null);
                if(caseNumbers!=null){try{var ids=pending.stream().map(row->row.assignment().caseId()).distinct().toList();var numbers=new HashMap<UUID,Long>();for(int start=0;start<ids.size();start+=100)numbers.putAll(caseNumbers.publicNumbers(context,project,ids.subList(start,Math.min(start+100,ids.size()))));for(int i=0;i<pending.size();i++){var row=pending.get(i);pending.set(i,new Entry(row.project(),row.assignment(),numbers.get(row.assignment().caseId())));}}catch(ProjectAccessDeniedException | com.yunect.devflow.security.api.TenantAccessDeniedException | SecurityException denied){throw denied;}catch(RuntimeException failure){incomplete=true;LOG.warn("Test assignment numbers unavailable: {}",failure.getClass().getSimpleName());}}
                projects.get(contexts.forProject(auth,project),project); access.requireAccess(contexts.forProject(auth,project),project,ProjectAction.EXECUTE_TESTS);
                result.addAll(pending);
                if (result.size()>=10000) { incomplete=true; break; }
            } catch (RuntimeException failure) { LOG.warn("Personal test assignments project read failed: {}",failure.getClass().getSimpleName()); incomplete=true; }
        }
        return ApiResponse.success(new Result(result,incomplete));
    }
}
