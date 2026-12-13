package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.workitem.api.*;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/work-items")
@ConditionalOnProperty(prefix = "devflow.work-item.api", name = "enabled", havingValue = "true")
public final class WorkItemController {
    private final ProjectContextFactory contexts;
    private final IdempotentWorkItemCommandService commands;
    private final WorkItemQueryService queries;
    private final WorkItemStatusService statuses;
    private final WorkItemAssignmentService assignments;
    private final WorkItemDetailsService details;
    private final WorkItemPlanService plans;
    private final WorkItemCommentService comments;
    private final java.util.Optional<WorkItemCustomFieldsPort> customFields;
    public WorkItemController(ProjectContextFactory contexts, IdempotentWorkItemCommandService commands, WorkItemQueryService queries, WorkItemStatusService statuses, WorkItemAssignmentService assignments, WorkItemDetailsService details, WorkItemPlanService plans, WorkItemCommentService comments) {
        this(contexts,commands,queries,statuses,assignments,details,plans,comments,java.util.Optional.empty());
    }
    @org.springframework.beans.factory.annotation.Autowired
    public WorkItemController(ProjectContextFactory contexts, IdempotentWorkItemCommandService commands, WorkItemQueryService queries, WorkItemStatusService statuses, WorkItemAssignmentService assignments, WorkItemDetailsService details, WorkItemPlanService plans, WorkItemCommentService comments, java.util.Optional<WorkItemCustomFieldsPort> customFields) {
        this.contexts = contexts; this.commands = commands; this.queries = queries; this.statuses = statuses; this.assignments = assignments; this.details = details; this.plans = plans; this.comments = comments;this.customFields=customFields;
    }
    public record CreateInput(UUID id, String title, WorkItemType type) {}
    public record CreateWithDetailsInput(UUID id, String title, String description, String reproduction, String expected, String actual, WorkItemDetailsService.Severity severity) {}
    public record TransitionInput(long expectedVersion, WorkItemStatus status, String reason, UUID requestId) {}
    public record StatusRepairInput(long expectedVersion, String expectedRawStatus, WorkItemStatus status, String reason, UUID requestId) {}
    public record AssignmentInput(long expectedVersion, String issuer, String subject) {}
    public record DetailInput(long expectedVersion, String description, String reproduction, String expected, String actual) {}
    public record SeverityInput(Long expectedRevision, UUID requestId, WorkItemDetailsService.Severity severity) {}
    public record PlanInput(long expectedVersion, String title, WorkItemPriority priority, java.time.LocalDate startDate, java.time.LocalDate dueDate) {}
    public record EstimateInput(long expectedVersion, java.math.BigDecimal hours, Boolean clear) {}
    public record VerificationInput(long expectedVersion, DefectVerificationResult result, String notes) {}
    public record SubmitVerificationInput(long expectedVersion, String reviewerIssuer, String reviewerSubject) {}
    public record CommentInput(UUID id, String body) {}
    public record ItemSummary(String title, String code) {}
    @GetMapping("/summaries") public ApiResponse<java.util.Map<UUID,ItemSummary>> summaries(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam List<UUID> ids) {
        if(ids==null || ids.size()>100 || ids.stream().anyMatch(java.util.Objects::isNull))throw new IllegalArgumentException("invalid ids");
        var project=new ProjectRef(new TenantId(tenantId),projectId);var context=contexts.forProject(auth,project);
        var rows=queries.batchWithPlans(context,project,ids);var numbers=queries.publicNumbers(context,project,ids);var result=new java.util.HashMap<UUID,ItemSummary>();
        for(var id:ids){var row=rows.get(id);var number=numbers.get(id);if(row==null || row.item()==null || number==null || number<1)continue;var item=row.item();var prefix=item.type()==WorkItemType.DEFECT?"BUG":"TASK";result.put(id,new ItemSummary(item.title(),prefix+"-"+String.format(java.util.Locale.ROOT,"%05d",number)));}
        return ApiResponse.success(java.util.Map.copyOf(result));
    }
    @GetMapping("/public-numbers") public ApiResponse<java.util.Map<UUID,Long>> publicNumbers(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam List<UUID> ids) {var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(queries.publicNumbers(contexts.forProject(auth,project),project,ids));}
    @GetMapping("/{id}/public-number") public ApiResponse<Long> publicNumber(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id) {
        var project=new ProjectRef(new TenantId(tenantId),projectId);
        return ApiResponse.success(queries.publicNumber(contexts.forProject(auth,project),project,new WorkItemId(id)));
    }
    @GetMapping("/titles") public ApiResponse<java.util.Map<UUID,String>> titles(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @RequestParam List<UUID> ids) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(queries.titles(contexts.forProject(auth, project), project, ids));
    }
    @PostMapping("/{id}/status-repairs") public ApiResponse<UnknownStatusRepair> repairUnknownStatus(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody StatusRepairInput input) {
        if(input==null || input.status()==null || input.requestId()==null || input.expectedRawStatus()==null)throw new IllegalArgumentException("repair parameters required");
        var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(statuses.repairUnknownStatus(contexts.forProject(auth,project),project,new WorkItemId(id),input.expectedVersion(),input.expectedRawStatus(),input.status(),input.reason(),input.requestId()));
    }
    @GetMapping("/{id}/status-repairs") public ApiResponse<UnknownStatusRepairPage> unknownStatusRepairs(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestParam(required=false) Long before,@RequestParam(defaultValue="50") int limit) {
        var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(statuses.unknownStatusRepairHistory(contexts.forProject(auth,project),project,new WorkItemId(id),before,limit));
    }
    @PostMapping("/{id}/submit-verification") public ApiResponse<WorkItemView> submitDefectForVerification(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestBody SubmitVerificationInput input) {
        if (input.reviewerIssuer() == null || input.reviewerSubject() == null) throw new IllegalArgumentException("reviewer required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(statuses.submitDefectForVerification(contexts.forProject(auth, project), project, new WorkItemId(id), input.expectedVersion(), new SubjectRef(input.reviewerIssuer(), input.reviewerSubject(), true)));
    }
    @PostMapping("/{id}/verification") public ApiResponse<WorkItemView> verifyDefect(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestBody VerificationInput input) {
        if (input.result() == null) throw new IllegalArgumentException("verification result required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(statuses.verifyDefect(contexts.forProject(auth, project), project, new WorkItemId(id), input.expectedVersion(), input.result(), input.notes()));
    }
    @GetMapping("/{id}/verification") public ApiResponse<List<DefectVerification>> defectVerifications(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(statuses.defectVerifications(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @PostMapping("/{id}/comments") public ApiResponse<WorkItemComment> addComment(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestBody CommentInput input) {
        if (input.id() == null) throw new IllegalArgumentException("comment id required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(comments.addComment(contexts.forProject(auth, project), project, new WorkItemId(id), input.id(), input.body()));
    }
    @GetMapping("/{id}/comments") public ApiResponse<List<WorkItemComment>> comments(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(comments.comments(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @GetMapping("/{id}/comments/page") public ApiResponse<WorkItemCommentPage> commentPage(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestParam(required = false) UUID before, @RequestParam(defaultValue = "50") int limit) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(comments.commentPage(contexts.forProject(auth, project), project, new WorkItemId(id), before, limit));
    }
    @PostMapping public ApiResponse<WorkItemView> create(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @RequestBody CreateInput input) {
        if (input.id() == null || input.title() == null) throw new IllegalArgumentException("id and title required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        var context = contexts.forProject(auth, project);
        return ApiResponse.success(commands.create(context, new WorkItemId(input.id()), new CreateWorkItemCommand(project, input.title(), input.type() == null ? WorkItemType.TASK : input.type())));
    }
    @PostMapping("/with-details") public ApiResponse<WorkItemView> createWithDetails(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @RequestBody CreateWithDetailsInput input) {
        if (input == null || input.id() == null || input.title() == null) throw new IllegalArgumentException("id and title required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(commands.createWithDetails(contexts.forProject(auth, project), new WorkItemId(input.id()),
                new CreateWorkItemCommand(project, input.title(), WorkItemType.DEFECT),
                new WorkItemDetails(input.description(), input.reproduction(), input.expected(), input.actual()), input.severity()));
    }
    @GetMapping public ApiResponse<List<WorkItemView>> list(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(queries.list(contexts.forProject(auth, project), project));
    }
    @GetMapping("/summary/status") public ApiResponse<List<WorkItemStatusCount>> statusSummary(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(queries.statusSummary(contexts.forProject(auth, project), project));
    }
    @GetMapping("/summary/status-v2") public ApiResponse<List<WorkItemStatusSummaryEntry>> statusSummaryV2(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(queries.statusSummaryV2(contexts.forProject(auth, project), project));
    }
    @GetMapping("/summary/defect-severity") public ApiResponse<List<DefectSeveritySummary>> defectSeveritySummary(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId) {
        var project=new ProjectRef(new TenantId(tenantId),projectId);
        return ApiResponse.success(queries.defectSeveritySummary(contexts.forProject(auth,project),project));
    }
    @GetMapping("/summary/status-v2/unknown") public ApiResponse<UnknownStatusPage> unknownStatusItems(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @RequestParam WorkItemType type, @RequestParam(required=false) UUID after, @RequestParam(defaultValue="50") int limit) {
        var project=new ProjectRef(new TenantId(tenantId),projectId);
        return ApiResponse.success(queries.unknownStatusItems(contexts.forProject(auth,project),project,type,after,limit));
    }
    @GetMapping("/summary/planned-date") public ApiResponse<WorkItemPlannedDateSummary> plannedDateSummary(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @RequestParam java.time.LocalDate asOf) {
        var project=new ProjectRef(new TenantId(tenantId),projectId);
        return ApiResponse.success(queries.plannedDateSummary(contexts.forProject(auth,project),project,asOf));
    }
    @GetMapping("/summary/planned-date/items") public ApiResponse<WorkItemPage> plannedDateItems(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @RequestParam java.time.LocalDate asOf, @RequestParam WorkItemType type, @RequestParam String category, @RequestParam(required=false) UUID after, @RequestParam(defaultValue="50") int limit) {
        var project=new ProjectRef(new TenantId(tenantId),projectId);
        return ApiResponse.success(queries.plannedDateItems(contexts.forProject(auth,project),project,asOf,type,category,after,limit));
    }
    @GetMapping("/summary/planned-date/items/planned") public ApiResponse<PlannedWorkItemPage> plannedDateItemsWithPlans(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @RequestParam java.time.LocalDate asOf, @RequestParam WorkItemType type, @RequestParam String category, @RequestParam(required=false) UUID after, @RequestParam(defaultValue="50") int limit) {
        var project=new ProjectRef(new TenantId(tenantId),projectId);
        return ApiResponse.success(queries.plannedDateItemsWithPlans(contexts.forProject(auth,project),project,asOf,type,category,after,limit));
    }
    @GetMapping("/activity/status") public ApiResponse<List<WorkItemStatusActivity>> statusActivity(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @RequestParam(defaultValue = "20") int limit) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(statuses.recentStatusChanges(contexts.forProject(auth, project), project, limit));
    }
    @GetMapping("/mine") public ApiResponse<WorkItemPage> mine(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId,
            @RequestParam(required = false) UUID before, @RequestParam(defaultValue = "50") int limit) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        var context = contexts.forProject(auth, project);
        var actor = context.subject();
        if (!actor.issuer().equals(actor.issuer().strip()) || !actor.subject().equals(actor.subject().strip())) throw new SecurityException("identity cannot be normalized for filtering");
        return ApiResponse.success(queries.searchWorkItems(context, project, new WorkItemFilter(null, null, actor.issuer(), actor.subject(), null), before, limit));
    }
    @GetMapping("/mine/unfinished") public ApiResponse<WorkItemPage> unfinishedMine(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId,
            @RequestParam(required = false) UUID before, @RequestParam(defaultValue = "50") int limit) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(queries.unfinishedPersonalWork(contexts.forProject(auth, project), project, before, limit));
    }
    @GetMapping("/mine/unfinished/planned") public ApiResponse<PersonalWorkPage> unfinishedMineWithPlans(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId,
            @RequestParam(required = false) UUID before, @RequestParam(defaultValue = "50") int limit) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(queries.unfinishedPersonalWorkWithPlans(contexts.forProject(auth, project), project, before, limit));
    }
    @GetMapping("/mine/planned") public ApiResponse<PersonalWorkPage> mineWithPlans(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId,
            @RequestParam(required = false) UUID before, @RequestParam(defaultValue = "50") int limit) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(queries.personalWorkPage(contexts.forProject(auth, project), project, before, limit));
    }
    @GetMapping("/page") public ApiResponse<WorkItemPage> page(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId,
            @RequestParam(required = false) WorkItemType type, @RequestParam(required = false) WorkItemStatus status,
            @RequestParam(required = false) String assigneeIssuer, @RequestParam(required = false) String assigneeSubject, @RequestParam(required = false) String keyword,
            @RequestParam(required = false) UUID before, @RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) UUID iterationId, @RequestParam(defaultValue = "false") boolean unfinished, @RequestParam(defaultValue = "false") boolean unassigned, @RequestParam(required=false) UUID customFieldId, @RequestParam(required=false) String customFieldValue, @RequestParam(defaultValue="false") boolean customFieldEmpty) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(queries.searchWorkItems(contexts.forProject(auth, project), project, new WorkItemFilter(type, status, assigneeIssuer, assigneeSubject, keyword, iterationId, null, null, null, unfinished, unassigned, customFieldId, customFieldValue, null, customFieldEmpty), before, limit));
    }
    @GetMapping("/planned-page") public ApiResponse<PlannedWorkItemPage> plannedPage(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) WorkItemType type,@RequestParam(required=false) WorkItemStatus status,@RequestParam(required=false) String assigneeIssuer,@RequestParam(required=false) String assigneeSubject,@RequestParam(required=false) String keyword,@RequestParam(required=false) UUID before,@RequestParam(defaultValue="50") int limit,@RequestParam(required=false) UUID iterationId,@RequestParam(required=false) WorkItemPriority priority,@RequestParam(required=false) java.time.LocalDate dueFrom,@RequestParam(required=false) java.time.LocalDate dueTo,@RequestParam(defaultValue="false") boolean unfinished,@RequestParam(defaultValue="false") boolean unassigned,@RequestParam(required=false) UUID customFieldId,@RequestParam(required=false) String customFieldValue,@RequestParam(required=false) String severity,@RequestParam(defaultValue="false") boolean customFieldEmpty) {
        var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(queries.searchWorkItemsWithPlans(contexts.forProject(auth,project),project,new WorkItemFilter(type,status,assigneeIssuer,assigneeSubject,keyword,iterationId,priority,dueFrom,dueTo,unfinished,unassigned,customFieldId,customFieldValue,severity,customFieldEmpty),before,limit));
    }
    @GetMapping("/export.csv") public ResponseEntity<byte[]> export(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) WorkItemType type,@RequestParam(required=false) WorkItemStatus status,@RequestParam(required=false) String assigneeIssuer,@RequestParam(required=false) String assigneeSubject,@RequestParam(required=false) String keyword,@RequestParam(required=false) UUID iterationId,@RequestParam(required=false) WorkItemPriority priority,@RequestParam(required=false) java.time.LocalDate dueFrom,@RequestParam(required=false) java.time.LocalDate dueTo,@RequestParam(defaultValue="false") boolean unfinished,@RequestParam(defaultValue="false") boolean unassigned,@RequestParam(required=false) UUID customFieldId,@RequestParam(required=false) String customFieldValue,@RequestParam(required=false) String severity,@RequestParam(defaultValue="false") boolean customFieldEmpty,@RequestParam(required=false) List<UUID> exportField){
        var project=new ProjectRef(new TenantId(tenantId),projectId);var context=contexts.forProject(auth,project);var filter=new WorkItemFilter(type,status,assigneeIssuer,assigneeSubject,keyword,iterationId,priority,dueFrom,dueTo,unfinished,unassigned,customFieldId,customFieldValue,severity,customFieldEmpty);
        var selected=exportField==null?List.<UUID>of():List.copyOf(exportField);if(selected.size()>50 || new java.util.HashSet<>(selected).size()!=selected.size())throw new IllegalArgumentException("invalid custom fields");
        WorkItemCustomFieldsPort provider=selected.isEmpty()?null:customFields.orElseThrow(()->new IllegalArgumentException("custom fields unavailable"));
        var definitions=new java.util.LinkedHashMap<UUID,WorkItemCustomFieldsPort.Field>();if(provider!=null){var available=new java.util.HashMap<UUID,WorkItemCustomFieldsPort.Field>();provider.fields(context,project).forEach(field->available.put(field.id(),field));for(var id:selected){var field=available.get(id);if(field==null)throw new IllegalArgumentException("unknown custom field");definitions.put(id,field);}}
        var csv=new StringBuilder("\uFEFF编号,内部标识,标题,类型,状态,负责人身份来源,负责人,优先级,计划开始,计划完成,严重程度,版本");for(var field:definitions.values())csv.append(',').append(TimeEntryCsvExport.cell("自定义："+field.name()));csv.append("\r\n");var seen=new java.util.HashSet<UUID>();var cursors=new java.util.HashSet<UUID>();UUID before=null;int count=0;
        do{
            var page=queries.searchWorkItemsWithPlans(context,project,filter,before,100);var ids=page.items().stream().map(row->row.item().id().value()).toList();var numbers=ids.isEmpty()?java.util.Map.<UUID,Long>of():queries.publicNumbers(context,project,ids);var custom=provider==null||ids.isEmpty()?java.util.Map.<UUID,java.util.Map<UUID,String>>of():provider.valuesForItems(context,project,ids,selected);
            for(var row:page.items()){
                var item=row.item();if(++count>10000||!seen.add(item.id().value()))throw new IllegalArgumentException("export incomplete; narrow filters");
                csv.append(TimeEntryCsvExport.cell(PublicObjectCode.format(item.type()==WorkItemType.DEFECT?"BUG":"TASK",numbers,item.id().value()))).append(',').append(TimeEntryCsvExport.cell(item.id().value().toString())).append(',').append(TimeEntryCsvExport.cell(item.title())).append(',').append(TimeEntryCsvExport.cell(item.type()==WorkItemType.DEFECT?"缺陷":"任务")).append(',').append(TimeEntryCsvExport.cell(switch(item.status()){case TODO->"待处理";case IN_PROGRESS->"进行中";case BLOCKED->"已阻塞";case READY_FOR_TEST->"待复测";case DONE->"已完成";})).append(',').append(TimeEntryCsvExport.cell(item.assigneeIssuer())).append(',').append(TimeEntryCsvExport.cell(item.assigneeSubject())).append(',').append(TimeEntryCsvExport.cell(switch(row.priority()){case LOW->"低";case NORMAL->"普通";case HIGH->"高";case URGENT->"紧急";})).append(',').append(TimeEntryCsvExport.cell(row.startDate()==null?null:row.startDate().toString())).append(',').append(TimeEntryCsvExport.cell(row.dueDate()==null?null:row.dueDate().toString())).append(',').append(TimeEntryCsvExport.cell(item.type()!=WorkItemType.DEFECT?null:row.severity()==null?"未设置":switch(row.severity()){case CRITICAL->"致命";case MAJOR->"严重";case NORMAL->"一般";case MINOR->"轻微";})).append(',').append(item.version());
                var values=custom.getOrDefault(item.id().value(),java.util.Map.of());for(var field:definitions.values()){var value=values.get(field.id());if(field.type()==WorkItemCustomFieldsPort.Kind.BOOLEAN && value!=null)value=value.equals("true")?"是":value.equals("false")?"否":value;csv.append(',').append(TimeEntryCsvExport.cell(value));}csv.append("\r\n");if(csv.length()>8_000_000)throw new IllegalArgumentException("export too large; narrow filters");
            }
            var next=page.nextCursor();if(next!=null&&(page.items().isEmpty()||count>=10000||!cursors.add(next)))throw new IllegalArgumentException("export too large or invalid cursor; narrow filters");before=next;
        }while(before!=null);
        if(provider!=null){var latest=new java.util.HashMap<UUID,WorkItemCustomFieldsPort.Field>();provider.fields(context,project).forEach(field->latest.put(field.id(),field));for(var field:definitions.values())if(!field.equals(latest.get(field.id())))throw new WorkItemOperationConflictException();}
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=work-items.csv").contentType(new MediaType("text","csv",StandardCharsets.UTF_8)).body(csv.toString().getBytes(StandardCharsets.UTF_8));
    }
    @GetMapping("/{id}") public ApiResponse<WorkItemView> get(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(queries.get(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @PatchMapping("/{id}/status") public ApiResponse<WorkItemView> transition(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestBody TransitionInput input) {
        if (input.status() == null) throw new IllegalArgumentException("status required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        var context=contexts.forProject(auth,project);var item=new WorkItemId(id);
        return ApiResponse.success(input.requestId()==null ? statuses.transition(context,project,item,input.expectedVersion(),input.status(),input.reason()) : statuses.transition(context,project,item,input.expectedVersion(),input.status(),input.reason(),input.requestId()));
    }
    @GetMapping("/{id}/history") public ApiResponse<List<WorkItemHistoryEntry>> history(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(statuses.history(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @PutMapping("/{id}/assignee") public ApiResponse<WorkItemView> assign(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestBody AssignmentInput input) {
        if ((input.issuer() == null) != (input.subject() == null)) throw new IllegalArgumentException("issuer and subject must both be present or absent");
        var target = input.issuer() == null ? null : new SubjectRef(input.issuer(), input.subject(), true);
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(assignments.assign(contexts.forProject(auth, project), project, new WorkItemId(id), input.expectedVersion(), target));
    }
    @GetMapping("/{id}/assignment-history") public ApiResponse<List<WorkItemAssignmentEntry>> assignmentHistory(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(assignments.assignmentHistory(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @GetMapping("/{id}/details") public ApiResponse<WorkItemDetailsView> details(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(details.details(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @GetMapping("/{id}/severity") public ApiResponse<WorkItemDetailsService.SeverityState> severity(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id) {
        var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(details.severity(contexts.forProject(auth,project),project,new WorkItemId(id)));
    }
    @PutMapping("/{id}/severity") public ApiResponse<WorkItemDetailsService.SeverityState> setSeverity(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody SeverityInput input) {
        if(input==null || input.expectedRevision()==null || input.requestId()==null)throw new IllegalArgumentException("severity input required");var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(details.setSeverity(contexts.forProject(auth,project),project,new WorkItemId(id),input.expectedRevision(),input.requestId(),input.severity()));
    }
    @GetMapping("/{id}/severity/history") public ApiResponse<List<WorkItemDetailsService.SeverityChange>> severityHistory(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id) {
        var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(details.severityHistory(contexts.forProject(auth,project),project,new WorkItemId(id)));
    }
    @PutMapping("/{id}/details") public ApiResponse<WorkItemView> updateDetails(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestBody DetailInput input) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(details.updateDetails(contexts.forProject(auth, project), project, new WorkItemId(id), input.expectedVersion(),
                new WorkItemDetails(input.description(), input.reproduction(), input.expected(), input.actual())));
    }
    @GetMapping("/{id}/details/history") public ApiResponse<List<WorkItemDetailHistoryEntry>> detailHistory(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(details.detailHistory(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @GetMapping("/{id}/plan") public ApiResponse<WorkItemPlanView> plan(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(plans.plan(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @GetMapping("/{id}/estimate") public ApiResponse<WorkItemEstimateView> estimate(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(plans.estimate(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @PutMapping("/{id}/estimate") public ApiResponse<WorkItemView> updateEstimate(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id, @RequestBody EstimateInput input) {
        if ((input.hours() == null) != Boolean.TRUE.equals(input.clear())) throw new IllegalArgumentException("provide hours or explicitly clear");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(plans.updateEstimate(contexts.forProject(auth, project), project, new WorkItemId(id), input.expectedVersion(), input.hours()));
    }
    @GetMapping("/{id}/estimate/history") public ApiResponse<List<WorkItemEstimateHistoryEntry>> estimateHistory(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(plans.estimateHistory(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @PutMapping("/{id}/plan") public ApiResponse<WorkItemView> updatePlan(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestBody PlanInput input) {
        if (input.priority() == null) throw new IllegalArgumentException("priority required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(plans.updatePlan(contexts.forProject(auth, project), project, new WorkItemId(id), input.expectedVersion(),
                new WorkItemPlan(input.title(), input.priority(), input.startDate(), input.dueDate())));
    }
    @GetMapping("/{id}/plan/history") public ApiResponse<List<WorkItemPlanHistoryEntry>> planHistory(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(plans.planHistory(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
}
