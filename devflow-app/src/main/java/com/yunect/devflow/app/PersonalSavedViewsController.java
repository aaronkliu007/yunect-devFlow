package com.yunect.devflow.app;

import com.yunect.devflow.personal.api.PersonalSavedViewsPort;
import com.yunect.devflow.personal.api.PersonalSavedViewsPort.*;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/my/work-item-views")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true' && '${devflow.modules.personal-workbench.enabled:false}' == 'true'")
public final class PersonalSavedViewsController {
 private static final Logger LOG=LoggerFactory.getLogger(PersonalSavedViewsController.class);
 private final OidcContextFactory identities;private final ProjectContextFactory contexts;private final ProjectDirectoryPort projects;private final PersonalSavedViewsPort views;private final ProjectIterationService iterations;
 public PersonalSavedViewsController(OidcContextFactory identities,ProjectContextFactory contexts,ProjectDirectoryPort projects,PersonalSavedViewsPort views,ProjectIterationService iterations){this.identities=identities;this.contexts=contexts;this.projects=projects;this.views=views;this.iterations=iterations;}
 private ProjectHierarchyPort hierarchy;
 @Autowired(required=false) void setHierarchy(ProjectHierarchyPort hierarchy){this.hierarchy=hierarchy;}
 public record Result(long revision,List<View> items,boolean incomplete){public Result{items=List.copyOf(items);}}
 public record PutInput(long expectedRevision,UUID requestId,View view) {}
 public record DeleteInput(long expectedRevision,UUID requestId,UUID id) {}
 private void authorize(JwtAuthenticationToken auth,Filters filters){if(filters==null)throw new IllegalArgumentException("filters required");if((filters.tenant()==null)!=(filters.project()==null) || (filters.iterationId()!=null || Boolean.TRUE.equals(filters.descendants())) && filters.project()==null)throw new IllegalArgumentException("invalid project");if(filters.tenant()!=null){var ref=new ProjectRef(new TenantId(filters.tenant()),filters.project());var context=contexts.forProject(auth,ref);projects.get(context,ref);if(Boolean.TRUE.equals(filters.descendants()) && (hierarchy==null || !hierarchy.within(context,ref,ref)))throw new IllegalArgumentException("hierarchy unavailable");if(filters.iterationId()!=null)iterations.get(context,ref,filters.iterationId());}}
 Result collect(JwtAuthenticationToken auth){var snapshot=views.list(identities.authenticatedSubject(auth));var result=new ArrayList<View>();boolean incomplete=false;for(var view:snapshot.items()){try{authorize(auth,view.filters());result.add(view);}catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied){/* 已撤权视图不返回 */}catch(RuntimeException failure){incomplete=true;LOG.warn("Personal view project lookup failed: {}",failure.getClass().getSimpleName());}}var verified=new ArrayList<View>();for(var view:result){try{authorize(auth,view.filters());verified.add(view);}catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied){/* 汇总期间撤权 */}catch(RuntimeException failure){incomplete=true;LOG.warn("Personal view project recheck failed: {}",failure.getClass().getSimpleName());}}return new Result(snapshot.revision(),verified,incomplete);}
 @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth){return ApiResponse.success(collect(auth));}
 @PutMapping public ApiResponse<Long> put(JwtAuthenticationToken auth,@RequestBody PutInput input){if(input==null || input.view()==null)throw new IllegalArgumentException("view required");var actor=identities.authenticatedSubject(auth);authorize(auth,input.view().filters());return ApiResponse.success(views.put(actor,input.expectedRevision(),input.requestId(),input.view()));}
 @PostMapping("/delete") public ApiResponse<Long> delete(JwtAuthenticationToken auth,@RequestBody DeleteInput input){if(input==null)throw new IllegalArgumentException("request required");return ApiResponse.success(views.delete(identities.authenticatedSubject(auth),input.expectedRevision(),input.requestId(),input.id()));}
}
