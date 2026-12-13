package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.time.api.*;
import com.yunect.devflow.workitem.api.WorkItemQueryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.lang.Nullable;
import java.time.LocalDate;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/my/time-entries")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && '${devflow.modules.time.enabled:false}' == 'true'")
public final class PersonalTimeController {
    private static final Logger LOG = LoggerFactory.getLogger(PersonalTimeController.class);
    private static final int MAX_PAGES = 20, PAGE_SIZE = 100, MAX_ENTRIES = 10000;
    private final OidcContextFactory identities; private final ProjectContextFactory contexts;
    private final TenantMembershipDirectoryPort memberships; private final ProjectDirectoryPort projects;
    private final ProjectInvitationPort invitations; private final TimeEntryService entries; private final WorkItemQueryService workItems;
    public PersonalTimeController(OidcContextFactory identities, ProjectContextFactory contexts, TenantMembershipDirectoryPort memberships,
            ProjectDirectoryPort projects, ProjectInvitationPort invitations, TimeEntryService entries) { this(identities,contexts,memberships,projects,invitations,entries,null); }
    @Autowired public PersonalTimeController(OidcContextFactory identities, ProjectContextFactory contexts, TenantMembershipDirectoryPort memberships,
            ProjectDirectoryPort projects, ProjectInvitationPort invitations, TimeEntryService entries, @Nullable WorkItemQueryService workItems) {
        this.identities = identities; this.contexts = contexts; this.memberships = memberships; this.projects = projects; this.invitations = invitations; this.entries = entries; this.workItems=workItems;
    }
    private ProjectHierarchyPort hierarchy;
    @Autowired(required=false) void setHierarchy(ProjectHierarchyPort hierarchy) { this.hierarchy=hierarchy; }
    private TimeApprovalPort approvals;
    @Autowired(required=false) void setApprovals(TimeApprovalPort approvals) { this.approvals=approvals; }
    public record ProjectChoiceBatch(List<ProjectSummary> items,String nextCursor,boolean incomplete) { public ProjectChoiceBatch { items=List.copyOf(items); } }
    ProjectChoiceBatch projectChoicesBatch(JwtAuthenticationToken auth,String cursor) {
        var found=new ArrayList<ProjectSummary>();var seen=new HashSet<ProjectRef>();var visited=new HashSet<String>();if(cursor!=null)visited.add(cursor);boolean incomplete=false;String next=cursor;
        for(int scanned=0;scanned<5;scanned++){
            var batch=PersonalProjectPages.page(auth,identities,memberships,projects,invitations,next);incomplete|=batch.incomplete();
            for(var ref:batch.projects())if(seen.add(ref))try{found.add(projects.get(contexts.forProject(auth,ref),ref));}catch(RuntimeException failure){incomplete=true;}
            next=batch.nextCursor();if(next!=null&&!visited.add(next))throw new IllegalStateException("repeated project cursor");if(next==null||!found.isEmpty()||incomplete)break;
        }
        for(var iterator=found.iterator();iterator.hasNext();){var item=iterator.next();try{projects.get(contexts.forProject(auth,item.project()),item.project());}catch(RuntimeException failure){iterator.remove();incomplete=true;}}
        return new ProjectChoiceBatch(found,next,incomplete);
    }
    @GetMapping("/projects/batches") public ApiResponse<ProjectChoiceBatch> projectChoicesBatches(JwtAuthenticationToken auth,@RequestParam(required=false) String cursor){return ApiResponse.success(projectChoicesBatch(auth,cursor));}
    public record ProjectChoices(List<ProjectSummary> items, boolean incomplete) { public ProjectChoices { items=List.copyOf(items); } }
    @GetMapping("/projects") public ApiResponse<ProjectChoices> projectChoices(JwtAuthenticationToken auth) {
        var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations);var found=new ArrayList<ProjectSummary>();boolean incomplete=discovery.incomplete();
        for(var project:discovery.projects()) { try { found.add(projects.get(contexts.forProject(auth,project),project)); } catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied) { /* no longer visible */ } catch(RuntimeException failure) { incomplete=true;LOG.warn("Personal time project choices unavailable: {}",failure.getClass().getSimpleName()); } }
        return ApiResponse.success(new ProjectChoices(found,incomplete));
    }
    public record Row(ProjectSummary project, TimeEntryView entry, String workItemTitle, String workItemCode) { public Row(ProjectSummary project,TimeEntryView entry,String workItemTitle){this(project,entry,workItemTitle,null);} }
    public record Result(List<Row> items, boolean incomplete) { public Result { items = List.copyOf(items); } }
    public record TimeBatch(List<Row> items,String nextCursor,boolean incomplete) { public TimeBatch { items=List.copyOf(items); } }
    public record TimeProjectKey(String tenant,String project) {}
    public record ValidateTimeProjects(List<TimeProjectKey> projects) {}
    public record TimeProjectValidation(List<TimeProjectKey> denied) { public TimeProjectValidation { denied=List.copyOf(denied); } }
    @PostMapping("/batches/validate") public ApiResponse<TimeProjectValidation> validateBatchProjects(JwtAuthenticationToken auth,@RequestBody ValidateTimeProjects input) {
        if(input==null || input.projects()==null || input.projects().size()>100)throw new IllegalArgumentException("invalid projects");
        var unique=new LinkedHashSet<ProjectRef>();
        for(var key:input.projects()){
            if(key==null || key.tenant()==null || key.project()==null || key.tenant().isBlank() || key.tenant().length()>128 || !key.tenant().equals(key.tenant().strip()) || key.project().isBlank() || key.project().length()>128 || !key.project().equals(key.project().strip()))throw new IllegalArgumentException("invalid project");
            if(!unique.add(new ProjectRef(new com.yunect.devflow.security.api.TenantId(key.tenant()),key.project())))throw new IllegalArgumentException("duplicate project");
        }
        var denied=new ArrayList<TimeProjectKey>();for(var ref:unique)try{projects.get(contexts.forProject(auth,ref),ref);}catch(RuntimeException failure){denied.add(new TimeProjectKey(ref.tenantId().value(),ref.localId()));}
        return ApiResponse.success(new TimeProjectValidation(denied));
    }
    private static String batchFingerprint(com.yunect.devflow.security.api.SubjectRef actor,LocalDate from,LocalDate to,String status,String activity) {
        try {
            var bytes=new java.io.ByteArrayOutputStream();var out=new java.io.DataOutputStream(bytes);
            for(var value:List.of(actor.issuer(),actor.subject(),from==null?"":from.toString(),to==null?"":to.toString(),status,activity==null?"":activity))out.writeUTF(value);
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()));
        }catch(java.io.IOException | java.security.NoSuchAlgorithmException failure){throw new IllegalStateException(failure);}
    }
    @GetMapping("/batches") public ApiResponse<TimeBatch> batches(JwtAuthenticationToken auth,@RequestParam(required=false) LocalDate from,@RequestParam(required=false) LocalDate to,@RequestParam(defaultValue="all") String status,@RequestParam(required=false) String activity,@RequestParam(required=false) String cursor) {
        return ApiResponse.success(collectBatch(auth,from,to,status,activity,cursor));
    }
    TimeBatch collectBatch(JwtAuthenticationToken auth,LocalDate from,LocalDate to,String status,String activity,String cursor) {
        if(!Set.of("all","active","voided").contains(status))throw new IllegalArgumentException("invalid status");
        new TimeEntryFilter(from,to,null,null,null,activity,"active".equals(status),"voided".equals(status));
        var fingerprint=batchFingerprint(identities.authenticatedSubject(auth),from,to,status,activity);String projectCursor=null;
        if(cursor!=null){if(cursor.length()>4096 || !cursor.startsWith(fingerprint+".") || cursor.length()==65)throw new IllegalArgumentException("invalid time batch cursor");projectCursor=cursor.substring(65);}
        var page=PersonalProjectPages.page(auth,identities,memberships,projects,invitations,projectCursor);var hints=personalTimeHints(auth,page.projects());var rows=new ArrayList<Row>();boolean incomplete=page.incomplete();
        for(var ref:page.projects()){
            var tenantHints=hints.get(ref.tenantId());if(tenantHints!=null && !tenantHints.contains(ref))continue;
            var result=collect(auth,from,to,status,ref.tenantId().value(),ref.localId(),activity,true,false);
            incomplete|=result.incomplete();
            for(var row:result.items()){if(rows.size()>=MAX_ENTRIES){incomplete=true;break;}rows.add(row);}
        }
        var denied=new HashSet<ProjectRef>();for(var ref:rows.stream().map(row->row.project().project()).distinct().toList())try{projects.get(contexts.forProject(auth,ref),ref);}catch(RuntimeException failure){denied.add(ref);}
        if(!denied.isEmpty()){rows.removeIf(row->denied.contains(row.project().project()));incomplete=true;}
        return new TimeBatch(rows,page.nextCursor()==null?null:fingerprint+"."+page.nextCursor(),incomplete);
    }
    public ApiResponse<Result> list(JwtAuthenticationToken auth, LocalDate from, LocalDate to) { return list(auth,from,to,"all"); }
    public ApiResponse<Result> list(JwtAuthenticationToken auth, LocalDate from, LocalDate to, String status) { return list(auth,from,to,status,null,null); }
    public ApiResponse<Result> list(JwtAuthenticationToken auth, LocalDate from, LocalDate to, String status, String projectTenant, String projectId) { return list(auth,from,to,status,projectTenant,projectId,null); }
    public ApiResponse<Result> list(JwtAuthenticationToken auth, LocalDate from, LocalDate to, String status, String projectTenant, String projectId, String activity) { return list(auth,from,to,status,projectTenant,projectId,activity,false); }
    public ApiResponse<Result> list(JwtAuthenticationToken auth, LocalDate from, LocalDate to, String status, String projectTenant, String projectId, String activity, boolean descendants) {return list(auth,from,to,status,projectTenant,projectId,activity,descendants,null);}
    @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth, @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to, @RequestParam(defaultValue = "all") String status, @RequestParam(required = false) String projectTenant, @RequestParam(required = false) String projectId, @RequestParam(required = false) String activity, @RequestParam(defaultValue = "false") boolean descendants, @RequestParam(required = false) UUID workItemId) {
        return ApiResponse.success(collect(auth, from, to, status, projectTenant, projectId, activity, true, descendants,workItemId));
    }
    public ResponseEntity<String> export(JwtAuthenticationToken auth, LocalDate from, LocalDate to) { return export(auth,from,to,"all"); }
    public ResponseEntity<String> export(JwtAuthenticationToken auth, LocalDate from, LocalDate to, String status) { return export(auth,from,to,status,null,null); }
    public ResponseEntity<String> export(JwtAuthenticationToken auth, LocalDate from, LocalDate to, String status, String projectTenant, String projectId) { return export(auth,from,to,status,projectTenant,projectId,null); }
    public ResponseEntity<String> export(JwtAuthenticationToken auth, LocalDate from, LocalDate to, String status, String projectTenant, String projectId, String activity) { return export(auth,from,to,status,projectTenant,projectId,activity,false); }
    public ResponseEntity<String> export(JwtAuthenticationToken auth, LocalDate from, LocalDate to, String status, String projectTenant, String projectId, String activity, boolean descendants) {return export(auth,from,to,status,projectTenant,projectId,activity,descendants,null);}
    public ResponseEntity<String> export(JwtAuthenticationToken auth, LocalDate from, LocalDate to, String status, String projectTenant, String projectId, String activity, boolean descendants, UUID workItemId) {return exportFiltered(auth,from,to,status,projectTenant,projectId,activity,descendants,workItemId,null);}
    public ResponseEntity<String> exportFiltered(JwtAuthenticationToken auth,LocalDate from,LocalDate to,String status,String projectTenant,String projectId,String activity,boolean descendants,UUID workItemId,String approvalStatus) {
        return exportFilteredInternal(auth,from,to,status,projectTenant,projectId,activity,descendants,workItemId,approvalStatus,false);
    }
    @GetMapping("/export") public ResponseEntity<String> exportRequest(JwtAuthenticationToken auth, @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to, @RequestParam(defaultValue = "all") String status, @RequestParam(required = false) String projectTenant, @RequestParam(required = false) String projectId, @RequestParam(required = false) String activity, @RequestParam(defaultValue = "false") boolean descendants, @RequestParam(required = false) UUID workItemId, @RequestParam(required = false) String approvalStatus,@RequestParam(defaultValue="false") boolean batchProjects) {
        return exportFilteredInternal(auth,from,to,status,projectTenant,projectId,activity,descendants,workItemId,approvalStatus,batchProjects);
    }
    private Result collectAllBatches(JwtAuthenticationToken auth,LocalDate from,LocalDate to,String status,String activity) {
        var rows=new ArrayList<Row>();var seen=new HashSet<Map.Entry<ProjectRef,UUID>>();var cursors=new HashSet<String>();String cursor=null;boolean incomplete=false;
        for(int count=0;count<1000;count++){
            var page=collectBatch(auth,from,to,status,activity,cursor);if(page.incomplete()){incomplete=true;break;}
            for(var row:page.items()){if(!seen.add(Map.entry(row.project().project(),row.entry().id())) || rows.size()>=MAX_ENTRIES){incomplete=true;break;}rows.add(row);}
            if(incomplete)break;cursor=page.nextCursor();if(cursor==null)break;if(!cursors.add(cursor) || count==999){incomplete=true;break;}
        }
        var denied=new HashSet<ProjectRef>();for(var ref:rows.stream().map(row->row.project().project()).distinct().toList())try{projects.get(contexts.forProject(auth,ref),ref);}catch(RuntimeException failure){denied.add(ref);}
        if(!denied.isEmpty()){rows.removeIf(row->denied.contains(row.project().project()));incomplete=true;}
        rows.sort(Comparator.comparing((Row row)->row.entry().workDate()).reversed().thenComparing(row->row.entry().id()));return new Result(rows,incomplete);
    }
    private ResponseEntity<String> exportFilteredInternal(JwtAuthenticationToken auth,LocalDate from,LocalDate to,String status,String projectTenant,String projectId,String activity,boolean descendants,UUID workItemId,String approvalStatus,boolean batchProjects) {
        if(approvalStatus!=null && !Set.of("ALL","DRAFT","SUBMITTED","RETURNED","APPROVED").contains(approvalStatus))throw new IllegalArgumentException("invalid approval status");
        if(batchProjects && (projectTenant!=null || projectId!=null || descendants || workItemId!=null))throw new IllegalArgumentException("batch export requires all projects");
        var result = batchProjects ? collectAllBatches(auth,from,to,status,activity) : collect(auth, from, to, status, projectTenant, projectId, activity, true, descendants,workItemId);
        if (result.incomplete()) throw new IllegalArgumentException("incomplete export; narrow date range or retry");
        var selected=result.items();
        var approvalByEntry=new HashMap<Map.Entry<ProjectRef,UUID>,String>();
        if(approvalStatus!=null){
            if(approvals==null)throw new IllegalArgumentException("approval status unavailable");
            var groups=new LinkedHashMap<ProjectRef,List<Row>>();for(var row:selected)if(!row.entry().voided())groups.computeIfAbsent(row.project().project(),key->new ArrayList<>()).add(row);
            var matches=new ArrayList<Row>();for(var group:groups.entrySet()){
                var context=contexts.forProject(auth,group.getKey());var values=group.getValue();
                for(int i=0;i<values.size();i+=100){var batch=values.subList(i,Math.min(i+100,values.size()));var states=approvals.ownStates(context,group.getKey(),batch.stream().map(row->row.entry().id()).toList());
                    for(var row:batch){var state=states.get(row.entry().id());if(state==null || state.entryVersion()!=row.entry().version() || !Set.of("DRAFT","SUBMITTED","RETURNED","APPROVED").contains(state.status()))throw new IllegalArgumentException("approval status unavailable or changed; retry export");approvalByEntry.put(Map.entry(group.getKey(),row.entry().id()),state.status());if(approvalStatus.equals(state.status()))matches.add(row);}
                }
                projects.get(contexts.forProject(auth,group.getKey()),group.getKey());
            }
            var matchedIds=new HashSet<Map.Entry<ProjectRef,UUID>>();for(var row:matches)matchedIds.add(Map.entry(row.project().project(),row.entry().id()));
            if(!"ALL".equals(approvalStatus))selected=selected.stream().filter(row->matchedIds.contains(Map.entry(row.project().project(),row.entry().id()))).toList();
            for(var ref:selected.stream().map(row->row.project().project()).distinct().toList()) {
                var context=contexts.forProject(auth,ref);projects.get(context,ref);
                if(descendants && !hierarchy.within(context,new ProjectRef(new com.yunect.devflow.security.api.TenantId(projectTenant),projectId),ref))throw new ProjectHierarchyConflictException();
            }
        }
        var csv = new StringBuilder("\uFEFF组织标识,项目标识,项目,登记内部标识,工作项编号,工作项内部标识,工作日期,小时,工作类型,工作内容,状态,版本,工作项名称");
        if(approvalStatus!=null)csv.append(",审批状态");csv.append("\r\n");
        for (var row : selected) {
            var p = row.project(); var e = row.entry();
            csv.append(TimeEntryCsvExport.cell(p.project().tenantId().value())).append(',').append(TimeEntryCsvExport.cell(p.project().localId())).append(',')
                .append(TimeEntryCsvExport.cell(p.name())).append(',').append(TimeEntryCsvExport.cell(e.id().toString())).append(',')
                .append(TimeEntryCsvExport.cell(row.workItemCode()==null?"编号不可用":row.workItemCode())).append(',').append(TimeEntryCsvExport.cell(e.workItemId().value().toString())).append(',').append(TimeEntryCsvExport.cell(e.workDate().toString())).append(',')
                .append(TimeEntryCsvExport.cell(e.hours().toPlainString())).append(',').append(TimeEntryCsvExport.cell(e.activity())).append(',')
                .append(TimeEntryCsvExport.cell(e.description())).append(',').append(TimeEntryCsvExport.cell(e.voided() ? "已作废" : "有效")).append(',').append(e.version()).append(',').append(TimeEntryCsvExport.cell(row.workItemTitle()));
            if(approvalStatus!=null)csv.append(',').append(TimeEntryCsvExport.cell(e.voided()?"不适用":Map.of("DRAFT","未提交","SUBMITTED","待审批","RETURNED","已退回","APPROVED","已通过").get(approvalByEntry.get(Map.entry(p.project(),e.id())))));csv.append("\r\n");
        }
        return TimeEntryController.csv(csv.toString());
    }
    Result collect(JwtAuthenticationToken auth, LocalDate from, LocalDate to, String status, String projectTenant, String projectId, String activity, boolean includeTitles, boolean descendants) {return collect(auth,from,to,status,projectTenant,projectId,activity,includeTitles,descendants,null);}
    private Map<com.yunect.devflow.security.api.TenantId,Set<ProjectRef>> personalTimeHints(JwtAuthenticationToken auth, Collection<ProjectRef> candidates) {
        var groups=new LinkedHashMap<com.yunect.devflow.security.api.TenantId,List<ProjectRef>>();
        for(var project:candidates)groups.computeIfAbsent(project.tenantId(),ignored->new ArrayList<>()).add(project);
        var hints=new HashMap<com.yunect.devflow.security.api.TenantId,Set<ProjectRef>>();
        for(var group:groups.entrySet()){
            var refs=group.getValue();if(refs.size()<2)continue;
            try {
                var found=new HashSet<ProjectRef>();
                for(int start=0;start<refs.size();start+=200){
                    var batch=refs.subList(start,Math.min(start+200,refs.size()));var context=contexts.forProject(auth,batch.getFirst());
                    var hint=entries.personalProjectHints(context,batch);
                    if(hint==null || !new HashSet<>(batch).containsAll(hint.projects()))throw new IllegalStateException("invalid personal time hints");
                    found.addAll(hint.projects());
                    var empty=batch.stream().filter(ref->!hint.projects().contains(ref)).toList();
                    if(!empty.isEmpty())projects.requireVisibleAll(context,empty);
                }
                hints.put(group.getKey(),Set.copyOf(found));
            } catch(RuntimeException unavailable) { LOG.debug("Personal time hints unavailable; using per-project queries"); }
        }
        return hints;
    }
    Result collect(JwtAuthenticationToken auth, LocalDate from, LocalDate to, String status, String projectTenant, String projectId, String activity, boolean includeTitles, boolean descendants,UUID workItemId) {
        if(workItemId!=null && (projectTenant==null || projectId==null || descendants))throw new IllegalArgumentException("work item requires exact project scope");
        if ((projectTenant == null) != (projectId == null)) throw new IllegalArgumentException("complete project scope required");
        for (String value : new String[]{projectTenant, projectId}) if (value != null && (value.isBlank() || value.length() > 128 || !value.equals(value.strip()))) throw new IllegalArgumentException("invalid project scope");
        if (!Set.of("all", "active", "voided").contains(status)) throw new IllegalArgumentException("invalid status");
        var filter = new TimeEntryFilter(from, to, workItemId, null, null, activity, "active".equals(status), "voided".equals(status));
        if (descendants && (projectTenant==null || hierarchy==null)) throw new IllegalArgumentException("hierarchy scope unavailable");
        var root=projectTenant==null?null:new ProjectRef(new com.yunect.devflow.security.api.TenantId(projectTenant),projectId);
        if(descendants && !hierarchy.within(contexts.forProject(auth,root),root,root))throw new ProjectHierarchyConflictException();
        var discovery = root != null && !descendants ? new PersonalProjectDiscovery.Result(List.of(root), false) : PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations,descendants ? root.tenantId() : null,1000);
        var candidates=new LinkedHashSet<>(discovery.projects());if(descendants)candidates.add(root);
        boolean incomplete = discovery.incomplete() || (projectTenant != null && !candidates.contains(root)); var result = new ArrayList<Row>();
        var hints=root==null ? personalTimeHints(auth,candidates) : Map.<com.yunect.devflow.security.api.TenantId,Set<ProjectRef>>of();
        for (var project : candidates) {
            if (root != null && (!root.tenantId().equals(project.tenantId()) || !descendants && !root.equals(project))) continue;
            if(hints.containsKey(project.tenantId()) && !hints.get(project.tenantId()).contains(project))continue;
            var projectRows = new ArrayList<TimeEntryView>();
            try {
                var context = contexts.forProject(auth, project); if(descendants && !hierarchy.within(context,root,project))continue; var summary = projects.get(context, project); String cursor = null;
                var seenIds = new HashSet<UUID>(); var seenCursors = new HashSet<String>();
                for (int pageNo = 0; pageNo < MAX_PAGES; pageNo++) {
                    var page = entries.myPage(context, project, filter, cursor, PAGE_SIZE);
                    for (var entry : page.items()) {
                        if(workItemId!=null && !workItemId.equals(entry.entry().workItemId().value()))throw new IllegalStateException("work item filter mismatch");
                        if (!seenIds.add(entry.entry().id())) throw new IllegalStateException("duplicate time entry in project pages");
                        projectRows.add(entry.entry());
                    }
                    if (page.nextCursor() == null) break;
                    if (page.items().isEmpty() || !seenCursors.add(page.nextCursor())) throw new IllegalStateException("invalid time page cursor");
                    if (pageNo == MAX_PAGES - 1) { incomplete = true; break; }
                    cursor = page.nextCursor();
                }
                var titles = new HashMap<UUID,String>();
                if (includeTitles && workItems != null) {
                    var ids=projectRows.stream().map(entry->entry.workItemId().value()).distinct().toList();
                    try { for(int start=0;start<ids.size();start+=100) titles.putAll(workItems.titles(context,project,ids.subList(start,Math.min(ids.size(),start+100)))); }
                    catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied) { throw denied; }
                    catch(RuntimeException unavailable) { titles.clear();LOG.warn("Personal time work item titles unavailable: {}",unavailable.getClass().getSimpleName()); }
                }
                var codes = new HashMap<UUID,String>();
                if (includeTitles && workItems != null) {
                    var ids=projectRows.stream().map(entry->entry.workItemId().value()).distinct().toList();
                    try {
                        for(int start=0;start<ids.size();start+=100) {
                            var batch=ids.subList(start,Math.min(ids.size(),start+100));
                            var numbers=workItems.publicNumbers(context,project,batch);var items=workItems.batchWithPlans(context,project,batch);
                            for(var id:batch){var number=numbers.get(id);var item=items.get(id);if(number!=null && number>0 && item!=null && item.item().type()!=null)codes.put(id,PublicObjectCode.format(item.item().type()==com.yunect.devflow.workitem.api.WorkItemType.DEFECT?"BUG":"TASK",numbers,id));}
                        }
                    } catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied) { throw denied; }
                    catch(RuntimeException unavailable) { codes.clear();LOG.warn("Personal time work item numbers unavailable: {}",unavailable.getClass().getSimpleName()); }
                }
                projects.get(contexts.forProject(auth, project), project);
                if(descendants && !hierarchy.within(contexts.forProject(auth,project),root,project)){incomplete=true;continue;}
                for (var entry : projectRows) { if (!"all".equals(status) && entry.voided() != "voided".equals(status)) continue; if (result.size() >= MAX_ENTRIES) { incomplete = true; break; } result.add(new Row(summary, entry,titles.get(entry.workItemId().value()),codes.get(entry.workItemId().value()))); }
                if (result.size() >= MAX_ENTRIES) { incomplete = true; break; }
            } catch (RuntimeException failure) { LOG.warn("Personal time project read failed: {}", failure.getClass().getSimpleName()); incomplete = true; }
        }
        // A project read early in a long aggregation may have been revoked while later
        // projects were being processed. Recheck before returning or exporting its rows.
        var unavailable=new HashSet<ProjectRef>();
        for(var ref:result.stream().map(row->row.project().project()).distinct().toList()) {
            try { projects.get(contexts.forProject(auth,ref),ref); }
            catch(RuntimeException failure) { unavailable.add(ref); }
        }
        if(!unavailable.isEmpty()){result.removeIf(row->unavailable.contains(row.project().project()));incomplete=true;}
        if(descendants){try{if(!hierarchy.within(contexts.forProject(auth,root),root,root))throw new ProjectHierarchyConflictException();}catch(RuntimeException failure){result.clear();incomplete=true;}var invalid=new HashSet<ProjectRef>();for(var ref:result.stream().map(row->row.project().project()).distinct().toList()){try{if(!hierarchy.within(contexts.forProject(auth,ref),root,ref))invalid.add(ref);}catch(RuntimeException failure){invalid.add(ref);}}if(!invalid.isEmpty()){result.removeIf(row->invalid.contains(row.project().project()));incomplete=true;}}
        result.sort(Comparator.comparing((Row row) -> row.entry().workDate()).reversed().thenComparing(row -> row.entry().id()));
        return new Result(result, incomplete);
    }
}
