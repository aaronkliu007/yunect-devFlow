package com.yunect.devflow.app;
import com.yunect.devflow.code.api.CodeReferencePort.Reference;
import com.yunect.devflow.code.internal.CodeReferenceService;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectAction;
import com.yunect.devflow.workitem.api.WorkItemId;
import com.yunect.devflow.workitem.api.WorkItemQueryService;
import com.yunect.devflow.workitem.api.WorkItemView;
import com.yunect.devflow.security.api.TenantId;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/code-references")
@ConditionalOnExpression("'${devflow.modules.code-reference.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class ProjectCodeReferenceController {
 private final ProjectContextFactory contexts;private final CodeReferenceService code;private final WorkItemQueryService items;private final ProjectAccessPort access;
 public ProjectCodeReferenceController(ProjectContextFactory contexts,CodeReferenceService code,WorkItemQueryService items,ProjectAccessPort access){this.contexts=contexts;this.code=code;this.items=items;this.access=access;}
 public record Entry(Reference reference,WorkItemView item){} public record Result(List<Entry> items,UUID nextCursor,boolean incomplete){public Result{items=List.copyOf(items);}}
 @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){var project=new ProjectRef(new TenantId(tenantId),projectId);var context=contexts.forProject(auth,project);var page=code.projectPage(context,project,after,limit);var result=new ArrayList<Entry>();boolean incomplete=page.incomplete();for(var reference:page.items()){try{result.add(new Entry(reference,items.get(context,project,new WorkItemId(reference.workItemId()))));}catch(RuntimeException ex){access.requireAccess(context,project,ProjectAction.VIEW);incomplete=true;}}access.requireAccess(context,project,ProjectAction.VIEW);return ApiResponse.success(new Result(result,page.nextCursor(),incomplete));}
}
