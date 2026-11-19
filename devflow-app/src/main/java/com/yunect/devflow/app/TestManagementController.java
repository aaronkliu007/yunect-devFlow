package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.api.SubjectRef;
import java.time.LocalDate;
import com.yunect.devflow.test.api.*;
import com.yunect.devflow.test.internal.TestManagementService;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/test-cases")
@ConditionalOnProperty(prefix="devflow.modules.test-management", name="enabled", havingValue="true")
public final class TestManagementController {
    private final ProjectContextFactory contexts; private final TestManagementService tests;
    public TestManagementController(ProjectContextFactory contexts, TestManagementService tests) { this.contexts = contexts; this.tests = tests; }
    public record CaseInput(UUID id, String title, String steps, String expected, UUID requirementId, Long requirementVersion) {}
    public record CaseRevision(long expectedVersion, String title, String steps, String expected, UUID requirementId, Long requirementVersion) {}
    public record ExecutionInput(UUID id, long caseVersion, String result, String notes) {}
    private ProjectRef project(String tenant, String id) { return new ProjectRef(new TenantId(tenant), id); }
    @GetMapping public ApiResponse<List<TestCaseVersion>> list(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId) { var p=project(tenantId,projectId); return ApiResponse.success(tests.list(contexts.forProject(auth,p),p)); }
    @GetMapping("/page") public ApiResponse<TestCasePage> page(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @RequestParam(required=false) UUID after, @RequestParam(defaultValue="100") int limit) { var p=project(tenantId,projectId); return ApiResponse.success(tests.page(contexts.forProject(auth,p),p,after,limit)); }
    @PostMapping public ApiResponse<TestCaseVersion> create(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @RequestBody CaseInput input) { var p=project(tenantId,projectId); if (input.id()==null) throw new IllegalArgumentException("id required"); return ApiResponse.success(tests.create(contexts.forProject(auth,p),p,input.id(),input.title(),input.steps(),input.expected(),input.requirementId(),input.requirementVersion())); }
    @PutMapping("/{id}") public ApiResponse<TestCaseVersion> revise(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id, @RequestBody CaseRevision input) { var p=project(tenantId,projectId); return ApiResponse.success(tests.revise(contexts.forProject(auth,p),p,id,input.expectedVersion(),input.title(),input.steps(),input.expected(),input.requirementId(),input.requirementVersion())); }
    @GetMapping("/{id}") public ApiResponse<TestCaseVersion> current(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) { var p=project(tenantId,projectId); return ApiResponse.success(tests.current(contexts.forProject(auth,p),p,id)); }
    @GetMapping("/{id}/versions/{version}") public ApiResponse<TestCaseVersion> version(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id, @PathVariable long version) { var p=project(tenantId,projectId); return ApiResponse.success(tests.get(contexts.forProject(auth,p),p,id,version)); }
    @GetMapping("/{id}/executions") public ApiResponse<List<TestExecution>> executions(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) { var p=project(tenantId,projectId); return ApiResponse.success(tests.executions(contexts.forProject(auth,p),p,id)); }
    @GetMapping("/{id}/executions/page") public ApiResponse<TestHistoryPage<TestExecution>> executionPage(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id, @RequestParam(required=false) String before, @RequestParam(defaultValue="100") int limit) { var p=project(tenantId,projectId); return ApiResponse.success(tests.executionPage(contexts.forProject(auth,p),p,id,before,limit)); }
    @PostMapping("/{id}/executions") public ApiResponse<TestExecution> execute(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id, @RequestBody ExecutionInput input) { var p=project(tenantId,projectId); if (input.id()==null) throw new IllegalArgumentException("id required"); return ApiResponse.success(tests.execute(contexts.forProject(auth,p),p,id,input.id(),input.caseVersion(),input.result(),input.notes())); }
    public record AssignmentInput(UUID id, long caseVersion, String assigneeIssuer, String assigneeSubject, LocalDate dueDate) {}
    public record AssignedExecutionInput(UUID id, String result, String notes) {}
    @PostMapping("/{id}/assignments") public ApiResponse<TestAssignment> assign(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id, @RequestBody AssignmentInput input) {
        var p=project(tenantId,projectId); if (input.assigneeIssuer()==null || input.assigneeSubject()==null) throw new IllegalArgumentException("assignee required");
        return ApiResponse.success(tests.assign(contexts.forProject(auth,p),p,id,input.id(),input.caseVersion(),new SubjectRef(input.assigneeIssuer(),input.assigneeSubject(),true),input.dueDate()));
    }
    @GetMapping("/{id}/assignments") public ApiResponse<List<TestAssignment>> assignments(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) { var p=project(tenantId,projectId); return ApiResponse.success(tests.assignments(contexts.forProject(auth,p),p,id)); }
    @GetMapping("/{id}/assignments/page") public ApiResponse<TestHistoryPage<TestAssignment>> assignmentPage(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id, @RequestParam(required=false) String before, @RequestParam(defaultValue="100") int limit) { var p=project(tenantId,projectId); return ApiResponse.success(tests.assignmentPage(contexts.forProject(auth,p),p,id,before,limit)); }
    @GetMapping("/assignments/mine") public ApiResponse<List<TestAssignment>> mine(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId) { var p=project(tenantId,projectId); return ApiResponse.success(tests.myAssignments(contexts.forProject(auth,p),p)); }
    @GetMapping("/assignments/mine/{assignmentId}") public ApiResponse<TestAssignment> mineOne(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID assignmentId) { var p=project(tenantId,projectId); return ApiResponse.success(tests.myAssignment(contexts.forProject(auth,p),p,assignmentId)); }
    public record CancelAssignmentInput(UUID requestId, String reason) {}
    public record ReassignInput(UUID requestId, UUID newAssignmentId, String assigneeIssuer, String assigneeSubject, String reason) {}
    @GetMapping("/{id}/assignments/{assignmentId}/transitions") public ApiResponse<List<TestAssignmentTransition>> transitions(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id, @PathVariable UUID assignmentId) { var p=project(tenantId,projectId); return ApiResponse.success(tests.assignmentTransitions(contexts.forProject(auth,p),p,id,assignmentId)); }
    @PostMapping("/assignments/{assignmentId}/cancel") public ApiResponse<TestAssignment> cancel(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID assignmentId, @RequestBody CancelAssignmentInput input) { var p=project(tenantId,projectId); return ApiResponse.success(tests.cancelAssignment(contexts.forProject(auth,p),p,assignmentId,input.requestId(),input.reason())); }
    @PostMapping("/assignments/{assignmentId}/reassign") public ApiResponse<TestAssignment> reassign(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID assignmentId, @RequestBody ReassignInput input) { var p=project(tenantId,projectId); if (input.assigneeIssuer()==null || input.assigneeSubject()==null) throw new IllegalArgumentException("assignee required"); return ApiResponse.success(tests.reassign(contexts.forProject(auth,p),p,assignmentId,input.requestId(),input.newAssignmentId(),new SubjectRef(input.assigneeIssuer(),input.assigneeSubject(),true),input.reason())); }
    @PostMapping("/assignments/{assignmentId}/execute") public ApiResponse<TestAssignment> executeAssignment(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID assignmentId, @RequestBody AssignedExecutionInput input) { var p=project(tenantId,projectId); return ApiResponse.success(tests.executeAssignment(contexts.forProject(auth,p),p,assignmentId,input.id(),input.result(),input.notes())); }
}
