package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import java.io.*;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

/** Bounded project and work-item traversal. Each project is independently reauthorized. */
@RestController
@RequestMapping("/api/v1/my/work-items/batches")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
public final class PersonalPortfolioBatchController {
    private static final int MAX_WORK_PAGES=30, MAX_PROJECT_PAGES=5;
    private final PersonalPortfolioController portfolio;
    private final OidcContextFactory identities;
    private final ProjectContextFactory contexts;
    private final TenantMembershipDirectoryPort memberships;
    private final ProjectDirectoryPort projects;
    private final ProjectInvitationPort invitations;

    public PersonalPortfolioBatchController(PersonalPortfolioController portfolio,OidcContextFactory identities,ProjectContextFactory contexts,
            TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations) {
        this.portfolio=portfolio;this.identities=identities;this.contexts=contexts;this.memberships=memberships;this.projects=projects;this.invitations=invitations;
    }
    public record Batch(List<PersonalPortfolioController.Entry> items,String nextCursor,boolean incomplete,boolean deferredIncomplete,boolean acknowledgementIncomplete,boolean handoffIncomplete) {
        public Batch { items=List.copyOf(items); }
    }
    private record Cursor(String projects,int offset,UUID before,String tenant,String project) {}
    private static String encode(Cursor c) {
        try { var bytes=new ByteArrayOutputStream();var out=new DataOutputStream(bytes);out.writeByte(1);out.writeUTF(c.projects());out.writeInt(c.offset());out.writeUTF(c.before()==null?"":c.before().toString());out.writeUTF(c.tenant());out.writeUTF(c.project());return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray()); }
        catch(IOException impossible){throw new IllegalStateException(impossible);}
    }
    private static Cursor decode(String value) {
        try { if(value==null || value.length()>4096)throw new IllegalArgumentException();var in=new DataInputStream(new ByteArrayInputStream(Base64.getUrlDecoder().decode(value)));if(in.readByte()!=1)throw new IllegalArgumentException();var projects=in.readUTF();int offset=in.readInt();var work=in.readUTF();var tenant=in.readUTF();var project=in.readUTF();if(in.available()!=0 || projects.length()>2048 || offset<0 || offset>30 || tenant.length()>64 || project.length()>128 || tenant.isEmpty()!=project.isEmpty() || !work.isEmpty() && tenant.isEmpty())throw new IllegalArgumentException();return new Cursor(projects,offset,work.isEmpty()?null:UUID.fromString(work),tenant,project); }
        catch(IOException|RuntimeException invalid){throw new IllegalArgumentException("invalid portfolio cursor");}
    }
    @GetMapping public ApiResponse<Batch> list(JwtAuthenticationToken auth,@RequestParam(required=false) String cursor) { return ApiResponse.success(collect(auth,cursor)); }
    public record ProjectKey(String tenant,String project) {}
    public record ValidateRequest(List<ProjectKey> projects) {}
    public record Validation(List<ProjectKey> denied) { public Validation { denied=List.copyOf(denied); } }
    @PostMapping("/validate") public ApiResponse<Validation> validate(JwtAuthenticationToken auth,@RequestBody ValidateRequest request) {
        identities.authenticatedSubject(auth);
        if(request==null || request.projects()==null || request.projects().size()>100)throw new IllegalArgumentException("invalid project validation");
        var denied=new ArrayList<ProjectKey>();var seen=new HashSet<ProjectKey>();
        for(var key:request.projects()){
            if(key==null || key.tenant()==null || key.project()==null || key.tenant().isBlank() || key.project().isBlank() || key.tenant().length()>64 || key.project().length()>128 || !key.tenant().equals(key.tenant().strip()) || !key.project().equals(key.project().strip()) || !seen.add(key))throw new IllegalArgumentException("invalid project validation");
            var ref=new ProjectRef(new TenantId(key.tenant()),key.project());
            try{projects.get(contexts.forProject(auth,ref),ref);}catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException failure){denied.add(key);}
        }
        return ApiResponse.success(new Validation(denied));
    }

    Batch collect(JwtAuthenticationToken auth,String encoded) {
        var state=encoded==null?new Cursor("",0,null,"",""):decode(encoded);
        String projectCursor=state.projects().isEmpty()?null:state.projects();int offset=state.offset();UUID before=state.before();
        var page=PersonalProjectPages.page(auth,identities,memberships,projects,invitations,projectCursor);
        int anchorIndex=offset==page.projects().size() && before==null ? offset-1 : offset;
        if(offset>page.projects().size() || !state.tenant().isEmpty() && (anchorIndex<0 || anchorIndex>=page.projects().size() || !state.tenant().equals(page.projects().get(anchorIndex).tenantId().value()) || !state.project().equals(page.projects().get(anchorIndex).localId())))throw new IllegalArgumentException("project list changed; restart portfolio");
        boolean incomplete=page.incomplete(),deferredIncomplete=false,acknowledgementIncomplete=false,handoffIncomplete=false;
        int workPages=0,projectPages=1;var rows=new ArrayList<PersonalPortfolioController.Entry>();var visited=new HashSet<String>();if(projectCursor!=null)visited.add(projectCursor);
        var hints=portfolio.projectHints(auth,page.projects());if(hints==null)hints=Map.of();
        while(workPages<MAX_WORK_PAGES){
            if(offset>=page.projects().size()){
                if(page.nextCursor()==null){projectCursor=null;break;}
                if(!visited.add(page.nextCursor()))throw new IllegalStateException("repeated project cursor");
                projectCursor=page.nextCursor();offset=0;before=null;
                if(projectPages>=MAX_PROJECT_PAGES){page=null;break;}
                page=PersonalProjectPages.page(auth,identities,memberships,projects,invitations,projectCursor);projectPages++;incomplete|=page.incomplete();hints=portfolio.projectHints(auth,page.projects());if(hints==null)hints=Map.of();continue;
            }
            var ref=page.projects().get(offset);
            var tenantHints=hints.get(ref.tenantId());
            if(before==null && tenantHints!=null && !tenantHints.contains(ref)){
                // Recheck a contiguous run of skipped projects together. A failed check
                // marks the batch incomplete without disclosing project data.
                var skipped=new ArrayList<ProjectRef>();
                while(offset<page.projects().size()){
                    var candidate=page.projects().get(offset);var candidateHints=hints.get(candidate.tenantId());
                    if(!candidate.tenantId().equals(ref.tenantId()) || candidateHints==null || candidateHints.contains(candidate))break;
                    skipped.add(candidate);offset++;
                }
                try{projects.requireVisibleAll(contexts.forProject(auth,ref),skipped);}catch(RuntimeException failure){incomplete=true;}
                continue;
            }
            workPages++;
            try{
                var result=portfolio.collect(auth,ref,before,null,false);rows.addAll(result.items());incomplete|=result.incomplete();deferredIncomplete|=result.deferredIncomplete();acknowledgementIncomplete|=result.acknowledgementIncomplete();handoffIncomplete|=result.handoffIncomplete();
                if(result.nextCursor()!=null && !result.incomplete()){before=result.nextCursor();continue;}
            }catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied){incomplete=true;}
            offset++;before=null;
        }
        var denied=new HashSet<ProjectRef>();for(var ref:rows.stream().map(row->row.project().project()).distinct().toList())try{projects.get(contexts.forProject(auth,ref),ref);}catch(RuntimeException failure){denied.add(ref);}
        if(!denied.isEmpty()){rows.removeIf(row->denied.contains(row.project().project()));incomplete=true;}
        String next=null;
        if(page==null)next=encode(new Cursor(projectCursor,0,null,"",""));
        else if(offset<page.projects().size() || page.nextCursor()!=null){var ref=offset<page.projects().size()?page.projects().get(offset):offset>0?page.projects().get(offset-1):null;next=encode(new Cursor(projectCursor==null?"":projectCursor,offset,before,ref==null?"":ref.tenantId().value(),ref==null?"":ref.localId()));}
        return new Batch(rows,next,incomplete,deferredIncomplete,acknowledgementIncomplete,handoffIncomplete);
    }
}
