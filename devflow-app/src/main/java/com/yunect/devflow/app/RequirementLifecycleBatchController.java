package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.RequirementLifecycleSummary;
import com.yunect.devflow.requirement.api.RequirementPage;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.requirement.internal.RequirementLifecycleService;
import com.yunect.devflow.security.api.TenantId;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
import java.util.*;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/requirements/lifecycle")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true'")
public final class RequirementLifecycleBatchController {
 private final ProjectContextFactory contexts;private final RequirementLifecycleService lifecycle;private final RequirementReadPort requirements;
 public RequirementLifecycleBatchController(ProjectContextFactory contexts,RequirementLifecycleService lifecycle,RequirementReadPort requirements){this.contexts=contexts;this.lifecycle=lifecycle;this.requirements=requirements;}
 @GetMapping("/summary") public ApiResponse<Map<String,Long>> summary(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId){var p=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(lifecycle.statusCounts(contexts.forProject(auth,p),p));}
 @GetMapping("/batch") public ApiResponse<Map<UUID,RequirementLifecycleSummary>> batch(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam List<UUID> ids){var p=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(lifecycle.batch(contexts.forProject(auth,p),p,ids));}
 @GetMapping("/page") public ApiResponse<RequirementPage> page(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(defaultValue="ALL") String status,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="100") int limit,@RequestParam(defaultValue="") String keyword,@RequestParam(required=false) UUID iterationId){var p=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(lifecycle.search(contexts.forProject(auth,p),p,status,after,limit,keyword,iterationId));}
 @GetMapping("/export.csv") public ResponseEntity<byte[]> export(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(defaultValue="ALL") String status,@RequestParam(defaultValue="") String keyword,@RequestParam(required=false) UUID iterationId){
  var p=new ProjectRef(new TenantId(tenantId),projectId);var context=contexts.forProject(auth,p);var csv=new StringBuilder("\uFEFF编号,内部标识,标题,内容,版本,状态,验收负责人身份来源,验收负责人\r\n");var seen=new HashSet<UUID>();var cursors=new HashSet<UUID>();UUID after=null;int count=0;
  do{var page=lifecycle.search(context,p,status,after,100,keyword,iterationId);var ids=page.items().stream().map(x->x.id()).toList();var summaries=ids.isEmpty()?Map.<UUID,RequirementLifecycleSummary>of():lifecycle.batch(context,p,ids);var numbers=ids.isEmpty()?Map.<UUID,Long>of():requirements.publicNumbers(context,p,ids);for(var item:page.items()){if(++count>10000||!seen.add(item.id()))throw new IllegalArgumentException("export incomplete; narrow filters");var summary=summaries.get(item.id());if(summary==null||summary.requirementVersion()!=item.version())throw new IllegalArgumentException("requirement changed during export; retry");var state=summary.lifecycle();String label=state.acceptanceOutdated()?"需重新验收":switch(state.status()){case "PLANNED"->"规划中";case "IN_PROGRESS"->"进行中";case "READY_FOR_ACCEPTANCE"->"待验收";case "ACCEPTED"->state.acceptedRequirementVersion()==null?"状态异常":"已验收";case "REJECTED"->"验收未通过";default->"状态异常";};csv.append(TimeEntryCsvExport.cell(PublicObjectCode.format("REQ",numbers,item.id()))).append(',').append(TimeEntryCsvExport.cell(item.id().toString())).append(',').append(TimeEntryCsvExport.cell(item.title())).append(',').append(TimeEntryCsvExport.cell(item.description())).append(',').append(item.version()).append(',').append(TimeEntryCsvExport.cell(label)).append(',').append(TimeEntryCsvExport.cell(summary.ownerIssuer())).append(',').append(TimeEntryCsvExport.cell(summary.ownerSubject())).append("\r\n");}var next=page.nextCursor()==null?null:UUID.fromString(page.nextCursor());if(next!=null&&(page.items().isEmpty()||count>=10000||!cursors.add(next)))throw new IllegalArgumentException("export too large or invalid cursor; narrow filters");after=next;}while(after!=null);
  return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=requirements.csv").contentType(new MediaType("text","csv",StandardCharsets.UTF_8)).body(csv.toString().getBytes(StandardCharsets.UTF_8));
 }

}
