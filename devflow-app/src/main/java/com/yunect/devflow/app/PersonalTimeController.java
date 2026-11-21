package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.time.api.*;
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
    private final ProjectInvitationPort invitations; private final TimeEntryService entries;
    public PersonalTimeController(OidcContextFactory identities, ProjectContextFactory contexts, TenantMembershipDirectoryPort memberships,
            ProjectDirectoryPort projects, ProjectInvitationPort invitations, TimeEntryService entries) {
        this.identities = identities; this.contexts = contexts; this.memberships = memberships; this.projects = projects; this.invitations = invitations; this.entries = entries;
    }
    public record ProjectChoices(List<ProjectSummary> items, boolean incomplete) { public ProjectChoices { items=List.copyOf(items); } }
    @GetMapping("/projects") public ApiResponse<ProjectChoices> projectChoices(JwtAuthenticationToken auth) {
        var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations);var found=new ArrayList<ProjectSummary>();boolean incomplete=discovery.incomplete();
        for(var project:discovery.projects()) { try { found.add(projects.get(contexts.forProject(auth,project),project)); } catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied) { /* no longer visible */ } catch(RuntimeException failure) { incomplete=true;LOG.warn("Personal time project choices unavailable: {}",failure.getClass().getSimpleName()); } }
        return ApiResponse.success(new ProjectChoices(found,incomplete));
    }
    public record Row(ProjectSummary project, TimeEntryView entry) {}
    public record Result(List<Row> items, boolean incomplete) { public Result { items = List.copyOf(items); } }
    public ApiResponse<Result> list(JwtAuthenticationToken auth, LocalDate from, LocalDate to) { return list(auth,from,to,"all"); }
    public ApiResponse<Result> list(JwtAuthenticationToken auth, LocalDate from, LocalDate to, String status) { return list(auth,from,to,status,null,null); }
    @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth, @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to, @RequestParam(defaultValue = "all") String status, @RequestParam(required = false) String projectTenant, @RequestParam(required = false) String projectId) {
        return ApiResponse.success(collect(auth, from, to, status, projectTenant, projectId));
    }
    public ResponseEntity<String> export(JwtAuthenticationToken auth, LocalDate from, LocalDate to) { return export(auth,from,to,"all"); }
    public ResponseEntity<String> export(JwtAuthenticationToken auth, LocalDate from, LocalDate to, String status) { return export(auth,from,to,status,null,null); }
    @GetMapping("/export") public ResponseEntity<String> export(JwtAuthenticationToken auth, @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to, @RequestParam(defaultValue = "all") String status, @RequestParam(required = false) String projectTenant, @RequestParam(required = false) String projectId) {
        var result = collect(auth, from, to, status, projectTenant, projectId);
        if (result.incomplete()) throw new IllegalArgumentException("incomplete export; narrow date range or retry");
        var csv = new StringBuilder("\uFEFF组织标识,项目标识,项目,登记编号,工作项编号,工作日期,小时,工作类型,工作内容,状态,版本\r\n");
        for (var row : result.items()) {
            var p = row.project(); var e = row.entry();
            csv.append(TimeEntryCsvExport.cell(p.project().tenantId().value())).append(',').append(TimeEntryCsvExport.cell(p.project().localId())).append(',')
                .append(TimeEntryCsvExport.cell(p.name())).append(',').append(TimeEntryCsvExport.cell(e.id().toString())).append(',')
                .append(TimeEntryCsvExport.cell(e.workItemId().value().toString())).append(',').append(TimeEntryCsvExport.cell(e.workDate().toString())).append(',')
                .append(TimeEntryCsvExport.cell(e.hours().toPlainString())).append(',').append(TimeEntryCsvExport.cell(e.activity())).append(',')
                .append(TimeEntryCsvExport.cell(e.description())).append(',').append(TimeEntryCsvExport.cell(e.voided() ? "已作废" : "有效")).append(',').append(e.version()).append("\r\n");
        }
        return TimeEntryController.csv(csv.toString());
    }
    private Result collect(JwtAuthenticationToken auth, LocalDate from, LocalDate to, String status, String projectTenant, String projectId) {
        if ((projectTenant == null) != (projectId == null)) throw new IllegalArgumentException("complete project scope required");
        for (String value : new String[]{projectTenant, projectId}) if (value != null && (value.isBlank() || value.length() > 128 || !value.equals(value.strip()))) throw new IllegalArgumentException("invalid project scope");
        if (!Set.of("all", "active", "voided").contains(status)) throw new IllegalArgumentException("invalid status");
        var filter = new TimeEntryFilter(from, to, null, null, null);
        var discovery = PersonalProjectDiscovery.discover(auth, identities, memberships, projects, invitations);
        boolean incomplete = discovery.incomplete(); var result = new ArrayList<Row>();
        for (var project : discovery.projects()) {
            if (projectTenant != null && (!projectTenant.equals(project.tenantId().value()) || !projectId.equals(project.localId()))) continue;
            var projectRows = new ArrayList<TimeEntryView>();
            try {
                var context = contexts.forProject(auth, project); var summary = projects.get(context, project); String cursor = null;
                for (int pageNo = 0; pageNo < MAX_PAGES; pageNo++) {
                    var page = entries.myPage(context, project, filter, cursor, PAGE_SIZE);
                    for (var entry : page.items()) projectRows.add(entry.entry());
                    if (page.nextCursor() == null) break;
                    if (Objects.equals(cursor, page.nextCursor()) || pageNo == MAX_PAGES - 1) { incomplete = true; break; }
                    cursor = page.nextCursor();
                }
                projects.get(contexts.forProject(auth, project), project);
                for (var entry : projectRows) { if (!"all".equals(status) && entry.voided() != "voided".equals(status)) continue; if (result.size() >= MAX_ENTRIES) { incomplete = true; break; } result.add(new Row(summary, entry)); }
                if (result.size() >= MAX_ENTRIES) { incomplete = true; break; }
            } catch (RuntimeException failure) { LOG.warn("Personal time project read failed: {}", failure.getClass().getSimpleName()); incomplete = true; }
        }
        result.sort(Comparator.comparing((Row row) -> row.entry().workDate()).reversed().thenComparing(row -> row.entry().id()));
        return new Result(result, incomplete);
    }
}
